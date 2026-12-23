package com.blissless.tensei.ui.screens.search

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.request.ImageRequest
import com.blissless.tensei.R
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.MediaTag
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.TenseiType
import com.blissless.tensei.ui.theme.highlightAccentColor
import com.blissless.tensei.ui.theme.onArtworkColor
import com.blissless.tensei.ui.theme.ratingColorOnArtwork
import com.blissless.tensei.ui.theme.tenseiColors
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.RandomAnimeParams
import com.blissless.tensei.viewmodel.RandomAnimeResult
import com.blissless.tensei.viewmodel.fetchRandomAnime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.Random
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

// Import search theme helpers
import com.blissless.tensei.ui.screens.search.searchContainerColor
import com.blissless.tensei.ui.screens.search.searchSheetColor

/**
 * Bottom sheet for configuring the random anime recommender.
 * Lets the user pick genres, tags, format, status, year, and sort —
 * then launches the slot machine animation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RandomRecommenderSheet(
    viewModel: MainViewModel,
    isOled: Boolean,
    currentParams: RandomAnimeParams,
    onParamsChange: (RandomAnimeParams) -> Unit,
    onDismiss: () -> Unit,
    onResult: (ExploreAnime) -> Unit,
    allTags: List<MediaTag>,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var params by remember { mutableStateOf(currentParams) }
    var isSpinning by remember { mutableStateOf(false) }
    var spinError by remember { mutableStateOf<String?>(null) }
    var spinResult by remember { mutableStateOf<ExploreAnime?>(null) }
    var showSlotMachine by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = {
            if (!isSpinning && spinResult == null) onDismiss()
        },
        sheetState = sheetState,
        containerColor = searchSheetColor(isOled),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PaddingValues(start = 0.dp, top = 0.dp, end = 0.dp, bottom = Spacing.xxl)),
        ) {
            // ── Header ─────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl, vertical = Spacing.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Casino,
                        contentDescription = null,
                        tint = highlightAccentColor(),
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = stringResource(R.string.random_recommender_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (params.genres.isNotEmpty() || params.tags.isNotEmpty() || params.format != null || params.status != null || params.seasonYear != null) {
                    TextButton(onClick = {
                        params = RandomAnimeParams(sort = params.sort)
                        onParamsChange(params)
                    }) {
                        Text(
                            text = stringResource(R.string.random_recommender_clear),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // ── Active filters summary ─────────────────────────────────
            if (params.genres.isNotEmpty() || params.tags.isNotEmpty() || params.format != null || params.status != null || params.seasonYear != null) {
                ActiveFiltersSummary(params = params, isOled = isOled)
                Spacer(Modifier.height(Spacing.md))
            }

            // ── Filter sections ────────────────────────────────────────
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(PaddingValues(start = Spacing.xl, top = 0.dp, end = Spacing.xl, bottom = Spacing.xxl)),
                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
            ) {
                // Genres
                item {
                    FilterSection(
                        title = stringResource(R.string.search_genres),
                        isOled = isOled,
                        selectedCount = params.genres.size,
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
                }

                // Tags
                item {
                    FilterSection(
                        title = stringResource(R.string.search_tags),
                        isOled = isOled,
                        selectedCount = params.tags.size,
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
                }

                // Format
                item {
                    SingleSelectFilterContent(
                        title = stringResource(R.string.search_format),
                        options = listOf("TV", "TV_SHORT", "MOVIE", "OVA", "ONA", "SPECIAL", "MUSIC")
                            .map { it to it.replace("_", " ").replaceFirstChar { it.uppercase() } },
                        selectedValue = params.format,
                        isOled = isOled,
                        onSelect = { value ->
                            params = params.copy(format = value)
                            onParamsChange(params)
                        },
                    )
                }

                // Status
                item {
                    SingleSelectFilterContent(
                        title = stringResource(R.string.search_status),
                        options = listOf("FINISHED", "RELEASING", "NOT_YET_RELEASED", "CANCELLED", "HIATUS")
                            .map { it to it.replace("_", " ").replaceFirstChar { it.uppercase() } },
                        selectedValue = params.status,
                        isOled = isOled,
                        onSelect = { value ->
                            params = params.copy(status = value)
                            onParamsChange(params)
                        },
                    )
                }

                // Year
                item {
                    YearFilterContent(
                        title = stringResource(R.string.search_year),
                        selectedYear = params.seasonYear,
                        isOled = isOled,
                        onSelect = { year ->
                            params = params.copy(seasonYear = year)
                            onParamsChange(params)
                        },
                    )
                }

                // Sort
                item {
                    SingleSelectFilterContent(
                        title = stringResource(R.string.search_sort),
                        options = listOf(
                            "POPULARITY" to stringResource(R.string.search_sort_popularity),
                            "SCORE" to stringResource(R.string.search_sort_score),
                            "TRENDING" to stringResource(R.string.search_sort_trending),
                            "UPDATED_AT" to stringResource(R.string.search_sort_updated),
                            "START_DATE" to stringResource(R.string.search_sort_release_date),
                            "FAVOURITES" to stringResource(R.string.search_sort_favorites),
                            "EPISODES" to stringResource(R.string.search_sort_episode_count),
                            "TITLE_ROMAJI" to stringResource(R.string.search_sort_title),
                        ),
                        selectedValue = params.sort,
                        isOled = isOled,
                        onSelect = { value ->
                            params = params.copy(sort = value)
                            onParamsChange(params)
                        },
                    )
                }
            }

            // ── Spin button / Slot machine ─────────────────────────────
            if (!showSlotMachine) {
                SpinButton(
                    isOled = isOled,
                    isSpinning = isSpinning,
                    error = spinError,
                    onClick = {
                        spinError = null
                        isSpinning = true
                        scope.launch {
                            val result = viewModel.fetchRandomAnime(params)
                            isSpinning = false
                            when (result) {
                                is RandomAnimeResult.Success -> {
                                    spinResult = result.anime
                                    showSlotMachine = true
                                }
                                is RandomAnimeResult.RateLimited -> {
                                    spinError = stringResource(R.string.random_recommender_rate_limited)
                                }
                                is RandomAnimeResult.NoResults -> {
                                    spinError = stringResource(R.string.random_recommender_no_results)
                                }
                                is RandomAnimeResult.Error -> {
                                    spinError = stringResource(R.string.random_recommender_error, result.message)
                                }
                            }
                        }
                    },
                )
            } else {
                SlotMachineAnimation(
                    targetAnime = spinResult!!,
                    isOled = isOled,
                    onComplete = { onResult(spinResult!!) },
                    onDismiss = {
                        showSlotMachine = false
                        spinResult = null
                        spinError = null
                    },
                )
            }
        }
    }
}

/** Small summary row showing currently active filters as chips. */
@Composable
private fun ActiveFiltersSummary(params: RandomAnimeParams, isOled: Boolean) {
    val accent = highlightAccentColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        params.genres.forEach { genre ->
            ActiveFilterChip(label = genre, isOled = isOled)
        }
        params.tags.forEach { tag ->
            ActiveFilterChip(label = tag, isOled = isOled)
        }
        params.format?.let { ActiveFilterChip(label = it.replace("_", " "), isOled = isOled) }
        params.status?.let { ActiveFilterChip(label = it.replace("_", " "), isOled = isOled) }
        params.seasonYear?.let { ActiveFilterChip(label = it.toString(), isOled = isOled) }
    }
}

