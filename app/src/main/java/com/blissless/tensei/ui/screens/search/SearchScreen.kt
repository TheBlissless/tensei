package com.blissless.tensei.ui.screens.search

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.ContextCompat
import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import com.blissless.tensei.R
import com.blissless.tensei.data.models.AnimeMedia
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.LocalAnimeEntry
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.data.models.MediaTag
import com.blissless.tensei.data.models.toDetailedAnimeData
import com.blissless.tensei.ui.screens.details.DetailedAnimeScreen
import com.blissless.tensei.ui.screens.explore.ExploreCategoryListScreen
import com.blissless.tensei.util.longToast
import com.blissless.tensei.util.toast
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.addExploreAnimeToList
import com.blissless.tensei.viewmodel.fetchDetailedAnimeData
import com.blissless.tensei.viewmodel.getAllTags
import com.blissless.tensei.viewmodel.mangaCompleted
import com.blissless.tensei.viewmodel.mangaCurrentlyReading
import com.blissless.tensei.viewmodel.mangaDropped
import com.blissless.tensei.viewmodel.mangaExploreSections
import com.blissless.tensei.viewmodel.mangaPaused
import com.blissless.tensei.viewmodel.mangaPlanningToRead
import com.blissless.tensei.viewmodel.removeAnimeFromList
import com.blissless.tensei.viewmodel.searchAnimeAdvanced
import com.blissless.tensei.viewmodel.searchMangaAdvanced
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

// Trending section sizing: both feeds fetch the same page size so the anime
// and manga sections stay symmetric, and every returned entry (30) is shown
// in the discovery rails and the "see all" list screens.
private const val TRENDING_LIST_COUNT = 30

private val RANDOM_MANGA_FORMATS = listOf("MANGA", "NOVEL", "ONE_SHOT", "DOUJINSHI")
private val RANDOM_SEARCH_STATUSES = listOf("FINISHED", "RELEASING")

/** AniList names manga's chapter-count sort `CHAPTERS`; anime uses `EPISODES`. */
private fun mangaSortFor(animeSort: String): String =
    if (animeSort.startsWith("EPISODES")) animeSort.replace("EPISODES", "CHAPTERS") else animeSort

/**
 * Draw 2–3 random advanced-search filters and leave the query blank. Used by the
 * shuffle action: it applies ordinary search filters and runs the normal search
 * instead of opening a separate recommender screen or making extra API calls.
 */
private fun randomSearchFilters(searchType: String): SearchFilters {
    val options = mutableListOf("genre", "status", "year", "sort")
    val formatChoices = when (searchType) {
        "anime" -> ALL_FORMATS
        "manga" -> RANDOM_MANGA_FORMATS
        // Formats are media-type specific, so don't pin a single format in "both" mode.
        else -> emptyList()
    }
    if (formatChoices.isNotEmpty()) options.add("format")
    val picked = options.shuffled().take(2 + Random.nextInt(2))
    val thisYear = Calendar.getInstance().get(Calendar.YEAR)
    val hasRandomSort = "sort" in picked
    return SearchFilters(
        genres = if ("genre" in picked) setOf(ALL_GENRES.random()) else emptySet(),
        format = if ("format" in picked) formatChoices.random() else null,
        status = if ("status" in picked) RANDOM_SEARCH_STATUSES.random() else null,
        seasonYear = if ("year" in picked) (thisYear - Random.nextInt(0, 20)).toString() else "",
        sort = if (hasRandomSort) ALL_SORT_OPTIONS.random().key else "POPULARITY",
        sortDirection = if (hasRandomSort) SortDirection.entries.random() else SortDirection.DESC,
    )
}


