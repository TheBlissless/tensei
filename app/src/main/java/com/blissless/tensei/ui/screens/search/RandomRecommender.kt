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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.request.ImageRequest
import com.blissless.tensei.R
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.data.models.MediaTag
import com.blissless.tensei.ui.components.BackButtonSize
import com.blissless.tensei.ui.components.BackButtonTopOffset
import com.blissless.tensei.ui.components.TenseiBackButton
import com.blissless.tensei.ui.components.backButtonPosition
import com.blissless.tensei.ui.components.TenseiImage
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
import com.blissless.tensei.viewmodel.addExploreAnimeToList
import com.blissless.tensei.viewmodel.fetchRandomMedia
import com.blissless.tensei.viewmodel.updateMangaStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.floor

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

/** Sort keys offered in the recommender, with their label resources. */
private val SORT_OPTIONS = listOf(
    "POPULARITY" to R.string.search_sort_popularity,
    "SCORE" to R.string.search_sort_score,
    "TRENDING" to R.string.search_sort_trending,
    "UPDATED_AT" to R.string.search_sort_updated,
    "START_DATE" to R.string.search_sort_release_date,
    "FAVOURITES" to R.string.search_sort_favorites,
    "EPISODES" to R.string.search_sort_episode_count,
    "TITLE_ROMAJI" to R.string.search_sort_title,
)

/** Stages of the recommender screen: pick filters → spin → reveal. */
private enum class RecommenderStage { FILTERS, SPINNING, RESULT }

