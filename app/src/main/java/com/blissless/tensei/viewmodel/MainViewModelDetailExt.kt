package com.blissless.tensei.viewmodel

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
// Extension functions on AnimeRepository (defined in com.blissless.tensei.data)
import android.util.Log
import com.blissless.tensei.data.anime.fetchAllCharacters
import com.blissless.tensei.data.anime.fetchAllStaff
import com.blissless.tensei.data.anime.fetchAnimeEpisodeCount
import com.blissless.tensei.data.anime.fetchAnimeRecommendationsList
import com.blissless.tensei.data.anime.fetchAnimeRelationsList
import com.blissless.tensei.data.anime.fetchCharacter
import com.blissless.tensei.data.anime.fetchDetailedAnimeFromMal
import com.blissless.tensei.data.anime.fetchStaff
import com.blissless.tensei.data.anime.fetchTmdbEpisodes
import com.blissless.tensei.data.cache.cacheTmdbEpisodes
import com.blissless.tensei.data.cache.clearTmdbEpisodeCache
import com.blissless.tensei.data.cache.getCachedTmdbEpisodes
import com.blissless.tensei.data.cache.pruneTmdbEpisodeCache
import com.blissless.tensei.data.models.AnimeRelation
import com.blissless.tensei.data.models.CharacterData
import com.blissless.tensei.data.models.DetailedAnimeData
import com.blissless.tensei.data.models.DetailedAnimeStaffEdge
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.data.models.MediaTag
import com.blissless.tensei.data.models.StaffData
import com.blissless.tensei.data.models.StudioData
import com.blissless.tensei.data.models.TmdbEpisode
import kotlin.random.Random

// Anime detail data: detail fetch (+cache), relations, recommendations,
// characters/staff, advanced search, tags and TMDB episode metadata.

