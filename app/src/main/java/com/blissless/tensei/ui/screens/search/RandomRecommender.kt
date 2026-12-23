package com.blissless.tensei.ui.screens.search

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import com.blissless.tensei.R
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.data.models.MediaTag
import com.blissless.tensei.ui.components.BackButtonSize
import com.blissless.tensei.ui.components.TenseiBackButton
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.dialogs.HomeAnimeStatusDialog
import com.blissless.tensei.ui.screens.manga.MangaStatusDialog
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.TenseiType
import com.blissless.tensei.ui.theme.highlightAccentColor
import com.blissless.tensei.ui.theme.ratingColorOnArtwork
import com.blissless.tensei.ui.theme.tenseiColors
import com.blissless.tensei.util.toast
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.RandomAnimeParams
import com.blissless.tensei.viewmodel.RandomMediaPick
import com.blissless.tensei.viewmodel.RandomMediaResult
import com.blissless.tensei.viewmodel.fetchRandomMedia
import com.blissless.tensei.viewmodel.getAllTags
import com.blissless.tensei.viewmodel.removeAnimeFromList
import com.blissless.tensei.viewmodel.removeMangaTracking
import com.blissless.tensei.viewmodel.updateAnimeStatus
import com.blissless.tensei.viewmodel.updateMangaStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

// Import search theme helpers
import com.blissless.tensei.ui.screens.search.searchContainerColor
import com.blissless.tensei.ui.screens.search.searchSheetColor

/** Penner ease-out-cubic, used for the slot machine reel deceleration. */
private val OutCubicEasing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)

/** AniList format keys per media pool. */
private val ANIME_FORMATS = listOf("TV", "TV_SHORT", "MOVIE", "OVA", "ONA", "SPECIAL", "MUSIC")
private val MANGA_FORMATS = listOf("MANGA", "NOVEL", "ONE_SHOT", "DOUJIN", "MANHWA", "MANHUA")

private fun formatOptionsFor(mediaType: String): List<String> = when (mediaType) {
    "manga" -> MANGA_FORMATS
    "both" -> ANIME_FORMATS + MANGA_FORMATS
    else -> ANIME_FORMATS
}

/**
 * Earliest release year in AniList's catalogue (its oldest anime short dates to
 * 1917; manga starts in 1923). The year sheet offers every year from here to
 * the current one, instead of a recent-26 window.
 */
private const val EARLIEST_RELEASE_YEAR = 1917

/** Stages of the recommender screen: pick filters → spin → reveal. */
private enum class RecommenderStage { FILTERS, SPINNING, RESULT }

/** Bottom sheets opened from the compact filter rows. */
private enum class RecommenderSheet { GENRES, TAGS, FORMAT, STATUS, YEAR }

/**
 * Display fields shared by the anime and manga result cards, resolved once
 * so the slot machine and the reveal card don't each re-derive them.
 */
private data class PickDisplay(
    val cover: String,
    val title: String,
    val titleEnglish: String?,
    val score: Int?,
    val year: Int?,
    val format: String?,
    val isManga: Boolean,
)

private fun pickDisplay(pick: RandomMediaPick): PickDisplay = when (pick) {
    is RandomMediaPick.Anime -> PickDisplay(
        cover = pick.anime.cover,
        title = pick.anime.title,
        titleEnglish = pick.anime.titleEnglish,
        score = pick.anime.averageScore,
        year = pick.anime.year,
        format = pick.anime.format,
        isManga = false,
    )
    is RandomMediaPick.Manga -> PickDisplay(
        cover = pick.manga.coverImage?.extraLarge ?: pick.manga.coverImage?.large ?: "",
        title = pick.manga.title.romaji ?: pick.manga.title.english ?: "",
        titleEnglish = pick.manga.title.english,
        score = pick.manga.averageScore,
        year = pick.manga.seasonYear ?: pick.manga.startDate?.year,
        format = pick.manga.format,
        isManga = true,
    )
}

