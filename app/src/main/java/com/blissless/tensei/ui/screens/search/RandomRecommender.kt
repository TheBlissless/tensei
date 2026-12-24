package com.blissless.tensei.ui.screens.search

import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.util.Locale

// Import search theme helpers
import com.blissless.tensei.ui.screens.search.searchContainerColor
import com.blissless.tensei.ui.screens.search.searchSheetColor

/** Penner ease-out-cubic, used for a reel's deceleration phase. */
private val OutCubicEasing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)

/**
 * How each reel moves through its spin, in fractional item units:
 *
 * 1. Whirl — the reel is dragged at a high constant speed (items/sec) for a
 *    per-reel duration. Constant velocity is what reads as "spinning": the
 *    covers blur past as repeating tiles, not as a scroller slowly stepping.
 * 2. Decelerate — one smooth ease-out curve from the whirl's exit velocity
 *    down to zero, landing exactly on the winning row.
 * 3. Settle — a short ease-out-back that overshoots the landing row by a
 *    fraction of one item and snaps back: the mechanical "clunk" real slot
 *    reels make when they stop.
 *
 * Position only moves forward and the strip is sized so the landing row is
 * the middle visible row when the reel stops — the strip never re-composes
 * mid-spin (all covers are pre-decoded bitmaps; see [decodeCovers]).
 */
private data class ReelTiming(
    /** Items per second during the whirl. */
    val whirlSpeed: Float,
    /** Seconds the whirl lasts. */
    val whirlSeconds: Float,
    /** Distance in items covered during the deceleration. */
    val decelDistance: Float,
    /** Seconds the deceleration lasts. */
    val decelSeconds: Float,
    /** Overshoot magnitude in items for the settle bounce. */
    val settleOvershoot: Float,
    /** Seconds the settle bounce lasts. */
    val settleSeconds: Float,
) {
    /** Total items travelled before the bounce (whirl + deceleration). */
    val travel: Float get() = whirlSpeed * whirlSeconds + decelDistance

    /** Total seconds of motion, bounce included. */
    val totalSeconds: Float get() = whirlSeconds + decelSeconds + settleSeconds
}

/** Per-reel timings, reel 0 stops first, reel 2 last — the classic stagger. */
private val ReelTimings = listOf(
    ReelTiming(whirlSpeed = 14f, whirlSeconds = 0.55f, decelDistance = 5.5f, decelSeconds = 0.75f, settleOvershoot = 0.18f, settleSeconds = 0.34f),
    ReelTiming(whirlSpeed = 15f, whirlSeconds = 0.85f, decelDistance = 6.0f, decelSeconds = 0.80f, settleOvershoot = 0.18f, settleSeconds = 0.34f),
    ReelTiming(whirlSpeed = 16f, whirlSeconds = 1.15f, decelDistance = 6.5f, decelSeconds = 0.85f, settleOvershoot = 0.18f, settleSeconds = 0.34f),
)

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
 * Decode one cover url into an [ImageBitmap], or null when it fails to load
 * or decode. Downsampling and caching behave like [decodeCovers].
 */
private suspend fun decodeCover(context: android.content.Context, url: String): ImageBitmap? {
    if (url.isBlank()) return null
    return runCatching {
        val result = context.imageLoader.execute(
            ImageRequest.Builder(context)
                .data(url)
                .size(Size(230, 345))
                .build()
        )
        // execute's answer is sealed: only a SuccessResult carries a drawable.
        ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
    }.getOrNull()
}

/**
 * Decode a pool of cover urls into [ImageBitmap]s, in parallel, through Coil's
 * disk and memory caches, downsampling each to the medium cover size (a spin
 * decodes up to ~25 covers, so full-size bitmaps would waste memory). A url
 * that fails to load or decode drops out of the result; the spin then
 * proceeds with whatever covers made it. This runs before the slot machine
 * stage is entered, so the reels render pictures that are already in memory —
 * Coil is never consulted mid-animation.
 */