suspend fun MainViewModel.fetchDetailedAnimeData(animeId: Int, malId: Int? = null, title: String? = null): DetailedAnimeData? {
    // Relations/recommendations from a MAL fallback carry their MAL id as their own
    // id, so animeId doubles as the MAL id only when no title is known (those items
    // never pass a title). Schedule-fallback items carry a fabricated route.hashCode()
    // id — when a title IS provided, never reuse that id as a MAL id.
    val effectiveMalId = malId?.takeIf { it > 0 }
        ?: animeId.takeIf { title.isNullOrBlank() }
    var media = repository.fetchDetailedAnime(animeId)
    // If not found and we have a MAL ID, resolve MAL -> AniList first so we keep
    // AniList as the primary source (and only fall back to MAL detail data if that fails).
    if (media == null && effectiveMalId != null && effectiveMalId > 0) {
        val foundMedia = repository.findAnimeByMalId(effectiveMalId)
        if (foundMedia != null) {
            media = repository.fetchDetailedAnime(foundMedia.id)
        }
    }
    if (media == null) {
        // AniList unavailable/unresolved: fall back to official MAL detail API.
        if (effectiveMalId != null && effectiveMalId > 0) {
            Log.w("AnimeDetailDebug", "fetchDetailedAnimeData AniList failed — trying MAL detail fallback for malId=$effectiveMalId")
            val malData = repository.fetchDetailedAnimeFromMal(effectiveMalId)
            if (malData != null) {
                _animeDetailSource.value = "mal"
                cacheManager.cacheDetailedAnime(animeId, malData)
                return malData
            }
        }

        _animeDetailSource.value = null
        Log.e("AnimeDetailDebug", "fetchDetailedAnimeData RESULT=null (fallback used) id=$animeId malId=$malId")
        return null
    }
    val relationsList = media.relations?.edges?.mapNotNull { edge ->
        edge.node?.let { node ->
            AnimeRelation(
                id = node.id,
                title = node.title?.english ?: node.title?.romaji ?: "Unknown",
                titleRomaji = node.title?.romaji,
                cover = node.coverImage?.extraLarge ?: "",
                episodes = node.episodes,
                latestEpisode = node.nextAiringEpisode?.episode?.let { it - 1 },
                averageScore = node.averageScore,
                format = node.format,
                relationType = edge.relationType ?: "UNKNOWN"
            )
        }
    } ?: emptyList()
    val detailedData = DetailedAnimeData(
        id = media.id,
        malId = media.idMal,
        title = media.title?.romaji ?: media.title?.english ?: "Unknown",
        titleRomaji = media.title?.romaji, titleEnglish = media.title?.english, titleNative = media.title?.native,
        cover = media.coverImage?.extraLarge ?: "", banner = media.bannerImage, description = media.description,
        episodes = media.episodes ?: 0, duration = media.duration, status = media.status,
        averageScore = media.averageScore, popularity = media.popularity, favourites = media.favourites,
        genres = media.genres ?: emptyList(), tags = media.tags ?: emptyList(), season = media.season, year = media.seasonYear ?: media.startDate?.year,
        format = media.format, source = media.source,
        studios = media.studios?.nodes?.map { StudioData(it.id ?: 0, it.name ?: "") } ?: emptyList(),
        startDate = media.startDate?.let { "${it.year}-${it.month}-${it.day}" },
        endDate = media.endDate?.let { "${it.year}-${it.month}-${it.day}" },
        latestEpisode = media.nextAiringEpisode?.episode?.let { it - 1 },
        nextAiringEpisode = media.nextAiringEpisode?.episode, nextAiringTime = media.nextAiringEpisode?.airingAt,
        relations = relationsList,
        isAdult = media.isAdult,
        characters = media.characters,
        trailerUrl = media.trailer?.let { tr ->
            val videoId = tr.id ?: return@let null
            when (tr.site) {
                "youtube" -> com.blissless.tensei.network.Endpoints.YouTube.watchUrl(videoId)
                "dailymotion" -> com.blissless.tensei.network.Endpoints.Dailymotion.watchUrl(videoId)
                else -> null
            }
        },
        trailerThumbnail = media.trailer?.let { tr ->
            val videoId = tr.id ?: return@let null
            if (tr.site == "youtube") {
                com.blissless.tensei.network.Endpoints.YouTube.thumbnailUrl(videoId)
            } else null
        },
        staff = media.staff,
        recommendations = media.recommendations?.nodes?.mapNotNull { r ->
            r.mediaRecommendation?.let { m ->
                ExploreAnime(
                    id = m.id,
                    title = m.title?.romaji ?: m.title?.english ?: "Unknown",
                    titleEnglish = m.title?.english,
                    cover = m.coverImage?.extraLarge ?: "",
                    banner = m.bannerImage,
                    episodes = m.episodes ?: 0,
                    latestEpisode = m.nextAiringEpisode?.episode?.let { it - 1 },
                    averageScore = m.averageScore,
                    genres = m.genres ?: emptyList(),
                    year = m.seasonYear,
                    malId = m.idMal,
                    format = m.format
                )
            }
        } ?: emptyList()
    )
    cacheManager.cacheDetailedAnime(animeId, detailedData)
    _animeDetailSource.value = "anilist"
    return detailedData
}

fun MainViewModel.cachedAnimeRelations(animeId: Int): List<AnimeRelation>? =
    cacheManager.detailedAnimeCache.value[animeId]?.relations?.takeIf { it.isNotEmpty() }

fun MainViewModel.cachedAnimeRecommendations(animeId: Int): List<AnimeRelation>? =
    cacheManager.detailedAnimeCache.value[animeId]?.recommendations
        ?.map { rec ->
            AnimeRelation(
                id = rec.id,
                title = rec.title,
                titleRomaji = null,
                cover = rec.cover,
                episodes = rec.episodes.takeIf { it > 0 },
                averageScore = rec.averageScore,
                format = rec.format,
                relationType = "RECOMMENDATION"
            )
        }
        ?.takeIf { it.isNotEmpty() }

suspend fun MainViewModel.fetchAnimeRelations(animeId: Int, force: Boolean = false): List<AnimeRelation>? {
    // The detail page already resolved and cached relations, so serve those first —
    // the "View All" screen mirrors what the detail row already shows instead of
    // re-hitting AniList. force=true bypasses the cache so auto-recovery can re-check AniList.
    if (!force) cachedAnimeRelations(animeId)?.let { return it }
    val relations = repository.fetchAnimeRelationsList(animeId)
    if (!relations.isNullOrEmpty()) {
        _animeDetailSource.value = "anilist"
        return relations
    }
    // Not cached yet: fall back to the MAL detail. Entries that originated from
    // MAL fallbacks carry the MAL id as their id, so try it as both an AniList
    // id (above) and a MAL id here.
    val detail = fetchDetailedAnimeData(animeId, malId = animeId)
    return detail?.relations?.takeIf { it.isNotEmpty() }
}

