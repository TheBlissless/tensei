package com.blissless.tensei.viewmodel

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
// Extension functions on AnimeRepository (defined in com.blissless.tensei.data)
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.blissless.tensei.BuildConfig
import com.blissless.tensei.data.anime.AnimeRepository
import com.blissless.tensei.data.cache.CacheManager
import com.blissless.tensei.data.cache.deleteExpiredExtensionStreams
import com.blissless.tensei.data.cache.loadPlaybackPositions
import com.blissless.tensei.data.cache.loadTmdbEpisodeCache
import com.blissless.tensei.data.cache.setVideoCacheLimit
import com.blissless.tensei.data.models.AiringScheduleAnime
import com.blissless.tensei.data.models.AnimeMedia
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.ExploreGenreRow
import com.blissless.tensei.data.models.LocalAnimeEntry
import com.blissless.tensei.data.models.MediaTag
import com.blissless.tensei.data.models.StoredFavorite
import com.blissless.tensei.data.models.TmdbEpisode
import com.blissless.tensei.data.models.UserActivity
import com.blissless.tensei.data.models.UserAnimeStats
import com.blissless.tensei.data.models.UserFavoriteAnime
import com.blissless.tensei.data.prefs.UserPreferences
import com.blissless.tensei.mal.LoginProvider
import com.blissless.tensei.mal.MalApiService
import com.blissless.tensei.torrent.MagnetData
import com.blissless.tensei.torrent.MagnetExtensionClient
import com.blissless.tensei.update.GitHubRelease
import com.blissless.tensei.util.ErrorHandler
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

@UnstableApi
class MainViewModel : ViewModel() {

    companion object {
        internal const val TAG = "MainViewModel"
        internal const val CLIENT_ID = BuildConfig.CLIENT_ID_ANILIST
        internal const val MIN_REFRESH_INTERVAL_MS = 5 * 60 * 1000L // 5 minutes
        internal const val PROFILE_REFRESH_INTERVAL_MS = 5 * 60 * 1000L // 5 minutes (in-memory profile cache TTL)
        internal const val SCHEDULE_REFRESH_INTERVAL_MS = 30 * 60 * 1000L // 30 minutes (airing schedule is stable)
        internal const val SCHEDULE_REOPEN_INTERVAL_MS = 5 * 60 * 1000L // 5 minute cooldown when reopening a screen backed by AniList
        internal const val ANILIST_RECOVERY_INTERVAL_MS = 30_000L // 30s — first wait before probing AniList while any source is on fallback
        internal const val ANILIST_RECOVERY_MAX_INTERVAL_MS = 15 * 60_000L // 15 min — the wait doubles after each failed probe up to this
        internal const val MANUAL_REFRESH_COOLDOWN_MS = 30_000L // 30 seconds between manual refreshes
        internal const val SYNC_DEBOUNCE_MS = 2000L // 2 seconds debounce for API sync
        internal const val FAVORITE_DEBOUNCE_MS = 1000L // 1 second debounce for favorite toggles
        internal const val FAVORITE_STALE_WINDOW_MS = 60_000L // ignore stale API echoes right after a toggle
        private const val UPDATE_CHECK_PREFERENCES = "update_check"
        private const val UPDATE_CHECK_TAG = "etag"
        private const val UPDATE_CHECK_BODY = "release"
        private const val UPDATE_CHECK_TIME = "checked_at"
        private const val UPDATE_CHECK_INTERVAL_MS = 30 * 60_000L // 30 minutes: a shorter wait reuses the kept answer
    }

    internal lateinit var userPreferences: UserPreferences
    internal lateinit var cacheManager: CacheManager
    internal lateinit var repository: AnimeRepository
    internal var kitsuExploreRepository: com.blissless.tensei.data.kitsu.KitsuExploreRepository? = null
    internal lateinit var context: Context
    private var connectivityCallback: ConnectivityManager.NetworkCallback? = null
    internal var sourceManager: com.blissless.tensei.player.stream.SourceManager? = null

    data class PreFetchedExtensionData(
        val source: AnimeCatalogueSource,
        val sAnime: SAnime,
        val episodes: List<SEpisode>
    )
    internal val _preFetchedExtensionData = mutableMapOf<Int, PreFetchedExtensionData>()

    fun getPreFetchedExtensionData(animeId: Int): PreFetchedExtensionData? =
        _preFetchedExtensionData[animeId]

    private val _preFetchedEpisodeNumbers = MutableStateFlow<Map<Int, Set<Int>>>(emptyMap())
    val preFetchedEpisodeNumbers: StateFlow<Map<Int, Set<Int>>> = _preFetchedEpisodeNumbers.asStateFlow()

    private val _availableExtensions = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val availableExtensions: StateFlow<List<Pair<String, String>>> = _availableExtensions.asStateFlow()

    fun loadAvailableExtensions() {
        viewModelScope.launch(Dispatchers.IO) {
            val sm = sourceManager ?: return@launch
            sm.loadSources()
            _availableExtensions.value = sm.getSources().map {
                it.extension.name.removePrefix("Aniyomi: ") to it.extension.packageName
            }.distinctBy { it.second }
        }
    }

    private fun preLoadExtensionSources() {
        viewModelScope.launch(Dispatchers.IO) {
            sourceManager?.loadSources()
        }
    }