@Composable
private fun ActiveFilterChip(label: String, isOled: Boolean) {
    val accent = highlightAccentColor()
    Surface(
        shape = CircleShape,
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = accent)
        }
    }
}

/** Reusable filter section container with title and content. */
@Composable
private fun FilterSection(
    title: String,
    isOled: Boolean,
    selectedCount: Int,
    content: @Composable () -> Unit,
) {
    val accent = highlightAccentColor()
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (selectedCount > 0) {
                Surface(shape = CircleShape, color = accent.copy(alpha = 0.16f)) {
                    Text(text = selectedCount.toString(), style = MaterialTheme.typography.labelSmall, color = accent, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                }
            }
        }
        Spacer(Modifier.height(Spacing.sm))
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
    val accent = highlightAccentColor()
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
                modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.md),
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

        // Tag chips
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

/** Single-select filter content (format, status, sort). */
@Composable
private fun SingleSelectFilterContent(
    title: String,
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
                    .padding(horizontal = Spacing.xl, vertical = Spacing.md),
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
                .padding(horizontal = Spacing.xl, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = stringResource(R.string.search_any), style = MaterialTheme.typography.bodyLarge, color = if (selectedValue == null) accent else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            if (selectedValue == null) {
                Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Year filter with quick-pick chips. */
@Composable
private fun YearFilterContent(
    title: String,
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
            Surface(
                modifier = Modifier.weight(1f),
                shape = Radius.controlShape,
                color = MaterialTheme.colorScheme.primary,
            ) {
                Box(modifier = Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                    Text(text = stringResource(R.string.search_action), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** The big SPIN button. */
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
            .padding(horizontal = Spacing.xl, top = Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = Radius.controlShape,
            color = containerColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            onClick = if (isSpinning) null else onClick,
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
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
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
                modifier = Modifier.padding(horizontal = Spacing.xl),
            )
        }
    }
}

/** The slot machine animation — 3 vertical reels spinning anime covers. */
@Composable
fun SlotMachineAnimation(
    targetAnime: ExploreAnime,
    isOled: Boolean,
    onComplete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val random = Random()
    val reelCount = 3
    val itemsPerReel = 15

    var reelOffsets by remember { mutableStateOf(List(reelCount) { 0f }) }
    var reelVelocities by remember { mutableStateOf(List(reelCount) { 0f }) }
    var isAnimating by remember { mutableStateOf(true) }
    var stoppedReels by remember { mutableStateOf(0) }
    var showResult by remember { mutableStateOf(false) }
    var finalReelPositions by remember { mutableStateOf<List<Int>>(emptyList()) }

    // Animation specs per reel (staggered stop times)
    val reelDurations = listOf(2500L, 3200L, 4000L)
    val itemHeight = 200.dp

    LaunchedEffect(Unit) {
        if (!isAnimating) return@LaunchedEffect

        val totalDuration = reelDurations.maxOrNull() ?: 4000L
        val startTime = System.currentTimeMillis()

        while (isAnimating) {
            val elapsed = System.currentTimeMillis() - startTime

            val newOffsets = mutableListOf<Float>()
            val newVelocities = mutableListOf<Float>()
            var newlyStopped = 0

            for (i in 0 until reelCount) {
                val reelProgress = (elapsed.toFloat() / reelDurations[i]).coerceIn(0f, 1f)
                val easedProgress = if (reelProgress >= 1f) 1f else Easing.OutCubic.transform(reelProgress)

                val maxSpins = 20
                val offset = maxSpins * easedProgress
                newOffsets.add(offset)

                val velocity = if (reelProgress < 1f) maxSpins / reelDurations[i] * 1000f else 0f
                newVelocities.add(velocity)

                if (reelProgress >= 1f) newlyStopped++
            }

            reelOffsets = newOffsets
            reelVelocities = newVelocities
            stoppedReels = newlyStopped

            if (stoppedReels == reelCount) {
                isAnimating = false
                finalReelPositions = listOf(
                    random.nextInt(itemsPerReel),
                    7,
                    random.nextInt(itemsPerReel),
                )
                delay(400)
                showResult = true
            } else {
                delay(16)
            }
        }
    }

    // ─── UI ─────────────────────────────────────────────────────────────
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (!showResult) {
            // Slot machine reels
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                (0 until reelCount).forEach { reelIndex ->
                    SlotReel(
                        reelIndex = reelIndex,
                        targetAnime = targetAnime,
                        offset = reelOffsets[reelIndex],
                        velocity = reelVelocities[reelIndex],
                        isAnimating = isAnimating,
                        finalPosition = if (!isAnimating && finalReelPositions.isNotEmpty()) finalReelPositions[reelIndex] else null,
                        itemHeight = itemHeight,
                        isOled = isOled,
                    )
                }
            }

            // Lever / spin indicator
            Spacer(Modifier.height(Spacing.xl))
            AnimatedVisibility(visible = isAnimating) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = highlightAccentColor(),
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = stringResource(R.string.random_recommender_spinning),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            // Result reveal
            ResultReveal(
                anime = targetAnime,
                isOled = isOled,
                onAddToList = {
                    onComplete()
                    onDismiss()
                },
                onDismiss = {
                    onDismiss()
                },
                onSpinAgain = {
                    showResult = false
                    isAnimating = true
                    stoppedReels = 0
                    reelOffsets = List(reelCount) { 0f }
                    reelVelocities = List(reelCount) { 0f }
                    scope.launch { delay(100); Unit }
                },
            )
        }
    }
}

/** Single vertical slot reel. */
@Composable
private fun SlotReel(
    reelIndex: Int,
    targetAnime: ExploreAnime,
    offset: Float,
    velocity: Float,
    isAnimating: Boolean,
    finalPosition: Int?,
    itemHeight: androidx.compose.ui.unit.Dp,
    isOled: Boolean,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val itemHeightPx = density.run { itemHeight.toPx() }
    val visibleItems = 3
    val totalHeight = itemHeightPx * visibleItems

    val translationY = -offset * itemHeightPx

    Box(
        modifier = Modifier
            .width(140.dp)
            .height(totalHeight.toInt().dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column {
            val totalItems = 30
            (0 until totalItems).forEach { index ->
                val isTarget = !isAnimating && finalPosition != null && index == finalPosition
                val coverUrl = if (isTarget) targetAnime.cover else targetAnime.cover
                val title = if (isTarget) targetAnime.title ?: "???" else "???"

                Box(
                    modifier = Modifier
                        .width(140.dp)
                        .height(itemHeight)
                        .clip(RoundedCornerShape(16.dp)),
                ) {
                    if (coverUrl.isNotBlank()) {
                        TenseiImage(
                            model = ImageRequest.Builder(context)
                                .data(coverUrl)
                                .memoryCacheKey(coverUrl)
                                .build(),
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    // Dark gradient overlay
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.7f),
                                    )
                                )
                            ),
                    )
                    // Title at bottom for target
                    if (isTarget) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(Spacing.sm).align(Alignment.BottomStart),
                        )
                    }
                }
            }
        }
        .graphicsLayer {
            translationY = translationY
        }
    }
}