suspend fun MainViewModel.fetchAnimeRecommendations(animeId: Int, force: Boolean = false): List<AnimeRelation>? {
    if (!force) cachedAnimeRecommendations(animeId)?.let { return it }
    val recommendations = repository.fetchAnimeRecommendationsList(animeId)
    if (!recommendations.isNullOrEmpty()) {
        _animeDetailSource.value = "anilist"
        return recommendations
    }
    val detail = fetchDetailedAnimeData(animeId, malId = animeId)
    return detail?.recommendations?.map { rec ->
        AnimeRelation(
            id = rec.id,
            title = rec.title,
            titleRomaji = null,
            cover = rec.cover,
            episodes = rec.episodes.takeIf { it > 0 },
            averageScore = rec.averageScore,
            format = rec.format,
            relationType = "RECOMMENDATION"
        )
    }?.takeIf { it.isNotEmpty() }
}

suspend fun MainViewModel.fetchDetailedAnimeDataByMalId(malId: Int): DetailedAnimeData? {
    val media = repository.findAnimeByMalId(malId) ?: return null
    return fetchDetailedAnimeData(media.id)
}

suspend fun MainViewModel.fetchCharacter(characterId: Int): CharacterData? {
    cacheManager.getCachedCharacter(characterId)?.let { return it }
    val data = repository.fetchCharacter(characterId)
    if (data != null) cacheManager.cacheCharacter(characterId, data)
    return data
}

suspend fun MainViewModel.fetchStaff(staffId: Int): StaffData? {
    cacheManager.getCachedStaff(staffId)?.let { return it }
    val data = repository.fetchStaff(staffId)
    if (data != null) cacheManager.cacheStaff(staffId, data)
    return data
}

suspend fun MainViewModel.fetchAllCharacters(animeId: Int): List<CharacterData>? {
    cacheManager.getCachedAllCharacters(animeId)?.let { return it }
    val data = repository.fetchAllCharacters(animeId)
    if (data != null) cacheManager.cacheAllCharacters(animeId, data)
    return data
}

suspend fun MainViewModel.fetchAllStaff(animeId: Int): List<DetailedAnimeStaffEdge>? {
    cacheManager.getCachedAllStaff(animeId)?.let { return it }
    val data = repository.fetchAllStaff(animeId)
    if (data != null) cacheManager.cacheAllStaff(animeId, data)
    return data
}

suspend fun MainViewModel.searchAnimeAdvanced(
    search: String? = null,
    genres: List<String>? = null,
    tags: List<String>? = null,
    format: String? = null,
    status: String? = null,
    season: String? = null,
    seasonYear: Int? = null,
    sort: String = "POPULARITY_DESC",
    isAdult: Boolean? = null,
    page: Int = 1,
    perPage: Int = 30
) = repository.searchAnimeAdvanced(
    search = search, genres = genres, tags = tags,
    format = format, status = status,
    season = season, seasonYear = seasonYear,
    sort = sort, isAdult = isAdult,
    page = page, perPage = perPage
).map { mapExploreMedia(it) }


// ─── Random Media Recommender ────────────────────────────────────────

/**
 * Parameters for the random recommender. Mirrors the advanced search
 * filters so the slot machine can respect the user's chosen constraints.
 *
 * [mediaType] picks the pool the spin draws from: "anime", "manga" or
 * "both" (a coin flip per spin). [year] selects a single release year by
 * startDate bounds (1917→present works, unlike the old seasonYear filter
 * which silently dropped everything pre-seasonal); null means any year.
 *
 * There is no sort: the pick is a uniform draw over random ids, so any
 * ordering would only bias which slice of the catalogue can come up.
 */
data class RandomAnimeParams(
    val mediaType: String = "anime",
    val genres: Set<String> = emptySet(),
    val tags: List<String> = emptyList(),
    val format: String? = null,
    val status: String? = null,
    val year: Int? = null,
)

/** One random pick, either an anime or a manga entry. */
sealed class RandomMediaPick {
    data class Anime(val anime: ExploreAnime) : RandomMediaPick()
    data class Manga(val manga: MangaExploreMedia) : RandomMediaPick()
}

/**
 * Result of a random media recommendation. [Success.covers] carries the
 * matched entries' cover urls (winner included) so the slot machine can
 * spin a reel of many different covers instead of repeating the winner.
 */