@OptIn(UnstableApi::class)
@Composable
fun SearchScreen(
    viewModel: MainViewModel,
    isOled: Boolean,
    isLoggedIn: Boolean,
    preferEnglishTitles: Boolean,
    showAnimeStatusColors: Boolean = true,
    showMangaStatusColors: Boolean = true,
    currentlyWatching: List<AnimeMedia>,
    planningToWatch: List<AnimeMedia>,
    completed: List<AnimeMedia>,
    onHold: List<AnimeMedia>,
    dropped: List<AnimeMedia>,
    localAnimeStatus: Map<Int, LocalAnimeEntry>,
    favoriteIds: Set<Int>,
    onClose: () -> Unit,
    onPlayEpisode: (AnimeMedia, Int, String?) -> Unit,
    onCharacterClick: (Int) -> Unit = {},
    onStaffClick: (Int) -> Unit = {},
    onViewAllCast: (Int, String, String?) -> Unit = { _, _, _ -> },
    onViewAllStaff: (Int, String, String?) -> Unit = { _, _, _ -> },
    onViewAllRelations: (Int, String, String?) -> Unit = { _, _, _ -> },
    onViewAllRecommendations: (Int, String, String?) -> Unit = { _, _, _ -> },
    onNoExtension: () -> Unit = {},
    settingsReturnVersion: Int = 0,
    onMangaClick: (MangaExploreMedia) -> Unit = {},
    onAnimeDetailMangaClick: (MangaMedia) -> Unit = {}
) {
    var searchType by remember { mutableStateOf("both") }

    var filters by remember { mutableStateOf(SearchFilters()) }
    var results by remember { mutableStateOf<List<ExploreAnime>>(emptyList()) }
    var mangaResults by remember { mutableStateOf<List<MangaExploreMedia>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var showFormatDropdown by remember { mutableStateOf(false) }
    // Anime and manga pages are tracked independently so "both" mode can fetch
    // and merge the next page of each type without losing state.
    var currentAnimePage by remember { mutableIntStateOf(1) }
    var currentMangaPage by remember { mutableIntStateOf(1) }
    var hasMoreAnime by remember { mutableStateOf(true) }
    var hasMoreManga by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    // Unified "has more" flag — mirrors whichever type(s) are active for the
    // current searchType. Updated at the end of performSearch().
    var hasMore by remember { mutableStateOf(true) }

    var selectedAnime by remember { mutableStateOf<ExploreAnime?>(null) }
    var firstAnime by remember { mutableStateOf<ExploreAnime?>(null) }
    var showDetailDialog by remember { mutableStateOf(false) }

    var allTags by remember { mutableStateOf<List<MediaTag>>(emptyList()) }
    var tagsLoading by remember { mutableStateOf(false) }
    var activeSheet by remember { mutableStateOf(SearchSheet.NONE) }
    // Which trending "see all" list overlay is open: "anime", "manga" or null.
    var showTrendingList by remember { mutableStateOf<String?>(null) }

    var trendingAnime by remember { mutableStateOf<List<ExploreAnime>>(emptyList()) }
    var trendingManga by remember { mutableStateOf<List<MangaExploreMedia>>(emptyList()) }

    val context = LocalContext.current
    val recentStore = remember(context) { RecentSearchStore(context) }
    var recentSearches by remember { mutableStateOf(recentStore.load()) }

    // Trending is only needed by the discovery state. App start already fetched both
    // trending feeds — the batched explore query includes a TRENDING_DESC section and the
    // manga explore batch has its own trending section — so reuse that data and top up
    // with a dedicated request when the cached batch is shorter than the 30 entries
    // the rails (and their "see all" list screens) show.
    LaunchedEffect(Unit) {
        if (trendingAnime.size < TRENDING_LIST_COUNT) {
            viewModel.trendingAnime.value
                .takeIf { it.isNotEmpty() }
                ?.let { trendingAnime = it }
        }
        if (trendingAnime.size < TRENDING_LIST_COUNT) {
            runCatching {
                trendingAnime = viewModel.searchAnimeAdvanced(
                    search = null, sort = "TRENDING_DESC", page = 1, perPage = TRENDING_LIST_COUNT
                )
            }
        }
        if (trendingManga.size < TRENDING_LIST_COUNT) {
            viewModel.mangaExploreSections.value["trending"]
                ?.takeIf { it.isNotEmpty() }
                ?.let { trendingManga = it }
        }
        if (trendingManga.size < TRENDING_LIST_COUNT) {
            runCatching {
                trendingManga = viewModel.searchMangaAdvanced(
                    search = null, sort = "TRENDING_DESC", page = 1, perPage = TRENDING_LIST_COUNT
                )
            }
        }
    }

    // Hide the bottom navbar while a full-screen trending list is open, the
    // same way the explore screens do.
    LaunchedEffect(showTrendingList) {
        viewModel.setHideNavbar(showTrendingList != null)
    }

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    var searchJob by remember { mutableStateOf<Job?>(null) }
    val gridState = rememberLazyGridState()

    // Staggered entrance for the results grid: reset while a search runs, then
    // replay when the first page lands so the cards fade in / rise / settle
    // 40ms apart — the same entrance the discovery view and the schedule
    // timeline use. Loading another page never restarts it (it is keyed on
    // `isSearching`, which stays false during pagination), so appended cards
    // render settled instead of re-animating the whole grid.
    val resultsIntro = remember { Animatable(1f) }
    LaunchedEffect(isSearching) {
        if (isSearching) {
            resultsIntro.snapTo(0f)
        } else if (hasSearched && (results.isNotEmpty() || mangaResults.isNotEmpty())) {
            resultsIntro.animateTo(1f, tween(550))
        } else {
            resultsIntro.snapTo(1f)
        }
    }

    // Tag catalogue is fetched lazily and can be retried. `getAllTags` no longer
    // caches an empty/failed response, so opening the Tags sheet after a network
    // hiccup re-fetches instead of staying permanently empty.
    fun loadTags(force: Boolean = false) {
        if (tagsLoading) return
        scope.launch {
            tagsLoading = true
            val loaded = runCatching { viewModel.getAllTags(force = force) }.getOrDefault(emptyList())
            if (loaded.isNotEmpty()) allTags = loaded
            tagsLoading = false
        }
    }

    LaunchedEffect(Unit) { loadTags() }

    val savedAnimeMap = remember(currentlyWatching, planningToWatch, completed, onHold, dropped, localAnimeStatus) {
        val map = mutableMapOf<Int, String>()
        currentlyWatching.forEach { map[it.id] = "CURRENT" }
        planningToWatch.forEach { map[it.id] = "PLANNING" }
        completed.forEach { map[it.id] = "COMPLETED" }
        onHold.forEach { map[it.id] = "PAUSED" }
        dropped.forEach { map[it.id] = "DROPPED" }
        localAnimeStatus.forEach { (id, entry) -> if (!map.containsKey(id)) map[id] = entry.status }
        map
    }

    // MAL-fallback results (AniList search/detail down) carry the MAL id as their own id, so the
    // id-keyed maps above miss. Build malId-keyed mirrors of the AniList-sourced lists so those
    // cards still resolve their status colour stripe.
    val savedAnimeByMalMap = remember(currentlyWatching, planningToWatch, completed, onHold, dropped) {
        val map = mutableMapOf<Int, String>()
        currentlyWatching.forEach { it.malId?.let { m -> map[m] = "CURRENT" } }
        planningToWatch.forEach { it.malId?.let { m -> map[m] = "PLANNING" } }
        completed.forEach { it.malId?.let { m -> map[m] = "COMPLETED" } }
        onHold.forEach { it.malId?.let { m -> map[m] = "PAUSED" } }
        dropped.forEach { it.malId?.let { m -> map[m] = "DROPPED" } }
        map
    }

    // ── Manga tracking state ───────────────────────────────────────────
    val mangaCurrentlyReadingList by viewModel.mangaCurrentlyReading.collectAsState()
    val mangaPlanningToReadList by viewModel.mangaPlanningToRead.collectAsState()
    val mangaCompletedList by viewModel.mangaCompleted.collectAsState()
    // PAUSED and DROPPED manga were previously missing from the manga track maps, so a
    // manga the user had put On Hold or Dropped would render in search results without a
    // status stripe (while anime with the same status DID get one — anime's savedAnimeMap
    // already includes all 5 statuses). Including them here makes the status indicators
    // symmetric between anime and manga.
    val mangaPausedList by viewModel.mangaPaused.collectAsState()
    val mangaDroppedList by viewModel.mangaDropped.collectAsState()

    val mangaTrackMap = remember(mangaCurrentlyReadingList, mangaPlanningToReadList, mangaCompletedList, mangaPausedList, mangaDroppedList) {
        val map = mutableMapOf<Int, String>()
        mangaCurrentlyReadingList.forEach { map[it.id] = "CURRENT" }
        mangaPlanningToReadList.forEach { map[it.id] = "PLANNING" }
        mangaCompletedList.forEach { map[it.id] = "COMPLETED" }
        mangaPausedList.forEach { map[it.id] = "PAUSED" }
        mangaDroppedList.forEach { map[it.id] = "DROPPED" }
        map
    }

    val mangaTrackByMalMap = remember(mangaCurrentlyReadingList, mangaPlanningToReadList, mangaCompletedList, mangaPausedList, mangaDroppedList) {
        val map = mutableMapOf<Int, String>()
        mangaCurrentlyReadingList.forEach { it.malId?.let { m -> map[m] = "CURRENT" } }
        mangaPlanningToReadList.forEach { it.malId?.let { m -> map[m] = "PLANNING" } }
        mangaCompletedList.forEach { it.malId?.let { m -> map[m] = "COMPLETED" } }
        // Match the mangaTrackMap fix above: include PAUSED and DROPPED so MAL-fallback
        // cards (used when AniList search/detail is down) also resolve their status stripe.
        mangaPausedList.forEach { it.malId?.let { m -> map[m] = "PAUSED" } }
        mangaDroppedList.forEach { it.malId?.let { m -> map[m] = "DROPPED" } }
        map
    }

    val savedAnimeProgressMap = remember(currentlyWatching, planningToWatch, completed, onHold, dropped, localAnimeStatus) {
        val map = mutableMapOf<Int, Int>()
        currentlyWatching.forEach { if (it.progress > 0) map[it.id] = it.progress }
        planningToWatch.forEach { if (it.progress > 0) map[it.id] = it.progress }
        completed.forEach { if (it.progress > 0) map[it.id] = it.progress }
        onHold.forEach { if (it.progress > 0) map[it.id] = it.progress }
        dropped.forEach { if (it.progress > 0) map[it.id] = it.progress }
        localAnimeStatus.forEach { (id, entry) -> if (entry.progress > 0 && !map.containsKey(id)) map[id] = entry.progress }
        map
    }

    val savedAnimeProgressByMalMap = remember(currentlyWatching, planningToWatch, completed, onHold, dropped) {
        val map = mutableMapOf<Int, Int>()
        currentlyWatching.forEach { if (it.progress > 0) it.malId?.let { m -> map[m] = it.progress } }
        planningToWatch.forEach { if (it.progress > 0) it.malId?.let { m -> map[m] = it.progress } }
        completed.forEach { if (it.progress > 0) it.malId?.let { m -> map[m] = it.progress } }
        onHold.forEach { if (it.progress > 0) it.malId?.let { m -> map[m] = it.progress } }
        dropped.forEach { if (it.progress > 0) it.malId?.let { m -> map[m] = it.progress } }
        map
    }

    var listVersion by remember { mutableIntStateOf(0) }
    LaunchedEffect(currentlyWatching, planningToWatch, completed, onHold, dropped, localAnimeStatus) { listVersion++ }

    val activeFilterCount = listOfNotNull(
        filters.genres.takeIf { it.isNotEmpty() }?.let { 1 },
        filters.tags.takeIf { it.isNotEmpty() }?.let { 1 },
        filters.format,
        filters.status,
        filters.seasonYear.takeIf { it.isNotBlank() }?.let { 1 },
        filters.takeIf { !it.isDefaultSort }?.let { 1 }
    ).size

    fun resetResultState() {
        results = emptyList()
        mangaResults = emptyList()
        currentAnimePage = 1
        currentMangaPage = 1
        hasMoreAnime = true
        hasMoreManga = true
        hasMore = true
        hasSearched = false
    }

    fun commitRecent(query: String) {
        recentSearches = recentStore.add(query)
    }

    // Inline speech-to-text (YouTube Music-style): tap mic to listen inside the bar,
    // show live partial text, tap again to stop. No external voice prompt overlay.
    val speechRecognizerState = remember { mutableStateOf<SpeechRecognizer?>(null) }
    var isListening by remember { mutableStateOf(false) }
    var voiceBaseQuery by remember { mutableStateOf("") }

    fun releaseSpeechRecognizer() {
        val recognizer = speechRecognizerState.value ?: return
        speechRecognizerState.value = null
        runCatching { recognizer.setRecognitionListener(null) }
        runCatching { recognizer.cancel() }
        runCatching { recognizer.destroy() }
    }

    fun stopListening(cancelRecognizer: Boolean = true) {
        val recognizer = speechRecognizerState.value
        if (cancelRecognizer) {
            runCatching { recognizer?.stopListening() }
            runCatching { recognizer?.cancel() }
        }
        isListening = false
    }

    fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }

        fun createRecognizer(): SpeechRecognizer? {
            // Default system recognizer first for maximum compatibility.
            val system = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
            if (system != null) return system
            return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull()
            } else null
        }

        releaseSpeechRecognizer()
        val recognizer = createRecognizer()
        if (recognizer == null) {
            context.longToast(context.getString(R.string.search_voice_unavailable))
            return
        }
        speechRecognizerState.value = recognizer
        voiceBaseQuery = filters.query.trim()
        keyboardController?.hide()

        val started = runCatching {
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { isListening = true }
                override fun onBeginningOfSpeech() { isListening = true }
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { /* keep listening indicator until result/error */ }
                override fun onError(error: Int) {
                    isListening = false
                    val shouldToast = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        SpeechRecognizer.ERROR_CLIENT -> false
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> true
                        else -> false
                    }
                    if (shouldToast) {
                        context.longToast(context.getString(R.string.search_voice_permission_needed))
                    }
                    releaseSpeechRecognizer()
                }
                override fun onResults(results: Bundle?) {
                    isListening = false
                    val spokenQuery = results
                        ?.getStringArrayList(RecognizerIntent.EXTRA_RESULTS)
                        ?.firstOrNull()
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                    if (spokenQuery != null) {
                        val merged = if (voiceBaseQuery.isBlank()) spokenQuery else " "
                        filters = filters.copy(query = merged)
                        commitRecent(merged)
                        keyboardController?.hide()
                    }
                    releaseSpeechRecognizer()
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(RecognizerIntent.EXTRA_RESULTS)
                        ?.firstOrNull()
                        ?.trim()
                    if (!partial.isNullOrEmpty()) {
                        val merged = if (voiceBaseQuery.isBlank()) partial else " "
                        filters = filters.copy(query = merged)
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recognizer.startListening(intent)
            isListening = true
            true
        }.getOrDefault(false)

        if (!started) {
            isListening = false
            releaseSpeechRecognizer()
            context.longToast(context.getString(R.string.search_voice_unavailable))
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startListening() else context.longToast(context.getString(R.string.search_voice_permission_needed))
    }

    fun startVoiceSearch() {
        if (isListening) {
            stopListening(cancelRecognizer = true)
            releaseSpeechRecognizer()
            return
        }
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) startListening() else recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { speechRecognizerState.value?.setRecognitionListener(null) }
            runCatching { speechRecognizerState.value?.cancel() }
            runCatching { speechRecognizerState.value?.destroy() }
            speechRecognizerState.value = null
        }
    }
    fun closeAndCommit() {
        if (filters.query.isNotBlank()) commitRecent(filters.query)
        keyboardController?.hide()
        onClose()
    }

    /**
     * Run an initial search (page 1) for whichever type(s) are active.
     * Replaces existing results for each fetched type.
     *
     * In "both" mode the anime and manga queries run CONCURRENTLY — the GraphQL
     * client already multiplexes up to 5 concurrent requests, so running the two
     * searches in parallel halves the wait instead of paying two sequential
     * round-trips.
     */
    fun performSearch() {
        searchJob?.cancel()
        searchJob = scope.launch {
            isSearching = true
            hasSearched = true
            val seasonYearVal = filters.seasonYear.toIntOrNull()
            val genreList = filters.genres.toList().ifEmpty { null }
            val tagList = filters.tags.toList().ifEmpty { null }

            if (searchType == "both") {
                // ── Anime + manga fetches in PARALLEL ───────────────────
                coroutineScope {
                    val animeDeferred = async {
                        viewModel.searchAnimeAdvanced(
                            search = filters.query.ifBlank { null },
                            genres = genreList,
                            tags = tagList,
                            format = filters.format,
                            status = filters.status,
                            seasonYear = seasonYearVal,
                            sort = filters.effectiveSort(),
                            isAdult = null,
                            page = 1,
                            perPage = 30
                        )
                    }
                    // Plain text search with the default sort prefers SEARCH_MATCH for
                    // relevance; an explicit sort is always honored.
                    val effectiveMangaSort = if (
                        filters.query.isNotBlank() && filters.isDefaultSort
                    ) "SEARCH_MATCH" else filters.effectiveSort()
                    val mangaDeferred = async {
                        viewModel.searchMangaAdvanced(
                            search = filters.query.ifBlank { null },
                            genres = genreList ?: emptyList(),
                            format = filters.format,
                            status = filters.status,
                            seasonYear = seasonYearVal,
                            sort = mangaSortFor(effectiveMangaSort),
                            page = 1,
                            perPage = 30
                        )
                    }
                    val newResults = animeDeferred.await()
                    val newMangaResults = mangaDeferred.await()
                    results = newResults
                    hasMoreAnime = newResults.size >= 30
                    currentAnimePage = 1
                    mangaResults = newMangaResults
                    hasMoreManga = newMangaResults.size >= 30
                    currentMangaPage = 1
                }
            } else {
                // ── Anime fetch ──────────────────────────────────────────
                if (searchType == "anime") {
                    val newResults = viewModel.searchAnimeAdvanced(
                        search = filters.query.ifBlank { null },
                        genres = genreList,
                        tags = tagList,
                        format = filters.format,
                        status = filters.status,
                        seasonYear = seasonYearVal,
                        sort = filters.effectiveSort(),
                        isAdult = null,
                        page = 1,
                        perPage = 30
                    )
                    results = newResults
                    hasMoreAnime = newResults.size >= 30
                    currentAnimePage = 1
                } else {
                    results = emptyList()
                    hasMoreAnime = false
                }

                // ── Manga fetch ─────────────────────────────────────────
                if (searchType == "manga") {
                    // Plain text search with the default sort prefers SEARCH_MATCH for
                    // relevance; an explicit sort is always honored.
                    val effectiveMangaSort = if (
                        filters.query.isNotBlank() && filters.isDefaultSort
                    ) "SEARCH_MATCH" else filters.effectiveSort()

                    val newMangaResults = viewModel.searchMangaAdvanced(
                        search = filters.query.ifBlank { null },
                        genres = genreList ?: emptyList(),
                        format = filters.format,
                        status = filters.status,
                        seasonYear = seasonYearVal,
                        sort = mangaSortFor(effectiveMangaSort),
                        page = 1,
                        perPage = 30
                    )
                    mangaResults = newMangaResults
                    hasMoreManga = newMangaResults.size >= 30
                    currentMangaPage = 1
                } else {
                    mangaResults = emptyList()
                    hasMoreManga = false
                }
            }

            hasMore = when (searchType) {
                "anime" -> hasMoreAnime
                "manga" -> hasMoreManga
                "both" -> hasMoreAnime || hasMoreManga
                else -> false
            }

            isSearching = false
        }
    }

    /**
     * When the query is blank and no filter is active there is nothing to
     * search — fall back to the discovery state instead of running an empty
     * query that would just return the popular page.
     */
    fun triggerSearchOrDiscovery() {
        if (filters.query.isBlank() && activeFilterCount == 0) {
            searchJob?.cancel()
            isSearching = false
            resetResultState()
        } else {
            performSearch()
        }
    }

    /** Fetch the next page of whichever active type(s) still have more results. */
    fun loadMore() {
        scope.launch {
            isLoadingMore = true
            val seasonYearVal = filters.seasonYear.toIntOrNull()
            val genreList = filters.genres.toList().ifEmpty { null }
            val tagList = filters.tags.toList().ifEmpty { null }

            if ((searchType == "anime" || searchType == "both") && hasMoreAnime) {
                val nextPage = currentAnimePage + 1
                val newResults = viewModel.searchAnimeAdvanced(
                    search = filters.query.ifBlank { null },
                    genres = genreList,
                    tags = tagList,
                    format = filters.format,
                    status = filters.status,
                    seasonYear = seasonYearVal,
                    sort = filters.effectiveSort(),
                    isAdult = null,
                    page = nextPage,
                    perPage = 30
                )
                results = results + newResults
                hasMoreAnime = newResults.size >= 30
                currentAnimePage = nextPage
            }

            if ((searchType == "manga" || searchType == "both") && hasMoreManga) {
                val effectiveMangaSort = if (
                    filters.query.isNotBlank() && filters.isDefaultSort
                ) "SEARCH_MATCH" else filters.effectiveSort()

                val nextPage = currentMangaPage + 1
                val newMangaResults = viewModel.searchMangaAdvanced(
                    search = filters.query.ifBlank { null },
                    genres = genreList ?: emptyList(),
                    format = filters.format,
                    status = filters.status,
                    seasonYear = seasonYearVal,
                    sort = mangaSortFor(effectiveMangaSort),
                    page = nextPage,
                    perPage = 30
                )
                mangaResults = mangaResults + newMangaResults
                hasMoreManga = newMangaResults.size >= 30
                currentMangaPage = nextPage
            }

            hasMore = when (searchType) {
                "anime" -> hasMoreAnime
                "manga" -> hasMoreManga
                "both" -> hasMoreAnime || hasMoreManga
                else -> false
            }

            isLoadingMore = false
        }
    }

    // Re-run the search whenever a filter (not the query) changes. The first
    // composition is skipped so an untouched screen still shows discovery.
    var filtersInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(
        filters.genres, filters.tags,
        filters.format, filters.status, filters.seasonYear,
        filters.sort, filters.sortDirection
    ) {
        if (filtersInitialized) {
            triggerSearchOrDiscovery()
        } else {
            filtersInitialized = true
        }
    }

    // Debounced auto-search as the query text or the active type changes.
    LaunchedEffect(filters.query, searchType) {
        delay(350.milliseconds)
        triggerSearchOrDiscovery()
    }

    fun clearAllFilters() {
        filters = SearchFilters(query = filters.query)
        resetResultState()
    }

    LaunchedEffect(Unit) {
        delay(200.milliseconds)
        focusRequester.requestFocus()
    }

    val filteredResults = results
    val filteredMangaResults = mangaResults

    // Interleave anime and manga (anime first, then manga) so neither type
    // dominates a long stretch of the "both" grid.
    val unifiedResults = remember(filteredResults, filteredMangaResults) {
        val animeItems = filteredResults.map { UnifiedSearchItem.Anime(it) }
        val mangaItems = filteredMangaResults.map { UnifiedSearchItem.Manga(it) }
        val merged = mutableListOf<UnifiedSearchItem>()
        val maxLen = maxOf(animeItems.size, mangaItems.size)
        for (i in 0 until maxLen) {
            if (i < animeItems.size) merged.add(animeItems[i])
            if (i < mangaItems.size) merged.add(mangaItems[i])
        }
        merged
    }

    BackHandler { closeAndCommit() }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            SearchHeader(
                query = filters.query,
                isOled = isOled,
                isListening = isListening,
                onQueryChange = { filters = filters.copy(query = it) },
                onClear = { filters = filters.copy(query = "") },
                onCancel = { closeAndCommit() },
                onVoiceSearch = { startVoiceSearch() },
                onRandomize = {
                    // Pick a few random advanced-search options. The filter-change
                    // effect then runs the normal search with them — no separate
                    // recommender screen.
                    filters = randomSearchFilters(searchType)
                },
                onSearchAction = {
                    if (filters.query.isNotBlank()) commitRecent(filters.query)
                    keyboardController?.hide()
                },
                focusRequester = focusRequester,
                placeholder = when (searchType) {
                    "anime" -> stringResource(R.string.search_query_hint_anime)
                    "manga" -> stringResource(R.string.search_query_hint_manga)
                    else -> stringResource(R.string.search_query_hint_both)
                },
            )

            // Media type and filters live in one horizontally scrolling chip row.
            // The type chip opens a small sheet, matching the other filters.
            SearchFilterChipRow(
                searchType = searchType,
                filters = filters,
                activeFilterCount = activeFilterCount,
                isOled = isOled,
                onOpenSheet = { sheet ->
                    activeSheet = sheet
                    // Retry a failed/empty tag load when the user opens
                    // the Tags sheet, instead of showing an empty list.
                    if (sheet == SearchSheet.TAG && allTags.isEmpty() && !tagsLoading) {
                        loadTags(force = true)
                    }
                },
                onReset = { clearAllFilters() },
            )

            when {
                isSearching -> SearchResultsSkeleton()

                !hasSearched -> SearchDiscovery(
                    searchType = searchType,
                    isOled = isOled,
                    recentSearches = recentSearches,
                    trendingAnime = trendingAnime,
                    trendingManga = trendingManga,
                    preferEnglishTitles = preferEnglishTitles,
                    savedAnimeMap = savedAnimeMap,
                    savedAnimeByMalMap = savedAnimeByMalMap,
                    mangaTrackMap = mangaTrackMap,
                    mangaTrackByMalMap = mangaTrackByMalMap,
                    showAnimeStatusColors = showAnimeStatusColors,
                    showMangaStatusColors = showMangaStatusColors,
                    onQuerySelect = { filters = filters.copy(query = it) },
                    onClearRecent = {
                        recentStore.clear()
                        recentSearches = emptyList()
                    },
                    onAnimeClick = { anime ->
                        keyboardController?.hide()
                        selectedAnime = anime
                        firstAnime = anime
                        showDetailDialog = true
                    },
                    onMangaClick = onMangaClick,
                    onTrendingAnimeSeeAll = { showTrendingList = "anime" },
                    onTrendingMangaSeeAll = { showTrendingList = "manga" },
                )

                filteredResults.isEmpty() && filteredMangaResults.isEmpty() -> SearchEmptyState(onClearFilters = { clearAllFilters() })

                searchType == "manga" -> {
                    ResultsGrid(
                        gridState = gridState,
                        hasMore = hasMoreManga && filteredMangaResults.size >= 30,
                        isLoadingMore = isLoadingMore,
                        onLoadMore = { loadMore() },
                    ) {
                        itemsIndexed(filteredMangaResults, key = { _, it -> it.id }) { index, manga ->
                            val title = if (preferEnglishTitles && !manga.title.english.isNullOrBlank()) manga.title.english
                            else manga.title.romaji ?: stringResource(R.string.explore_unknown)
                            val cover = manga.coverImage?.large ?: manga.coverImage?.medium ?: ""
                            val trackStatus = mangaTrackMap[manga.id] ?: mangaTrackByMalMap[manga.idMal]
                            SearchPosterCard(
                                title = title,
                                cover = cover,
                                score = manga.averageScore?.let { it / 10.0 },
                                year = mangaYear(manga),
                                coverMeta = mangaCoverMeta(manga),
                                statusTint = resolvedStatusTint(trackStatus, showMangaStatusColors),
                                onClick = { commitRecent(filters.query); onMangaClick(manga) },
                                intro = resultsIntro.value,
                                introIndex = index,
                            )
                        }
                    }
                }

                searchType == "both" -> {
                    ResultsGrid(
                        gridState = gridState,
                        hasMore = hasMore && unifiedResults.isNotEmpty(),
                        isLoadingMore = isLoadingMore,
                        onLoadMore = { loadMore() },
                    ) {
                        itemsIndexed(unifiedResults, key = { _, it -> it.stableKey() }) { index, item ->
                            when (item) {
                                is UnifiedSearchItem.Anime -> {
                                    val a = item.item
                                    val trackStatus = savedAnimeMap[a.id] ?: savedAnimeByMalMap[a.malId ?: a.id]
                                    SearchPosterCard(
                                        title = animeTitle(a, preferEnglishTitles),
                                        cover = a.cover,
                                        score = a.averageScore?.let { it / 10.0 },
                                        year = animeYear(a),
                                        coverMeta = animeCoverMeta(a),
                                        statusTint = resolvedStatusTint(trackStatus, showAnimeStatusColors),
                                        onClick = {
                                            commitRecent(filters.query)
                                            keyboardController?.hide()
                                            selectedAnime = a
                                            firstAnime = a
                                            showDetailDialog = true
                                        },
                                        intro = resultsIntro.value,
                                        introIndex = index,
                                    )
                                }
                                is UnifiedSearchItem.Manga -> {
                                    val m = item.item
                                    val trackStatus = mangaTrackMap[m.id] ?: mangaTrackByMalMap[m.idMal]
                                    val title = if (preferEnglishTitles && !m.title.english.isNullOrBlank()) m.title.english
                                    else m.title.romaji ?: stringResource(R.string.explore_unknown)
                                    SearchPosterCard(
                                        title = title,
                                        cover = m.coverImage?.large ?: m.coverImage?.medium ?: "",
                                        score = m.averageScore?.let { it / 10.0 },
                                        year = mangaYear(m),
                                        coverMeta = mangaCoverMeta(m),
                                        statusTint = resolvedStatusTint(trackStatus, showMangaStatusColors),
                                        onClick = { commitRecent(filters.query); onMangaClick(m) },
                                        intro = resultsIntro.value,
                                        introIndex = index,
                                    )
                                }
                            }
                        }
                    }
                }

                else -> {
                    ResultsGrid(
                        gridState = gridState,
                        hasMore = hasMoreAnime && filteredResults.size >= 30,
                        isLoadingMore = isLoadingMore,
                        onLoadMore = { loadMore() },
                    ) {
                        itemsIndexed(filteredResults, key = { _, it -> it.id }) { index, anime ->
                            val trackStatus = savedAnimeMap[anime.id] ?: savedAnimeByMalMap[anime.malId ?: anime.id]
                            SearchPosterCard(
                                title = animeTitle(anime, preferEnglishTitles),
                                cover = anime.cover,
                                score = anime.averageScore?.let { it / 10.0 },
                                year = animeYear(anime),
                                coverMeta = animeCoverMeta(anime),
                                statusTint = resolvedStatusTint(trackStatus, showAnimeStatusColors),
                                onClick = {
                                    commitRecent(filters.query)
                                    keyboardController?.hide()
                                    selectedAnime = anime
                                    firstAnime = anime
                                    showDetailDialog = true
                                },
                                intro = resultsIntro.value,
                                introIndex = index,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDetailDialog && selectedAnime != null) {
        val currentStatus by remember(listVersion, selectedAnime!!.id) { derivedStateOf { savedAnimeMap[selectedAnime!!.id] ?: savedAnimeByMalMap[selectedAnime!!.malId ?: selectedAnime!!.id] } }
        val currentProgress by remember(listVersion, selectedAnime!!.id) { derivedStateOf { savedAnimeProgressMap[selectedAnime!!.id] ?: savedAnimeProgressByMalMap[selectedAnime!!.malId ?: selectedAnime!!.id] } }
        val isAnimeFavorite by remember(listVersion, favoriteIds, selectedAnime!!.id) { derivedStateOf { favoriteIds.contains(selectedAnime!!.id) } }

        DetailedAnimeScreen(
            anime = selectedAnime!!.toDetailedAnimeData(),
            viewModel = viewModel,
            isOled = isOled,
            settingsReturnVersion = settingsReturnVersion,
            isLoggedIn = isLoggedIn,
            currentStatus = currentStatus,
            currentProgress = currentProgress,
            isFavorite = isAnimeFavorite,
            onDismiss = {
                if (firstAnime != null && selectedAnime!!.id != firstAnime!!.id) {
                    scope.launch {
                        val detailedData = viewModel.fetchDetailedAnimeData(firstAnime!!.id)
                        if (detailedData != null) {
                            selectedAnime = ExploreAnime(
                                id = detailedData.id, title = detailedData.title,
                                titleEnglish = detailedData.titleEnglish, cover = detailedData.cover,
                                banner = detailedData.banner, episodes = detailedData.episodes,
                                latestEpisode = detailedData.latestEpisode, averageScore = detailedData.averageScore,
                                genres = detailedData.genres, year = detailedData.year, format = detailedData.format
                            )
                        }
                    }
                } else { showDetailDialog = false; firstAnime = null }
            },
            onPlayEpisode = { episode, _ ->
                onPlayEpisode(AnimeMedia(id = selectedAnime!!.id, title = selectedAnime!!.title, cover = selectedAnime!!.cover, banner = selectedAnime!!.banner, progress = 0, totalEpisodes = selectedAnime!!.episodes, latestEpisode = selectedAnime!!.latestEpisode, status = "", averageScore = selectedAnime!!.averageScore, genres = selectedAnime!!.genres, listStatus = "", listEntryId = 0, format = selectedAnime!!.format), episode, null)
                showDetailDialog = false
            },
            onUpdateStatus = { status -> if (status != null) viewModel.addExploreAnimeToList(selectedAnime!!, status) },
            onRemove = { viewModel.removeAnimeFromList(selectedAnime!!.id); showDetailDialog = false },
            onRelationClick = { relation ->
                val mangaFormats = listOf("MANGA", "NOVEL", "ONE_SHOT", "DOUJIN", "MANHWA", "MANHUA")
                if (relation.format == null || relation.format in mangaFormats) {
                    onAnimeDetailMangaClick(
                        MangaMedia(
                            id = relation.id,
                            title = relation.title,
                            cover = relation.cover,
                            totalChapters = 0,
                            averageScore = relation.averageScore,
                            format = relation.format
                        )
                    )
                } else {
                    scope.launch {
                        val detailedData = viewModel.fetchDetailedAnimeData(relation.id)
                        if (detailedData != null) {
                            selectedAnime = ExploreAnime(id = relation.id, title = detailedData.title, titleEnglish = detailedData.titleEnglish, cover = detailedData.cover, banner = detailedData.banner, episodes = detailedData.episodes, latestEpisode = detailedData.latestEpisode, averageScore = detailedData.averageScore, genres = detailedData.genres, year = detailedData.year, format = detailedData.format)
                        } else context.toast(context.getString(R.string.search_anime_not_found))
                    }
                }
            },
            onRecommendationClick = { rec ->
                val mangaFormats = listOf("MANGA", "NOVEL", "ONE_SHOT", "DOUJIN", "MANHWA", "MANHUA")
                if (rec.format == null || rec.format in mangaFormats) {
                    onAnimeDetailMangaClick(
                        MangaMedia(
                            id = rec.id,
                            title = rec.title,
                            cover = rec.cover,
                            totalChapters = rec.episodes,
                            averageScore = rec.averageScore,
                            format = rec.format
                        )
                    )
                } else {
                    scope.launch {
                        val detailedData = viewModel.fetchDetailedAnimeData(rec.id)
                        if (detailedData != null) {
                            selectedAnime = ExploreAnime(id = rec.id, title = detailedData.title, titleEnglish = detailedData.titleEnglish, cover = detailedData.cover, banner = detailedData.banner, episodes = detailedData.episodes, latestEpisode = detailedData.latestEpisode, averageScore = detailedData.averageScore, genres = detailedData.genres, year = detailedData.year, format = detailedData.format)
                        } else context.toast(context.getString(R.string.search_anime_not_found))
                    }
                }
            },
            onCharacterClick = onCharacterClick, onStaffClick = onStaffClick,
            onViewAllCast = { onViewAllCast(selectedAnime!!.id, selectedAnime!!.title, selectedAnime!!.titleEnglish) },
            onViewAllStaff = { onViewAllStaff(selectedAnime!!.id, selectedAnime!!.title, selectedAnime!!.titleEnglish) },
            onViewAllRelations = { animeId, title, titleEnglish -> onViewAllRelations(animeId, title, titleEnglish) },
            onViewAllRecommendations = { animeId, title, titleEnglish -> onViewAllRecommendations(animeId, title, titleEnglish) },
            onNoExtension = {
                onNoExtension()
            }
        )
    }

    // ── Filter bottom sheets ───────────────────────────────────────────
    when (activeSheet) {
        SearchSheet.TYPE -> SingleSelectFilterSheet(
            title = stringResource(R.string.search_type),
            options = listOf(
                "anime" to stringResource(R.string.search_tab_anime),
                "manga" to stringResource(R.string.search_tab_manga),
            ),
            selectedValue = searchType.takeIf { it != "both" },
            anyLabel = stringResource(R.string.search_tab_both),
            isOled = isOled,
            onSelect = { value ->
                val newType = value ?: "both"
                if (newType != searchType) {
                    searchType = newType
                    resetResultState()
                    triggerSearchOrDiscovery()
                }
            },
            onDismiss = { activeSheet = SearchSheet.NONE }
        )
        SearchSheet.SORT -> SortFilterSheet(
            selectedSort = filters.sort,
            selectedDirection = filters.sortDirection,
            isOled = isOled,
            onSelectSort = { sort ->
                filters = filters.copy(sort = sort)
                activeSheet = SearchSheet.NONE
            },
            onSelectDirection = { direction ->
                filters = filters.copy(sortDirection = direction)
            },
            onDismiss = { activeSheet = SearchSheet.NONE }
        )
        SearchSheet.FORMAT -> SingleSelectFilterSheet(
            title = stringResource(R.string.search_format),
            options = ALL_FORMATS.map { it to it.replace("_", " ").replaceFirstChar { c -> c.uppercase() } },
            selectedValue = filters.format,
            anyLabel = stringResource(R.string.search_any),
            isOled = isOled,
            onSelect = { filters = filters.copy(format = it) },
            onDismiss = { activeSheet = SearchSheet.NONE }
        )
        SearchSheet.STATUS -> SingleSelectFilterSheet(
            title = stringResource(R.string.search_status),
            options = ALL_STATUSES.map { it to it.replace("_", " ").replaceFirstChar { c -> c.uppercase() } },
            selectedValue = filters.status,
            anyLabel = stringResource(R.string.search_any),
            isOled = isOled,
            onSelect = { filters = filters.copy(status = it) },
            onDismiss = { activeSheet = SearchSheet.NONE }
        )
        SearchSheet.GENRE -> MultiSelectFilterSheet(
            title = stringResource(R.string.search_select_genres),
            hint = stringResource(R.string.search_placeholder_short),
            options = ALL_GENRES,
            selected = filters.genres,
            isOled = isOled,
            onToggle = { genre ->
                filters = if (genre in filters.genres) filters.copy(genres = filters.genres - genre)
                else filters.copy(genres = filters.genres + genre)
            },
            onDismiss = { activeSheet = SearchSheet.NONE }
        )
        SearchSheet.TAG -> MultiSelectFilterSheet(
            title = stringResource(R.string.search_select_tags),
            hint = stringResource(R.string.search_tags_hint),
            options = remember(allTags) {
                allTags.map { it.name }.distinct().sorted()
            },
            selected = filters.tags.toSet(),
            isOled = isOled,
            onToggle = { tag ->
                filters = if (tag in filters.tags) filters.copy(tags = filters.tags - tag)
                else filters.copy(tags = filters.tags + tag)
            },
            onDismiss = { activeSheet = SearchSheet.NONE },
            isLoading = tagsLoading,
            emptyMessage = if (allTags.isEmpty()) {
                stringResource(R.string.search_tags_unavailable)
            } else {
                stringResource(R.string.search_no_tags_match)
            },
            onRetry = { loadTags(force = true) },
        )
        SearchSheet.YEAR -> YearFilterSheet(
            current = filters.seasonYear,
            isOled = isOled,
            onSelect = { filters = filters.copy(seasonYear = it) },
            onDismiss = { activeSheet = SearchSheet.NONE }
        )
        SearchSheet.NONE -> Unit
    }

    // ── Trending list overlays (the same list screen the explore tabs use) ──
    if (showTrendingList != null) {
        if (showTrendingList == "manga") {
            ExploreCategoryListScreen(
                title = stringResource(R.string.search_trending_manga),
                icon = Icons.Default.Whatshot,
                mangaList = trendingManga,
                isManga = true,
                preferEnglishTitles = preferEnglishTitles,
                onMangaClick = { manga ->
                    showTrendingList = null
                    onMangaClick(manga)
                },
                onBackClick = { showTrendingList = null },
                onDismiss = { showTrendingList = null }
            )
        } else {
            ExploreCategoryListScreen(
                title = stringResource(R.string.search_trending_anime),
                icon = Icons.Default.Whatshot,
                animeList = trendingAnime,
                animeStatusMap = savedAnimeMap,
                showStatusColors = showAnimeStatusColors,
                preferEnglishTitles = preferEnglishTitles,
                onAnimeClick = { anime, _ ->
                    showTrendingList = null
                    keyboardController?.hide()
                    selectedAnime = anime
                    firstAnime = anime
                    showDetailDialog = true
                },
                onBackClick = { showTrendingList = null },
                onDismiss = { showTrendingList = null }
            )
        }
    }

    // Keep the unused-state warning quiet for the legacy flag.
    if (tagsLoading) { /* tags load in the background; nothing to render */ }
}