/** Bottom sheets opened from the compact filter rows. */
private enum class RecommenderSheet { GENRES, TAGS, FORMAT, STATUS, YEAR, SORT }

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
 * lands on one random entry matching those filters.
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
    // Which filter sheet is open (null = none). The rows on the filter screen
    // open these instead of inlining every chip grid.
    var openSheet by remember { mutableStateOf<RecommenderSheet?>(null) }
    // Error messages are resolved through the context because they are set
    // from inside the spin coroutine, where @Composable calls are not allowed.
    val context = LocalContext.current
    val anyLabel = stringResource(R.string.search_any)
    val sortLabel = stringResource(
        SORT_OPTIONS.firstOrNull { it.first == params.sort }?.second
            ?: R.string.search_sort_popularity
    )

    val hasActiveFilters = params.genres.isNotEmpty() || params.tags.isNotEmpty() ||
        params.format != null || params.status != null || params.seasonYear != null ||
        params.sort != "POPULARITY"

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
        // The shared back button, at the same place as on every other screen.
        TenseiBackButton(
            onClick = onDismiss,
            onDark = false,
            modifier = Modifier
                .backButtonPosition()
                .align(Alignment.TopStart)
                .zIndex(1f),
        )

        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            // ── Header: icon tile + title/tagline, "Clear filters" while active ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = Spacing.lg + BackButtonSize + Spacing.md,
                        end = Spacing.xs,
                        top = BackButtonTopOffset,
                        bottom = Spacing.sm
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                            params = RandomAnimeParams(mediaType = params.mediaType, sort = params.sort)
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
                                value = params.seasonYear?.toString() ?: anyLabel,
                                isSet = params.seasonYear != null,
                                isOled = isOled,
                                onClick = { openSheet = RecommenderSheet.YEAR },
                            )
                            FilterRow(
                                icon = Icons.AutoMirrored.Filled.Sort,
                                label = stringResource(R.string.search_sort),
                                value = sortLabel,
                                isSet = params.sort != "POPULARITY",
                                isOled = isOled,
                                onClick = { openSheet = RecommenderSheet.SORT },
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
                        onAddToList = {
                            val current = pick
                            if (current != null) {
                                when (current) {
                                    is RandomMediaPick.Anime -> {
                                        viewModel.addExploreAnimeToList(current.anime, "CURRENT")
                                        context.toast(context.getString(R.string.random_recommender_added_anime))
                                    }
                                    is RandomMediaPick.Manga -> {
                                        viewModel.updateMangaStatus(
                                            current.manga.id, "CURRENT", 0, null,
                                            malId = current.manga.idMal,
                                            title = current.manga.title.romaji ?: current.manga.title.english ?: "",
                                            cover = current.manga.coverImage?.extraLarge ?: current.manga.coverImage?.large ?: "",
                                        )
                                        context.toast(context.getString(R.string.random_recommender_added_manga))
                                    }
                                }
                            }
                        },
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
    // Each compact filter row opens its full selection UI here. Single-select
    // sheets close on pick; genre/tag sheets stay open for multi-select and
    // close through their Done button.
    if (openSheet != null && stage == RecommenderStage.FILTERS) {
        val sheet = openSheet
        ModalBottomSheet(
            onDismissRequest = { openSheet = null },
            containerColor = searchSheetColor(isOled),
        ) {
            when (sheet) {
                RecommenderSheet.GENRES -> FilterSheetScaffold(
                    title = stringResource(R.string.search_genres),
                    onDone = { openSheet = null },
                ) {
                    GenreFilterContent(
                        selectedGenres = params.genres,
                        isOled = isOled,
                        onToggle = { genre ->
                            params = params.copy(genres = if (genre in params.genres) params.genres - genre else params.genres + genre)
                            onParamsChange(params)
                        },
                    )
                }

                RecommenderSheet.TAGS -> FilterSheetScaffold(
                    title = stringResource(R.string.search_tags),
                    onDone = { openSheet = null },
                ) {
                    TagFilterContent(
                        selectedTags = params.tags,
                        allTags = allTags,
                        isOled = isOled,
                        onToggle = { tag ->
                            params = params.copy(tags = if (tag in params.tags) params.tags - tag else params.tags + tag)
                            onParamsChange(params)
                        },
                    )
                }

                RecommenderSheet.FORMAT -> FilterSheetScaffold(
                    title = stringResource(R.string.search_format),
                ) {
                    SingleSelectFilterContent(
                        options = formatOptionsFor(params.mediaType)
                            .map { it to prettyFilterKey(it) },
                        selectedValue = params.format,
                        isOled = isOled,
                        onSelect = { value ->
                            params = params.copy(format = value)
                            onParamsChange(params)
                            openSheet = null
                        },
                    )
                }

                RecommenderSheet.STATUS -> FilterSheetScaffold(
                    title = stringResource(R.string.search_status),
                ) {
                    SingleSelectFilterContent(
                        options = listOf("FINISHED", "RELEASING", "NOT_YET_RELEASED", "CANCELLED", "HIATUS")
                            .map { it to prettyFilterKey(it) },
                        selectedValue = params.status,
                        isOled = isOled,
                        onSelect = { value ->
                            params = params.copy(status = value)
                            onParamsChange(params)
                            openSheet = null
                        },
                    )
                }

                RecommenderSheet.YEAR -> FilterSheetScaffold(
                    title = stringResource(R.string.search_year),
                ) {
                    YearFilterContent(
                        selectedYear = params.seasonYear,
                        isOled = isOled,
                        onSelect = { year ->
                            params = params.copy(seasonYear = year)
                            onParamsChange(params)
                            openSheet = null
                        },
                    )
                }

                RecommenderSheet.SORT -> FilterSheetScaffold(
                    title = stringResource(R.string.search_sort),
                ) {
                    SortFilterContent(
                        selectedSort = params.sort,
                        isOled = isOled,
                        isMangaOnly = params.mediaType == "manga",
                        onSelect = { sort ->
                            params = params.copy(sort = sort)
                            onParamsChange(params)
                            openSheet = null
                        },
                    )
                }

                null -> {}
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

/**
 * Title row + scrolling content inside a filter bottom sheet. When [onDone]
 * is set (multi-select sheets) a Done button closes the sheet.
 */
@Composable
private fun FilterSheetScaffold(
    title: String,
    onDone: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = Spacing.xl, end = Spacing.xl, bottom = Spacing.xxl),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.sm, bottom = Spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (onDone != null) {
                TextButton(onClick = onDone) {
                    Text(
                        text = stringResource(R.string.random_recommender_done),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        content()
    }
}

/** Multi-select genre filter using flow chips. */
@Composable
private fun GenreFilterContent(
    selectedGenres: Set<String>,
    isOled: Boolean,
    onToggle: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        listOf(
            "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror",
            "Mystery", "Romance", "Sci-Fi", "Slice of Life", "Sports",
            "Thriller", "Supernatural", "Music", "Psychological",
            "Military", "Mecha", "School", "Seinen", "Shoujo", "Shounen"
        ).forEach { genre ->
            SelectableChip(
                label = genre,
                selected = genre in selectedGenres,
                isOled = isOled,
                onClick = { onToggle(genre) },
            )
        }
    }
}

/** Tag filter with search — reuses the same logic as the main search tag sheet. */
@Composable
private fun TagFilterContent(
    selectedTags: List<String>,
    allTags: List<MediaTag>,
    isOled: Boolean,
    onToggle: (String) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(allTags, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) allTags.map { it.name } else allTags.map { it.name }.filter { it.contains(q, ignoreCase = true) }
    }

    Column {
        // Search bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = Radius.chipShape,
            color = searchContainerColor(isOled, raised = true),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.sm))
                androidx.compose.foundation.text.BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(text = stringResource(R.string.search_tags_hint), color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
                            }
                            innerTextField()
                        }
                    },
                )
            }
        }
        Spacer(Modifier.height(Spacing.md))

        // Tag chips — bounded and internally scrollable so the sheet (and its
        // pinned search field) stays a manageable size with hundreds of tags.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                filtered.forEach { tag ->
                    SelectableChip(
                        label = tag,
                        selected = tag in selectedTags,
                        isOled = isOled,
                        onClick = { onToggle(tag) },
                    )
                }
            }
        }
    }
}

