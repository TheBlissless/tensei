package com.blissless.tensei.ui.screens.episode

import android.util.Log
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.R
import com.blissless.tensei.data.models.AnimeMedia
import com.blissless.tensei.data.models.TmdbEpisode
import com.blissless.tensei.ui.components.TenseiScrimChip
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.highlightAccentColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import com.blissless.tensei.viewmodel.clearMagnetEpisodes
import com.blissless.tensei.viewmodel.fetchMagnetEpisodes
import com.blissless.tensei.viewmodel.loadAvailableMagnetExtensions
import com.blissless.tensei.viewmodel.loadAvailableStreamExtensions
import com.blissless.tensei.viewmodel.setDefaultExtensionPackage
import com.blissless.tensei.viewmodel.setDefaultMagnetExtension
import com.blissless.tensei.viewmodel.setDefaultStreamExtension
import com.blissless.tensei.viewmodel.setStreamMethod
import com.blissless.tensei.util.toast
import com.blissless.tensei.viewmodel.getCachedTmdbEpisodes
import com.blissless.tensei.viewmodel.fetchTmdbEpisodes
import com.blissless.tensei.viewmodel.fetchAnimeEpisodeCount
import com.blissless.tensei.viewmodel.cacheTmdbEpisodes

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RichEpisodeScreen(
    anime: AnimeMedia,
    viewModel: MainViewModel,
    isOled: Boolean,
    onDismiss: () -> Unit,
    onEpisodeSelect: (Int, String?) -> Unit,
    preferEnglishTitles: Boolean = true,
) {
    val context = LocalContext.current
    val currentProgress = anime.progress

    // AniList leaves `episodes` null for long-running airing series (One Piece),
    // and stale/offline list entries carry no nextAiringEpisode — both count
    // signals then read 0 and the sheet collapsed to a single card that even
    // refused to play ("episode has not aired yet"). MAL list entries never carry
    // airing data either, so a releasing show without a latest-episode count also
    // asks AniList for it — otherwise unaired episodes render as playable. The
    // lookup queries AniList by its own id, so it is skipped for bare MAL-id
    // entries (that id would resolve to an unrelated series in AniList numbering).
    val idIsAniList = anime.malId != anime.id
    val needsAniListCount = idIsAniList && (anime.latestEpisode ?: 0) <= 0 &&
            (anime.totalEpisodes <= 0 || anime.status == "RELEASING")
    var anilistEpisodeCount by remember { mutableStateOf<Pair<Int?, Int?>?>(null) }
    var anilistCountDone by remember { mutableStateOf(!needsAniListCount) }
    LaunchedEffect(anime.id) {
        if (needsAniListCount) {
            anilistEpisodeCount = try {
                viewModel.fetchAnimeEpisodeCount(anime.id)
            } catch (_: Exception) { null }
            anilistCountDone = true
        }
    }
    val total = maxOf(anime.totalEpisodes, anilistEpisodeCount?.first ?: 0)
    val released = maxOf(anime.latestEpisode ?: 0, anilistEpisodeCount?.second ?: 0)
        .takeIf { it > 0 } ?: total
    val metadataEpisodeCount = if (total > 0) total else released.coerceAtLeast(1)
    val displayTitle = if (preferEnglishTitles && !anime.titleEnglish.isNullOrEmpty()) anime.titleEnglish else anime.title
    val playbackPositions by viewModel.playbackPositions.collectAsState()
    val playbackDurations by viewModel.playbackDurations.collectAsState()
    val hideEpisodeDescriptions by viewModel.hideEpisodeDescription.collectAsState(initial = true)
    // "Always show full episode list" (settings) disables the anti-spoiler collapse.
    val alwaysShowAllEpisodes by viewModel.alwaysShowAllEpisodes.collectAsState(initial = false)

    var tmdbEpisodes by remember { mutableStateOf<List<TmdbEpisode>>(emptyList()) }
    var isLoadingEpisodes by remember { mutableStateOf(true) }
    var selectedEpisode by remember { mutableStateOf<Int?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Extension matching state
    val availableExtensions by viewModel.availableExtensions.collectAsState()
    val defaultPkg by viewModel.defaultExtensionPackage.collectAsState()
    var selectedExtensionPkg by remember { mutableStateOf(defaultPkg.ifEmpty { null }) }
    // Anti-spoiler: collapsed by default so future episode titles/thumbnails stay
    // hidden; "All Episodes" expands the list to everything that exists. Starts
    // expanded when the "Always show full episode list" setting is on, and stays
    // expanded if the setting is turned on while this screen is open.
    var showAllEpisodes by remember { mutableStateOf(alwaysShowAllEpisodes) }
    LaunchedEffect(alwaysShowAllEpisodes) {
        if (alwaysShowAllEpisodes) showAllEpisodes = true
    }
    var extensionEpisodesNumbers by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var hasExtensionData by remember { mutableStateOf(false) }
    var isLoadingExtensionEpisodes by remember { mutableStateOf(false) }
    var isExtensionReady by remember { mutableStateOf(false) }
    var extensionError by remember { mutableStateOf<String?>(null) }

    // Magnet extension state
    val availableMagnetExtensions by viewModel.availableMagnetExtensions.collectAsState()
    val magnetEpisodesData by viewModel.magnetEpisodes.collectAsState()
    val defaultMagnetExtension by viewModel.defaultMagnetExtension.collectAsState()
    val currentStreamMethod by viewModel.streamMethod.collectAsState()
    var selectedMagnetAuthority by remember { mutableStateOf<String?>(null) }
    var isMagnetActive by remember { mutableStateOf(false) }
    var isLoadingMagnetEpisodes by remember { mutableStateOf(false) }
    var magnetError by remember { mutableStateOf<String?>(null) }
    var isMagnetReady by remember { mutableStateOf(false) }

    // Tensei stream extension state
    val availableStreamExtensions by viewModel.availableStreamExtensions.collectAsState()
    val defaultStreamExt by viewModel.defaultStreamExtension.collectAsState()
    var selectedStreamAuthority by remember { mutableStateOf<String?>(null) }
    var isStreamActive by remember { mutableStateOf(false) }

    // Auto-select state flags (declared before LaunchedEffects that reference them)
    var hasAutoSelectedMagnet by remember { mutableStateOf(false) }
    var hasAutoSelectedStream by remember { mutableStateOf(false) }

    // Sync selectedExtensionPkg with default when it becomes available
    // Also re-evaluate when stream method changes
    LaunchedEffect(defaultPkg, currentStreamMethod, defaultStreamExt) {
        if (currentStreamMethod == "direct") {
            // External mode: drop any Tensei (stream/magnet) selection made earlier in
            // this session so the saved external extension is (re)selected below —
            // switching from Tensei to external used to leave the extension deselected.
            if (selectedStreamAuthority != null || isStreamActive) {
                selectedStreamAuthority = null
                isStreamActive = false
            }
            if (selectedMagnetAuthority != null || isMagnetActive) {
                selectedMagnetAuthority = null
                isMagnetActive = false
            }
            if (defaultPkg.isNotEmpty() && selectedExtensionPkg == null) {
                selectedExtensionPkg = defaultPkg
            }
        } else {
            // magnet / tensei mode: auto-select stream extension if saved
            if (defaultStreamExt != null && selectedStreamAuthority == null && !hasAutoSelectedStream && !hasAutoSelectedMagnet) {
                hasAutoSelectedStream = true
                selectedStreamAuthority = defaultStreamExt
                isStreamActive = true
                selectedExtensionPkg = null
                isMagnetActive = false
            }
        }
    }

    // Auto-select magnet extension when stream method is magnet
    LaunchedEffect(defaultMagnetExtension, currentStreamMethod) {
        val ext = defaultMagnetExtension
        if (currentStreamMethod != "magnet") {
            hasAutoSelectedMagnet = false
            hasAutoSelectedStream = false
        } else if (!hasAutoSelectedMagnet && !hasAutoSelectedStream && ext != null) {
            hasAutoSelectedMagnet = true
            selectedMagnetAuthority = ext
            isMagnetActive = true
            selectedExtensionPkg = null
            isLoadingMagnetEpisodes = true
            magnetError = null
            isMagnetReady = false
            viewModel.clearMagnetEpisodes(anime.id)
            viewModel.fetchMagnetEpisodes(anime, ext)
        }
    }

    // Animation states for entry
    var isVisible by remember { mutableStateOf(false) }
    val slideOffset = remember { Animatable(1000f) }
    val dismissSlideOffset = remember { Animatable(0f) }
    
    LaunchedEffect(Unit) {
        slideOffset.animateTo(
            targetValue = 0f,
            animationSpec = tween(200, easing = LinearEasing)
        )
    }
    
    fun dismissWithAnimation() {
        scope.launch {
            dismissSlideOffset.snapTo(0f)
            dismissSlideOffset.animateTo(
                targetValue = 1000f,
                animationSpec = tween(150, easing = LinearEasing)
            )
            onDismiss()
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (slideOffset.value > 0 || dismissSlideOffset.value > 0) 0f else 1f,
        animationSpec = tween(durationMillis = 200, easing = LinearEasing),
        label = "alpha"
    )

    LaunchedEffect(Unit) {
        isVisible = true
    }

    val magnetEpisodeNumbers = remember(magnetEpisodesData, anime.id) {
        val data = magnetEpisodesData[anime.id] ?: return@remember emptySet()
        if (data.isSingleTorrent) return@remember emptySet()
        data.episodes.map { it.episode }.toSet()
    }

    val hasMagnetData = remember(magnetEpisodeNumbers, selectedMagnetAuthority) {
        selectedMagnetAuthority != null && magnetEpisodeNumbers.isNotEmpty()
    }

    LaunchedEffect(magnetEpisodesData, anime.id, isLoadingMagnetEpisodes) {
        if (isLoadingMagnetEpisodes) {
            val data = magnetEpisodesData[anime.id]
            if (data != null) {
                isLoadingMagnetEpisodes = false
                if (data.isSingleTorrent) {
                    magnetError = null
                    isMagnetReady = true
                } else {
                    val count = data.episodes.size
                    // A source no longer needs EVERY released episode of long-running
                    // shows (AniList's count for airing series, e.g. One Piece's 1180,
                    // exceeds what any source lists) — covering up to the next episode
                    // to watch is enough.
                    val needed = minOf(released, currentProgress + 1).coerceAtLeast(1)
                    if (count <= 0 || count < needed) {
                        magnetError = context.getString(R.string.lists_source_not_found)
                        isMagnetReady = false
                    } else {
                        magnetError = null
                        isMagnetReady = true
                    }
                }
            }
        }
    }

    // Filter episodes based on active source. The spoiler cutoff keeps only the
    // watched episodes plus the next one visible until "All Episodes" is pressed.
    val spoilerCutoff = if (showAllEpisodes) Int.MAX_VALUE else currentProgress + 1
    val tmdbHasRealData = tmdbEpisodes.isNotEmpty() && tmdbEpisodes.any { !it.title.startsWith("Episode ") }
    // Episodes TMDB already lists are by definition available. For airing shows
    // whose entry knew no count, a placeholder-only TMDB list still proves the
    // show has that many episodes — trust it when the metadata count is unknown.
    val tmdbListedCount = tmdbEpisodes.maxOfOrNull { it.episode } ?: 0
    val tmdbCountFloor = if (tmdbHasRealData || metadataEpisodeCount <= 1) tmdbListedCount else 0
    val effectiveEpisodeCount = remember(metadataEpisodeCount, tmdbEpisodes, tmdbHasRealData, tmdbListedCount, extensionEpisodesNumbers, magnetEpisodesData, isMagnetReady, anime.id) {
        val tmdbMax = if (tmdbHasRealData || metadataEpisodeCount <= 1) tmdbListedCount else 0
        val extensionMax = extensionEpisodesNumbers.maxOrNull() ?: 0
        // The magnet map is keyed by ANIME id — the max episode number must come from
        // the current anime's entry, not from the map's keys (an anime id is not an
        // episode count).
        val magnetMax = if (isMagnetReady) {
            val magnetData = magnetEpisodesData[anime.id]
            if (magnetData != null && !magnetData.isSingleTorrent) {
                magnetData.episodes.maxOfOrNull { it.episode } ?: 0
            } else 0
        } else 0
        maxOf(metadataEpisodeCount, tmdbMax, extensionMax, magnetMax)
    }
    // "Released" floor for the playable/aired check: strictly the latest episode
    // AniList/MAL say has aired. TMDB routinely lists future episodes before they
    // broadcast — those must stay greyed out, so the TMDB count may only be trusted
    // when no tracker count is available at all (offline entry, failed lookup).
    val airedFloor = if (released > 0) released else tmdbCountFloor
    val displayEpisodes = remember(tmdbEpisodes, effectiveEpisodeCount, spoilerCutoff, isMagnetActive, isMagnetReady, isExtensionReady, selectedExtensionPkg, isStreamActive) {
        val base = tmdbEpisodes.filter { it.episode <= effectiveEpisodeCount && it.episode <= spoilerCutoff }
        when {
            isMagnetActive && isMagnetReady -> base
            isStreamActive -> base
            isExtensionReady -> base
            selectedExtensionPkg == null && !isMagnetActive && !isStreamActive -> base
            else -> emptyList()
        }
    }

    val availableEpisodeNumbers = remember(effectiveEpisodeCount, spoilerCutoff, isMagnetActive, isMagnetReady, isExtensionReady, selectedExtensionPkg, isStreamActive) {
        val visibleCount = effectiveEpisodeCount.coerceAtMost(spoilerCutoff)
        when {
            isMagnetActive && isMagnetReady -> (1..visibleCount).toList()
            isStreamActive -> (1..visibleCount).toList()
            isExtensionReady -> (1..visibleCount).toList()
            selectedExtensionPkg == null && !isMagnetActive && !isStreamActive -> (1..visibleCount).toList()
            else -> emptyList()
        }
    }

    val windowInfo = LocalWindowInfo.current
    val containerSize = windowInfo.containerSize
    val screenHeightPx = containerSize.height.toFloat()
    val dismissThreshold = screenHeightPx / 2f

    val offsetY = remember { Animatable(0f) }

    val isAtTop by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0
        }
    }

    // Shared drag-to-dismiss behavior — see ui/components/SheetDismissGestures.kt
    val nestedScrollConnection = com.blissless.tensei.ui.components.rememberSheetDismissScrollConnection(
        offsetY = offsetY,
        isAtTop = { isAtTop },
        dismissThreshold = dismissThreshold,
        onDismiss = { dismissWithAnimation() },
    )

    suspend fun handleDragEnd() {
        val currentOffset = offsetY.value
        if (currentOffset == 0f) return

        val shouldDismiss = currentOffset > dismissThreshold
        if (shouldDismiss) {
            dismissWithAnimation()
        } else {
            offsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
        }
    }

    // TMDB episode fetch + extension prefetch run in PARALLEL: the extension prefetch
    // starts as soon as selectedExtensionPkg syncs (its own effect below) while this
    // TMDB fetch is still in flight, so the two multi-second network calls overlap
    // instead of serializing. (The TMDB fetch itself is unchanged.)
    fun hasRealTmdbData(episodes: List<TmdbEpisode>): Boolean =
        episodes.isNotEmpty() && episodes.any { !it.title.startsWith("Episode ") }

    // Runs only after the AniList count lookup resolves (it arms the TMDB matcher's
    // plausibility guard with the real episode count for airing series).
    LaunchedEffect(anime.id, anilistCountDone) {
        if (!anilistCountDone) return@LaunchedEffect
        val cached = viewModel.getCachedTmdbEpisodes(anime.id, anime.status)
        if (cached != null && hasRealTmdbData(cached)) {
            tmdbEpisodes = cached
            isLoadingEpisodes = false
        } else {
            var retries = 0
            while (retries < 2) {
                try {
                    val episodes = viewModel.fetchTmdbEpisodes(
                        title = anime.title,
                        id = anime.id,
                        year = anime.year,
                        format = anime.format,
                        // The latest aired episode is a lower bound for the show's length —
                        // the TMDB matcher uses it to reject tiny wrong entries (spin-offs,
                        // live-action remakes) when AniList's episode count is still null,
                        // which is exactly the case for long-running airing series.
                        latest = released.takeIf { it > 0 } ?: Int.MAX_VALUE,
                        animeEpisodes = total.takeIf { it > 0 },
                        alternateTitles = listOfNotNull(anime.titleEnglish)
                    )
                    viewModel.cacheTmdbEpisodes(anime.id, episodes)
                    tmdbEpisodes = episodes
                    break
                } catch (e: Exception) {
                    Log.e("TmdbDebug", "fetchTmdbEpisodes threw for anime=${anime.id}", e)
                }
                retries++
                if (retries < 2) delay(3000)
            }
            isLoadingEpisodes = false
        }
    }

    // Load available extensions, magnet extensions, and stream extensions
    LaunchedEffect(anime.id) {
        viewModel.loadAvailableExtensions()
        viewModel.loadAvailableMagnetExtensions()
        viewModel.loadAvailableStreamExtensions()
    }

    // Scroll to current episode (next to watch or last watched) with smooth animation
    // Re-triggers when TMDB, extension, or magnet episodes finish loading.
    val isCompleted = anime.listStatus == "COMPLETED" || (anime.listStatus.isBlank() && anime.progress >= anime.totalEpisodes && anime.totalEpisodes > 0)
    LaunchedEffect(currentProgress, effectiveEpisodeCount, isLoadingEpisodes, isLoadingExtensionEpisodes, isLoadingMagnetEpisodes, isCompleted) {
        if (!isCompleted && !isLoadingEpisodes && !isLoadingExtensionEpisodes && !isLoadingMagnetEpisodes && currentProgress > 0) {
            delay(300.milliseconds)
            val scrollIndex = if (currentProgress < effectiveEpisodeCount) currentProgress else currentProgress - 1
            listState.animateScrollToItem(scrollIndex + 1)
        }
    }

    // Watch for extension episode numbers
    val preFetchedNumbers by viewModel.preFetchedEpisodeNumbers.collectAsState()
    LaunchedEffect(preFetchedNumbers, anime.id, isLoadingExtensionEpisodes) {
        if (isLoadingExtensionEpisodes) {
            val numbers = preFetchedNumbers[anime.id]
            if (numbers != null) {
                isLoadingExtensionEpisodes = false
                extensionEpisodesNumbers = numbers
                // A source no longer needs EVERY released episode of long-running
                // shows (AniList's count for airing series, e.g. One Piece's 1180,
                // exceeds what any source lists) — covering up to the next episode
                // to watch is enough.
                val needed = minOf(released, currentProgress + 1).coerceAtLeast(1)
                if (numbers.isEmpty() || numbers.size < needed) {
                    extensionError = context.getString(R.string.lists_source_not_found)
                    isExtensionReady = false
                    hasExtensionData = false
                } else {
                    extensionError = null
                    isExtensionReady = true
                    hasExtensionData = true
                }
            }
        }
    }

    // Re-fetch when user selects a specific extension
    LaunchedEffect(selectedExtensionPkg) {
        if (selectedExtensionPkg != null) {
            isLoadingExtensionEpisodes = true
            extensionError = null
            isExtensionReady = false
            hasExtensionData = false
            extensionEpisodesNumbers = emptySet()
            viewModel.preFetchExtensionEpisodes(anime, selectedExtensionPkg)
        } else {
            extensionEpisodesNumbers = emptySet()
            hasExtensionData = false
            isLoadingExtensionEpisodes = false
            extensionError = null
            isExtensionReady = false
        }
    }

    val statusBarsPadding = WindowInsets.statusBars.asPaddingValues()
    val navigationBarsPadding = WindowInsets.navigationBars.asPaddingValues()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnBackPress = true, dismissOnClickOutside = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, (slideOffset.value + dismissSlideOffset.value).roundToInt()) }
                .graphicsLayer {
                    this.alpha = alpha
                }
                .offset { IntOffset(0, offsetY.value.roundToInt()) }
                .background(if (isOled) Color.Black else MaterialTheme.colorScheme.background)
                .nestedScroll(nestedScrollConnection)
        ) {
            // Netflix-style hero with anime info — banner rendered exactly like the
            // detailed anime screen (no blur, 0.4 alpha dim, 200dp, plain Crop) so both
            // screens show the same height/zoom/position and brightness.
            val hasBanner = !anime.banner.isNullOrEmpty() || anime.cover.isNotEmpty()
            if (hasBanner) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = { scope.launch { handleDragEnd() } },
                                onVerticalDrag = { _, dragAmount ->
                                    scope.launch {
                                        val multiplier = 3.0f
                                        offsetY.snapTo((offsetY.value + (dragAmount * multiplier)).coerceAtLeast(0f))
                                    }
                                }
                            )
                        }
                ) {
                    AsyncImage(
                        model = anime.banner.takeIf { !it.isNullOrEmpty() } ?: anime.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = 0.4f }
                    )
                    // Top scrim for close-button legibility
                    Box(modifier = Modifier.fillMaxWidth().height(90.dp).align(Alignment.TopCenter).background(Brush.verticalGradient(colors = listOf(Color.Black.copy(alpha = 0.4f), Color.Transparent))))
                    // Bottom scrim for text legibility
                    Box(modifier = Modifier.fillMaxWidth().height(150.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(colors = listOf(Color.Transparent, if (isOled) Color.Black else MaterialTheme.colorScheme.background.copy(alpha = 0.85f)))))
                    Row(
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = 18.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        AsyncImage(
                            model = anime.cover,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.width(76.dp).height(106.dp).clip(Radius.posterShape)
                        )
                        Spacer(modifier = Modifier.width(Spacing.md))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = displayTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis, color = Color.White)
                            Spacer(modifier = Modifier.height(Spacing.xs))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Frosted scrim chips over the artwork — the same chip
                                // component the schedule cards use.
                                TenseiScrimChip(
                                    text = "$currentProgress / ${if (total > 0) total else "?"}",
                                    leadingIcon = Icons.Default.PlayCircle,
                                    color = Color.White
                                )
                                if (released > 0) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    TenseiScrimChip(
                                        text = if (released == 1) stringResource(R.string.lists_one_episode_aired) else stringResource(R.string.lists_episodes_aired, released),
                                        leadingIcon = Icons.Default.DateRange,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                    // Watch progress — same language as the chapter list header: a
                    // ring with the percentage docked top right, plus the linear
                    // bar along the banner's bottom edge. Airing shows have no
                    // final episode count yet (AniList leaves `episodes` null),
                    // so the ring measures against the episodes aired so far
                    // instead of never showing at all.
                    val progressTotal = if (total > 0) total else released
                    val heroProgress = if (progressTotal > 0) (currentProgress.toFloat() / progressTotal).coerceIn(0f, 1f) else 0f
                    if (progressTotal > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = statusBarsPadding.calculateTopPadding() + 12.dp, end = 16.dp)
                                .size(46.dp)
                                .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                                .padding(3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                progress = { heroProgress },
                                modifier = Modifier.size(40.dp),
                                strokeWidth = 3.dp,
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.25f)
                            )
                            Text(
                                text = "${(heroProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        }
                    }
                    // Watch progress bar along the bottom edge of the banner
                    LinearProgressIndicator(
                        progress = { heroProgress },
                        modifier = Modifier.fillMaxWidth().height(3.dp).align(Alignment.BottomCenter),
                        color = Color.White,
                        trackColor = Color.Transparent,
                        gapSize = 0.dp
                    )
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = statusBarsPadding.calculateTopPadding() + 12.dp, start = 16.dp)
                    .size(40.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    .zIndex(10f)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.lists_back), tint = Color.White, modifier = Modifier.size(24.dp))
            }

            Box(modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = statusBarsPadding.calculateTopPadding() + 12.dp)
                .width(36.dp).height(4.dp)
                .background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(2.dp)).zIndex(5f))

            // Scrollable content: chips + episodes in one LazyColumn
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(
                    top = (if (hasBanner) 184.dp + statusBarsPadding.calculateTopPadding() else statusBarsPadding.calculateTopPadding()),
                    bottom = navigationBarsPadding.calculateBottomPadding()
                ),
                state = listState
            ) {
                // Header section (scrolls away)
                item {
                    Column(modifier = Modifier.padding(horizontal = Spacing.md)) {
                        Spacer(modifier = Modifier.height(Spacing.md))
                        // Navigation actions — the Resume button sits on the same
                        // accent-tinted recipe as the chapter list's Continue chip,
                        // so the two "keep watching" affordances read as one feature.
                        val accent = highlightAccentColor()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val nextEp = currentProgress + 1
                            if (nextEp <= released) {
                                FilledTonalButton(
                                    onClick = { onEpisodeSelect(nextEp, null) },
                                    shape = Radius.controlShape,
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = accent.copy(alpha = 0.14f),
                                        contentColor = accent
                                    )
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                     Text(stringResource(R.string.lists_resume_ep, nextEp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            OutlinedButton(
                                onClick = { scope.launch { listState.animateScrollToItem(1) } },
                                shape = Radius.controlShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                 Text(stringResource(R.string.lists_ep_1), maxLines = 1)
                            }
                            if (released > 1) {
                                OutlinedButton(
                                    onClick = { scope.launch { listState.animateScrollToItem(released) } },
                                    shape = Radius.controlShape,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(stringResource(R.string.lists_latest), maxLines = 1)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(Spacing.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 1.dp)
                    }
                }

                // Episode cards
                if (displayEpisodes.isNotEmpty()) {
                    items(displayEpisodes.size) { index ->
                        val ep = displayEpisodes[index]
                        val episodeNum = ep.episode
                        val isWatched = episodeNum <= currentProgress
                        val isCurrent = episodeNum == currentProgress + 1
                        val hasAired = episodeNum <= airedFloor
                        RichTmdbEpisodeCard(
                            episodeNumber = episodeNum,
                            title = ep.title,
                            description = ep.description,
                            image = ep.image,
                            isWatched = isWatched,
                            isCurrent = isCurrent,
                            hasAired = hasAired,
                            isOled = isOled,
                            hideDescription = hideEpisodeDescriptions,
                            isSelected = selectedEpisode == episodeNum,
                            playbackPositions = playbackPositions,
                            playbackDurations = playbackDurations,
                            animeId = anime.id,
                            onSelect = { selectedEpisode = episodeNum },
                            onPlay = {
                                if (hasAired) {
                                    val title = if (ep.title.isNotEmpty() && !ep.title.startsWith("Episode", ignoreCase = true)) ep.title else "Episode $episodeNum"
                                    if (isMagnetActive && selectedMagnetAuthority != null) {
                                        viewModel.setStreamMethod("magnet")
                                        viewModel.setDefaultMagnetExtension(selectedMagnetAuthority!!)
                                    }
                                    if (isStreamActive && selectedStreamAuthority != null) {
                                        viewModel.setDefaultStreamExtension(selectedStreamAuthority!!)
                                    }
                                    onEpisodeSelect(episodeNum, title)
                                 } else {
                                     context.toast(context.getString(R.string.lists_episode_not_aired_yet))
                                 }
                             }
                         )
                     }
                 } else if (!isLoadingEpisodes) {
                     items(availableEpisodeNumbers.size) { index ->
                         val episodeNum = availableEpisodeNumbers[index]
                         val isWatched = episodeNum <= currentProgress
                         val isCurrent = episodeNum == currentProgress + 1
                         val hasAired = episodeNum <= airedFloor
                         SimpleRichEpisodeCard(
                             episodeNumber = episodeNum,
                             isWatched = isWatched,
                             isCurrent = isCurrent,
                             hasAired = hasAired,
                             isOled = isOled,
                             isSelected = selectedEpisode == episodeNum,
                             playbackPositions = playbackPositions,
                             playbackDurations = playbackDurations,
                             animeId = anime.id,
                             onSelect = { selectedEpisode = episodeNum },
                             onPlay = {
                                 if (hasAired) {
                                     if (isMagnetActive && selectedMagnetAuthority != null) {
                                         viewModel.setStreamMethod("magnet")
                                         viewModel.setDefaultMagnetExtension(selectedMagnetAuthority!!)
                                     }
                                     onEpisodeSelect(episodeNum, "Episode $episodeNum")
                                 } else {
                                     context.toast(context.getString(R.string.lists_episode_not_aired_yet))
                                 }
                             }
                         )
                     }
                 }

                // Anti-spoiler reveal: episodes beyond the next one to watch stay hidden
                // (their titles/thumbnails spoil future plot), so the list ends at the
                // current episode card. "All Episodes" expands the list for THIS VIEW
                // ONLY — pressing it never writes the "always show full episode list"
                // setting. The anti-spoiler cutoff returns every time the list opens;
                // only flipping the Settings toggle makes lists start fully expanded.
                if (!showAllEpisodes && effectiveEpisodeCount > currentProgress + 1) {
                    item {
                        // Tonal accent chip — the same "reveal" action language as the
                        // search screen's load-more chip. Expands the list for THIS VIEW
                        // ONLY; pressing it never writes the "always show full episode
                        // list" setting.
                        val accent = highlightAccentColor()
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = Radius.chipShape,
                                color = accent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                                onClick = { showAllEpisodes = true }
                            ) {
                                Text(
                                    text = stringResource(R.string.lists_all_episodes),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }

                // Loading and error states at the bottom
                if (isLoadingEpisodes) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if (!isLoadingEpisodes && isLoadingMagnetEpisodes) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.tertiary)
                                Spacer(modifier = Modifier.height(12.dp))
                                 Text(stringResource(R.string.lists_fetching_tensei_sources), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (magnetError != null) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("\u26A0", style = MaterialTheme.typography.headlineLarge)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(magnetError ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
                if (!isLoadingEpisodes && isLoadingExtensionEpisodes && selectedExtensionPkg != null) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.height(12.dp))
                                 Text(stringResource(R.string.lists_fetching_sources), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (extensionError != null && selectedExtensionPkg != null) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("\u26A0", style = MaterialTheme.typography.headlineLarge)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(extensionError ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(80.dp)) }
            }
        }
    }
}