    fun preFetchExtensionEpisodes(anime: AnimeMedia, packageName: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val tag = "preFetchExt"
            Log.i(tag, "anime=\"${anime.title}\" id=${anime.id} pkg=$packageName")
            _preFetchedExtensionData.remove(anime.id)
            _preFetchedEpisodeNumbers.value -= anime.id

            val pkg = packageName ?: defaultExtensionPackage.value
            if (pkg.isEmpty()) {
                Log.w(tag, "pkg is empty, returning empty set")
                _preFetchedEpisodeNumbers.value += (anime.id to emptySet())
                return@launch
            }

            val sm = sourceManager
            if (sm == null) {
                Log.w(tag, "sourceManager is null")
                _preFetchedEpisodeNumbers.value += (anime.id to emptySet())
                return@launch
            }

            try {
                sm.loadSources()
            } catch (e: Exception) {
                Log.e(tag, "sm.loadSources() threw", e)
                _preFetchedEpisodeNumbers.value += (anime.id to emptySet())
                return@launch
            }
            val allSources = sm.getSources()
            val sw = allSources.find { it.extension.packageName == pkg }
            if (sw == null) {
                Log.e(tag, "no source found matching pkg=$pkg among ${allSources.size} loaded source(s)")
                _preFetchedEpisodeNumbers.value += (anime.id to emptySet())
                return@launch
            }
            val source = sw.source
            Log.i(tag, "matched source: ${source.name} (lang=${source.lang})")

            // Search both title variants CONCURRENTLY (English + romaji used to be
            // queried one after the other — two sequential network round-trips before
            // the episode list fetch even started). Each search is independent, so
            // racing them halves the wait when the first term doesn't match.
            val searchTerms = listOfNotNull(anime.titleEnglish, anime.title).distinct()
            var matchedSAnime: SAnime? = null
            if (searchTerms.size > 1) {
                coroutineScope {
                    val deferred = searchTerms.map { query ->
                        async {
                            try {
                                source.getSearchAnime(1, query, AnimeFilterList())
                            } catch (e: Exception) {
                                Log.e("preFetchExt", "getSearchAnime(\"$query\") threw", e)
                                ErrorHandler.ignore(TAG, "operation failed (best-effort)", e)
                                null
                            }
                        }
                    }
                    for (i in deferred.indices) {
                        val page = deferred[i].await() ?: continue
                        matchedSAnime = page.animes.firstOrNull { a ->
                            a.title.contains(anime.title, ignoreCase = true) ||
                            (anime.titleEnglish != null && a.title.contains(anime.titleEnglish, ignoreCase = true))
                        } ?: page.animes.firstOrNull()
                        if (matchedSAnime != null) {
                            Log.i("preFetchExt", "matched anime: \"${matchedSAnime!!.title}\" url=${matchedSAnime!!.url}")
                            break
                        }
                    }
                }
            } else if (searchTerms.size == 1) {
                try {
                    val page = source.getSearchAnime(1, searchTerms[0], AnimeFilterList())
                    matchedSAnime = page.animes.firstOrNull { a ->
                        a.title.contains(anime.title, ignoreCase = true) ||
                        (anime.titleEnglish != null && a.title.contains(anime.titleEnglish, ignoreCase = true))
                    } ?: page.animes.firstOrNull()
                } catch (e: Exception) {
                    Log.e("preFetchExt", "getSearchAnime(\"${searchTerms[0]}\") threw", e)
                    ErrorHandler.ignore(TAG, "operation failed (best-effort)", e)
                }
            }

            val sAnime = matchedSAnime
            if (sAnime == null) {
                Log.e(tag, "no anime matched after all search terms, returning empty set")
                _preFetchedEpisodeNumbers.value += (anime.id to emptySet())
                return@launch
            }

            val sEpisodes = try {
                val eps = source.getEpisodeList(sAnime)
                Log.i(tag, "  got ${eps.size} episodes")
                eps.take(5).forEachIndexed { i, e ->  }
                eps
            } catch (e: Exception) {
                Log.e(tag, "getEpisodeList threw, retrying via getAnimeDetails + getEpisodeList", e)
                try {
                    val details = source.getAnimeDetails(sAnime)
                    val eps = source.getEpisodeList(details)
                    Log.i(tag, "  retry got ${eps.size} episodes")
                    eps
                } catch (e2: Exception) {
                    Log.e(tag, "retry also failed", e2)
                    ErrorHandler.report(TAG, "operation failed, returning empty list", e2)
                    emptyList()
                }
            }

            _preFetchedExtensionData[anime.id] = PreFetchedExtensionData(source, sAnime, sEpisodes)
            _preFetchedEpisodeNumbers.value += (anime.id to sEpisodes.map { it.episode_number.toInt() }.toSet())
            Log.i(tag, "DONE: stored ${sEpisodes.size} episode numbers for anime.id=${anime.id}")
        }
    }

    // ─── Magnet Extension Support ────────────────────────────────────────
    // State holders (internal so viewmodel/MainViewModelMagnetExt.kt can access them).
    // Method implementations live in that file.
    internal var magnetExtensionClient: MagnetExtensionClient? = null

    internal val _availableMagnetExtensions = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val availableMagnetExtensions: StateFlow<List<Pair<String, String>>> = _availableMagnetExtensions.asStateFlow()

    internal val _availableStreamExtensions = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val availableStreamExtensions: StateFlow<List<Pair<String, String>>> = _availableStreamExtensions.asStateFlow()

    val defaultMagnetExtension: StateFlow<String?> get() = userPreferences.defaultMagnetExtension

    internal val _magnetEpisodes = MutableStateFlow<Map<Int, MagnetData>>(emptyMap())
    val magnetEpisodes: StateFlow<Map<Int, MagnetData>> = _magnetEpisodes.asStateFlow()

    // Magnet extension methods — implementations live in viewmodel/MainViewModelMagnetExt.kt
    // (fun ensureMagnetClient, loadAvailableMagnetExtensions, parseTitleForSearch,
    //  fetchMagnetEpisodes, fetchMagnetEpisodesSync, clearMagnetEpisodes,
    //  getMagnetEpisodeNumbers, getMagnetForEpisode, fetchMagnetForEpisode,
    //  fetchStreamUrlForEpisode)

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) {
            // The newly available network carries internet by the request filter; verify
            // against the full connectivity snapshot anyway so state stays consistent.
            refreshConnectivity()
        }

        override fun onLost(network: android.net.Network) {
            // A single network dropping does NOT mean the device went offline: Wi-Fi can
            // die while cellular keeps working. Re-check every remaining network instead
            // of blindly flagging offline — the old behaviour stranded the offline banner
            // on screen with no further callback to clear it.
            refreshConnectivity()
        }

        override fun onCapabilitiesChanged(network: android.net.Network, capabilities: NetworkCapabilities) {
            // Evaluate the whole connectivity picture, not just this one network: another
            // network may still provide internet even if this one lost the capability.
            refreshConnectivity()
        }
    }

    internal var apiRetryJob: Job? = null

    // Sync queue for debounced AniList API calls
    /** One entry per anime. [changes] lists every kind of change made to it ("status", "progress", "score", "delete", "favorite"). */
    internal data class PendingSync(val type: String, val mediaId: Int, val malId: Int? = null, val status: String? = null, val progress: Int? = null, val score: Int? = null, val entryId: Int? = null, val favoriteAdded: Boolean? = null, val changes: Set<String> = emptySet())
    internal val pendingSyncs = mutableMapOf<Int, PendingSync>() // mediaId -> pending sync

    /** Last local favorite toggle, used to keep a fresh fetch from undoing it. */
    internal data class RecentFavoriteChange(val added: Boolean, val changedAtMs: Long)
    internal val recentFavoriteChanges = mutableMapOf<Int, RecentFavoriteChange>()

    internal var syncJob: Job? = null
    internal var favoriteSyncJob: Job? = null
    /** Waits before unsent changes are tried again, and how many waits have passed. */
    internal var syncRetryJob: Job? = null
    internal var syncRetryAttempt = 0
    /** Debounces Explore refetches after a list refresh changes the user's top genres. */
    internal var personalizationRefreshJob: Job? = null

    // MAL sync methods — implementations live in viewmodel/MainViewModelMalSyncExt.kt
    // (fun startApiRetryLoop, queueSync, executeFavoriteSyncs, executePendingSyncs, restorePendingSyncs,
    //  mapToMalStatus, mapFromMalStatus, fetchMalList, toggleMalFavoriteById,
    //  loadMalFavoritesFromCache)

    // Track last refresh time to prevent rapid re-fetches (persisted to survive app restarts)
    internal var lastHomeRefreshTime: Long
        get() = userPreferences.getLastHomeRefreshTime()
        set(value) = userPreferences.setLastHomeRefreshTime(value)

    internal var lastExploreRefreshTime: Long
        get() = userPreferences.getLastExploreRefreshTime()
        set(value) = userPreferences.setLastExploreRefreshTime(value)

    internal var lastMangaExploreRefreshTime: Long
        get() = userPreferences.getLastMangaExploreRefreshTime()
        set(value) = userPreferences.setLastMangaExploreRefreshTime(value)

    internal var lastScheduleRefreshTime: Long
        get() = userPreferences.getLastScheduleRefreshTime()
        set(value) = userPreferences.setLastScheduleRefreshTime(value)

    // In-memory only: profile stats, activity, and manga profile live in memory rather than
    // disk, so persisting this timestamp across restarts would skip fetching empty state.
    internal var lastProfileRefreshTime: Long = 0L

    fun isProfileCacheFresh(): Boolean =
        lastProfileRefreshTime > 0L &&
            _userId.value != null &&
            System.currentTimeMillis() - lastProfileRefreshTime < PROFILE_REFRESH_INTERVAL_MS

    internal fun markProfileRefreshed() {
        lastProfileRefreshTime = System.currentTimeMillis()
    }

    internal fun invalidateProfileCache() {
        lastProfileRefreshTime = 0L
    }

    // UI State
    internal val _userId = MutableStateFlow<Int?>(null)

    internal val _userName = MutableStateFlow<String?>(null)
    val userName: StateFlow<String?> = _userName.asStateFlow()

    internal val _userAvatar = MutableStateFlow<String?>(null)
    val userAvatar: StateFlow<String?> = _userAvatar.asStateFlow()

    internal val _userBanner = MutableStateFlow<String?>(null)
    val userBanner: StateFlow<String?> = _userBanner.asStateFlow()

    internal val _userBio = MutableStateFlow<String?>(null)
    val userBio: StateFlow<String?> = _userBio.asStateFlow()

    internal val _userSiteUrl = MutableStateFlow<String?>(null)
    val userSiteUrl: StateFlow<String?> = _userSiteUrl.asStateFlow()

    internal val _userCreatedAt = MutableStateFlow<Long?>(null)
    val userCreatedAt: StateFlow<Long?> = _userCreatedAt.asStateFlow()

    internal val _isLoadingExplore = MutableStateFlow(false)
    val isLoadingExplore: StateFlow<Boolean> = _isLoadingExplore.asStateFlow()

    internal val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    internal val _apiError = MutableStateFlow<String?>(null)
    val apiError: StateFlow<String?> = _apiError.asStateFlow()

    internal val _isLoadingHome = MutableStateFlow(false)
    val isLoadingHome: StateFlow<Boolean> = _isLoadingHome.asStateFlow()

    internal val _isLoadingSchedule = MutableStateFlow(false)
    val isLoadingSchedule: StateFlow<Boolean> = _isLoadingSchedule.asStateFlow()

    internal var airingScheduleFetchInProgress = false

    // True when the last successful schedule fetch had to use the AnimeSchedule fallback
    // (AniList was down), so the next screen reopen always refetches instead of skipping.
    internal var lastScheduleUsedFallback = false

    // Anime lists
    internal val _currentlyWatching = MutableStateFlow<List<AnimeMedia>>(emptyList())
    val currentlyWatching: StateFlow<List<AnimeMedia>> = _currentlyWatching.asStateFlow()

    internal val _planningToWatch = MutableStateFlow<List<AnimeMedia>>(emptyList())
    val planningToWatch: StateFlow<List<AnimeMedia>> = _planningToWatch.asStateFlow()

    internal val _completed = MutableStateFlow<List<AnimeMedia>>(emptyList())
    val completed: StateFlow<List<AnimeMedia>> = _completed.asStateFlow()

    internal val _onHold = MutableStateFlow<List<AnimeMedia>>(emptyList())
    val onHold: StateFlow<List<AnimeMedia>> = _onHold.asStateFlow()

    internal val _dropped = MutableStateFlow<List<AnimeMedia>>(emptyList())
    val dropped: StateFlow<List<AnimeMedia>> = _dropped.asStateFlow()

    // Offline anime lists (for logged-out users)
    internal val _offlineCurrentlyWatching = MutableStateFlow<List<AnimeMedia>>(emptyList())
    val offlineCurrentlyWatching: StateFlow<List<AnimeMedia>> = _offlineCurrentlyWatching.asStateFlow()

    internal val _offlinePlanningToWatch = MutableStateFlow<List<AnimeMedia>>(emptyList())
    val offlinePlanningToWatch: StateFlow<List<AnimeMedia>> = _offlinePlanningToWatch.asStateFlow()

    internal val _offlineCompleted = MutableStateFlow<List<AnimeMedia>>(emptyList())
    val offlineCompleted: StateFlow<List<AnimeMedia>> = _offlineCompleted.asStateFlow()

    internal val _offlineOnHold = MutableStateFlow<List<AnimeMedia>>(emptyList())
    val offlineOnHold: StateFlow<List<AnimeMedia>> = _offlineOnHold.asStateFlow()

    internal val _offlineDropped = MutableStateFlow<List<AnimeMedia>>(emptyList())
    val offlineDropped: StateFlow<List<AnimeMedia>> = _offlineDropped.asStateFlow()

    // Latest data source driving the explore rows: "anilist" or "mal" (fallback shown
    // while AniList is down/unreachable). Drives automatic recovery — see retryExploreFromMalFallback().
    internal val _exploreDataSource = MutableStateFlow<String?>(null)
    val exploreDataSource: StateFlow<String?> get() = _exploreDataSource.asStateFlow()

    // Latest data source for the most recently fetched anime detail: "anilist" or "mal".
    // Drives automatic recovery on the detail + "View All" screens.
    internal val _animeDetailSource = MutableStateFlow<String?>(null)
    val animeDetailSource: StateFlow<String?> get() = _animeDetailSource.asStateFlow()

    // Explore data
    internal val _featuredAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val featuredAnime: StateFlow<List<ExploreAnime>> = _featuredAnime.asStateFlow()

    /** Trending-now feed (TRENDING_DESC) — part of the batched explore fetch; the
     *  search screen reuses it for its discovery rows instead of its own requests. */
    internal val _trendingAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val trendingAnime: StateFlow<List<ExploreAnime>> = _trendingAnime.asStateFlow()

    internal val _seasonalAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val seasonalAnime: StateFlow<List<ExploreAnime>> = _seasonalAnime.asStateFlow()

    internal val _topSeries = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val topSeries: StateFlow<List<ExploreAnime>> = _topSeries.asStateFlow()

    internal val _topMovies = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val topMovies: StateFlow<List<ExploreAnime>> = _topMovies.asStateFlow()

    internal val _actionAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val actionAnime: StateFlow<List<ExploreAnime>> = _actionAnime.asStateFlow()

    internal val _romanceAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val romanceAnime: StateFlow<List<ExploreAnime>> = _romanceAnime.asStateFlow()

    internal val _comedyAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val comedyAnime: StateFlow<List<ExploreAnime>> = _comedyAnime.asStateFlow()

    internal val _fantasyAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val fantasyAnime: StateFlow<List<ExploreAnime>> = _fantasyAnime.asStateFlow()

    internal val _scifiAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val scifiAnime: StateFlow<List<ExploreAnime>> = _scifiAnime.asStateFlow()

    internal val _adventureAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val adventureAnime: StateFlow<List<ExploreAnime>> = _adventureAnime.asStateFlow()

    internal val _dramaAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val dramaAnime: StateFlow<List<ExploreAnime>> = _dramaAnime.asStateFlow()

    internal val _supernaturalAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val supernaturalAnime: StateFlow<List<ExploreAnime>> = _supernaturalAnime.asStateFlow()

    internal val _sliceOfLifeAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val sliceOfLifeAnime: StateFlow<List<ExploreAnime>> = _sliceOfLifeAnime.asStateFlow()

    internal val _mysteryAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val mysteryAnime: StateFlow<List<ExploreAnime>> = _mysteryAnime.asStateFlow()

    internal val _sportsAnime = MutableStateFlow<List<ExploreAnime>>(emptyList())
    val sportsAnime: StateFlow<List<ExploreAnime>> = _sportsAnime.asStateFlow()

    /**
     * Genre rows selected from the user's own anime/manga lists (Kitsu slugs, in
     * preference order). When non-empty these replace the fixed genre rows above.
     */
    internal val _personalizedAnimeGenres = MutableStateFlow<List<ExploreGenreRow>>(emptyList())
    val personalizedAnimeGenres: StateFlow<List<ExploreGenreRow>> = _personalizedAnimeGenres.asStateFlow()

    /** Kitsu slugs used by the most recent personalized fetch (restored from cache). */
    internal val _preferredGenreSlugs = MutableStateFlow<List<String>>(emptyList())

    /** Genre weights captured from the last AniList manga fetch (tracks don't store genres). */
    internal val _mangaGenreWeights = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** True once a provider list fetch has completed this process, so preferences may be recomputed. */
    internal var hasLoadedUserLists: Boolean = false

    // Schedule
    internal val _airingSchedule = MutableStateFlow<Map<Int, List<AiringScheduleAnime>>>(emptyMap())
    val airingSchedule: StateFlow<Map<Int, List<AiringScheduleAnime>>> = _airingSchedule.asStateFlow()

    internal val _airingAnimeList = MutableStateFlow<List<AiringScheduleAnime>>(emptyList())
    val airingAnimeList: StateFlow<List<AiringScheduleAnime>> = _airingAnimeList.asStateFlow()

    // Other UI state
    internal val _userActivity = MutableStateFlow<List<UserActivity>>(emptyList())
    val userActivity: StateFlow<List<UserActivity>> = _userActivity.asStateFlow()

    internal val _userStats = MutableStateFlow<UserAnimeStats?>(null)
    val userStats: StateFlow<UserAnimeStats?> = _userStats.asStateFlow()

    // AniList Favorites
    internal val _aniListFavorites = MutableStateFlow<List<UserFavoriteAnime>>(emptyList())
    val aniListFavorites: StateFlow<List<UserFavoriteAnime>> = _aniListFavorites.asStateFlow()

    internal var malUsername: String? = null
    internal val _malUsername = MutableStateFlow<String?>(null)
    val malUsernameFlow: StateFlow<String?> = _malUsername.asStateFlow()
    internal val _malAvatar = MutableStateFlow<String?>(null)
    val malAvatar: StateFlow<String?> = _malAvatar.asStateFlow()

    private val _isFavoriteRateLimited = MutableStateFlow(false)
    val isFavoriteRateLimited: StateFlow<Boolean> = _isFavoriteRateLimited.asStateFlow()

    // Preferences Delegations
    val authToken: StateFlow<String?> get() = userPreferences.authToken
    val themeMode: StateFlow<String> get() = userPreferences.themeMode
    val isOled: StateFlow<Boolean> get() = userPreferences.isOled
    val appIcon: StateFlow<String> get() = userPreferences.appIcon
    val maxPerformance: StateFlow<Boolean> get() = userPreferences.maxPerformance
    val disableMaterialColors: StateFlow<Boolean> get() = userPreferences.disableMaterialColors
    val colorMode: StateFlow<String> get() = userPreferences.colorMode
    val hideEpisodeDescription: StateFlow<Boolean> get() = userPreferences.hideEpisodeDescription
    val preferredCategory: StateFlow<String> get() = userPreferences.preferredCategory
    val showStatusColors: StateFlow<Boolean> get() = userPreferences.showStatusColors
    val showMangaStatusColors: StateFlow<Boolean> get() = userPreferences.showMangaStatusColors
    val preferEnglishTitles: StateFlow<Boolean> get() = userPreferences.preferEnglishTitles
    val trackingPercentage: StateFlow<Int> get() = userPreferences.trackingPercentage
    val hideContinueAfterSync: StateFlow<Boolean> get() = userPreferences.hideContinueAfterSync
    val forwardSkipSeconds: StateFlow<Int> get() = userPreferences.forwardSkipSeconds
    val backwardSkipSeconds: StateFlow<Int> get() = userPreferences.backwardSkipSeconds
    val autoSkipOpening: StateFlow<Boolean> get() = userPreferences.autoSkipOpening
    val autoSkipEnding: StateFlow<Boolean> get() = userPreferences.autoSkipEnding
    val autoPlayNextEpisode: StateFlow<Boolean> get() = userPreferences.autoPlayNextEpisode
    val supportsPiP: StateFlow<Boolean> get() = userPreferences.supportsPiP
    val discordRichPresence: StateFlow<Boolean> get() = userPreferences.discordRichPresence
    val discordHideSmallImage: StateFlow<Boolean> get() = userPreferences.discordHideSmallImage
    val discordHideButtons: StateFlow<Boolean> get() = userPreferences.discordHideButtons
    val alwaysShowAllEpisodes: StateFlow<Boolean> get() = userPreferences.alwaysShowAllEpisodes
    val localFavorites: StateFlow<Map<Int, StoredFavorite>> get() = userPreferences.localFavorites
    val localAnimeStatus: StateFlow<Map<Int, LocalAnimeEntry>> get() = userPreferences.localAnimeStatus
    val defaultExtensionPackage: StateFlow<String> get() = userPreferences.defaultExtensionPackage
    val defaultSubtitleLang: StateFlow<String> get() = userPreferences.defaultSubtitleLang
    val startupScreen: StateFlow<Int> get() = userPreferences.startupScreen
    val appLanguage: StateFlow<String> get() = userPreferences.appLanguage

    // Buffer Settings
    val bufferAheadSeconds: StateFlow<Int> get() = userPreferences.bufferAheadSeconds
    val bufferSizeMb: StateFlow<Int> get() = userPreferences.bufferSizeMb
    val showBufferIndicator: StateFlow<Boolean> get() = userPreferences.showBufferIndicator
    val checkUpdatesOnStart: StateFlow<Boolean> get() = userPreferences.checkUpdatesOnStart
    val malAsMainProvider: StateFlow<Boolean> get() = userPreferences.malAsMainProvider
    val autoCrossSync: StateFlow<Boolean> get() = userPreferences.autoCrossSync
    val autoCrossSyncDirection: StateFlow<String?> get() = userPreferences.autoCrossSyncDirection
    val autoUpdateExtensions: StateFlow<Boolean> get() = userPreferences.autoUpdateExtensions
    val streamMethod: StateFlow<String> get() = userPreferences.streamMethod
    val defaultStreamExtension: StateFlow<String?> get() = userPreferences.defaultStreamExtension
    val mangaReaderMode: StateFlow<String> get() = userPreferences.mangaReaderMode
    val mangaDataSaver: StateFlow<Boolean> get() = userPreferences.mangaDataSaver
    val mangaPageLayout: StateFlow<String> get() = userPreferences.mangaPageLayout
    val mangaImageScaling: StateFlow<String> get() = userPreferences.mangaImageScaling
    val mangaPageIndicator: StateFlow<Boolean> get() = userPreferences.mangaPageIndicator
    val mangaLockRotation: StateFlow<Boolean> get() = userPreferences.mangaLockRotation
    val mangaFullscreen: StateFlow<Boolean> get() = userPreferences.mangaFullscreen
    val mangaAutoAdvance: StateFlow<Boolean> get() = userPreferences.mangaAutoAdvance
    val mangaSyncThreshold: StateFlow<Int> get() = userPreferences.mangaSyncThreshold

    // Notification tap events
    private val _openExtensionsEvents = Channel<Unit>(Channel.BUFFERED)
    val openExtensionsEvents: Flow<Unit> = _openExtensionsEvents.receiveAsFlow()

    fun requestOpenExtensions() {
        _openExtensionsEvents.trySend(Unit)
    }
    val swipeVolume: StateFlow<Boolean> get() = userPreferences.swipeVolume
    val swipeBrightness: StateFlow<Boolean> get() = userPreferences.swipeBrightness
    val swipeSwap: StateFlow<Boolean> get() = userPreferences.swipeSwap

    // Pending update from startup check
    private val _pendingUpdateRelease = MutableStateFlow<GitHubRelease?>(null)
    val pendingUpdateRelease: StateFlow<GitHubRelease?> = _pendingUpdateRelease.asStateFlow()

    val playbackPositions: StateFlow<Map<String, Long>> get() = cacheManager.playbackPositions

    // Cache methods — implementations live in viewmodel/MainViewModelCacheExt.kt
    // (fun getCacheDataSourceFactory, savePlaybackPosition, … clearNonEssentialCaches)

    // MAL API Service
    internal lateinit var malApiService: MalApiService

    // Login provider tracking
    internal val _loginProvider = MutableStateFlow(LoginProvider.NONE)
    val loginProvider: StateFlow<LoginProvider> = _loginProvider.asStateFlow()

    // MAL favorites (stored locally with full anime data)
    internal val _malFavorites = MutableStateFlow<List<AnimeMedia>>(emptyList())
    val malFavorites: StateFlow<List<AnimeMedia>> = _malFavorites.asStateFlow()

    // Toast messages for UI feedback
    internal val _toastMessage = MutableSharedFlow<String>()
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    internal val _logoutEvent = MutableSharedFlow<Unit>()
    val logoutEvent: SharedFlow<Unit> = _logoutEvent.asSharedFlow()

    // Card bounds for shared element transition
    data class CardBounds(val animeId: Int, val coverUrl: String, val bounds: android.graphics.RectF)
    private val _exploreAnimeCardBounds = MutableStateFlow<CardBounds?>(null)
    val exploreAnimeCardBounds: StateFlow<CardBounds?> = _exploreAnimeCardBounds.asStateFlow()

    private val _homeAnimeCardBounds = MutableStateFlow<CardBounds?>(null)
    val homeAnimeCardBounds: StateFlow<CardBounds?> = _homeAnimeCardBounds.asStateFlow()

    private val _hideNavbar = MutableStateFlow(false)
    val hideNavbar: StateFlow<Boolean> = _hideNavbar.asStateFlow()

    fun setHideNavbar(hide: Boolean) {
        _hideNavbar.value = hide
    }

    fun setExploreAnimeCardBounds(animeId: Int, coverUrl: String, bounds: android.graphics.RectF?) {
        if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
            _exploreAnimeCardBounds.value = CardBounds(animeId, coverUrl, bounds)
        }
    }

    fun setHomeAnimeCardBounds(animeId: Int, coverUrl: String, bounds: android.graphics.RectF?) {
        if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
            _homeAnimeCardBounds.value = CardBounds(animeId, coverUrl, bounds)
        }
    }

    fun clearExploreAnimeCardBounds() {
        _exploreAnimeCardBounds.value = null
    }

    fun clearHomeAnimeCardBounds() {
        _homeAnimeCardBounds.value = null
    }

    // Is logged in (either AniList or MAL)
    val isLoggedIn: Boolean get() = _loginProvider.value != LoginProvider.NONE

    fun init(context: Context, hasToken: Boolean) {
        this.context = context.applicationContext
        userPreferences = UserPreferences(context)
        cacheManager = CacheManager(userPreferences.getSharedPreferences(), context)
        repository = AnimeRepository(userPreferences, cacheManager)
        malApiService = MalApiService(context)
        kitsuExploreRepository = com.blissless.tensei.data.kitsu.KitsuExploreRepository(
            context,
            eu.kanade.tachiyomi.network.NetworkHelper.getInstance().client
        )
        sourceManager = com.blissless.tensei.player.stream.SourceManager(context)

        // Initialize manga managers
        initManga()

        // Check connectivity and register callback for auto-detection
        refreshConnectivity()
        registerConnectivityCallback()
        startApiRetryLoop()
        // Changes that could not be sent before the app was stopped are tried again.
        restorePendingSyncs()

        userPreferences.loadPreferences(hasToken)
        // The video cache is opened when playback first needs it, with this limit.
        cacheManager.setVideoCacheLimit(userPreferences.bufferSizeMb.value * 1024L * 1024L)
        // Restoring the saved data reads several files; keep that off the main thread.
        viewModelScope.launch(Dispatchers.Default) {
            cacheManager.loadPlaybackPositions()
            cacheManager.loadTmdbEpisodeCache()
            cacheManager.deleteExpiredExtensionStreams()
        }
        loadAiringScheduleCache()
        updateOfflineLists()

        // Check login provider (a user can be logged into both AniList and MAL simultaneously)
        val anilistLoggedIn = hasToken
        val malLoggedIn = malApiService.getAuthManager().isLoggedIn
        _loginProvider.value = when {
            anilistLoggedIn && malLoggedIn -> LoginProvider.BOTH
            anilistLoggedIn -> LoginProvider.ANILIST
            malLoggedIn -> LoginProvider.MAL
            else -> LoginProvider.NONE
        }
        if (malLoggedIn) {
            loadMalUserData()
        }

        viewModelScope.launch {
            // Pre-load extension sources so they're available when episode screen opens
            preLoadExtensionSources()
            // Run home data, explore data, and airing schedule in PARALLEL for faster startup
            launch {
                if (hasToken || _loginProvider.value != LoginProvider.NONE) {
                    loadHomeDataWithCache()
                    if (hasToken) {
                        loadAniListFavoritesFromStorage()
                        fetchAniListFavorites()
                    }
                } else {
                    // prefetchOfflineWatchingStreams() // Disabled for now
                }
            }

            launch { loadExploreDataWithCache() }
            launch { fetchAiringSchedule() }
            launch {
                // Show persisted manga sections immediately, then refresh in the background.
                restoreMangaExploreFromCache()
                fetchMangaExplore()
            }

            // On app start with both providers logged in, ask the user whether they want to run
            // the one-way cross-provider copy. Never auto-sync on start; syncing is manual only.
            launch {
                if (_loginProvider.value == LoginProvider.BOTH) {
                    showCrossProviderCopyDialog(markDoneOnDismiss = false)
                }
            }

            // Check for updates on start if enabled
            if (userPreferences.checkUpdatesOnStart.value) {
                checkForUpdatesSilently()
            }
        }
    }

    /**
     * Asks GitHub for the latest release and shows the update notice when it is newer.
     *
     * The answer is kept with its ETag. The next request sends the tag, and GitHub answers
     * an unchanged release with a short 304 without a body (measured: 0 bytes instead of the
     * whole release JSON). A start within [UPDATE_CHECK_INTERVAL_MS] of the last one reuses
     * the kept answer and sends no request.
     */
    fun checkForUpdatesSilently() {
        viewModelScope.launch {
            try {
                val store = context.getSharedPreferences(UPDATE_CHECK_PREFERENCES, Context.MODE_PRIVATE)
                val knownBody = store.getString(UPDATE_CHECK_BODY, null)
                val knownTag = store.getString(UPDATE_CHECK_TAG, null)
                val body = if (knownBody != null &&
                    System.currentTimeMillis() - store.getLong(UPDATE_CHECK_TIME, 0L) < UPDATE_CHECK_INTERVAL_MS
                ) {
                    knownBody
                } else {
                    val request = okhttp3.Request.Builder()
                        .url(com.blissless.tensei.network.Endpoints.GitHub.TENSEI_LATEST_RELEASE)
                        .header("Accept", "application/vnd.github.v3+json")
                        .apply {
                            if (knownBody != null && knownTag != null) header("If-None-Match", knownTag)
                        }
                        .build()
                    val (code, tag, text) = withContext(Dispatchers.IO) {
                        eu.kanade.tachiyomi.network.NetworkHelper.getInstance().client
                            .newCall(request).execute().use { response ->
                                Triple(response.code, response.header("ETag"), response.body.string())
                            }
                    }
                    when {
                        // Not modified: the kept answer still describes the latest release.
                        code == 304 && knownBody != null -> knownBody
                        code == 200 && tag != null -> {
                            store.edit()
                                .putString(UPDATE_CHECK_TAG, tag)
                                .putString(UPDATE_CHECK_BODY, text)
                                .apply()
                            text
                        }
                        else -> return@launch
                    }
                }
                store.edit().putLong(UPDATE_CHECK_TIME, System.currentTimeMillis()).apply()

                val json = com.blissless.tensei.util.TenseiJson.default
                val release = json.decodeFromString<GitHubRelease>(body)
                val currentVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
                val cleanTag = release.tagName.removePrefix("v").removePrefix("V")
                val parts1 = cleanTag.split(".").map { it.toIntOrNull() ?: 0 }
                val parts2 = currentVersion.split(".").map { it.toIntOrNull() ?: 0 }
                val maxLen = maxOf(parts1.size, parts2.size)
                var cmp = 0
                for (i in 0 until maxLen) {
                    val p1 = parts1.getOrElse(i) { 0 }
                    val p2 = parts2.getOrElse(i) { 0 }
                    if (p1 != p2) { cmp = p1 - p2; break }
                }
                if (cmp > 0) {
                    _pendingUpdateRelease.value = release
                }
            } catch (e: Exception) { ErrorHandler.ignore(TAG, "operation failed (best-effort)", e) }
        }
    }

    /**
     * Re-evaluate connectivity from the system's CURRENT state and update the offline flag.
     *
     * Called at startup, on every network callback event and on every Activity resume.
     * The resume re-check matters: while the app sits in the background Android can tear
     * down / re-validate networks without delivering a callback afterwards, leaving a
     * stale `isOffline = true` that no future event would clear ("no internet" banner on
     * an app that is actually online).
     */
    fun refreshConnectivity() {
        try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            // Any network with internet capability counts — not just the active one, so a
            // Wi-Fi→cellular switch never reads as offline mid-flight. allNetworks is the
            // only synchronous snapshot API; it is deprecated for third-party privacy
            // reasons, which do not apply to this self-contained check.
            @Suppress("DEPRECATION")
            val networks = connectivityManager?.allNetworks
            val isConnected = networks?.any { network ->
                connectivityManager.getNetworkCapabilities(network)
                    ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            } == true
            _isOffline.value = !isConnected
        } catch (_: Exception) {
            _isOffline.value = false
        }
    }

    private fun registerConnectivityCallback() {
        try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val networkRequest = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityCallback = networkCallback
            connectivityManager?.registerNetworkCallback(networkRequest, networkCallback)
        } catch (e: Exception) { ErrorHandler.ignore(TAG, "registerConnectivityCallback failed (best-effort)", e) }
    }
































    suspend fun fetchUser(): Boolean {
        val result = repository.fetchUser()?.let {
            _userId.value = it.data.Viewer.id
            _userName.value = it.data.Viewer.name
            _userAvatar.value = it.data.Viewer.avatar?.large ?: it.data.Viewer.avatar?.medium
            _userBanner.value = it.data.Viewer.bannerImage
            _userBio.value = it.data.Viewer.about
            _userSiteUrl.value = it.data.Viewer.siteUrl
            _userCreatedAt.value = it.data.Viewer.createdAt
            it.data.Viewer.statistics?.anime?.let { stats ->
                _userStats.value = stats
            }
            // The secondary (fallback) AniList token was demoted from a previous login.
            // If the account now logged in differs from the one that token belongs to,
            // drop it — authenticated requests must never be served by another account.
            userPreferences.verifySecondaryTokenOwner(it.data.Viewer.name)
            true
        } ?: false
        return result
    }

    suspend fun fetchLists(): Boolean {
        val userId = _userId.value ?: return false
        val response = repository.fetchMediaLists(userId) ?: return false

        val grouped = response.data.MediaListCollection.lists.flatMap { list ->
            list.entries.map { entry ->
                val anime = AnimeMedia(
                    id = entry.mediaId,
                    title = entry.media.title.romaji ?: entry.media.title.english ?: "Unknown",
                    titleEnglish = entry.media.title.english,
                    cover = entry.media.coverImage?.extraLarge ?: "",
                    banner = entry.media.bannerImage,
                    progress = entry.progress ?: 0,
                    totalEpisodes = entry.media.episodes ?: 0,
                    latestEpisode = entry.media.nextAiringEpisode?.episode?.let { it - 1 },
                    status = entry.media.status ?: "",
                    averageScore = entry.media.averageScore,
                    genres = entry.media.genres ?: emptyList(),
                    listStatus = list.status ?: list.name,
                    listEntryId = entry.id,
                    userScore = entry.score,
                    year = entry.media.seasonYear,
                    malId = entry.media.idMal,
                    updatedAt = (entry.updatedAt ?: 0L) * 1000L
                )
                (list.status ?: list.name) to anime
            }
        }.groupBy({ it.first }, { it.second })

        _currentlyWatching.value = grouped["CURRENT"] ?: grouped["Watching"] ?: emptyList()
        _planningToWatch.value = grouped["PLANNING"] ?: grouped["Plan to Watch"] ?: emptyList()
        _completed.value = grouped["COMPLETED"] ?: emptyList()
        _onHold.value = grouped["PAUSED"] ?: emptyList()
        _dropped.value = grouped["DROPPED"] ?: emptyList()

        // Startup safety net: auto-complete any CURRENT anime whose progress has already reached
        // the total episode count of a FINISHED series. This catches series the user finished
        // elsewhere (AniList website, another client) whose status hasn't been refreshed locally.
        reconcileAllAnimeCompletions()

        hasLoadedUserLists = true
        refreshPersonalizedGenresIfNeeded()

        saveHomeDataToCache()
        return true
    }
















    internal val isScheduleOnFallback: Boolean get() = lastScheduleUsedFallback

























































    val playbackDurations: StateFlow<Map<String, Long>> get() = cacheManager.playbackDurations
    val startedAt: StateFlow<Map<String, Long>> get() = cacheManager.startedAt
    // Playback position & stream cache — implementations live in viewmodel/MainViewModelCacheExt.kt
    // (fun savePlaybackPosition, getPlaybackPosition, clearPlaybackPosition,
    //  removeContinueWatchingEntry, getCachedExtensionStream,
    //  cacheExtensionStream, invalidateExtensionStreamCache, clearAnimeExtensionStreamCaches,
    //  clearAllExtensionStreamCaches, removeFromVideoCache, getVideoCacheSize, clearNonEssentialCaches)

    /**
     * Get stream for a specific server.
     * Uses the watchPath from the provider.
     */

    /**
     * Get stream using Miruro. Scrapes preferred first, then other in background.
     */

        
        











    internal var cachedTags: List<MediaTag>? = null






    internal val manualRefreshTimes = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Returns true if a manual refresh for [key] is allowed right now and records it.
     * Returns false (with a toast) if the user just refreshed [key] within
     * [MANUAL_REFRESH_COOLDOWN_MS].
     */



    val tmdbEpisodeCache: StateFlow<Map<Int, List<TmdbEpisode>>> get() = cacheManager.tmdbEpisodeCache




    override fun onCleared() {
        super.onCleared()
        connectivityCallback?.let { callback ->
            try {
                val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                connectivityManager?.unregisterNetworkCallback(callback)
            } catch (e: Exception) { ErrorHandler.ignore(TAG, "unregisterNetworkCallback failed (best-effort)", e) }
        }
    }
}