sealed class RandomMediaResult {
    data class Success(
        val pick: RandomMediaPick,
        val covers: List<String> = emptyList(),
    ) : RandomMediaResult()
    data class Error(val message: String) : RandomMediaResult()
    object RateLimited : RandomMediaResult()
    object NoResults : RandomMediaResult()
}

/** AniList formats that only exist for manga (MANGA, NOVEL, ...). */
private val MANGA_ONLY_FORMATS =
    setOf("MANGA", "NOVEL", "ONE_SHOT", "DOUJIN", "MANHWA", "MANHUA", "OEL")

/** AniList formats that only exist for anime (TV, MOVIE, ...). */
private val ANIME_ONLY_FORMATS =
    setOf("TV", "TV_SHORT", "MOVIE", "OVA", "ONA", "SPECIAL", "MUSIC")

/**
 * Fetch a single random anime or manga matching the given parameters.
 *
 * Strategy:
 * 1. Resolve the pool: the chosen [RandomAnimeParams.mediaType], or — in
 *    "both" mode — a 50/50 coin flip. A format filter that only exists for
 *    one media type pins the pool to that type (a NOVEL format can only
 *    ever match manga).
 * 2. Draw a batch of ~400 uniform random ids across the whole catalogue id
 *    range and ask AniList for the ones that exist, with the user's filters
 *    applied server-side. No sort and no popularity/`isAdult` bias — every
 *    catalogue entry, from a 1917 short to next season's show, has the same
 *    chance of being drawn.
 * 3. Keep entries with a usable cover, then pick one uniformly.
 *
 * Rate limiting:
 * - Enforces a minimum 10-second cooldown between successful calls (per session)
 * - Returns `RandomMediaResult.RateLimited` if called too soon
 * - The cooldown is in-memory only (resets on process death) — enough to prevent
 *   accidental spam taps while not being a hard block across app restarts.
 */
suspend fun MainViewModel.fetchRandomMedia(params: RandomAnimeParams): RandomMediaResult {
    // In-memory cooldown to prevent API spam (10 seconds between calls)
    val now = System.currentTimeMillis()
    val lastCall = _lastRandomAnimeCall.value
    if (now - lastCall < 10_000L) {
        return RandomMediaResult.RateLimited
    }
    _lastRandomAnimeCall.value = now

    // Resolve the pool: explicit type, format-implied type, or a coin flip.
    val poolIsManga = when (params.mediaType) {
        "manga" -> true
        "anime" -> false
        else -> when {
            params.format != null && params.format in MANGA_ONLY_FORMATS -> true
            params.format != null && params.format in ANIME_ONLY_FORMATS -> false
            else -> Random.nextBoolean()
        }
    }

    val genreList = params.genres.toList().ifEmpty { null }
    val tagList = params.tags.ifEmpty { null }

    return try {
        if (poolIsManga) {
            val results = mangaRepository?.fetchRandomMangaBatch(
                genres = genreList,
                tags = tagList,
                format = params.format,
                status = params.status,
                startYear = params.year,
                endYear = params.year,
            ).orEmpty()
                .filter { !it.coverImage?.extraLarge.isNullOrBlank() || !it.coverImage?.large.isNullOrBlank() }
            if (results.isEmpty()) return RandomMediaResult.NoResults
            val winner = results.random()
            val covers = results.shuffled()
                .map { it.coverImage?.extraLarge ?: it.coverImage?.large ?: "" }
                .filter { it.isNotBlank() }
            RandomMediaResult.Success(RandomMediaPick.Manga(winner), covers)
        } else {
            // Map to the screen-level ExploreAnime (which carries `cover`) the
            // same way the advanced-search path does.
            val results = repository.fetchRandomAnimeBatch(
                genres = genreList,
                tags = tagList,
                format = params.format,
                status = params.status,
                startYear = params.year,
                endYear = params.year,
                isAdult = false,
            ).map { mapExploreMedia(it) }
                .filter { it.cover.isNotBlank() }
            if (results.isEmpty()) return RandomMediaResult.NoResults
            val winner = results.random()
            val covers = results.shuffled().map { it.cover }
            RandomMediaResult.Success(RandomMediaPick.Anime(winner), covers)
        }
    } catch (e: Exception) {
        android.util.Log.w("RandomAnime", "Fetch failed: ${e.message}", e)
        RandomMediaResult.Error(e.message ?: "Unknown error")
    }
}