/** Result reveal after the slot machine stops. */
@Composable
private fun ResultReveal(
    anime: ExploreAnime,
    isOled: Boolean,
    onAddToList: () -> Unit,
    onDismiss: () -> Unit,
    onSpinAgain: () -> Unit,
) {
    val context = LocalContext.current
    val accent = highlightAccentColor()

    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Big reveal card
        Surface(
            shape = Radius.cardShape,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .width(300.dp)
                .aspectRatio(2f / 3f)
                .clip(Radius.cardShape),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (anime.cover.isNotBlank()) {
                    TenseiImage(
                        model = ImageRequest.Builder(context)
                            .data(anime.cover)
                            .memoryCacheKey(anime.cover)
                            .build(),
                        contentDescription = anime.title,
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
                    verticalArrangement = Arrangement.End,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = anime.titleEnglish ?: anime.title ?: stringResource(R.string.explore_unknown),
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
                        anime.year?.let { y ->
                            Text(text = y.toString(), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
                            Text(text = " • ", color = Color.White.copy(alpha = 0.4f), style = MaterialTheme.typography.bodyMedium)
                        }
                        anime.averageScore?.let { score ->
                            Text(
                                text = "★ ${String.format(Locale.US, "%.1f", score / 10.0)}",
                                color = ratingColorOnArtwork(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(text = " • ", color = Color.White.copy(alpha = 0.4f), style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            text = anime.format?.replace("_", " ") ?: "TV",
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
                color = accent,
                onClick = onAddToList,
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(text = stringResource(R.string.random_recommender_add_to_list), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.md))

        // Dismiss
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