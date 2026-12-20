package com.blissless.tensei.ui.screens.manga

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.blissless.tensei.R
import com.blissless.tensei.data.models.MangaDetail
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.data.models.TagData
import com.blissless.tensei.ui.components.DetailRailSkeleton
import com.blissless.tensei.ui.components.DetailSpecGridSkeleton
import com.blissless.tensei.ui.components.DetailStatStripSkeleton
import com.blissless.tensei.ui.components.DetailTextCardSkeleton
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.components.TenseiSectionHeader
import com.blissless.tensei.ui.components.anilistAnnotated
import com.blissless.tensei.ui.screens.details.DetailBackdropHeight
import com.blissless.tensei.ui.screens.details.DetailContentTopPadding
import com.blissless.tensei.ui.screens.details.DetailGlassIconButton
import com.blissless.tensei.ui.screens.details.DetailLoadingPill
import com.blissless.tensei.ui.screens.details.DetailStat
import com.blissless.tensei.ui.screens.details.DetailStatStrip
import com.blissless.tensei.ui.screens.details.GenresCard
import com.blissless.tensei.ui.screens.details.SpecEntry
import com.blissless.tensei.ui.screens.details.SpecGrid
import com.blissless.tensei.ui.screens.details.SynopsisCard
import com.blissless.tensei.ui.screens.details.TagsCard
import com.blissless.tensei.ui.screens.details.detailBackdropScrim
import com.blissless.tensei.ui.screens.details.formatDate
import com.blissless.tensei.ui.theme.MangaStatusLabels
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.tenseiColors
import com.blissless.tensei.util.LocaleDate
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.favoritedMangaIds
import com.blissless.tensei.viewmodel.fetchKitsuRating
import com.blissless.tensei.viewmodel.kitsuRatingKey
import com.blissless.tensei.viewmodel.fetchMangaDetail
import com.blissless.tensei.viewmodel.isLoadingManga
import com.blissless.tensei.viewmodel.kitsuRatings
import com.blissless.tensei.viewmodel.malMangaFavorites
import com.blissless.tensei.viewmodel.mangaCompleted
import com.blissless.tensei.viewmodel.mangaCurrentlyReading
import com.blissless.tensei.viewmodel.mangaDetail
import com.blissless.tensei.viewmodel.mangaDetailSource
import com.blissless.tensei.viewmodel.mangaDropped
import com.blissless.tensei.viewmodel.mangaPaused
import com.blissless.tensei.viewmodel.mangaPlanningToRead
import com.blissless.tensei.viewmodel.mangaTotalChapters
import com.blissless.tensei.viewmodel.toggleMangaFavorite
import com.blissless.tensei.viewmodel.toggleOfflineFavorite
import com.blissless.tensei.viewmodel.updateMangaProgress
import com.blissless.tensei.viewmodel.updateMangaScore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun DetailedMangaScreen(
    manga: MangaMedia,
    viewModel: MainViewModel,
    isOled: Boolean = false,
    currentStatus: String? = null,
    currentProgress: Int? = null,
    isLoggedIn: Boolean = false,
    isFavorite: Boolean = false,
    preferEnglishTitles: Boolean = true,
    autoShowChapters: Boolean = false,
    onDismiss: () -> Unit,
    onNavigateBack: () -> Unit = onDismiss,
    onCloseAll: () -> Unit = onDismiss,
    onSwipeToClose: () -> Unit = {},
    stackDepth: Int = 1,
    onUpdateStatus: (String?, Int?) -> Unit = { _, _ -> },
    onUpdateProgress: (Int) -> Unit = {},
    onRemove: () -> Unit = {},
    onRelationClick: (com.blissless.tensei.data.models.MangaRelation) -> Unit = {},
    onCharacterClick: (Int) -> Unit = {},
    onStaffClick: (Int) -> Unit = {},
    onViewAllCharacters: () -> Unit = {},
    onViewAllStaff: () -> Unit = {},
    onViewAllRelations: () -> Unit = {},
    onViewAllRecommendations: () -> Unit = {},
    onStartReader: (chapterIndex: Int) -> Unit = {},
    navigateToMangaDetail: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    var showFullDescription by remember { mutableStateOf(false) }
    var showAllTags by remember { mutableStateOf(false) }
    DisposableEffect(manga.id) {
        onDispose {
        }
    }

    val loadedDetail by viewModel.mangaDetail.collectAsState()
    // Global detail/chapter state can briefly belong to the manga that was just dismissed.
    // Ignore it unless it was resolved for this manga, so opening manga B never renders A.
    val detail = loadedDetail?.takeIf { d ->
        d.id == manga.id || (manga.malId?.let { it > 0 && (d.id == it || d.malId == it) } == true)
    }
    val isLoading by viewModel.isLoadingManga.collectAsState()
    val favoritedMangaIds by viewModel.favoritedMangaIds.collectAsState()
    // MAL-local favorites — consulted when loginProvider == MAL so the heart reflects
    // locally-stored manga favorites even when AniList isn't the active provider. In
    // ANILIST / BOTH mode this set is typically a subset of favoritedMangaIds (the AniList
    // source of truth) so OR-ing them is safe and won't cause false positives.
    val malMangaFavoriteIds by viewModel.malMangaFavorites.collectAsState()
    // Reactive favorite state — true if the manga is favorited via EITHER provider's local
    // store. Overrides the static isFavorite parameter passed in from the call site.
    val isMangaFavorited = manga.id in favoritedMangaIds || manga.id in malMangaFavoriteIds
    var showRemoveFavoriteDialog by remember { mutableStateOf(false) }

    // Un-favouriting is destructive and trivially undoable only by re-tapping, so route it
    // through a confirmation. The actual toggle is deferred to the dialog's confirm action.
    val toggleFavorite: () -> Unit = {
        if (isLoggedIn) {
            viewModel.toggleMangaFavorite(manga.id)
        } else {
            viewModel.toggleOfflineFavorite(manga.id, manga.title, manga.cover, manga.banner, manga.year, manga.averageScore, titleEnglish = manga.titleEnglish)
        }
    }
    val onFavoriteClick: () -> Unit = {
        if (isMangaFavorited) showRemoveFavoriteDialog = true else toggleFavorite()
    }

    // Live status/progress from the local tracking lists so the status dialog and
    // status chip update immediately after a change (no need to reopen the screen).
    val currentlyReadingManga by viewModel.mangaCurrentlyReading.collectAsState()
    val planningToReadManga by viewModel.mangaPlanningToRead.collectAsState()
    val completedManga by viewModel.mangaCompleted.collectAsState()
    val pausedManga by viewModel.mangaPaused.collectAsState()
    val droppedManga by viewModel.mangaDropped.collectAsState()
    val liveTrack = (currentlyReadingManga + planningToReadManga + completedManga + pausedManga + droppedManga)
        .find { it.id == manga.id }
    val liveStatus = liveTrack?.listStatus
    val liveProgress = liveTrack?.progress ?: currentProgress ?: manga.progress

    var showStatusDialog by remember { mutableStateOf(false) }
    var showRatingSheet by remember { mutableStateOf(false) }
    var selectedTagForDescription by remember { mutableStateOf<TagData?>(null) }
    var fullscreenImageUrl by remember { mutableStateOf<String?>(null) }

    var autoOpenedChapters by remember { mutableStateOf(false) }
    if (autoShowChapters) {
        // The detail screen no longer preloads the chapter list (see the fetch
        // LaunchedEffect below), so the auto-open can't wait for chapters to
        // arrive — it starts the reader at once and lets the reader load the
        // list itself (initialChapterIndex = -1 opens the chapter list view).
        LaunchedEffect(manga.id) {
            if (!autoOpenedChapters) {
                autoOpenedChapters = true
                onStartReader(-1)
            }
        }
    }

    val slideOffset = remember { Animatable(1000f) }
    val dismissSlideOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(manga.id) {
        // Only the detail metadata is fetched here. The chapter list is deliberately
        // NOT loaded via the extension on open — that was a network round-trip whose
        // only purpose was the "N ch." count, and it made every detail open slow.
        // Like the anime detail screen (which shows "Ongoing" instead of fetching a
        // latest episode count), a RELEASING manga without an AniList chapter count
        // shows an "Ongoing" label. The reader loads the real chapter list on demand
        // the moment the user starts reading.
        viewModel.fetchMangaDetail(manga.id, manga.malId)
    }

    // NOTE: We intentionally do NOT call viewModel.clearMangaDetail() on dispose here.
    // When the user taps "Read Now", the detail screen closes (leaving composition) and
    // the reader opens. If we cleared manga detail/chapters here, the reader would lose
    // the already-loaded chapters and have to reload them (race condition with LaunchedEffect
    // key = manga.id, which won't re-fire). Instead, clearMangaDetail is called by
    // MainActivity when the reader is fully dismissed (onClose).

    // Auto-recovery: while the detail is showing MAL-fallback data (AniList down),
    // re-check AniList every 60s via fetchMangaDetail, which shows the loading skeleton
    // until AniList answers and swaps the detail back to the real AniList data.
    val mangaDetailSource by viewModel.mangaDetailSource.collectAsState()
    LaunchedEffect(manga.id, mangaDetailSource) {
        while (mangaDetailSource == "mal") {
            delay(30_000)
            viewModel.fetchMangaDetail(manga.id, manga.malId)
        }
    }

    LaunchedEffect(Unit) {
        slideOffset.animateTo(targetValue = 0f, animationSpec = tween(200, easing = LinearEasing))
    }

    fun dismissWithAnimation() {
        scope.launch {
            dismissSlideOffset.snapTo(0f)
            dismissSlideOffset.animateTo(targetValue = 1000f, animationSpec = tween(150, easing = LinearEasing))
            // Both callbacks pop the same nav entry in MangaNavHost — calling both here
            // popped two mangas at once and left stale state behind.
            onDismiss()
        }
    }

    // Swiping the sheet down closes the WHOLE chain of open manga details (the
    // same semantics as the anime detail overlay's swipe-to-close), while the
    // back button / back arrow below pops a single level.
    fun closeAllWithAnimation() {
        scope.launch {
            dismissSlideOffset.snapTo(0f)
            dismissSlideOffset.animateTo(targetValue = 1000f, animationSpec = tween(150, easing = LinearEasing))
            onSwipeToClose()
        }
    }

    // Handle system back button — dismiss the detail screen. Back navigation is
    // owned HERE: leaving the dialog's own dismissOnBackPress enabled as well made
    // both handlers fire for a single press, popping two manga levels at once
    // (see the reader dialog for the same fix).
    BackHandler { dismissWithAnimation() }

    val alpha by animateFloatAsState(
        targetValue = if (slideOffset.value > 0 || dismissSlideOffset.value > 0) 0f else 1f,
        animationSpec = tween(durationMillis = 200, easing = LinearEasing), label = "alpha"
    )

    // Blank listStatus (default) means the user has no status — normalize to null so the
    // "Add to List" section doesn't show a stale chip or "0 / x" progress.
    val statusToCheck = (liveStatus ?: currentStatus ?: manga.listStatus).takeIf { it.isNotBlank() }
    val statusProgress = liveProgress
    val liveScore = (liveTrack?.userScore ?: manga.userScore)?.takeIf { it > 0 }
    // The detail screen no longer loads the extension chapter list, so the header's
    // displayed count comes from the fetched detail alone (see resolvedChapterCount).
    // This flow is only non-zero while the READER (composed on top) has loaded chapters
    // for this manga — and stays set right after it closes — so it feeds only the
    // tracking denominator (status card progress + status dialog), never the header.
    val extensionTotalChapters by viewModel.mangaTotalChapters.collectAsState()
    val totalCh = if (extensionTotalChapters > 0) extensionTotalChapters else manga.totalChapters

    val displayData = detail ?: manga.asDetail()

    // Single source of truth for the displayed chapter count so the header ("N ch." /
    // "Ongoing") and the Information card's "Chapters" cell can never disagree. With the
    // extension preload removed, this is the AniList detail count — a RELEASING manga
    // without one shows "Ongoing" in the header instead (see MangaDetailHeaderItem).
    // The reader's extension count is deliberately NOT consulted: it stays non-zero
    // after "Read Now" closed the reader (only MainActivity's clearMangaDetail resets
    // it), and letting it through swapped that "Ongoing" label for the extension's
    // latest count the moment the user returned from reading. The extension count still
    // drives the tracking denominator (totalCh) below.
    val resolvedChapterCount = displayData.chapters.takeIf { it > 0 }

    // Kitsu rating for the Information section's score stats: looked up once per manga id
    // (AniList id -> Kitsu averageRating via the mappings endpoint). Missing entries stay null.
    viewModel.fetchKitsuRating(manga.id, mediaType = "manga")
    val kitsuRatings by viewModel.kitsuRatings.collectAsState()
    val kitsuScore = kitsuRatings[kitsuRatingKey(manga.id, "manga")]

    val statusDisplay = when (displayData.status) {
        "RELEASING" -> stringResource(R.string.manga_detail_status_publishing)
        "FINISHED" -> stringResource(R.string.manga_detail_status_finished)
        "NOT_YET_RELEASED" -> stringResource(R.string.manga_detail_status_not_yet_published)
        "CANCELLED" -> stringResource(R.string.manga_detail_status_cancelled)
        "HIATUS" -> stringResource(R.string.manga_detail_status_hiatus)
        else -> displayData.status ?: stringResource(R.string.manga_detail_unknown)
    }

    // The Information card's Status cell shows the user's tracking status, not the series
    // publication status (that one already has the header badge). Driven by the live tracking
    // state so it updates the instant the status dialog saves.
    val userStatusDisplay = statusToCheck?.let { MangaStatusLabels[it] ?: it }

    val formatDisplay = when (displayData.format) {
        "MANGA" -> stringResource(R.string.manga_detail_format_manga)
        "NOVEL" -> stringResource(R.string.manga_detail_format_light_novel)
        "ONE_SHOT" -> stringResource(R.string.manga_detail_format_one_shot)
        "DOUJIN" -> stringResource(R.string.manga_detail_format_doujin)
        "MANHWA" -> stringResource(R.string.manga_detail_format_manhwa)
        "MANHUA" -> stringResource(R.string.manga_detail_format_manhua)
        "OEL" -> stringResource(R.string.manga_detail_format_oel_manga)
        else -> displayData.format ?: stringResource(R.string.manga_detail_unknown)
    }

    val windowInfo = LocalWindowInfo.current
    val screenHeightPx = windowInfo.containerSize.height.toFloat()
    val dismissThreshold = screenHeightPx / 3f
    val offsetY = remember { Animatable(0f) }

    val lazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = 0,
        initialFirstVisibleItemScrollOffset = 0
    )

    var isAtTop by remember { mutableStateOf(true) }

    LaunchedEffect(lazyListState) {
        snapshotFlow { lazyListState.firstVisibleItemIndex to lazyListState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                isAtTop = index == 0 && offset == 0
            }
    }

    // Shared drag-to-dismiss behavior — see ui/components/SheetDismissGestures.kt
    val nestedScrollConnection = com.blissless.tensei.ui.components.rememberSheetDismissScrollConnection(
        offsetY = offsetY,
        isAtTop = { isAtTop },
        dismissThreshold = dismissThreshold,
        onDismiss = { closeAllWithAnimation() },
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnBackPress = false, dismissOnClickOutside = false)
        ) {
            val pageBackground = if (isOled) Color.Black else MaterialTheme.colorScheme.background
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(0, (slideOffset.value + dismissSlideOffset.value).roundToInt()) }
                    .graphicsLayer { this.alpha = alpha }
                    .offset { IntOffset(0, offsetY.value.roundToInt()) }
                    .background(pageBackground)
                    .nestedScroll(nestedScrollConnection)
                    // Release-settle: a low-velocity release never produces a fling, so onPreFling
                    // is never invoked and the sheet would stay stuck half-translated; and a fling
                    // dismissal can be interrupted mid-animation, leaving the sheet faded but open.
                    // On pointer-up, wait for any fling handling to start, then settle the sheet:
                    // finish a stalled dismissal, dismiss past the threshold, or spring back.
                    .pointerInput(dismissThreshold) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var anyPressed = true
                            while (anyPressed) {
                                val event = awaitPointerEvent()
                                anyPressed = event.changes.any { it.pressed }
                            }
                            // Defer the settle check to the composition scope: the gesture scope is
                            // a restricted coroutine scope (can't delay() from inside it), and this
                            // gives any fling-handling a moment to win first.
                            scope.launch {
                                delay(120)
                                if (offsetY.isRunning || dismissSlideOffset.isRunning) return@launch
                                if (dismissSlideOffset.value > 0f || offsetY.value > dismissThreshold) {
                                    // A fling dismissal started but stalled, or the sheet is past the
                                    // dismiss threshold — close it so it never stays stuck half-open.
                                    closeAllWithAnimation()
                                } else if (offsetY.value > 0f) {
                                    offsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                }
                            }
                        }
                    }
            ) {
                // Full-bleed cinematic backdrop — the banner (or cover) at full colour with a
                // scrim that melts into the page background. Tapping it still opens the
                // fullscreen viewer.
                if (!displayData.banner.isNullOrEmpty() || displayData.cover.isNotEmpty()) {
                val bannerImage = displayData.banner ?: displayData.cover
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(DetailBackdropHeight)
                        .clickable { fullscreenImageUrl = bannerImage }
                ) {
                    TenseiImage(
                        model = bannerImage,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(detailBackdropScrim(pageBackground))
                    )
                }
            }

            DetailGlassIconButton(
                icon = Icons.Default.Share,
                contentDescription = stringResource(R.string.manga_detail_share),
                onClick = {
                    val shareText = buildString {
                        append(displayData.title)
                        append("\n\n")
                        append("https://anilist.co/manga/${displayData.id}")
                    }
                    val sendIntent = Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(Intent.EXTRA_TEXT, shareText)
                        type = "text/plain"
                    }
                    context.startActivity(Intent.createChooser(sendIntent, null))
                },
                modifier = Modifier
                    .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp, end = Spacing.lg)
                    .align(Alignment.TopEnd)
                    .zIndex(10f),
            )

            DetailGlassIconButton(
                icon = if (stackDepth > 2) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = if (stackDepth > 2) stringResource(R.string.manga_detail_close) else stringResource(R.string.common_back),
                onClick = { if (stackDepth > 2) onCloseAll() else dismissWithAnimation() },
                modifier = Modifier
                    .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp, start = Spacing.lg)
                    .align(Alignment.TopStart)
                    .zIndex(10f),
            )

            if (isLoading) {
                DetailLoadingPill(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 60.dp)
                        .zIndex(10f),
                )
            }

            val statusBarsPadding = WindowInsets.statusBars.asPaddingValues()
            val navigationBarsPadding = WindowInsets.navigationBars.asPaddingValues()
            // Rail entrance progress: follows the sheet's slide-in animation, so cards
            // stagger in as the page settles.
            val railIntro = ((1000f - slideOffset.value) / 1000f).coerceIn(0f, 1f)

            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = DetailContentTopPadding + statusBarsPadding.calculateTopPadding(),
                    bottom = 32.dp + navigationBarsPadding.calculateBottomPadding()
                )
            ) {
                // Cover + Title section
item {
                MangaDetailHeaderItem(
                    displayData = displayData,
                    formatDisplay = formatDisplay,
                    statusDisplay = statusDisplay,
                    isLoading = isLoading,
                    resolvedChapterCount = resolvedChapterCount,
                    isMalDetail = mangaDetailSource == "mal",
                    onShowFullscreenImage = { fullscreenImageUrl = it },
                )
            }

                // Read Now button (replaces WatchNowButton)
item {
                MangaDetailProgressItem(
                    onStartReader = onStartReader,
                    liveProgress = liveProgress,
                )
            }

                // Status Card (Add to List / Change + Favorite)
item {
                MangaDetailStatusItem(
                    isMangaFavorited = isMangaFavorited,
                    liveScore = liveScore,
                    onFavoriteClick = onFavoriteClick,
                    statusProgress = statusProgress,
                    statusToCheck = statusToCheck,
                    totalCh = totalCh,
                    seriesStatus = displayData.status,
                    onShowStatusDialogChange = { showStatusDialog = it },
                    onShowRatingSheetChange = { showRatingSheet = it },
                )
            }

                // Info Card (manga specs)
                item {
                    MangaInfoCard(
                        displayData = displayData,
                        userStatusDisplay = userStatusDisplay,
                        chaptersCount = resolvedChapterCount,
                        isLoading = isLoading,
                        kitsuScore = kitsuScore,
                        isMalDetail = mangaDetailSource == "mal",
                    )
                }

                // Genres
                if (displayData.genres.isNotEmpty()) {
                    item {
                        GenresCard(genres = displayData.genres)
                    }
                } else if (isLoading) {
                    item {
                        Spacer(modifier = Modifier.height(Spacing.section))
                        DetailTextCardSkeleton(headerWidthFraction = 0.35f, bodyLines = 1)
                    }
                }

                // Tags
                if (displayData.tags.isNotEmpty()) {
                    item {
                        TagsCard(
                            tags = displayData.tags,
                            showAllTags = showAllTags,
                            onTagClick = { selectedTagForDescription = it },
                            onToggleShowAll = { showAllTags = !showAllTags },
                        )
                    }
                } else if (isLoading) {
                    item {
                        Spacer(modifier = Modifier.height(Spacing.section))
                        DetailTextCardSkeleton(headerWidthFraction = 0.5f, bodyLines = 2)
                    }
                }

                // Synopsis
                if (!displayData.description.isNullOrEmpty()) {
                    item {
                        SynopsisCard(
                            description = displayData.description,
                            showFullDescription = showFullDescription,
                            onToggleShowFull = { showFullDescription = !showFullDescription },
                        )
                    }
                } else if (isLoading) {
                    item {
                        Spacer(modifier = Modifier.height(Spacing.section))
                        DetailTextCardSkeleton(bodyLines = 4)
                    }
                }

                // Relations
                val relations = displayData.relations
                if (relations.isNotEmpty()) {
item {
                MangaDetailRelationsItem(
                    onRelationClick = onRelationClick,
                    onViewAllRelations = onViewAllRelations,
                    preferEnglishTitles = preferEnglishTitles,
                    relations = relations,
                )
            }
                } else if (isLoading) {
                    item {
                        Spacer(modifier = Modifier.height(Spacing.section))
                        DetailRailSkeleton(itemCount = 5, itemWidth = 116.dp)
                    }
                }

                // Recommendations
                val recommendations = displayData.recommendations
                if (recommendations.isNotEmpty()) {
item {
                MangaDetailRecommendationsItem(
                    onViewAllRecommendations = onViewAllRecommendations,
                    navigateToMangaDetail = navigateToMangaDetail,
                    preferEnglishTitles = preferEnglishTitles,
                    recommendations = recommendations,
                    intro = railIntro,
                )
            }
                } else if (isLoading) {
                    item {
                        Spacer(modifier = Modifier.height(Spacing.section))
                        DetailRailSkeleton(itemCount = 5, itemWidth = 116.dp)
                    }
                }

                // Characters
                val characters = displayData.characters?.nodes
                if (!characters.isNullOrEmpty()) {
item {
                MangaDetailCharactersItem(
                    onCharacterClick = onCharacterClick,
                    onViewAllCharacters = onViewAllCharacters,
                    characters = characters,
                    intro = railIntro,
                    totalCount = displayData.characters?.pageInfo?.total,
                )
            }
                } else if (isLoading) {
                    item {
                        Spacer(modifier = Modifier.height(Spacing.section))
                        DetailRailSkeleton(itemCount = 6, itemWidth = 88.dp, posterAspectRatio = 1f)
                    }
                }

                // Staff
                val staff = displayData.staff?.edges
                if (!staff.isNullOrEmpty()) {
item {
                MangaDetailStaffItem(
                    onStaffClick = onStaffClick,
                    onViewAllStaff = onViewAllStaff,
                    staff = staff,
                    intro = railIntro,
                    totalCount = displayData.staff?.pageInfo?.total,
                )
            }
                } else if (isLoading) {
                    item {
                        Spacer(modifier = Modifier.height(Spacing.section))
                        DetailRailSkeleton(itemCount = 6, itemWidth = 88.dp, posterAspectRatio = 1f)
                    }
                }

                // Rankings
                val rankings = displayData.rankings
                if (rankings.isNotEmpty()) {
item {
                MangaDetailRankingsItem(
                    rankings = rankings,
                )
            }
                } else if (isLoading) {
                    item {
                        Spacer(modifier = Modifier.height(Spacing.section))
                        DetailTextCardSkeleton(headerWidthFraction = 0.4f, bodyLines = 4)
                    }
                }

                // Synonyms
                item { Spacer(modifier = Modifier.height(80.dp)) }
            }
        }
    }

    if (selectedTagForDescription != null) {
        val tag: TagData = selectedTagForDescription!!
        ModalBottomSheet(
            onDismissRequest = { selectedTagForDescription = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 40.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(tag.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
                tag.rank?.let { rank ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(stringResource(R.string.manga_detail_rank_percent, rank), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                Spacer(modifier = Modifier.height(16.dp))
                val description = tag.description ?: stringResource(R.string.manga_detail_no_description)
                Text(anilistAnnotated(description, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.primary), style = MaterialTheme.typography.bodyMedium, lineHeight = 24.sp)
            }
        }
    }

    if (fullscreenImageUrl != null) {
        Dialog(onDismissRequest = { fullscreenImageUrl = null }) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { fullscreenImageUrl = null } })
                TenseiImage(model = fullscreenImageUrl, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(16.dp))
            }
        }
    }

    if (showStatusDialog) {
        MangaStatusDialog(
            title = manga.title,
            titleEnglish = manga.titleEnglish,
            preferEnglishTitles = preferEnglishTitles,
            coverUrl = manga.cover,
            currentStatus = statusToCheck,
            currentProgress = statusProgress,
            totalChapters = totalCh,
            isOled = isOled,
            onUpdate = { status, progress ->
                onUpdateStatus(status, progress)
                if (progress != null) {
                    onUpdateProgress(progress)
                    viewModel.updateMangaProgress(manga.id, progress.toFloat())
                }
                showStatusDialog = false
            },
            onRemove = {
                onRemove()
                showStatusDialog = false
            },
            onDismiss = { showStatusDialog = false }
        )
    }

    if (showRemoveFavoriteDialog) {
        val removeFavoriteTitle = if (preferEnglishTitles && !manga.titleEnglish.isNullOrEmpty()) manga.titleEnglish else manga.title
        AlertDialog(
            onDismissRequest = { showRemoveFavoriteDialog = false },
            title = { Text(stringResource(R.string.manga_detail_remove_favorite_title)) },
            text = { Text(stringResource(R.string.manga_detail_remove_favorite_message, removeFavoriteTitle)) },
            confirmButton = {
                TextButton(onClick = {
                    showRemoveFavoriteDialog = false
                    toggleFavorite()
                }) { Text(stringResource(R.string.manga_detail_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveFavoriteDialog = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    if (showRatingSheet) {
        MangaRatingSheet(
            title = if (preferEnglishTitles && !manga.titleEnglish.isNullOrEmpty()) manga.titleEnglish else manga.title,
            coverUrl = manga.cover,
            currentScore = liveScore,
            isOled = isOled,
            onDismiss = { showRatingSheet = false },
            onScoreSaved = { score ->
                if (score != null) {
                    viewModel.updateMangaScore(manga.id, score, malId = manga.malId)
                }
                showRatingSheet = false
            }
        )
    }
}

@Composable
private fun MangaInfoCard(
    displayData: MangaDetail,
    userStatusDisplay: String?,
    chaptersCount: Int?,
    isLoading: Boolean = false,
    kitsuScore: Int? = null,
    isMalDetail: Boolean = false,
) {
    val locale = LocaleDate.localeOf(LocalContext.current)
    val popularityLabel = stringResource(R.string.manga_detail_popularity)
    val favoritesLabel = stringResource(R.string.manga_detail_favorites)
    val volumesLabel = stringResource(R.string.manga_detail_volumes)
    val formatLabel = stringResource(R.string.manga_detail_format)
    val statusLabel = stringResource(R.string.manga_detail_status)
    val sourceLabel = stringResource(R.string.manga_detail_source)
    val authorLabel = stringResource(R.string.manga_detail_author)
    val chaptersLabel = stringResource(R.string.manga_detail_chapters)
    val startedLabel = stringResource(R.string.manga_detail_started)
    val endedLabel = stringResource(R.string.manga_detail_ended)

    Spacer(Modifier.height(Spacing.section))
    TenseiSectionHeader(
        title = stringResource(R.string.manga_detail_information),
        subtitle = stringResource(R.string.manga_detail_overview_details),
    )
    Spacer(Modifier.height(Spacing.md))

    // Stat strip: Popularity / AniList + Kitsu scores / Favorites
    val heroStats = buildList {
        displayData.popularity?.takeIf { it > 0 }?.let {
            add(
                DetailStat(
                    value = formatNumber(it),
                    label = popularityLabel,
                    accent = MaterialTheme.colorScheme.primary,
                )
            )
        }
        displayData.averageScore?.takeIf { it > 0 }?.let {
            add(
                DetailStat(
                    value = String.format(Locale.US, "%.1f", it / 10.0),
                    // Brand label, like the header chip — AniList unless the MAL
                    // fallback serves the page, then MAL. Kitsu follows in its own
                    // stat below.
                    label = if (isMalDetail) "MAL" else "AniList",
                    accent = tenseiColors.rating,
                    icon = Icons.Default.Star,
                )
            )
        }
        kitsuScore?.let { kitsu ->
            add(
                DetailStat(
                    value = String.format(Locale.US, "%.1f", kitsu / 10.0),
                    label = "Kitsu",
                    accent = tenseiColors.rating,
                    icon = Icons.Default.Star,
                )
            )
        }
        displayData.favourites?.takeIf { it > 0 }?.let {
            add(
                DetailStat(
                    value = formatNumber(it),
                    label = favoritesLabel,
                    accent = tenseiColors.favorite,
                    icon = Icons.Default.Favorite,
                )
            )
        }
    }

    if (heroStats.isNotEmpty()) {
        DetailStatStrip(stats = heroStats, modifier = Modifier.padding(horizontal = Spacing.gutter))
    }
    if (heroStats.isEmpty() && isLoading) {
        DetailStatStripSkeleton()
    }
    if (heroStats.isNotEmpty() || (heroStats.isEmpty() && isLoading)) {
        Spacer(Modifier.height(Spacing.md))
    }

    // Bento spec grid
    val specs = buildList {
        displayData.format?.let {
            add(SpecEntry(label = formatLabel, value = it.replace("_", " ").lowercase().replaceFirstChar { c -> c.uppercase() }, icon = Icons.Default.Category))
        }
        userStatusDisplay?.let {
            add(SpecEntry(label = statusLabel, value = it, icon = Icons.Default.PlayArrow))
        }
        displayData.source?.let {
            add(SpecEntry(label = sourceLabel, value = it.replace("_", " ").lowercase().replaceFirstChar { c -> c.uppercase() }, icon = Icons.Default.Description))
        }
        displayData.authorNames()?.let {
            // Authors get a full row — author lists are long and get
            // squeezed into a truncated half-width cell otherwise.
            add(SpecEntry(label = authorLabel, value = it, icon = Icons.Default.Person, fullSpan = true))
        }
        if (chaptersCount != null) {
            add(SpecEntry(label = chaptersLabel, value = chaptersCount.toString()))
        } else if (displayData.status == "RELEASING") {
            // Mirrors the header: a releasing manga with no AniList chapter count
            // gets the "Ongoing" label instead of a number.
            add(SpecEntry(label = chaptersLabel, value = stringResource(R.string.home_ongoing)))
        }
        displayData.volumes?.let {
            add(SpecEntry(label = volumesLabel, value = it.toString()))
        }
        val startedDate = displayData.startDate
        if (startedDate != null) {
            add(SpecEntry(label = startedLabel, value = formatDate(startedDate, locale)))
        } else displayData.year?.let {
            add(SpecEntry(label = startedLabel, value = it.toString()))
        }
        if (displayData.status != "RELEASING" && displayData.status != "NOT_YET_RELEASED") {
            val endedDate = displayData.endDate
            if (endedDate != null) {
                add(SpecEntry(label = endedLabel, value = formatDate(endedDate, locale)))
            } else displayData.endYear?.let {
                add(SpecEntry(label = endedLabel, value = it.toString()))
            }
        }
    }

    if (specs.isEmpty() && isLoading) {
        DetailSpecGridSkeleton()
    } else {
        SpecGrid(specs = specs, modifier = Modifier.padding(horizontal = Spacing.gutter))
    }
}

@Composable
private fun formatNumber(n: Int): String = when {
    n >= 1_000_000 -> "${n / 1_000_000}M"
    n >= 1_000 -> "${n / 1_000}K"
    else -> n.toString()
}

private fun MangaMedia.asDetail(): MangaDetail = MangaDetail(
    id = id,
    title = title,
    titleEnglish = titleEnglish,
    cover = cover,
    banner = banner,
    chapters = totalChapters,
    volumes = totalVolumes,
    status = status,
    averageScore = averageScore,
    genres = genres,
    year = year,
    format = format,
    siteUrl = siteUrl,
    malId = malId
)

private fun MangaDetail.authorNames(): String? {
    val edges = staff?.edges ?: return null
    val preferred = edges.filter {
        it.role?.contains("Story", ignoreCase = true) == true ||
            it.role?.contains("Art", ignoreCase = true) == true
    }
    val chosen = if (preferred.isNotEmpty()) preferred else edges
    val names = chosen.mapNotNull { it.node?.name?.full }.distinct()
    return if (names.isEmpty()) null else names.take(3).joinToString(", ")
}
