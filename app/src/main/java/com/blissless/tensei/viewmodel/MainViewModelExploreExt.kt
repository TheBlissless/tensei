package com.blissless.tensei.viewmodel

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
// Extension functions on AnimeRepository (defined in com.blissless.tensei.data)
import android.util.Log
import androidx.lifecycle.viewModelScope
import com.blissless.tensei.R
import com.blissless.tensei.data.anime.AiringScheduleApiDownException
import com.blissless.tensei.data.anime.AnimeScheduleUnavailableException
import com.blissless.tensei.data.anime.fetchAiringSchedule
import com.blissless.tensei.data.anime.fetchAiringScheduleAnimeScheduleFallback
import com.blissless.tensei.data.anime.fetchAnimeExploreFromMal
import com.blissless.tensei.data.cache.hasSavedAiringSchedule
import com.blissless.tensei.data.cache.saveAiringScheduleCache
import com.blissless.tensei.data.models.AiringScheduleAnime
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.ExploreGenreRow
import com.blissless.tensei.data.models.ExploreMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Calendar

// Explore and airing schedule data (AniList with MAL fallback).

fun MainViewModel.fetchExploreData(force: Boolean = false, silent: Boolean = false) {
    val now = System.currentTimeMillis()
    if (!force && now - lastExploreRefreshTime < MainViewModel.MIN_REFRESH_INTERVAL_MS) {
        return
    }
    viewModelScope.launch {
        if (!silent) _isLoadingExplore.value = true

        // Prefer Kitsu for explore screens to avoid AniList rate limiting. The genre rows
        // follow the user's own top genres when list data is available.
        val preferredGenres = preferredGenreSlugsForFetch()
        // The four main rows appear as soon as they have arrived; the genre rows follow.
        val kitsuRows = HashMap<String, List<ExploreAnime>>()
        try {
            kitsuExploreRepository?.fetchAnimeExploreSections(preferredGenres)?.collect { (key, items) ->
                rememberKitsuRatings("anime", kitsuRatingsOf(items.map { it.id to it.averageScore }))
                val row = items.map { mapExploreMedia(it) }
                kitsuRows[key] = row
                showKitsuAnimeRow(key, row, preferredGenres)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Explore", "Kitsu anime explore failed: ${e.message}", e)
        }
        if (kitsuRows.isNotEmpty()) {
            // The user's genre preferences changed while this request was in flight:
            // discard rows built from the stale genre set and refetch with the new one.
            if (preferredGenreSlugsForFetch() != preferredGenres) {
                if (!silent) _isLoadingExplore.value = false
                fetchExploreData(force = true, silent = silent)
                return@launch
            }
            finishKitsuAnimeRows(kitsuRows, preferredGenres)

            // Persist the Kitsu snapshot exactly like the AniList path below does. Without
            // this the cache kept the pre-Kitsu (AniList) sections forever, so every cold
            // start restored AniList titles/order and then swapped only the images to Kitsu
            // data — which surfaced as titles paired with other shows' artwork.
            saveExploreDataToCache()

            _exploreDataSource.value = "kitsu"
            lastExploreRefreshTime = System.currentTimeMillis()
            if (!silent) _isLoadingExplore.value = false
            return@launch
        }

        val (response, error) = repository.fetchBatchedExploreWithError(useCache = !force)
        if (response == null) {
            // AniList unavailable: fill the main home rows from MAL ranking so the
            // explore screen still shows content — but ONLY the rows that are currently
            // EMPTY. Previously-loaded AniList entries are never replaced by MAL data;
            // genre rows are left untouched (MAL ranking has no genre filter).
            val malSections = repository.fetchAnimeExploreFromMal()
            val hadExisting = _featuredAnime.value.isNotEmpty() ||
                _seasonalAnime.value.isNotEmpty() ||
                _topSeries.value.isNotEmpty() ||
                _topMovies.value.isNotEmpty()
            if (_featuredAnime.value.isEmpty()) {
                _featuredAnime.value = (malSections["featured"] ?: emptyList()).map { mapExploreMedia(it) }
            }
            if (_seasonalAnime.value.isEmpty()) {
                _seasonalAnime.value = (malSections["seasonal"] ?: emptyList()).map { mapExploreMedia(it) }
            }
            if (_topSeries.value.isEmpty()) {
                _topSeries.value = (malSections["topSeries"] ?: emptyList()).map { mapExploreMedia(it) }
            }
            if (_topMovies.value.isEmpty()) {
                _topMovies.value = (malSections["topMovies"] ?: emptyList()).map { mapExploreMedia(it) }
            }
            val malFilled = _featuredAnime.value.isNotEmpty() ||
                _seasonalAnime.value.isNotEmpty() ||
                _topSeries.value.isNotEmpty() ||
                _topMovies.value.isNotEmpty()
            if (malFilled) {
                _apiError.value = null
                _exploreDataSource.value = "mal"
                // Only persist a MAL-based snapshot when there was nothing pre-existing to
                // preserve — never let MAL data overwrite the persisted AniList cache.
                if (!hadExisting) saveExploreDataToCache()
                lastExploreRefreshTime = System.currentTimeMillis()
            } else {
                _apiError.value = error ?: context.getString(R.string.runtime_failed_to_load_content)
            }
            if (!silent) _isLoadingExplore.value = false
            return@launch
        }
        val success = try {
            _trendingAnime.value = response.data.trendingNow?.media?.map { mapExploreMedia(it) }
                ?: emptyList()
            _featuredAnime.value = response.data.featured.media.map { mapExploreMedia(it) }
            _seasonalAnime.value = response.data.seasonal.media.map { mapExploreMedia(it) }
            _topSeries.value = response.data.topSeries.media.map { mapExploreMedia(it) }.filter { (it.averageScore ?: 0) >= 70 }
            _topMovies.value = response.data.topMovies.media.map { mapExploreMedia(it) }.filter { (it.averageScore ?: 0) >= 70 }
            _actionAnime.value = response.data.action.media.map { mapExploreMedia(it) }.filter { (it.averageScore ?: 0) >= 60 }
            _romanceAnime.value = response.data.romance.media.map { mapExploreMedia(it) }.filter { (it.averageScore ?: 0) >= 60 }
            _comedyAnime.value = response.data.comedy.media.map { mapExploreMedia(it) }.filter { (it.averageScore ?: 0) >= 60 }
            _fantasyAnime.value = response.data.fantasy.media.map { mapExploreMedia(it) }.filter { (it.averageScore ?: 0) >= 60 }
            _scifiAnime.value = response.data.scifi.media.map { mapExploreMedia(it) }.filter { (it.averageScore ?: 0) >= 60 }
            saveExploreDataToCache()
            _apiError.value = null
            _exploreDataSource.value = "anilist"
            true
        } catch (e: Exception) {
            _apiError.value = e.message ?: context.getString(R.string.runtime_failed_to_load_content)
            false
        }
        if (!silent) _isLoadingExplore.value = false
        if (success) {
            lastExploreRefreshTime = System.currentTimeMillis()
        }
    }
}
/**
 * Auto-recovery from a MAL-fallback explore: while the explore screen is showing MAL
 * ranking data (AniList unavailable), the screen periodically calls this to retry AniList.
 * The reload is visible (loading skeleton) so the user sees the MAL → AniList swap.
 * As soon as AniList answers, the regular success path replaces the MAL rows and the
 * source flips back to "anilist".
 */

fun MainViewModel.retryExploreFromMalFallback() {
    if (_exploreDataSource.value != "mal") return
    viewModelScope.launch { fetchExploreData(force = true) }
}

fun MainViewModel.mapExploreMedia(media: ExploreMedia): ExploreAnime {
    val title = media.title.romaji ?: media.title.english ?: "Unknown"
    val episodes = media.episodes ?: 0
    val latestEpisode = media.nextAiringEpisode?.episode?.let { it - 1 }
    return ExploreAnime(
        id = media.id,
        title = title,
        titleEnglish = media.title.english,
        cover = media.coverImage?.extraLarge ?: "",
        banner = media.bannerImage,
        episodes = episodes,
        latestEpisode = latestEpisode,
        averageScore = media.averageScore,
        genres = media.genres ?: emptyList(),
        year = media.startDate?.year ?: media.seasonYear,
        malId = media.idMal,
        isAdult = media.isAdult,
        format = media.format,
        status = media.status
    )
}

fun MainViewModel.fetchAiringSchedule(force: Boolean = false, minIntervalMs: Long = MainViewModel.SCHEDULE_REFRESH_INTERVAL_MS) {
    val now = System.currentTimeMillis()
    // Only the time of the saved schedule is needed, not its content.
    if (cacheManager.hasSavedAiringSchedule() && !force && now - lastScheduleRefreshTime < minIntervalMs) {
        return
    }
    if (airingScheduleFetchInProgress) {
        return
    }
    airingScheduleFetchInProgress = true
    viewModelScope.launch {
        _isLoadingSchedule.value = true
        try {
            val airingList = try {
                val schedules = repository.fetchAiringSchedule()
                schedules.filter { it.media != null }.map { schedule ->
                    val media = schedule.media!!
                    val title = media.title.romaji ?: media.title.english ?: "Unknown"
                    val titleEnglish = media.title.english
                    val episodes = media.episodes ?: 0
                    AiringScheduleAnime(
                        id = media.id,
                        title = title,
                        titleEnglish = titleEnglish,
                        cover = schedule.media.coverImage?.extraLarge ?: "",
                        episodes = episodes,
                        airingEpisode = schedule.episode,
                        airingAt = schedule.airingAt,
                        timeUntilAiring = schedule.timeUntilAiring,
                        averageScore = media.averageScore,
                        genres = media.genres ?: emptyList(),
                        year = media.seasonYear,
                        malId = media.idMal,
                        isAdult = media.isAdult,
                        // The signed-in user's list status; the home-screen widget reuses
                        // the app's schedule cache and needs it for its status badge.
                        userStatus = media.mediaListEntry?.status
                    )
                }.sortedBy { it.airingAt }
                    .also { lastScheduleUsedFallback = false }
            } catch (_: AiringScheduleApiDownException) {
                Log.w("AiringDebug", "AniList API down — using AnimeSchedule fallback")
                lastScheduleUsedFallback = true
                fetchAnimeScheduleWithToast()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AiringDebug", "AniList fetch failed unexpectedly (${e::class.simpleName}: ${e.message}) — using AnimeSchedule fallback", e)
                lastScheduleUsedFallback = true
                fetchAnimeScheduleWithToast()
            }
            val deduped = airingList.distinctBy { it.id }
            if (deduped.isNotEmpty()) {
                val scheduleByDay = deduped.groupBy { anime ->
                    val calendar = Calendar.getInstance().apply { timeInMillis = anime.airingAt * 1000L }
                    calendar.get(Calendar.DAY_OF_WEEK) - 1
                }
                _airingSchedule.value = scheduleByDay
                _airingAnimeList.value = deduped
                cacheManager.saveAiringScheduleCache(scheduleByDay, deduped)
                lastScheduleRefreshTime = System.currentTimeMillis()
            }
        } catch (e: Exception) {
            // Keep existing cached data on failure
            Log.e("AiringDebug", "Airing schedule fetch entirely failed: ${e::class.simpleName}: ${e.message}", e)
        }
        _isLoadingSchedule.value = false
        airingScheduleFetchInProgress = false
    }
}
/**
 * Called when the airing schedule screen is reopened. If the last fetch had to fall
 * back to the AnimeSchedule timetable (AniList was down), always refetch so new/weekly
 * data appears immediately. Otherwise respect a short 5-minute reload cooldown.
 */

fun MainViewModel.fetchAiringScheduleOnReopen() {
    if (lastScheduleUsedFallback) {
        fetchAiringSchedule(force = true)
    } else {
        fetchAiringSchedule(force = false, minIntervalMs = MainViewModel.SCHEDULE_REOPEN_INTERVAL_MS)
    }
}
/** True when the airing schedule is showing AnimeSchedule fallback data (AniList was down). */

suspend fun MainViewModel.fetchAnimeScheduleWithToast(): List<AiringScheduleAnime> = try {
    repository.fetchAiringScheduleAnimeScheduleFallback().also {
    }
} catch (e: AnimeScheduleUnavailableException) {
    Log.e("AiringDebug", "AnimeSchedule fallback unavailable: ${e.message}", e)
    _toastMessage.emit(context.getString(R.string.runtime_schedule_service_unavailable))
    emptyList()
}

/** Puts one row of the Kitsu answer on the screen as soon as it has arrived. */
private fun MainViewModel.showKitsuAnimeRow(key: String, row: List<ExploreAnime>, preferredGenres: List<String>) {
    when (key) {
        "featured" -> _seasonalAnime.value = row
        "seasonal" -> _featuredAnime.value = row
        "topSeries" -> _topSeries.value = row
        "topMovies" -> _topMovies.value = row
        "action" -> _actionAnime.value = row
        "romance" -> _romanceAnime.value = row
        "comedy" -> _comedyAnime.value = row
        "fantasy" -> _fantasyAnime.value = row
        "scifi" -> _scifiAnime.value = row
        "adventure" -> _adventureAnime.value = row
        "drama" -> _dramaAnime.value = row
        "supernatural" -> _supernaturalAnime.value = row
        "sliceOfLife" -> _sliceOfLifeAnime.value = row
        "mystery" -> _mysteryAnime.value = row
        "sports" -> _sportsAnime.value = row
    }
    if (key in preferredGenres) {
        val others = _personalizedAnimeGenres.value.filter { it.slug != key }
        _personalizedAnimeGenres.value =
            (others + ExploreGenreRow(key, row)).sortedBy { preferredGenres.indexOf(it.slug) }
    }
}

/**
 * Ends a Kitsu answer. With genre rows taken from the user's lists, only those rows are
 * shown, in the order of preference; the rows arrived one by one through
 * [showKitsuAnimeRow] and stay as they are.
 */
private fun MainViewModel.finishKitsuAnimeRows(
    rows: Map<String, List<ExploreAnime>>,
    preferredGenres: List<String>
) {
    val personalized = preferredGenres.distinct().mapNotNull { slug ->
        rows[slug]?.let { ExploreGenreRow(slug, it) }
    }
    if (personalized.isNotEmpty()) {
        // Personalized mode: only the rows derived from the user's lists are shown.
        _personalizedAnimeGenres.value = personalized
        _actionAnime.value = emptyList()
        _romanceAnime.value = emptyList()
        _comedyAnime.value = emptyList()
        _fantasyAnime.value = emptyList()
        _scifiAnime.value = emptyList()
        _adventureAnime.value = emptyList()
        _dramaAnime.value = emptyList()
        _supernaturalAnime.value = emptyList()
        _sliceOfLifeAnime.value = emptyList()
        _mysteryAnime.value = emptyList()
        _sportsAnime.value = emptyList()
    } else {
        _personalizedAnimeGenres.value = emptyList()
    }
}