/**
 * Full screen for the random media recommender. The user picks a media pool
 * (anime, manga or both), tunes the filters, then spins a slot machine that
 * lands on one random entry matching those filters. The draw is uniform over
 * the whole catalogue: a batch of random ids with the filters applied
 * server-side, no sort and no popularity bias.
 *
 * Flow: [RecommenderStage.FILTERS] (media type + filter sections + SPIN) →
 * [RecommenderStage.SPINNING] (slot machine animation) → [RecommenderStage.RESULT]
 * (reveal card with add-to-list / open / spin-again actions).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RandomRecommenderScreen(
    viewModel: MainViewModel,
    isOled: Boolean,
    currentParams: RandomAnimeParams,
    onParamsChange: (RandomAnimeParams) -> Unit,
    onDismiss: () -> Unit,
    onOpenAnime: (ExploreAnime) -> Unit,
    onOpenManga: (MangaExploreMedia) -> Unit,
    allTags: List<MediaTag>,
) {
    val scope = rememberCoroutineScope()
    var params by remember {
        // A format carried over from the search screen that does not exist in
        // the selected pool would silently filter everything out — drop it.
        val options = formatOptionsFor(currentParams.mediaType)
        mutableStateOf(currentParams.copy(format = currentParams.format?.takeIf { it in options }))
    }
    var stage by remember { mutableStateOf(RecommenderStage.FILTERS) }
    var isFetching by remember { mutableStateOf(false) }
    var spinError by remember { mutableStateOf<String?>(null) }
    var pick by remember { mutableStateOf<RandomMediaPick?>(null) }
    // Cover pool from the winning fetch, reused by the slot reels so a spin
    // shows many different covers instead of the winning one repeated.
    var reelCovers by remember { mutableStateOf<List<String>>(emptyList()) }
    // Which filter sheet is open (null = none). The rows on the filter screen
    // open these instead of inlining every chip grid.
    var openSheet by remember { mutableStateOf<RecommenderSheet?>(null) }
    // Tag catalogue for the Tags sheet. The caller passes its already-loaded
    // list; when that is empty (search screen failed or never loaded them),
    // the recommender loads its own copy instead of showing an empty sheet.
    var localTags by remember { mutableStateOf<List<MediaTag>>(emptyList()) }
    var tagsLoading by remember { mutableStateOf(false) }
    // Opens the detail screen's status-change sheet over the result card, the
    // same HomeAnimeStatusDialog / MangaStatusDialog the detail screens use.
    var showStatusDialog by remember { mutableStateOf(false) }
    // Error messages are resolved through the context because they are set
    // from inside the spin coroutine, where @Composable calls are not allowed.
    val context = LocalContext.current
    val anyLabel = stringResource(R.string.search_any)

    val hasActiveFilters = params.genres.isNotEmpty() || params.tags.isNotEmpty() ||
        params.format != null || params.status != null || params.year != null

    fun reloadTags(force: Boolean = false) {
        if (tagsLoading) return
        scope.launch {
            tagsLoading = true
            val loaded = runCatching { viewModel.getAllTags(force = force) }.getOrDefault(emptyList())
            if (loaded.isNotEmpty()) localTags = loaded
            tagsLoading = false
        }
    }

    // Load the tag catalogue only when the Tags sheet is actually opened with
    // nothing to show — the search screen normally already holds it.
    LaunchedEffect(openSheet) {
        if (openSheet == RecommenderSheet.TAGS && allTags.isEmpty() && localTags.isEmpty() && !tagsLoading) {
            reloadTags(force = true)
        }
    }

    /**
     * Fetch one random entry for the current params and hand it to the slot
     * machine. Errors return to the filter stage with the message under the
     * SPIN button.
     */
    fun spin() {
        if (isFetching) return
        spinError = null
        isFetching = true
        scope.launch {
            val result = viewModel.fetchRandomMedia(params)
            isFetching = false
            when (result) {
                is RandomMediaResult.Success -> {
                    pick = result.pick
                    reelCovers = result.covers
                    stage = RecommenderStage.SPINNING
                }
                is RandomMediaResult.RateLimited -> {
                    stage = RecommenderStage.FILTERS
                    spinError = context.getString(R.string.random_recommender_rate_limited)
                }
                is RandomMediaResult.NoResults -> {
                    stage = RecommenderStage.FILTERS
                    spinError = context.getString(R.string.random_recommender_no_results)
                }
                is RandomMediaResult.Error -> {
                    stage = RecommenderStage.FILTERS
                    spinError = context.getString(R.string.random_recommender_error, result.message)
                }
            }
        }
    }

    BackHandler(enabled = stage != RecommenderStage.SPINNING) {
        when (stage) {
            RecommenderStage.RESULT -> {
                stage = RecommenderStage.FILTERS
                pick = null
            }
            else -> onDismiss()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── Header: back button + icon tile + title/tagline, "Clear filters" while active ──
            // The back button sits inside the header row at the search screen's
            // position (status-bar inset + 2dp, start Spacing.lg), not floating
            // over the content — same place the search bar's back arrow lives.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = 2.dp, start = Spacing.lg, end = Spacing.xs, bottom = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TenseiBackButton(
                    onClick = onDismiss,
                    onDark = false,
                    modifier = Modifier.size(BackButtonSize),
                )
                Spacer(Modifier.width(Spacing.md))
                val accent = highlightAccentColor()
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(accent.copy(alpha = 0.14f), Radius.controlShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Casino,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(Spacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.random_recommender_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.random_recommender_tagline),
                        style = TenseiType.cardMeta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (hasActiveFilters) {
                    TextButton(
                        onClick = {
                            // Keep the media pool; only the filters reset.
                            params = RandomAnimeParams(mediaType = params.mediaType)
                            spinError = null
                            onParamsChange(params)
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.random_recommender_clear),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            when (stage) {
                RecommenderStage.FILTERS -> {
                    // ── Filters + SPIN ─────────────────────────────────────
                    // Compact rows instead of stacked chip grids: every filter is
                    // one tappable row that opens its selection in a bottom sheet,
                    // so the configurator fits on one screen instead of scrolling
                    // past endless genre and tag chips to reach the SPIN button.
                    Column(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = Spacing.xl),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            // Media pool selector (anime / manga / both)
                            MediaTypeSelector(
                                selected = params.mediaType,
                                isOled = isOled,
                                onSelect = { value ->
                                    // Drop a format that does not exist in the new pool
                                    // so it cannot silently filter everything out.
                                    val options = formatOptionsFor(value)
                                    params = params.copy(
                                        mediaType = value,
                                        format = params.format?.takeIf { it in options },
                                    )
                                    onParamsChange(params)
                                },
                            )

                            Spacer(Modifier.height(Spacing.md))

                            FilterRow(
                                icon = Icons.Filled.Category,
                                label = stringResource(R.string.search_genres),
                                value = filterSummary(params.genres.toList(), anyLabel),
                                isSet = params.genres.isNotEmpty(),
                                isOled = isOled,
                                onClick = { openSheet = RecommenderSheet.GENRES },
                            )
                            FilterRow(
                                icon = Icons.Filled.Label,
                                label = stringResource(R.string.search_tags),
                                value = filterSummary(params.tags, anyLabel),
                                isSet = params.tags.isNotEmpty(),
                                isOled = isOled,
                                onClick = { openSheet = RecommenderSheet.TAGS },
                            )
                            FilterRow(
                                icon = Icons.Filled.Movie,
                                label = stringResource(R.string.search_format),
                                value = params.format?.let(::prettyFilterKey) ?: anyLabel,
                                isSet = params.format != null,
                                isOled = isOled,
                                onClick = { openSheet = RecommenderSheet.FORMAT },
                            )
                            FilterRow(
                                icon = Icons.Filled.Schedule,
                                label = stringResource(R.string.search_status),
                                value = params.status?.let(::prettyFilterKey) ?: anyLabel,
                                isSet = params.status != null,
                                isOled = isOled,
                                onClick = { openSheet = RecommenderSheet.STATUS },
                            )
                            FilterRow(
                                icon = Icons.Filled.CalendarMonth,
                                label = stringResource(R.string.search_year),
                                value = params.year?.toString() ?: anyLabel,
                                isSet = params.year != null,
                                isOled = isOled,
                                onClick = { openSheet = RecommenderSheet.YEAR },
                            )
                        }

                        // Sticky action bar: the SPIN button + inline error message.
                        SpinButton(
                            isOled = isOled,
                            isSpinning = isFetching,
                            error = spinError,
                            onClick = { spin() },
                        )
                    }
                }

                RecommenderStage.SPINNING -> {
                    // ── Slot machine ──────────────────────────────────────
                    SlotMachineAnimation(
                        pick = pick ?: return@Column,
                        covers = reelCovers,
                        isOled = isOled,
                        onComplete = { stage = RecommenderStage.RESULT },
                    )
                }

                RecommenderStage.RESULT -> {
                    // ── Result reveal ─────────────────────────────────────
                    ResultReveal(
                        pick = pick ?: return@Column,
                        isOled = isOled,
                        onOpen = {
                            val current = pick
                            if (current != null) {
                                when (current) {
                                    is RandomMediaPick.Anime -> onOpenAnime(current.anime)
                                    is RandomMediaPick.Manga -> onOpenManga(current.manga)
                                }
                            }
                        },
                        // Add-to-list opens the same status-change sheet the detail
                        // screens use (HomeAnimeStatusDialog / MangaStatusDialog), so
                        // the pick can be saved with any status, not just CURRENT.
                        onAddToList = { showStatusDialog = true },
                        onDismiss = {
                            stage = RecommenderStage.FILTERS
                            pick = null
                            spinError = null
                        },
                        onSpinAgain = { spin() },
                    )
                }
            }
        }
    }

    // ── Filter bottom sheets ──────────────────────────────────────────
    // These reuse the search screen's sheet components, so the recommender's
    // filters look and behave exactly like the search filters: same title
    // style, same option rows with the checkmark, same searchable multi-select
    // with a selected count, same year sheet pattern.
    if (openSheet != null && stage == RecommenderStage.FILTERS) {
        val effectiveTags = if (allTags.isNotEmpty()) allTags else localTags
        when (openSheet) {
            RecommenderSheet.GENRES -> MultiSelectFilterSheet(
                title = stringResource(R.string.search_select_genres),
                hint = stringResource(R.string.search_placeholder_short),
                options = ALL_GENRES,
                selected = params.genres,
                isOled = isOled,
                onToggle = { genre ->
                    params = if (genre in params.genres) params.copy(genres = params.genres - genre)
                    else params.copy(genres = params.genres + genre)
                    onParamsChange(params)
                },
                onDismiss = { openSheet = null },
            )

            RecommenderSheet.TAGS -> MultiSelectFilterSheet(
                title = stringResource(R.string.search_select_tags),
                hint = stringResource(R.string.search_tags_hint),
                options = remember(effectiveTags) {
                    effectiveTags.map { it.name }.distinct().sorted()
                },
                selected = params.tags.toSet(),
                isOled = isOled,
                onToggle = { tag ->
                    params = if (tag in params.tags) params.copy(tags = params.tags - tag)
                    else params.copy(tags = params.tags + tag)
                    onParamsChange(params)
                },
                onDismiss = { openSheet = null },
                isLoading = tagsLoading,
                emptyMessage = stringResource(
                    if (effectiveTags.isEmpty()) R.string.search_tags_unavailable
                    else R.string.search_no_tags_match
                ),
                onRetry = { reloadTags(force = true) },
            )

            RecommenderSheet.FORMAT -> SingleSelectFilterSheet(
                title = stringResource(R.string.search_format),
                options = formatOptionsFor(params.mediaType)
                    .map { it to prettyFilterKey(it) },
                selectedValue = params.format,
                anyLabel = stringResource(R.string.search_any),
                isOled = isOled,
                onSelect = { value ->
                    params = params.copy(format = value)
                    onParamsChange(params)
                },
                onDismiss = { openSheet = null },
            )

            RecommenderSheet.STATUS -> SingleSelectFilterSheet(
                title = stringResource(R.string.search_status),
                options = listOf("FINISHED", "RELEASING", "NOT_YET_RELEASED", "CANCELLED", "HIATUS")
                    .map { it to prettyFilterKey(it) },
                selectedValue = params.status,
                anyLabel = stringResource(R.string.search_any),
                isOled = isOled,
                onSelect = { value ->
                    params = params.copy(status = value)
                    onParamsChange(params)
                },
                onDismiss = { openSheet = null },
            )

            RecommenderSheet.YEAR -> RandomYearFilterSheet(
                selectedYear = params.year,
                isOled = isOled,
                onSelect = { year ->
                    params = params.copy(year = year)
                    onParamsChange(params)
                },
                onDismiss = { openSheet = null },
            )

            null -> {}
        }
    }

    // ── Status-change sheet (the detail screen's) ─────────────────────
    // The same modal the anime and manga detail screens open: cover row,
    // status buttons, progress field, save. Choosing a status here puts the
    // pick on the user's list; Remove takes it off again.
    if (showStatusDialog) {
        val current = pick
        when (current) {
            is RandomMediaPick.Anime -> {
                val anime = current.anime
                HomeAnimeStatusDialog(
                    anime = com.blissless.tensei.data.models.AnimeMedia(
                        id = anime.id,
                        title = anime.title,
                        titleEnglish = anime.titleEnglish,
                        cover = anime.cover,
                        banner = anime.banner,
                        progress = 0,
                        totalEpisodes = anime.episodes.takeIf { it > 0 } ?: 0,
                        latestEpisode = anime.latestEpisode,
                        status = anime.status ?: "",
                        listStatus = "",
                        averageScore = anime.averageScore,
                        year = anime.year,
                        malId = anime.malId,
                    ),
                    isOled = isOled,
                    onDismiss = { showStatusDialog = false },
                    onRemove = {
                        viewModel.removeAnimeFromList(anime.id)
                        showStatusDialog = false
                    },
                    onUpdate = { status, progress ->
                        viewModel.updateAnimeStatus(anime.id, status, progress, null)
                        context.toast(context.getString(R.string.random_recommender_added_anime))
                        showStatusDialog = false
                    },
                )
            }
            is RandomMediaPick.Manga -> {
                val manga = current.manga
                val mangaCover = manga.coverImage?.extraLarge ?: manga.coverImage?.large ?: ""
                val mangaTitle = manga.title.romaji ?: manga.title.english ?: ""
                MangaStatusDialog(
                    title = mangaTitle,
                    coverUrl = mangaCover,
                    currentStatus = null,
                    currentProgress = 0,
                    totalChapters = manga.chapters ?: 0,
                    isOled = isOled,
                    onDismiss = { showStatusDialog = false },
                    onRemove = {
                        viewModel.removeMangaTracking(manga.id)
                        showStatusDialog = false
                    },
                    onUpdate = { status, progress ->
                        viewModel.updateMangaStatus(
                            manga.id, status, progress, null,
                            malId = manga.idMal,
                            title = mangaTitle,
                            cover = mangaCover,
                        )
                        context.toast(context.getString(R.string.random_recommender_added_manga))
                        showStatusDialog = false
                    },
                )
            }
            null -> {}
        }
    }
}