// In-memory timestamp of the last random media fetch (for rate limiting)
private val _lastRandomAnimeCall = kotlinx.coroutines.flow.MutableStateFlow(0L)

val MainViewModel.lastRandomAnimeCall: kotlinx.coroutines.flow.StateFlow<Long>
    get() = _lastRandomAnimeCall

suspend fun MainViewModel.getAllTags(force: Boolean = false): List<MediaTag> {
    // Never cache an empty result: a transient network/rate-limit failure used to
    // pin the Tags filter sheet to an empty list for the whole session. Only a
    // successful, non-empty catalogue is cached; otherwise the next call retries.
    if (!force) {
        cachedTags?.takeIf { it.isNotEmpty() }?.let { return it }
        // The tag catalogue changes rarely (a handful of new tags per season), so a
        // persisted copy saves the dedicated AniList request on every cold app start
        // that opens the search screen. The 7-day TTL keeps it eventually fresh.
        readPersistedTagCatalog()?.takeIf { it.isNotEmpty() }?.let {
            cachedTags = it
            return it
        }
    }
    val loaded = repository.fetchAllTags()
    if (loaded.isNotEmpty()) {
        cachedTags = loaded
        persistTagCatalog(loaded)
    }
    return loaded
}

private const val TAG_CATALOG_CACHE_KEY = "tag_catalog_cache"
private const val TAG_CATALOG_TIME_KEY = "tag_catalog_time"
private const val TAG_CATALOG_TTL_MS = 7L * 24 * 60 * 60 * 1000L

private fun MainViewModel.readPersistedTagCatalog(): List<MediaTag>? = try {
    val prefs = userPreferences.getSharedPreferences()
    val savedAt = prefs.getLong(TAG_CATALOG_TIME_KEY, 0L)
    if (savedAt <= 0L || System.currentTimeMillis() - savedAt > TAG_CATALOG_TTL_MS) return null
    val raw = prefs.getString(TAG_CATALOG_CACHE_KEY, null) ?: return null
    com.blissless.tensei.data.anime.json.decodeFromString(
        kotlinx.serialization.builtins.ListSerializer(MediaTag.serializer()), raw
    )
} catch (_: Exception) {
    null
}

private fun MainViewModel.persistTagCatalog(tags: List<MediaTag>) {
    try {
        val raw = com.blissless.tensei.data.anime.json.encodeToString(
            kotlinx.serialization.builtins.ListSerializer(MediaTag.serializer()), tags
        )
        userPreferences.getSharedPreferences()
            .edit()
            .putString(TAG_CATALOG_CACHE_KEY, raw)
            .putLong(TAG_CATALOG_TIME_KEY, System.currentTimeMillis())
            .apply()
    } catch (_: Exception) {
    }
}
// AniList favorites & user activity — implementations live in viewmodel/MainViewModelAniListFavoritesExt.kt
// (fun fetchUserActivity, fetchUserStats, fetchAniListFavorites,
//  loadAniListFavoritesFromStorage, toggleAniListFavorite, refreshReleasingAnimeProgress)
// Misc

suspend fun MainViewModel.fetchTmdbEpisodes(
    title: String,
    id: Int,
    year: Int? = null,
    format: String? = null,
    latest: Int = Int.MAX_VALUE,
    animeEpisodes: Int? = null,
    alternateTitles: List<String> = emptyList()
) = repository.fetchTmdbEpisodes(title, id, year, format, latest, animeEpisodes, alternateTitles)

/** Minimal AniList lookup of (totalEpisodes, latestAiredEpisode) for the episode sheet. */
suspend fun MainViewModel.fetchAnimeEpisodeCount(animeId: Int): Pair<Int?, Int?>? =
    repository.fetchAnimeEpisodeCount(animeId)

fun MainViewModel.getCachedTmdbEpisodes(animeId: Int, status: String? = null): List<TmdbEpisode>? = cacheManager.getCachedTmdbEpisodes(animeId, status)

fun MainViewModel.cacheTmdbEpisodes(animeId: Int, episodes: List<TmdbEpisode>) = cacheManager.cacheTmdbEpisodes(animeId, episodes)

fun MainViewModel.clearTmdbEpisodeCache(animeId: Int) = cacheManager.clearTmdbEpisodeCache(animeId)

fun MainViewModel.pruneTmdbEpisodeCache(retainedIds: Set<Int>) = cacheManager.pruneTmdbEpisodeCache(retainedIds)
