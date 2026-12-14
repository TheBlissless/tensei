package com.blissless.tensei.ui.screens.manga

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.Surface
import android.view.View
import android.view.Window
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.R
import com.blissless.tensei.data.models.MangaChapter
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.data.models.countDistinctChapters
import com.blissless.tensei.viewmodel.clearMangaChapterImagesCache
import com.blissless.tensei.viewmodel.cancelChapterImageLoad
import com.blissless.tensei.viewmodel.cancelMangaChapterLoad
import com.blissless.tensei.viewmodel.fetchMangaDetail
import com.blissless.tensei.viewmodel.flushMangaSync
import com.blissless.tensei.viewmodel.hasLoadedMangaChapters
import com.blissless.tensei.viewmodel.isLoadingMangaChapters
import com.blissless.tensei.viewmodel.isMangaChaptersLoadCancelled
import com.blissless.tensei.viewmodel.loadChapterImages
import com.blissless.tensei.viewmodel.loadMangaChapters
import com.blissless.tensei.viewmodel.mangaChapterImages
import com.blissless.tensei.viewmodel.mangaChapterImagesError
import com.blissless.tensei.viewmodel.mangaImageHeaders
import com.blissless.tensei.viewmodel.mangaChapters
import com.blissless.tensei.viewmodel.mangaChaptersOwnerId
import com.blissless.tensei.viewmodel.mangaTrackManager
import com.blissless.tensei.viewmodel.onMangaScrollProgress
import com.blissless.tensei.viewmodel.prefetchMangaChapterImages
import com.blissless.tensei.viewmodel.refreshMangaTracking
import com.blissless.tensei.viewmodel.selectedExtensionAuthority
import com.blissless.tensei.viewmodel.mangaSourceMethod
import com.blissless.tensei.viewmodel.defaultExternalMangaExtension
import com.blissless.tensei.viewmodel.setMangaAutoAdvance
import com.blissless.tensei.viewmodel.setMangaFullscreen
import com.blissless.tensei.viewmodel.setMangaPageIndicator
import com.blissless.tensei.viewmodel.setMangaReaderMode
import com.blissless.tensei.viewmodel.setMangaLockRotation
import com.blissless.tensei.viewmodel.updateMangaChapterPages
import com.blissless.tensei.viewmodel.updateMangaScrollProgress
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import okhttp3.Headers