/**
 * Year sheet for the recommender, in the search screen's YearFilterSheet
 * design (text field + quick-pick chips + Any / Apply), but offering every
 * release year AniList has on record (1917 → now) instead of the last 26.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RandomYearFilterSheet(
    selectedYear: Int?,
    isOled: Boolean,
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(selectedYear?.toString() ?: "") }
    val thisYear = remember { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) }
    // Future years are typed, not chipped: AniList carries NOT_YET_RELEASED
    // entries a few years out, so the text field accepts them.
    val maxYear = thisYear + 5
    val years = remember(thisYear) { (thisYear downTo EARLIEST_RELEASE_YEAR).toList() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = searchSheetColor(isOled),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.xxl)) {
            // Same title treatment as the search screen's sheets (SheetTitle is
            // private there, so the identical layout is inlined here).
            Text(
                text = stringResource(R.string.search_year),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.md),
            )
            BasicTextField(
                value = text,
                onValueChange = { if (it.all { c -> c.isDigit() } && it.length <= 4) text = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl)
                    .height(44.dp)
                    .clip(Radius.chipShape)
                    .background(searchContainerColor(isOled, raised = true))
                    .padding(horizontal = Spacing.md),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) {
                            Text(
                                text = stringResource(R.string.search_year_hint),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            Spacer(Modifier.height(Spacing.lg))
            // Bounded and internally scrollable: 110+ year chips would stretch
            // the sheet past the screen otherwise.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xl),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    years.forEach { year ->
                        SelectableChip(
                            label = year.toString(),
                            selected = text == year.toString(),
                            isOled = isOled,
                            onClick = { text = year.toString() },
                        )
                    }
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                TextButton(
                    onClick = { onSelect(null); onDismiss() },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.search_any))
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = Radius.controlShape,
                    color = MaterialTheme.colorScheme.primary,
                    onClick = {
                        val typed = text.toIntOrNull()
                        onSelect(typed?.takeIf { it in EARLIEST_RELEASE_YEAR..maxYear })
                        onDismiss()
                    },
                ) {
                    Box(modifier = Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.search_action),
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

/** Segmented control for the media pool: Anime / Manga / Both. */
@Composable
private fun MediaTypeSelector(
    selected: String,
    isOled: Boolean,
    onSelect: (String) -> Unit,
) {
    val accent = highlightAccentColor()
    val options = listOf(
        "anime" to stringResource(R.string.search_tab_anime),
        "manga" to stringResource(R.string.search_tab_manga),
        "both" to stringResource(R.string.search_tab_both),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(Radius.controlShape)
            .background(searchContainerColor(isOled, raised = true))
            .padding(Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(Radius.chipShape)
                    .background(if (isSelected) accent.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(vertical = Spacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

/** "MANGA" → "Manga", "NOT_YET_RELEASED" → "Not yet released", ... */
private fun prettyFilterKey(key: String): String =
    key.replace("_", " ").replaceFirstChar { it.uppercase() }

/**
 * Compact value shown on a filter row / summary for multi-selections:
 * first two entries plus a "+N" overflow, e.g. "Action, Comedy +3".
 */
private fun filterSummary(values: List<String>, anyLabel: String): String = when {
    values.isEmpty() -> anyLabel
    values.size <= 2 -> values.joinToString(", ")
    else -> values.take(2).joinToString(", ") + " +" + (values.size - 2)
}

/**
 * One tappable filter row on the recommender's filter screen: icon tile,
 * label, the current value, and a chevron. Opens the matching bottom sheet.
 */
@Composable
private fun FilterRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    isSet: Boolean,
    isOled: Boolean,
    onClick: () -> Unit,
) {
    val accent = highlightAccentColor()
    Surface(
        shape = Radius.controlShape,
        color = searchContainerColor(isOled, raised = true),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(accent.copy(alpha = 0.12f), Radius.chipShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(Spacing.md))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isSet) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(Spacing.xs))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The big SPIN action pinned under the filter list. */
@Composable
private fun SpinButton(
    isOled: Boolean,
    isSpinning: Boolean,
    error: String?,
    onClick: () -> Unit,
) {
    val accent = highlightAccentColor()
    val containerColor = if (isSpinning) accent.copy(alpha = 0.5f) else accent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Spacing.xl, end = Spacing.xl, top = Spacing.md, bottom = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = Radius.controlShape,
            color = containerColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            onClick = onClick,
            enabled = !isSpinning,
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (isSpinning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 3.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(imageVector = Icons.Default.Casino, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
                        Text(
                            text = stringResource(R.string.random_recommender_spin),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        error?.let { msg ->
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = tenseiColors.destructive,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * The slot machine animation — 3 vertical reels cycling a strip of covers.
 *
 * The reels do not repeat the winning cover anymore: each reel composes a
 * strip of covers drawn from [covers], the pool cached from the winning
 * fetch (the pick plus up to two dozen other random entries), with the
 * winning cover seated at the index the reel lands on. The strip is long
 * enough for the whole spin (maxSpins + visible rows), so the translation
 * never wraps — the strip scrolls monotonically from its first covers down
 * to the winning row, and every visible row can hold a different cover.
 *
 * Sizing is derived from the available space: the reels share the width (each
 * a 5:7 poster) and the stack never exceeds ~55% of the height, so all three
 * reels always fit on screen.
 */
@Composable
fun SlotMachineAnimation(
    pick: RandomMediaPick,
    covers: List<String>,
    isOled: Boolean,
    onComplete: () -> Unit,
) {
    val display = remember(pick) { pickDisplay(pick) }
    val reelCount = 3

    // Staggered stop times per reel + total spin distance in items.
    val reelDurations = listOf(1600L, 2100L, 2600L)
    val maxSpins = 10
    // Strip composition: rows 0..2 are visible at the start, and the winner
    // must sit at maxSpins + 1 to be the middle row when the reel stops.
    val stripSlots = maxSpins + 3
    val winnerIndex = maxSpins + 1

    // The reel cover pool: the fetched covers, with the winning cover folded
    // in so even a match-starved fetch still spins several distinct covers.
    val coverPool = remember(covers, display.cover) {
        (covers + display.cover).filter { it.isNotBlank() }.distinct()
    }

    var reelPositions by remember { mutableStateOf(List(reelCount) { 0f }) }
    var isAnimating by remember { mutableStateOf(true) }

    // Prefetch the whole pool once so the reels never flash blank while a
    // cover is still downloading mid-spin.
    val context = LocalContext.current
    LaunchedEffect(coverPool) {
        coverPool.forEach { url ->
            context.imageLoader.enqueue(
                ImageRequest.Builder(context)
                    .data(url)
                    .memoryCacheKey(url)
                    .build()
            )
        }
    }

    LaunchedEffect(Unit) {
        if (!isAnimating) return@LaunchedEffect

        val startTime = System.currentTimeMillis()

        while (isAnimating) {
            val elapsed = System.currentTimeMillis() - startTime

            var newlyStopped = 0
            val newPositions = reelDurations.map { duration ->
                val progress = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
                val eased = if (progress >= 1f) 1f else OutCubicEasing.transform(progress)
                if (progress >= 1f) newlyStopped++
                maxSpins * eased
            }

            reelPositions = newPositions

            if (newlyStopped == reelCount) {
                isAnimating = false
                delay(350)
                // Reels settled: hand control back to the screen, which shows
                // the result reveal.
                onComplete()
            } else {
                delay(16)
            }
        }
    }

    // ─── UI ─────────────────────────────────────────────────────────────
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Horizontal chrome: page padding + the two gaps between the reels.
        val horizontalChrome = Spacing.xl * 2 + Spacing.md * 2
        var reelWidth = (maxWidth - horizontalChrome) / 3
        var itemHeight = reelWidth * 7f / 5f
        // Tall/landscape screens: cap the stack height, then re-derive the width.
        val maxReelHeight = maxHeight * 0.55f
        if (itemHeight * 3 > maxReelHeight) {
            itemHeight = maxReelHeight / 3
            reelWidth = itemHeight * 5f / 7f
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Slot machine reels
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                (0 until reelCount).forEach { reelIndex ->
                    SlotReel(
                        cover = display.cover,
                        covers = coverPool,
                        reelIndex = reelIndex,
                        stripSlots = stripSlots,
                        winnerIndex = winnerIndex,
                        reelWidth = reelWidth,
                        itemHeight = itemHeight,
                        position = reelPositions[reelIndex],
                    )
                }
            }

            // Spin indicator
            Spacer(Modifier.height(Spacing.xl))
            AnimatedVisibility(visible = isAnimating) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = highlightAccentColor(),
                    )
                    Text(
                        text = stringResource(R.string.random_recommender_spinning),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * One slot reel: a monotonic strip of [stripSlots] cover tiles. The strip is
 * composed once (covers fixed per slot, the winning cover at [winnerIndex])
 * and translated by `position` item heights, so the window glides from the
 * top of the strip down to the winning row with no wrap and no re-composition
 * per frame. Non-winning slots pull their covers from the pool, offset per
 * reel so the three reels never show the same neighbour covers.
 */
@Composable
private fun SlotReel(
    cover: String,
    covers: List<String>,
    reelIndex: Int,
    stripSlots: Int,
    winnerIndex: Int,
    reelWidth: androidx.compose.ui.unit.Dp,
    itemHeight: androidx.compose.ui.unit.Dp,
    position: Float,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val itemHeightPx = with(density) { itemHeight.toPx() }

    val strip = remember(covers, cover, reelIndex, stripSlots, winnerIndex) {
        List(stripSlots) { i ->
            when {
                i == winnerIndex -> cover
                covers.isEmpty() -> cover
                else -> covers[(i + reelIndex * 5).mod(covers.size)]
            }
        }
    }

    // One ImageRequest per slot, built once. Rebuilding the request inside the
    // composition would hand Coil a fresh request object on every animation
    // frame (the position updates ~60 times a second), and Coil treats every
    // new request as a new load: the previous one is cancelled and restarted
    // forever, so no cover ever finishes loading — the reels spun blank.
    val slotRequests = remember(context, strip) {
        strip.map { url ->
            if (url.isBlank()) null
            else ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .build()
        }
    }

    Box(
        modifier = Modifier
            .width(reelWidth)
            .height(itemHeight * 3)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .graphicsLayer {
                    translationY = -position * itemHeightPx
                    // The strip is taller than the reel window; without a clip
                    // on the layer itself the rows above/below the window drew
                    // over the neighbouring reels and the vignette.
                    clip = true
                    shape = RoundedCornerShape(16.dp)
                }
        ) {
            strip.forEachIndexed { slotIndex, _ ->
                Box(
                    modifier = Modifier
                        .width(reelWidth)
                        .height(itemHeight),
                ) {
                    slotRequests[slotIndex]?.let { request ->
                        TenseiImage(
                            model = request,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        // Vignette on top of the strip: darkened top and bottom edges keep the
        // eye on the center (winning) row while the reel spins.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.45f),
                        0.5f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.45f),
                    )
                ),
        )
    }
}

/** Result reveal after the slot machine stops. */
@Composable
private fun ResultReveal(
    pick: RandomMediaPick,
    isOled: Boolean,
    onOpen: () -> Unit,
    onAddToList: () -> Unit,
    onDismiss: () -> Unit,
    onSpinAgain: () -> Unit,
) {
    val context = LocalContext.current
    val accent = highlightAccentColor()
    val display = remember(pick) { pickDisplay(pick) }
    val title = display.title.ifBlank {
        display.titleEnglish ?: context.getString(R.string.explore_unknown)
    }
    // Built once per pick: an inline request would be rebuilt on every
    // recomposition (opening the status sheet recomposes this card) and the
    // cover would visibly reload.
    val coverRequest = remember(context, display.cover) {
        if (display.cover.isBlank()) null
        else ImageRequest.Builder(context)
            .data(display.cover)
            .memoryCacheKey(display.cover)
            .build()
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Big reveal card — tap to open the entry's detail screen
        Surface(
            shape = Radius.cardShape,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .width(300.dp)
                .aspectRatio(2f / 3f)
                .clip(Radius.cardShape),
            onClick = onOpen,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                coverRequest?.let { request ->
                    TenseiImage(
                        model = request,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // Gradient overlay
                Box(modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.8f),
                        )
                    )
                ))
                // Title
                Column(
                    modifier = Modifier.fillMaxSize().padding(Spacing.lg),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        display.year?.let { y ->
                            Text(text = y.toString(), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
                            Text(text = " • ", color = Color.White.copy(alpha = 0.4f), style = MaterialTheme.typography.bodyMedium)
                        }
                        display.score?.let { score ->
                            Text(
                                text = "★ ${String.format(Locale.US, "%.1f", score / 10.0)}",
                                color = ratingColorOnArtwork(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(text = " • ", color = Color.White.copy(alpha = 0.4f), style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            text = display.format?.replace("_", " ")
                                ?: if (display.isManga) context.getString(R.string.search_tab_manga) else "TV",
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.xl))

        // Action buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            // Spin Again
            OutlinedButton(
                onClick = onSpinAgain,
                modifier = Modifier.weight(1f).height(52.dp),
                shape = Radius.controlShape,
                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                    contentColor = accent,
                ),
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(imageVector = Icons.Default.RestartAlt, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text(text = stringResource(R.string.random_recommender_spin_again), style = MaterialTheme.typography.labelLarge, color = accent)
                }
            }

            // Add to List — opens the status-change sheet; the media's type is
            // still told apart by the trailing badge-less row under the title.
            Surface(
                modifier = Modifier.weight(1f).height(52.dp),
                shape = Radius.controlShape,
                color = accent,
                onClick = onAddToList,
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(Spacing.sm))
                        Text(
                            text = stringResource(R.string.random_recommender_add_to_list),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.md))

        // Back to the filters
        TextButton(onClick = onDismiss) {
            Text(text = stringResource(R.string.random_recommender_dismiss), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Shared selectable chip used across filter sections. */
@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    isOled: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.16f) else searchContainerColor(isOled, raised = true),
        border = BorderStroke(
            1.dp,
            if (selected) accent.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(Spacing.xs))
            }
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