private suspend fun decodeCovers(context: android.content.Context, urls: List<String>): List<ImageBitmap> =
    coroutineScope {
        urls.map { url ->
            async {
                runCatching {
                    val result = context.imageLoader.execute(
                        ImageRequest.Builder(context)
                            .data(url)
                            // Downsample at decode time to the medium copy's
                            // size. The default cache key already encodes the
                            // size, so this cannot collide with another
                            // screen's full-size request for the same url.
                            .size(Size(230, 345))
                            .build()
                    )
                    ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
                }.getOrNull()
            }
        }.awaitAll().filterNotNull()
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
    // Cover pool from the winning fetch, decoded into ImageBitmaps *before* the
    // slot machine stage is entered. The reels then draw these directly with
    // Image(), so no Coil request is ever issued or cancelled mid-spin — the
    // reels cannot go blank while a cover is still downloading.
    var reelBitmaps by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    // The winning pick's cover, decoded separately so it is unambiguous.
    var reelWinner by remember { mutableStateOf<ImageBitmap?>(null) }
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
     * Fetch one random entry for the current params, decode the reel cover
     * pool into bitmaps, then hand control to the slot machine. The stage
     * only moves to SPINNING once every usable cover is decoded, so the reels
     * never spin blank covers that are still downloading. Errors return to
     * the filter stage with the message under the SPIN button.
     */
    fun spin() {
        if (isFetching) return
        spinError = null
        isFetching = true
        scope.launch {
            val result = viewModel.fetchRandomMedia(params)
            when (result) {
                is RandomMediaResult.Success -> {
                    pick = result.pick
                    // Decode the winner's cover and the pool of other covers
                    // before the reels render. The winner decodes separately
                    // so its bitmap is unambiguous; a cover that fails to
                    // decode just drops out of the pool — the spin proceeds
                    // with the rest.
                    val display = pickDisplay(result.pick)
                    val pool = result.covers
                        .filter { it.isNotBlank() && it != display.cover }
                        .distinct()
                    val winnerBitmap = decodeCover(context, display.cover)
                    val poolBitmaps = decodeCovers(context, pool)
                    if (winnerBitmap == null) {
                        // Even the winner's cover could not be decoded: skip the
                        // reels and go straight to the reveal card.
                        stage = RecommenderStage.RESULT
                    } else {
                        reelBitmaps = poolBitmaps
                        reelWinner = winnerBitmap
                        stage = RecommenderStage.SPINNING
                    }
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
            isFetching = false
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
            // The back button sits at the search screen's arrow position: the
            // search bar pill starts at the 16dp gutter and pads its content 4dp,
            // so its arrow sits 20dp from the start edge; vertically the pill's
            // 52dp height centers the arrow 8dp below the status bar. Matching
            // both here makes the recommender's back arrow land exactly where the
            // search screen's does, instead of hugging the top-left corner.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = 8.dp, start = 20.dp, end = Spacing.xs, bottom = Spacing.sm),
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
                    // The stage only enters SPINNING once the winner's bitmap
                    // decoded (see spin()), so no null-guard is needed here.
                    SlotMachineAnimation(
                        bitmaps = reelBitmaps,
                        winnerBitmap = reelWinner,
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
 * The reels do not load covers through Coil during the animation at all. The
 * cover pool is decoded into [ImageBitmap]s *before* this stage is entered
 * (see the spin flow above), and each reel draws those bitmaps with plain
 * [Image] calls. Nothing is requested, cancelled or restarted mid-spin, so
 * the reels cannot go blank.
 *
 * Motion is a three-phase drive per reel (see [ReelTiming]): a constant-speed
 * whirl, an ease-out deceleration onto the winning row, and a short
 * overshoot-and-snap settle — the mechanical stop real slot reels make. The
 * reels stop staggered (left first, right last). While a reel is whirling its
 * strip is drawn with a light vertical blur, which reads as speed without
 * touching the bitmaps. Every time a reel crosses a row, a tick haptic
 * fires; when the last reel settles, a heavier haptic + a border flash ring
 * in the win, then control returns to the caller.
 *
 * Each reel's strip cycles the decoded pool continuously (modulo), so it is
 * short (pool + 3 rows) no matter how far the reel travels, and the winning
 * cover is seated at the row the reel lands on.
 *
 * Sizing is derived from the available space: the reels share the width (each
 * a 5:7 poster) and the stack never exceeds ~55% of the height, so all three
 * reels always fit on screen.
 */
@Composable
fun SlotMachineAnimation(
    bitmaps: List<ImageBitmap>,
    winnerBitmap: ImageBitmap?,
    onComplete: () -> Unit,
) {
    val reelCount = 3
    val view = LocalView.current

    // Fractional distance travelled, per reel — the single number the UI reads.
    // Built with a List of Animatables remembered as one object: calling
    // remember inside the List initializer is not allowed (it is a
    // non-composable lambda), so the list is remembered whole and each
    // Animatable lives for as long as the spin does.
    val reelDrives = remember { List(reelCount) { Animatable(0f) } }
    // Phase per reel: 0 whirl, 1 decelerate, 2 settle, 3 stopped.
    var phases by remember { mutableStateOf(List(reelCount) { 0 }) }
    // Win flash after the last reel settles.
    var flashVisible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // One coroutine per reel walks it through whirl → decelerate → settle.
        // The reels run concurrently; their staggered timings make them stop
        // left first, right last. The landing position is snapped to a whole
        // row so the winner sits dead-center of the window when the reel rests.
        val jobs = ReelTimings.mapIndexed { reel, timing ->
            launch {
                val drive = reelDrives[reel]
                val landing = kotlin.math.ceil(timing.travel).toInt()

                // 1. Whirl: constant high speed — the strip streams past.
                drive.animateTo(
                    timing.whirlSpeed * timing.whirlSeconds,
                    tween((timing.whirlSeconds * 1000).toInt(), easing = LinearEasing),
                )
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                phases = phases.toMutableList().also { it[reel] = 1 }

                // 2. Decelerate: one smooth ease-out curve onto the landing row.
                drive.animateTo(
                    landing.toFloat(),
                    tween((timing.decelSeconds * 1000).toInt(), easing = OutCubicEasing),
                )
                phases = phases.toMutableList().also { it[reel] = 2 }

                // 3. Settle: overshoot a fraction of a row, snap back — the
                //    mechanical clunk of a reel locking into its notch.
                drive.animateTo(
                    (landing + timing.settleOvershoot).toFloat(),
                    tween((timing.settleSeconds * 400).toInt(), easing = OutCubicEasing),
                )
                drive.animateTo(
                    landing.toFloat(),
                    tween((timing.settleSeconds * 600).toInt(), easing = OutCubicEasing),
                )
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                phases = phases.toMutableList().also { it[reel] = 3 }
            }
        }
        jobs.joinAll()

        // All reels locked: flash the win ring, then hand control back.
        flashVisible = true
        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        delay(400)
        onComplete()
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
                        winnerBitmap = winnerBitmap,
                        bitmaps = bitmaps,
                        reelIndex = reelIndex,
                        reelWidth = reelWidth,
                        itemHeight = itemHeight,
                        position = reelDrives[reelIndex].value,
                        isWhirling = phases[reelIndex] == 0,
                        flashWin = flashVisible,
                    )
                }
            }
        }
    }
}

/**
 * One slot reel. The strip cycles the decoded pool continuously: window rows
 * at `base + 0/1/2` draw pool[(base + i + offset) % poolSize], so the strip
 * is short no matter how far the reel travels, and rows always have covers.
 * The winning cover is pinned at the row the reel lands on, chosen so the
 * winner ends as the middle visible row.
 *
 * [isWhirling] adds a vertical blur during the constant-speed phase (reads as
 * speed, costs nothing — the bitmaps are not touched), and [flashWin] draws a
 * brief accent ring around the window when the machine pays out.
 *
 * Every tile is an already-decoded bitmap drawn with [Image] — no Coil request
 * exists inside the reel, so nothing can fail, cancel or restart mid-spin.
 */
@Composable
private fun SlotReel(
    winnerBitmap: ImageBitmap?,
    bitmaps: List<ImageBitmap>,
    reelIndex: Int,
    reelWidth: androidx.compose.ui.unit.Dp,
    itemHeight: androidx.compose.ui.unit.Dp,
    position: Float,
    isWhirling: Boolean,
    flashWin: Boolean,
) {
    val density = LocalDensity.current
    val itemHeightPx = with(density) { itemHeight.toPx() }
    val accent = highlightAccentColor()

    // Row the window starts on (fractional — the window itself glides). The
    // drive position is defined so the landing sits at the window's *middle*
    // row: base = position - 1 puts the landing row (base + 1) in the center.
    val baseRow = (position - 1f).coerceAtLeast(0f)

    // The strip: three visible rows plus one spare above and below, all drawn
    // from the pool by modulo so the strip never re-composes and always has
    // a cover to show. The winner takes the landing row, everywhere else the
    // pool cycles with a per-reel offset so neighbouring reels differ.
    val pool = bitmaps.ifEmpty { winnerPoolFallback(winnerBitmap) }
    val stripRows = 5
    val baseInt = baseRow.toInt()
    val frac = baseRow - baseInt

    // Win ring: accent border while the flash runs, after the last reel settles.
    val borderColor by animateColorAsState(
        targetValue = if (flashWin) accent.copy(alpha = 0.85f) else Color.Transparent,
        animationSpec = tween(300),
        label = "reelWinRing",
    )

    Box(
        modifier = Modifier
            .width(reelWidth)
            .height(itemHeight * 3)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
            .border(BorderStroke(2.dp, borderColor), RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .graphicsLayer {
                    // Fractional part moves the strip smoothly between rows.
                    translationY = -frac * itemHeightPx
                    if (isWhirling && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        // Speed suggestion: a short vertical blur during the
                        // whirl phase only. 12px at this scale blurs the tiles
                        // into streaks without smearing the deceleration.
                        // RenderEffect exists from API 31; below it the reels
                        // simply spin sharp, which still reads fine.
                        // Use the 3-arg overload: the 4-arg overload's input-effect parameter
                        // is non-null under compileSdk 37, and null means "no input effect".
                        renderEffect = android.graphics.RenderEffect
                            .createBlurEffect(0f, 12f, android.graphics.Shader.TileMode.CLAMP)
                            .asComposeRenderEffect()
                    } else {
                        renderEffect = null
                    }
                    // The strip is taller than the reel window; without a clip
                    // on the layer itself the rows above/below the window drew
                    // over the neighbouring reels and the vignette.
                    clip = true
                    shape = RoundedCornerShape(16.dp)
                }
        ) {
            // Row 0 is one row above the window's top: the fractional glide
            // between rows needs a spare row visible at both ends.
            for (row in baseInt - 1 until baseInt + stripRows) {
                Box(
                    modifier = Modifier
                        .width(reelWidth)
                        .height(itemHeight),
                ) {
                    val bitmap = when {
                        winnerBitmap == null -> null
                        row == winnerLandingRow(reelIndex) -> winnerBitmap
                        else -> pool[(row + reelIndex * 5).mod(pool.size)]
                    }
                    bitmap?.let { bmp ->
                        Image(
                            bitmap = bmp,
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

/** Landing row of reel [reelIndex]: the winner's row when it stops. */
private fun winnerLandingRow(reelIndex: Int): Int =
    kotlin.math.ceil(ReelTimings[reelIndex].travel).toInt()

/** Fallback pool when every pool cover failed to decode: just the winner. */
private fun winnerPoolFallback(winnerBitmap: ImageBitmap?): List<ImageBitmap> =
    if (winnerBitmap != null) listOf(winnerBitmap) else emptyList()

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