@Composable
fun MangaReaderScreen(
    manga: MangaMedia,
    initialChapterIndex: Int,
    viewModel: MainViewModel,
    isOled: Boolean,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val view = LocalView.current
    DisposableEffect(Unit) {
        onDispose {
            applyReaderRotationLock(activity, false)
            applyReaderFullscreen(view, false)
            viewModel.clearMangaChapterImagesCache()
            viewModel.flushMangaSync()
            viewModel.refreshMangaTracking()
            com.blissless.tensei.discord.DiscordRichPresence.clearPresence()
        }
    }
    val allChapters by viewModel.mangaChapters.collectAsState()
    val chaptersOwnerId by viewModel.mangaChaptersOwnerId.collectAsState()
    val chapters = allChapters.takeIf { chaptersOwnerId == manga.id }.orEmpty()
    val chapterImages by viewModel.mangaChapterImages.collectAsState()
    val chapterImagesError by viewModel.mangaChapterImagesError.collectAsState()
    val chapterImageHeaders by viewModel.mangaImageHeaders.collectAsState()
    val loginProvider by viewModel.loginProvider.collectAsState(
        initial = com.blissless.tensei.mal.LoginProvider.NONE
    )
    val discordImage = manga.cover.takeIf { it.isNotBlank() }
    val discordUrl = when (loginProvider) {
        com.blissless.tensei.mal.LoginProvider.MAL ->
            manga.malId?.let { "https://myanimelist.net/manga/$it" }
        com.blissless.tensei.mal.LoginProvider.ANILIST,
        com.blissless.tensei.mal.LoginProvider.BOTH ->
            manga.siteUrl?.takeIf { it.isNotBlank() } ?: "https://anilist.co/manga/${manga.id}"
        else -> null
    }
    val discordAnilistUrl = manga.siteUrl?.takeIf { it.isNotBlank() } ?: "https://anilist.co/manga/${manga.id}"
    val discordMalUrl = manga.malId?.let { "https://myanimelist.net/manga/$it" }
        ?: runCatching { "https://myanimelist.net/manga.php?q=" + java.net.URLEncoder.encode(manga.title, "UTF-8") }.getOrNull()
    var currentChapterIndex by remember { mutableIntStateOf(initialChapterIndex.coerceAtLeast(0)) }
    var readerMode by remember { mutableStateOf(
        when (viewModel.mangaReaderMode.value) {
            "left_to_right" -> ReaderMode.LEFT_TO_RIGHT
            "right_to_left" -> ReaderMode.RIGHT_TO_LEFT
            else -> ReaderMode.VERTICAL_SCROLL
        }
    ) }
    var showControls by remember { mutableStateOf(false) }
    var showChapterList by remember { mutableStateOf(initialChapterIndex < 0) }
    var scrollProgress by remember { mutableFloatStateOf(0f) }
    var currentPageIndex by remember { mutableIntStateOf(0) }
    // The page the CURRENT pager is heading to (targetPage from Compose Pager,
    // or best-overlap index for vertical scroll). Used for page memory so a
    // chapter switch that happens mid-animation still saves the intended page
    // (e.g. tap back from 25 to 24, switch immediately — saves 24, not 25).
    var latestTargetPage by remember { mutableIntStateOf(0) }
    var chapterPageMemory by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var pendingStartPage by remember { mutableIntStateOf(-1) }
    var openReaderSheet by remember { mutableStateOf<ReaderSheet?>(null) }
    var jumpRequestId by remember { mutableIntStateOf(0) }
    var jumpPageIndex by remember { mutableIntStateOf(-1) }
    var showNextChapterButton by remember { mutableStateOf(false) }
    // Auto-retry the image load ONCE per chapter on failure. Retry on first
    // failure succeeds on-device (transient cold-start failure); this makes
    // that invisible to the user instead of showing the error view.
    var autoRetriedChapterId by remember { mutableStateOf<String?>(null) }
    // Auto-retry attempt counter. Reset per chapter in selectChapter, incremented
    // by each failure, capped at 3. Progressive delays give the extension time to
    // cold-start before giving up.
    var autoRetryAttempt by remember { mutableIntStateOf(0) }
    // True while the auto-retry is running. Suppresses the error view during
    // the 400 ms delay + retry so the user never sees a flash. Cleared when
    // the load resolves (success OR failure) in the chapterImages effect.
    var autoRetryInProgress by remember { mutableStateOf(false) }
    var cachedNextChapterForButton by remember { mutableStateOf<MangaChapter?>(null) }
    LaunchedEffect(showNextChapterButton, currentChapterIndex) {
        if (showNextChapterButton) {
            cachedNextChapterForButton = chapters.getOrNull(currentChapterIndex + 1)
        }
    }
    var suppressResumeRestore by remember { mutableStateOf(false) }
    var pendingResumeProgress by remember { mutableFloatStateOf(-1f) }
    var pendingChapterLoad by remember { mutableStateOf(false) }
    var pendingChapterIndex by remember { mutableIntStateOf(-1) }
    var displayedImages by remember { mutableStateOf<List<String>?>(null) }
    var displayedImagesError by remember { mutableStateOf<String?>(null) }
    var displayedChapterIndex by remember { mutableIntStateOf(-1) }
    var cancelledChapterId by remember { mutableStateOf<String?>(null) }
    val readIndices = remember(chapters, manga.progress, manga.id) {
        val readUpTo = maxOf(
            viewModel.mangaTrackManager?.getTrack(manga.id)?.progress ?: 0f,
            manga.progress.toFloat()
        )
        mutableStateOf(
            chapters.mapIndexedNotNull { index, ch ->
                if (ch.chapterNumber > 0f && ch.chapterNumber <= readUpTo) index else null
            }.toSet()
        )
    }
    val scope = rememberCoroutineScope()

    val currentChapter = chapters.getOrNull(currentChapterIndex)
    val isFirstChapter = currentChapterIndex == 0
    val isLastChapter = currentChapterIndex >= chapters.lastIndex

    val latestScrollProgress by rememberUpdatedState(scrollProgress)
    val latestChapter by rememberUpdatedState(currentChapter)
    DisposableEffect(manga.id) {
        onDispose {
            val chapter = latestChapter
            if (chapter != null && latestScrollProgress > 0f) {
                viewModel.updateMangaScrollProgress(
                    mangaId = manga.id,
                    scrollProgress = latestScrollProgress,
                    mangaTitle = manga.title,
                    mangaCover = manga.cover,
                    chapter = chapter,
                    force = true,
                )
            }
        }
    }
    val scrollChapterIndex = remember(chapters, manga.scrollChapterId) {
        if (manga.scrollChapterId != null) chapters.indexOfFirst { it.chapterId == manga.scrollChapterId } else -1
    }
    var entryRedirectDone by remember { mutableStateOf(initialChapterIndex < 0) }
    LaunchedEffect(chapters, scrollChapterIndex, showChapterList) {
        if (entryRedirectDone || showChapterList || chapters.isEmpty()) return@LaunchedEffect
        entryRedirectDone = true
        if (scrollChapterIndex >= 0 && currentChapterIndex != scrollChapterIndex) {
            currentChapterIndex = scrollChapterIndex
            currentPageIndex = 0
            scrollProgress = 0f
            pendingResumeProgress = manga.scrollProgress
            suppressResumeRestore = false
            pendingChapterLoad = false
            pendingChapterIndex = -1
        }
    }
    val useDataSaver = viewModel.mangaDataSaver.value
    val isLoadingChapters by viewModel.isLoadingMangaChapters.collectAsState()
    val hasLoadedChapters by viewModel.hasLoadedMangaChapters.collectAsState()
    val isChapterLoadCancelled by viewModel.isMangaChaptersLoadCancelled.collectAsState()
    val selectedExtension by viewModel.selectedExtensionAuthority.collectAsState()
    val mangaSourceMethod by viewModel.mangaSourceMethod.collectAsState()
    val defaultExternalMangaExtension by viewModel.defaultExternalMangaExtension.collectAsState()
    val hasMangaSource = selectedExtension != null ||
            (mangaSourceMethod == "external" && !defaultExternalMangaExtension.isNullOrBlank())
    val showPageIndicator by viewModel.mangaPageIndicator.collectAsState()
    val syncThreshold by viewModel.mangaSyncThreshold.collectAsState()
    val lockRotation by viewModel.mangaLockRotation.collectAsState()
    val fullscreen by viewModel.mangaFullscreen.collectAsState()
    val nextChapterButton by viewModel.mangaAutoAdvance.collectAsState()

    LaunchedEffect(lockRotation) {
        applyReaderRotationLock(activity, lockRotation)
    }

    LaunchedEffect(fullscreen, showChapterList) {
        val effectiveFullscreen = fullscreen && !showChapterList
        applyReaderFullscreen(view, effectiveFullscreen)
        delay(250)
        applyReaderFullscreen(view, effectiveFullscreen)
    }

    LaunchedEffect(currentPageIndex, scrollProgress, currentChapterIndex, chapterImages, readerMode) {
        val images = chapterImages ?: return@LaunchedEffect
        if (images.isEmpty()) return@LaunchedEffect
        val nearEnd = if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            scrollProgress >= 0.9f
        } else {
            currentPageIndex >= images.lastIndex - 1
        }
        if (nearEnd) {
            val next = chapters.getOrNull(currentChapterIndex + 1) ?: return@LaunchedEffect
            viewModel.prefetchMangaChapterImages(
                next,
                mangaTitle = manga.title,
                mangaId = manga.id
            )
        }
    }

    // Wait for entry redirect to settle before starting the FIRST image load.
    // Without this guard the effect fires twice on cold-open from Continue
    // Reading (once for the intended initial chapter, once after the redirect
    // picks the actual chapter), and the first load can race the second into
    // an error state — the "fails first time, retry works" bug.
    LaunchedEffect(currentChapter, showChapterList, pendingChapterLoad) {
        if (!showChapterList || pendingChapterLoad) {
            currentChapter?.let { chapter ->
                if (cancelledChapterId == chapter.chapterId) return@let
                viewModel.loadChapterImages(
                    chapterId = chapter.chapterId,
                    useDataSaver = useDataSaver,
                    mangaTitle = manga.title,
                    chapterTitle = chapter.title,
                    mangaId = manga.id
                )
            }
        }
    }

    LaunchedEffect(chapterImages, chapterImagesError) {
        if (chapterImages != null || chapterImagesError != null) {
            autoRetryInProgress = false
            displayedImages = chapterImages
            displayedImagesError = chapterImagesError
            displayedChapterIndex = currentChapterIndex
            if (pendingResumeProgress < 0f && manga.scrollProgress > 0f &&
                (currentChapterIndex == scrollChapterIndex || (scrollChapterIndex < 0 && currentChapterIndex == manga.progress))
            ) {
                pendingResumeProgress = manga.scrollProgress
            }
            val chapter = currentChapter
            if (chapterImages != null && chapter != null) {
                val drm = viewModel.discordRichPresence.value
                if (drm) {
                    com.blissless.tensei.discord.DiscordRichPresence.connect()
                    com.blissless.tensei.discord.DiscordRichPresence.setMangaPresence(
                        mangaTitle = manga.title,
                        chapterLabel = chapter.title.ifEmpty { chapter.chapterId },
                        imageUrl = discordImage,
                        targetUrl = discordUrl,
                        anilistUrl = discordAnilistUrl,
                        malUrl = discordMalUrl,
                    )
                }
            }
        }
    }

    LaunchedEffect(chapterImagesError, currentChapter) {
        val chapter = currentChapter ?: return@LaunchedEffect
        if (chapterImagesError == null) return@LaunchedEffect
        if (cancelledChapterId == chapter.chapterId) return@LaunchedEffect

        // Fresh chapter → reset the counter.
        if (autoRetriedChapterId != chapter.chapterId) {
            autoRetriedChapterId = chapter.chapterId
            autoRetryAttempt = 0
        }

        // Give up after 3 attempts; show the real error then.
        if (autoRetryAttempt >= 3) {
            autoRetryInProgress = false
            return@LaunchedEffect
        }

        autoRetryAttempt++
        // Clear the error BEFORE the delay, not after. Without this, during
        // retry 3's 6-second wait the state still says `attempt = 3` AND
        // `displayedImagesError = non-null` (from retry 2's failure), so the
        // error view renders for the whole wait.
        displayedImagesError = null
        val delayMs = when (autoRetryAttempt) {
            1 -> 1200L
            2 -> 3000L
            else -> 6000L
        }
        delay(delayMs)
        cancelledChapterId = null
        viewModel.loadChapterImages(
            chapter.chapterId,
            useDataSaver,
            manga.title,
            chapter.title,
            manga.id,
        )
    }

    LaunchedEffect(displayedImages, displayedImagesError, displayedChapterIndex, pendingChapterLoad, pendingChapterIndex) {
        if (pendingChapterLoad &&
            displayedChapterIndex == pendingChapterIndex &&
            (displayedImages != null || displayedImagesError != null)
        ) {
            pendingChapterLoad = false
            pendingChapterIndex = -1
            showChapterList = false
        }
    }

    // Only load chapters when the cache is empty. Removed the old
    // `|| showChapterList` trigger — it refetched every time the chapter
    // list was opened, causing a loading flash over the cached list. The
    // chapter list now shows cached data instantly and only refreshes when
    // a fresh list is genuinely needed (first open, or empty state).
    LaunchedEffect(manga.id, hasMangaSource) {
        if (chapters.isEmpty() && hasMangaSource) {
            runCatching { viewModel.fetchMangaDetail(manga.id, manga.malId) }
            viewModel.loadMangaChapters(manga.id, manga.title, manga.malId)
        }
    }

    LaunchedEffect(chapterImages) {
        val images = chapterImages
        if (images != null && images.isNotEmpty()) {
            viewModel.updateMangaChapterPages(manga.id, images.size)
        }
    }

    LaunchedEffect(currentChapterIndex) {
        val isScrollChapterOpened = scrollChapterIndex >= 0 && currentChapterIndex == scrollChapterIndex
        if (currentChapterIndex != manga.progress && !isScrollChapterOpened) {
            viewModel.updateMangaScrollProgress(manga.id, 0f)
        }
    }

    fun handleReaderBack() {
        when {
            openReaderSheet != null -> openReaderSheet = null
            !showChapterList && chapters.isNotEmpty() -> {
                showChapterList = true
                showControls = false
            }
            else -> onClose()
        }
    }
    val backCallback = remember {
        object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleReaderBack()
        }
    }
    LaunchedEffect(backCallback) {
        var dialog = view.findDialogWindow()?.callback as? ComponentDialog
        if (dialog == null) {
            delay(250)
            dialog = view.findDialogWindow()?.callback as? ComponentDialog
        }
        if (dialog != null) {
            dialog.onBackPressedDispatcher.addCallback(backCallback)
        }
        try {
            awaitCancellation()
        } finally {
            backCallback.remove()
        }
    }

    fun selectChapter(index: Int, startAtTop: Boolean = false) {
        val chapter = chapters.getOrNull(index) ?: run {
            android.util.Log.w("MangaReader", "selectChapter: index $index out of range, IGNORED")
            return
        }
        if (currentChapterIndex in chapters.indices && currentChapterIndex != index) {
            // Save the TARGET page, not the settled page. If the user tapped
            // to turn and immediately opened the sheet + tapped next chapter,
            // the animation might still be running; targetPage already points
            // to the intended destination, so we save the right page.
            chapterPageMemory = chapterPageMemory + (currentChapterIndex to latestTargetPage)
        }
        val resuming = !startAtTop && (
                currentChapterIndex >= 0 && scrollChapterIndex >= 0 && index == scrollChapterIndex ||
                        scrollChapterIndex < 0 && index == manga.progress
                )
        currentChapterIndex = index
        currentPageIndex = 0
        scrollProgress = 0f
        suppressResumeRestore = !resuming
        showNextChapterButton = false

        val savedPage = chapterPageMemory[index]
        when {
            startAtTop -> {
                pendingStartPage = -1
                pendingResumeProgress = -1f
                latestTargetPage = 0
            }
            savedPage != null && savedPage > 0 -> {
                pendingStartPage = savedPage
                pendingResumeProgress = -1f
                latestTargetPage = savedPage
            }
            resuming && manga.scrollProgress > 0f -> {
                pendingStartPage = -1
                pendingResumeProgress = manga.scrollProgress
                latestTargetPage = 0
            }
            else -> {
                pendingStartPage = -1
                pendingResumeProgress = -1f
                latestTargetPage = 0
            }
        }

        if (!resuming) {
            viewModel.updateMangaScrollProgress(manga.id, 0f)
        }
        pendingChapterLoad = true
        pendingChapterIndex = index
        // showControls = false
        cancelledChapterId = null
        autoRetriedChapterId = null
        autoRetryAttempt = 0
        autoRetryInProgress = false
        displayedImagesError = null
    }

    fun markChapterReadInListUi() {
        if (currentChapterIndex in 0 until chapters.size) {
            readIndices.value = readIndices.value + currentChapterIndex
        }
    }

    LaunchedEffect(currentPageIndex, scrollProgress, chapterImages, showChapterList, nextChapterButton, readerMode, isLastChapter) {
        if (!nextChapterButton || showChapterList || isLastChapter) {
            showNextChapterButton = false
            return@LaunchedEffect
        }
        val images = chapterImages
        if (images == null || images.isEmpty()) {
            showNextChapterButton = false
            return@LaunchedEffect
        }
        val atEnd = if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            currentPageIndex >= images.lastIndex && scrollProgress >= 0.95f
        } else {
            currentPageIndex >= images.lastIndex
        }
        if (!atEnd) {
            showNextChapterButton = false
            return@LaunchedEffect
        }
        delay(700)
        val stillAtEnd = if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            currentPageIndex >= images.lastIndex && scrollProgress >= 0.95f
        } else {
            currentPageIndex >= images.lastIndex
        }
        showNextChapterButton = stillAtEnd
    }

    fun retryChapterLoad() {
        displayedImagesError = null
        cancelledChapterId = null
        autoRetriedChapterId = null
        autoRetryAttempt = 0
        currentChapter?.let { chapter ->
            viewModel.loadChapterImages(chapter.chapterId, useDataSaver, manga.title, chapter.title, manga.id)
        }
    }

    fun cancelChapterLoad() {
        val chapter = currentChapter ?: return
        cancelledChapterId = chapter.chapterId
        viewModel.cancelChapterImageLoad()
        pendingChapterLoad = false
        pendingChapterIndex = -1
        if (displayedImages.isNullOrEmpty()) {
            displayedImages = null
            displayedImagesError = null
            showChapterList = true
            showControls = false
        }
    }

    LaunchedEffect(Unit) {
        view.findDialogWindow()?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        delay(250)
        view.findDialogWindow()?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
    }

    // Suppress the error view while retries are still pending. The check is
    // purely `autoRetryAttempt >= 3` — a plain counter the retry effect
    // increments synchronously before its delay, so there is no cross-effect
    // timing gap and no frame can render with "error + not-yet-suppressed".
    // Attempt 0/1/2 → retries pending → loading view. Attempt 3 → all
    // retries exhausted → real error.
    val effectiveDisplayedError = when {
        displayedImagesError == null -> null
        autoRetryAttempt >= 3 -> displayedImagesError
        else -> null
    }
    val isLoadingAny = (chapters.isEmpty() && (isLoadingChapters || !hasLoadedChapters)) ||
            (!showChapterList && displayedImages == null && effectiveDisplayedError == null)

    Box(
        modifier = Modifier.fillMaxSize().background(
            when {
                isLoadingAny -> Color.Transparent
                isOled -> Color.Black
                else -> Color(0xFF1a1a1a)
            }
        )
    ) {
        val branch = when {
            showChapterList || chapters.isEmpty() -> "chapter_list"
            readerMode == ReaderMode.VERTICAL_SCROLL -> "vertical_scroll"
            else -> "paged"
        }
        var lastRenderSig by remember { mutableStateOf("") }
        val renderSig = "$branch|${chapters.size}|$currentChapterIndex|$readerMode|${chapterImages?.size ?: "null"}"
        if (lastRenderSig != renderSig) {
            lastRenderSig = renderSig
        }
        when {
            showChapterList || chapters.isEmpty() -> {
                val isSeriesCompleted = manga.listStatus == "COMPLETED" ||
                        (manga.listStatus.isBlank() && manga.totalChapters > 0 && manga.progress >= manga.totalChapters)
                // Ignore non-positive chapter numbers (e.g. chapter 0 extras) when
                // picking the next unread chapter, so a fully-read series never
                // auto-selects them as "next".
                val nextUnreadIndex = (0 until chapters.size).firstOrNull { idx ->
                    idx !in readIndices.value && chapters[idx].chapterNumber > 0f
                } ?: chapters.size
                MangaChapterListWithGroups(
                    chapters = chapters,
                    mangaTitle = manga.title,
                    isLoadingChapters = isLoadingChapters,
                    hasLoadedChapters = hasLoadedChapters,
                    isLoadCancelled = isChapterLoadCancelled,
                    readIndices = if (isSeriesCompleted) chapters.indices.toSet() else readIndices.value,
                    nextChapterToRead = if (isSeriesCompleted) chapters.size else nextUnreadIndex,
                    onChapterClick = { selectChapter(it) },
                    onContinueReading = {
                        val target = if (isSeriesCompleted) chapters.size else nextUnreadIndex
                        if (target in chapters.indices) selectChapter(target)
                    },
                    onRetryLoadChapters = {
                        scope.launch {
                            runCatching { viewModel.fetchMangaDetail(manga.id, manga.malId) }
                            viewModel.loadMangaChapters(manga.id, manga.title, manga.malId)
                        }
                    },
                    onCancelLoadChapters = {
                        viewModel.cancelMangaChapterLoad()
                        onClose()
                    },
                    onBack = {
                        handleReaderBack()
                    }
                )
            }

            readerMode == ReaderMode.VERTICAL_SCROLL -> {
                key(currentChapter?.chapterId) {
                    VerticalScrollReader(
                        chapterImages = displayedImages ?: emptyList(),
                        chapterImagesError = effectiveDisplayedError,
                        chapter = currentChapter,
                        headers = chapterImageHeaders,
                        totalChapters = chapters.size,
                        currentIndex = currentChapterIndex,
                        scrollProgress = scrollProgress,
                        restoreProgress = run {
                            if (displayedChapterIndex != currentChapterIndex) return@run -1f
                            val images = displayedImages
                            if (images == null || images.size <= 1) return@run -1f
                            if (pendingStartPage >= 0) {
                                val page = pendingStartPage.coerceIn(0, images.size - 1)
                                pendingStartPage = -1
                                return@run page.toFloat() / (images.size - 1)
                            }
                            when {
                                scrollProgress > 0f -> scrollProgress
                                !suppressResumeRestore && (currentChapterIndex == scrollChapterIndex || (scrollChapterIndex < 0 && currentChapterIndex == manga.progress)) -> manga.scrollProgress
                                else -> -1f
                            }
                        },
                        showControls = showControls,
                        onScrollProgress = {
                            if (viewModel.onMangaScrollProgress(
                                    mangaId = manga.id,
                                    chapter = currentChapter,
                                    scrollPercent = it,
                                    mangaTitle = manga.title,
                                    mangaCover = manga.cover
                                )
                            ) markChapterReadInListUi()
                            scrollProgress = it
                        },
                        onCurrentPage = { page ->
                            currentPageIndex = page
                            latestTargetPage = page
                        },
                        onToggleControls = { showControls = !showControls },
                        onRetry = { retryChapterLoad() },
                        onCancel = { cancelChapterLoad() }
                    )
                }
            }

            readerMode == ReaderMode.LEFT_TO_RIGHT || readerMode == ReaderMode.RIGHT_TO_LEFT -> {
                key(currentChapter?.chapterId) {
                    PagedMangaReader(
                        chapterImages = displayedImages ?: emptyList(),
                        chapterImagesError = effectiveDisplayedError,
                        mode = readerMode,
                        headers = chapterImageHeaders,
                        initialPage = currentPageIndex.coerceIn(0, ((displayedImages?.size ?: 1) - 1).coerceAtLeast(0)),
                        restorePage = run {
                            if (displayedChapterIndex != currentChapterIndex) return@run -1
                            val images = displayedImages
                            if (images == null || images.size <= 1) return@run -1
                            if (pendingStartPage >= 0) {
                                val page = pendingStartPage.coerceIn(0, images.size - 1)
                                pendingStartPage = -1
                                return@run page
                            }
                            if (pendingResumeProgress >= 0f) {
                                val page = ((pendingResumeProgress * (images.size - 1)) + 0.5f)
                                    .toInt()
                                    .coerceIn(0, images.size - 1)
                                pendingResumeProgress = -1f
                                return@run page
                            }
                            -1
                        },
                        jumpRequestId = jumpRequestId,
                        jumpPageIndex = jumpPageIndex,
                        onTargetPage = { page -> latestTargetPage = page },
                        onToggleControls = { showControls = !showControls },
                        onPrevChapter = { if (!isFirstChapter) selectChapter(currentChapterIndex - 1) },
                        onNextChapter = { if (!isLastChapter) selectChapter(currentChapterIndex + 1) },
                        onRetry = { retryChapterLoad() },
                        onCancel = { cancelChapterLoad() },
                        onPageChanged = { page, total ->
                            currentPageIndex = page
                            if (total > 1) {
                                val progress = page.toFloat() / (total - 1).toFloat()
                                if (viewModel.onMangaScrollProgress(
                                        mangaId = manga.id,
                                        chapter = currentChapter,
                                        scrollPercent = progress,
                                        mangaTitle = manga.title,
                                        mangaCover = manga.cover
                                    )
                                ) markChapterReadInListUi()
                                scrollProgress = progress
                            }
                        }
                    )
                }
            }
        }

        if (pendingChapterLoad) {
            ChapterLoadingView(onCancel = { cancelChapterLoad() })
        }

        ReaderChrome(
            visible = showControls && !showChapterList,
            // The page badge floats independently of the chrome, so it must also
            // be tied to the page content being on screen. Otherwise it stays
            // over the chapter list after backing out of the reader.
            pageIndicatorEnabled = showPageIndicator && !showChapterList,
            mangaTitle = manga.title,
            chapterTitle = currentChapter?.title,
            currentPage = currentPageIndex + 1,
            totalPages = chapterImages?.size ?: 0,
            readerMode = readerMode,
            lockRotation = lockRotation,
            fullscreen = fullscreen,
            openSheet = openReaderSheet,
            onOpenSheet = { openReaderSheet = it },
            onClose = { handleReaderBack() },
            onPageChange = { page ->
                val target = (page - 1)
                    .coerceIn(0, ((chapterImages?.size ?: 1) - 1).coerceAtLeast(0))
                jumpPageIndex = target
                jumpRequestId++
            },
            onPreviousChapter = {
                if (currentChapterIndex > 0) selectChapter(currentChapterIndex - 1)
            },
            onNextChapter = {
                if (currentChapterIndex < chapters.lastIndex) selectChapter(currentChapterIndex + 1)
            },
            enabledPrevious = currentChapterIndex > 0,
            enabledNext = currentChapterIndex < chapters.lastIndex,
            onReaderModeChange = { mode ->
                readerMode = mode
                viewModel.setMangaReaderMode(
                    when (mode) {
                        ReaderMode.VERTICAL_SCROLL -> "vertical_scroll"
                        ReaderMode.LEFT_TO_RIGHT -> "left_to_right"
                        ReaderMode.RIGHT_TO_LEFT -> "right_to_left"
                    }
                )
            },
            onLockRotationToggle = { viewModel.setMangaLockRotation(!lockRotation) },
            onFullscreenToggle = { viewModel.setMangaFullscreen(!fullscreen) },
            onPageIndicatorToggle = { viewModel.setMangaPageIndicator(!showPageIndicator) },
        )

        AnimatedVisibility(
            visible = showNextChapterButton && !showChapterList && !isLastChapter,
            enter = fadeIn(tween(150)) + slideInVertically(tween(200)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val nextLabel = cachedNextChapterForButton?.let { ch ->
                val num = extractChapterNum(ch.title)
                if (num != "?") stringResource(R.string.reader_chapter_short, num) else ch.title
            } ?: ""
            Button(
                onClick = {
                    selectChapter(currentChapterIndex + 1)
                },
                shape = RoundedCornerShape(28.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 10.dp, pressedElevation = 14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 84.dp)
                    .height(60.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.Start) {
                    Text(
                        text = stringResource(R.string.reader_next_chapter),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (nextLabel.isNotBlank()) {
                        Text(
                            text = nextLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (!hasMangaSource) {
            AlertDialog(
                onDismissRequest = onClose,
                title = { Text(stringResource(R.string.reader_no_extension_selected)) },
                text = { Text(stringResource(R.string.reader_no_extension_message)) },
                confirmButton = {
                    TextButton(onClick = onOpenSettings) {
                        Text(stringResource(R.string.reader_go_to_settings))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onClose) {
                        Text(stringResource(R.string.reader_close))
                    }
                }
            )
        }
    }
}