/** Single-select filter content (format, status). */
@Composable
private fun SingleSelectFilterContent(
    options: List<Pair<String, String>>,
    selectedValue: String?,
    isOled: Boolean,
    onSelect: (String?) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column {
        options.forEach { (value, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = { onSelect(value) })
                    .padding(horizontal = Spacing.xs, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = label, style = MaterialTheme.typography.bodyLarge, color = if (selectedValue == value) accent else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                if (selectedValue == value) {
                    Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                }
            }
        }
        // "Any" option
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = { onSelect(null) })
                .padding(horizontal = Spacing.xs, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = stringResource(R.string.search_any), style = MaterialTheme.typography.bodyLarge, color = if (selectedValue == null) accent else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            if (selectedValue == null) {
                Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Sort filter as a compact chip row; exactly one option is always selected. */
@Composable
private fun SortFilterContent(
    selectedSort: String,
    isOled: Boolean,
    isMangaOnly: Boolean,
    onSelect: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        SORT_OPTIONS.forEach { (key, labelRes) ->
            // EPISODES has no meaning for a manga-only pool.
            if (!(isMangaOnly && key == "EPISODES")) {
                SelectableChip(
                    label = stringResource(labelRes),
                    selected = key == selectedSort,
                    isOled = isOled,
                    onClick = { onSelect(key) },
                )
            }
        }
    }
}

/** Year filter with quick-pick chips. */
@Composable
private fun YearFilterContent(
    selectedYear: Int?,
    isOled: Boolean,
    onSelect: (Int?) -> Unit,
) {
    val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    val years = (thisYear downTo thisYear - 25).toList()

    Column {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            years.forEach { year ->
                SelectableChip(
                    label = year.toString(),
                    selected = selectedYear == year,
                    isOled = isOled,
                    onClick = { onSelect(year) },
                )
            }
        }
        Spacer(Modifier.height(Spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            TextButton(
                onClick = { onSelect(null) },
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.search_any)) }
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
 * The slot machine animation — 3 vertical reels cycling the winning cover.
 *
 * Sizing is derived from the available space: the reels share the width (each
 * a 5:7 poster) and the stack never exceeds ~55% of the height, so all three
 * reels always fit on screen. The reels render a virtualized cycling strip —
 * only visible slots are composed and the translation never spans more than
 * one item height, so the strip can never run past its content (which was the
 * old "spins, then goes blank" bug).
 */
@Composable
fun SlotMachineAnimation(
    pick: RandomMediaPick,
    isOled: Boolean,
    onComplete: () -> Unit,
) {
    val display = remember(pick) { pickDisplay(pick) }
    val reelCount = 3

    // Staggered stop times per reel + total spin distance in items.
    val reelDurations = listOf(1600L, 2100L, 2600L)
    val maxSpins = 10

    var reelPositions by remember { mutableStateOf(List(reelCount) { 0f }) }
    var isAnimating by remember { mutableStateOf(true) }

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
 * One virtualized slot reel: a cycling strip of cover tiles. Only
 * [visibleSlots] tiles are composed (3 visible + 1 sliding in), their indices
 * wrap around a fixed cycle, and the translation only ever spans a single
 * item height — the reel shows covers at every point of the animation.
 */
@Composable
private fun SlotReel(
    cover: String,
    reelWidth: androidx.compose.ui.unit.Dp,
    itemHeight: androidx.compose.ui.unit.Dp,
    position: Float,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val itemHeightPx = with(density) { itemHeight.toPx() }

    val visibleSlots = 4
    val cycleItems = 12
    val topIndex = floor(position).toInt()
    val fraction = position - topIndex

    Box(
        modifier = Modifier
            .width(reelWidth)
            .height(itemHeight * 3)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier.graphicsLayer {
                translationY = -fraction * itemHeightPx
            }
        ) {
            (0 until visibleSlots).forEach { slot ->
                Box(
                    modifier = Modifier
                        .width(reelWidth)
                        .height(itemHeight),
                ) {
                    if (cover.isNotBlank()) {
                        TenseiImage(
                            model = ImageRequest.Builder(context)
                                .data(cover)
                                .memoryCacheKey(cover)
                                .build(),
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
    var addedToList by remember(pick) { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Type badge — anime or manga pick
        Surface(shape = CircleShape, color = accent.copy(alpha = 0.14f)) {
            Text(
                text = stringResource(
                    if (display.isManga) R.string.search_tab_manga else R.string.search_tab_anime
                ),
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
            )
        }

        Spacer(Modifier.height(Spacing.lg))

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
                if (display.cover.isNotBlank()) {
                    TenseiImage(
                        model = ImageRequest.Builder(context)
                            .data(display.cover)
                            .memoryCacheKey(display.cover)
                            .build(),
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

            // Add to List
            Surface(
                modifier = Modifier.weight(1f).height(52.dp),
                shape = Radius.controlShape,
                color = if (addedToList) accent.copy(alpha = 0.35f) else accent,
                onClick = {
                    if (!addedToList) {
                        addedToList = true
                        onAddToList()
                    }
                },
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (addedToList) Icons.Default.Check else Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(Spacing.sm))
                        Text(
                            text = stringResource(
                                if (addedToList) R.string.random_recommender_added_short
                                else R.string.random_recommender_add_to_list
                            ),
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

