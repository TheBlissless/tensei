package com.blissless.tensei.ui.screens.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.blissless.tensei.R
import com.blissless.tensei.ui.components.SkeletonBlock
import com.blissless.tensei.ui.components.TenseiEmptyState
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.components.TenseiScrimChip
import com.blissless.tensei.ui.components.easeOutCubic
import com.blissless.tensei.ui.components.navigationBarBottomPadding
import com.blissless.tensei.ui.components.shimmer
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.TenseiType
import com.blissless.tensei.ui.theme.artworkGradient
import com.blissless.tensei.ui.theme.highlightAccentColor
import com.blissless.tensei.ui.theme.onArtworkColor
import com.blissless.tensei.ui.theme.ratingColorOnArtwork
import com.blissless.tensei.ui.theme.tenseiColors
import java.util.Locale

// Reusable search UI components: header, type toggle, filter chips,
// results grid, poster card, skeleton, empty state.



// ─────────────────────────────────────────────────────────────────────────
// Header + controls
// ─────────────────────────────────────────────────────────────────────────

@Composable
internal fun SearchHeader(
    query: String,
    isOled: Boolean,
    isListening: Boolean = false,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit,
    onVoiceSearch: () -> Unit,
    onRandomize: () -> Unit,
    onSearchAction: () -> Unit,
    focusRequester: FocusRequester,
    // searchType-aware placeholder — switches between "Search anime..." / "Search manga..."
    // / "Search anime & manga..." based on the active tab. Defaulted to the legacy
    // search_query_hint string so any caller that doesn't pass it still compiles.
    placeholder: String = "",
) {
    val accent = highlightAccentColor()
    // The field rim and search glyph pick up the accent only while a query is
    // being typed, mirroring the schedule screen's tonal chip language: neutral
    // at rest, accent-tinted when active.
    val isTyping = query.isNotEmpty()
    val rimColor by animateColorAsState(
        targetValue = if (isTyping) accent.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        animationSpec = tween(220),
        label = "searchFieldRim",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = Spacing.gutter, end = Spacing.gutter, top = Spacing.sm, bottom = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // Search field keeps navigation, text, clear and speech-to-text inside it.
        // The randomizer lives as a separate button to the right of the bar.
        Surface(
            modifier = Modifier.weight(1f).height(52.dp),
            // YouTube Music uses a fully rounded search field, not the app's
            // standard 12dp control radius.
            shape = RoundedCornerShape(percent = 50),
            color = searchContainerColor(isOled),
            border = BorderStroke(1.dp, rimColor),
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(start = 2.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.search_close),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(2.dp))
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.weight(1f).focusRequester(focusRequester),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchAction() }),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    text = if (isListening) stringResource(R.string.search_voice_prompt)
                                    else placeholder.ifEmpty { stringResource(R.string.search_query_hint) },
                                    color = if (isListening) accent.copy(alpha = 0.85f)
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                // YouTube Music-style trailing action: mic when empty, clear when text exists.
                IconButton(
                    onClick = {
                        if (query.isNotEmpty()) {
                            if (isListening) onVoiceSearch()
                            onClear()
                        } else {
                            onVoiceSearch()
                        }
                    },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = if (query.isNotEmpty()) Icons.Default.Clear else Icons.Default.Mic,
                        contentDescription = stringResource(
                            if (query.isNotEmpty()) R.string.search_clear else R.string.search_voice_search
                        ),
                        tint = when {
                            query.isNotEmpty() -> MaterialTheme.colorScheme.onSurfaceVariant
                            isListening -> MaterialTheme.colorScheme.error
                            else -> accent
                        },
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        // Separate randomizer action to the right of the search bar.
        // Same 52dp height as the search bar so the two controls align as a pair.
        Surface(
            modifier = Modifier.size(52.dp),
            shape = CircleShape,
            color = searchContainerColor(isOled),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                IconButton(
                    onClick = onRandomize,
                    modifier = Modifier.size(52.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = stringResource(R.string.search_random),
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}


@Composable
internal fun SearchFilterChipRow(
    searchType: String,
    filters: SearchFilters,
    activeFilterCount: Int,
    isOled: Boolean,
    onOpenSheet: (SearchSheet) -> Unit,
    // Wired to clearAllFilters() at the call site. Previously the Reset chip called
    // onOpenSheet(SearchSheet.NONE), which is a no-op — the when(activeSheet) block
    // handles NONE as `Unit`, so the button did nothing. Now it actually clears the
    // active filters (sort / format / status / genres / tags / year) while preserving
    // the current query, then the calling composable re-runs the search via
    // clearAllFilters → resetResultState.
    onReset: () -> Unit,
) {
    val typeLabelRes = when (searchType) {
        "anime" -> R.string.search_tab_anime
        "manga" -> R.string.search_tab_manga
        else -> R.string.search_tab_both
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = Spacing.gutter,
            end = Spacing.gutter,
            top = Spacing.xs,
            bottom = Spacing.xs,
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // Media type is the first chip so it reads like every other filter:
        // tap it and pick Anime / Manga / Both from a sheet.
        item {
            FilterChip(
                label = stringResource(typeLabelRes),
                active = searchType != "both",
                isOled = isOled,
                onClick = { onOpenSheet(SearchSheet.TYPE) },
            )
        }
        item {
            FilterChip(
                label = stringResource(
                    ALL_SORT_OPTIONS.find { it.key == filters.sort }?.labelRes
                        ?: R.string.search_sort_popularity
                ),
                active = !filters.isDefaultSort,
                isOled = isOled,
                onClick = { onOpenSheet(SearchSheet.SORT) },
                tailIcon = if (filters.sortDirection == SortDirection.DESC) {
                    Icons.Default.ArrowDownward
                } else {
                    Icons.Default.ArrowUpward
                },
            )
        }
        item {
            FilterChip(
                label = filters.format?.replace("_", " ")?.replaceFirstChar { it.uppercase() }
                    ?: stringResource(R.string.search_format),
                active = filters.format != null,
                isOled = isOled,
                onClick = { onOpenSheet(SearchSheet.FORMAT) },
            )
        }
        item {
            FilterChip(
                label = filters.status?.replace("_", " ")?.replaceFirstChar { it.uppercase() }
                    ?: stringResource(R.string.search_status),
                active = filters.status != null,
                isOled = isOled,
                onClick = { onOpenSheet(SearchSheet.STATUS) },
            )
        }
        item {
            FilterChip(
                label = stringResource(R.string.search_genres),
                active = filters.genres.isNotEmpty(),
                count = filters.genres.size,
                isOled = isOled,
                onClick = { onOpenSheet(SearchSheet.GENRE) },
            )
        }
        item {
            FilterChip(
                label = stringResource(R.string.search_tags),
                active = filters.tags.isNotEmpty(),
                count = filters.tags.size,
                isOled = isOled,
                onClick = { onOpenSheet(SearchSheet.TAG) },
            )
        }
        item {
            FilterChip(
                label = filters.seasonYear.ifBlank { stringResource(R.string.search_year) },
                active = filters.seasonYear.isNotBlank(),
                isOled = isOled,
                onClick = { onOpenSheet(SearchSheet.YEAR) },
            )
        }
        if (activeFilterCount > 0) {
            item {
                // Reset chip — wired to onReset (clears all filters). Previously this called
                // onOpenSheet(SearchSheet.NONE) which is a no-op. Now it actually clears the
                // active filters when tapped. Visually distinct as a destructive action: the
                // border + icon + text all use tenseiColors.destructive so the user knows this
                // wipes the active filter selection. The container stays transparent so it
                // doesn't compete visually with the active FilterChips next to it.
                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, tenseiColors.destructive.copy(alpha = 0.5f)),
                    onClick = onReset,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = null,
                            tint = tenseiColors.destructive,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Text(
                            text = stringResource(R.string.search_reset),
                            style = MaterialTheme.typography.labelLarge,
                            color = tenseiColors.destructive,
                        )
                    }
                }
            }
        }
    }
}


/**
 * Tonal rimmed filter chip that opens a bottom sheet. Same language as the
 * schedule screen's chips: an 8dp-radius container with a hairline rim at
 * rest and a translucent accent fill + accent rim while active, instead of
 * the old fully-rounded pills.
 */
@Composable
private fun FilterChip(
    label: String,
    active: Boolean,
    isOled: Boolean,
    onClick: () -> Unit,
    count: Int? = null,
    // Trailing glyph; the sort chip swaps this for an up/down arrow so the
    // active sort direction is visible without opening the sheet.
    tailIcon: ImageVector? = Icons.Default.ArrowDropDown,
) {
    val accent = highlightAccentColor()
    Surface(
        shape = Radius.chipShape,
        color = if (active) accent.copy(alpha = 0.14f) else searchContainerColor(isOled),
        border = BorderStroke(
            1.dp,
            if (active) accent.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f),
        ),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(
                start = Spacing.md,
                end = Spacing.sm,
                top = 7.dp,
                bottom = 7.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (count != null && count > 0) {
                Spacer(Modifier.width(Spacing.xs))
                Surface(shape = Radius.chipShape, color = accent.copy(alpha = 0.18f)) {
                    Text(
                        text = count.toString(),
                        style = TenseiType.badge,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (tailIcon != null) {
                Spacer(Modifier.width(Spacing.xxs))
                Icon(
                    imageVector = tailIcon,
                    contentDescription = null,
                    tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}


// ─────────────────────────────────────────────────────────────────────────
// Results
// ─────────────────────────────────────────────────────────────────────────

@Composable
internal fun ResultsGrid(
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    content: androidx.compose.foundation.lazy.grid.LazyGridScope.() -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 128.dp),
        state = gridState,
        contentPadding = PaddingValues(
            start = Spacing.gutter,
            end = Spacing.gutter,
            top = Spacing.sm,
            bottom = navigationBarBottomPadding() + Spacing.lg,
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        modifier = Modifier.fillMaxSize(),
    ) {
        content()
        if (hasMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isLoadingMore) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = highlightAccentColor(),
                        )
                    } else {
                        // Load-more follows the tonal chip language: translucent
                        // accent fill inside an accent rim, matching the filter
                        // chips and the schedule's action chips.
                        val accent = highlightAccentColor()
                        Surface(
                            shape = Radius.chipShape,
                            color = accent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                            onClick = onLoadMore,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.search_load_more),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent,
                                )
                                Spacer(Modifier.width(Spacing.xs))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


/**
 * One search result: a translucent rimmed glass card (the schedule card
 * recipe) whose artwork runs full-bleed to the card edges. Year/score badges
 * sit at the top; the title and a muted format + episode/chapter line are
 * stacked over the bottom scrim, and a tracked title's status is shown as an
 * explore-style colour stripe instead of a text badge.
 *
 * [intro] / [introIndex] drive the staggered entrance (0 → 1): each card
 * fades in, rises a few dp and settles, staggered 40ms per index — the same
 * language as the detail screen's rails and the schedule's timeline cards.
 * The defaults render the card settled (no animation), so callers that
 * don't care (e.g. sheets) keep the old behavior.
 */
@Composable
internal fun SearchPosterCard(
    title: String,
    cover: String,
    score: Double?,
    // Year rendered as a badge in the top-left corner of the artwork.
    year: String?,
    // Format + ep/chapter count overlaid at the bottom of the artwork.
    coverMeta: String,
    // Status is shown as the explore-style 3dp colour stripe, never as a text
    // badge. Transparent when the show-status-colours setting is off.
    statusTint: Color,
    onClick: () -> Unit,
    typeMarker: Boolean? = null,
    intro: Float = 1f,
    introIndex: Int = 0,
    titleLines: Int = 2,
) {
    val context = LocalContext.current
    // The stagger is capped so even deep-grid cards still get animation time
    // within the ~550ms intro window (an uncapped index could exceed it and
    // pop in instead of settling).
    val eased = if (intro >= 1f) 1f
    else easeOutCubic(((intro * 1000f - minOf(introIndex, 10) * 40f) / 1000f).coerceIn(0f, 1f))
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = eased
                scaleX = 0.94f + 0.06f * eased
                scaleY = 0.94f + 0.06f * eased
                translationY = (1f - eased) * 10.dp.toPx()
            },
        shape = Radius.cardShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        onClick = onClick,
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(topStart = Radius.card, topEnd = Radius.card)),
            ) {
                TenseiImage(
                    model = ImageRequest.Builder(context)
                        .data(cover)
                        .memoryCacheKey(cover)
                        .diskCacheKey(cover)
                        .crossfade(false)
                        .build(),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(artworkGradient(0.45f, 0f)),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        // Tall enough to seat the title above the format/episode
                        // chip with a readable scrim behind both.
                        .height(112.dp)
                        .background(artworkGradient(0f, 0.82f)),
                )

                // Status is now expressed with the same 3dp colour stripe the
                // explore rails use instead of a text badge. resolvedStatusTint
                // returns Color.Transparent when show-status-colours is OFF, so
                // the setting gates this indicator on results and trending cards.
                if (statusTint != Color.Transparent) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(statusTint),
                    )
                }

                // Year badge in the top-left corner, mirrored by the score badge
                // in the top-right corner.
                year?.let {
                    TenseiScrimChip(
                        text = it,
                        color = onArtworkColor(),
                        modifier = Modifier.align(Alignment.TopStart).padding(Spacing.sm),
                    )
                }

                score?.let {
                    TenseiScrimChip(
                        text = "\u2605 ${String.format(Locale.US, "%.1f", it)}",
                        color = ratingColorOnArtwork(),
                        modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.sm),
                    )
                }

                // Title with muted metadata beneath it, both on the artwork.
                // The title is NOT given a fixed height: a one-line name sits
                // directly on top of its metadata with no blank line below it.
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(Spacing.sm),
                ) {
                    Text(
                        text = title,
                        style = TenseiType.cardTitle,
                        color = onArtworkColor(),
                        maxLines = titleLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (coverMeta.isNotBlank() || typeMarker != null) {
                        Spacer(Modifier.height(Spacing.xxs))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            if (coverMeta.isNotBlank()) {
                                Text(
                                    text = coverMeta,
                                    style = TenseiType.cardMeta,
                                    // Translucent white reads as grey over the dark scrim.
                                    color = onArtworkColor().copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


// SearchArtworkChip has been removed — it was a private duplicate of TenseiScrimChip
// (in ui/components/TenseiTopBar.kt). SearchPosterCard calls TenseiScrimChip directly for
// the year, score and Anime/Manga type-marker chips; the latter uses the optional
// leadingIcon parameter. All other existing TenseiScrimChip callers (HomeComponents,
// CharacterStaffScreen, RelatedMediaCard) are unaffected — leadingIcon defaults to null.

@Composable
internal fun SearchResultsSkeleton() {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 128.dp),
        modifier = Modifier.fillMaxSize().shimmer(),
        contentPadding = PaddingValues(
            start = Spacing.gutter,
            end = Spacing.gutter,
            top = Spacing.sm,
            bottom = navigationBarBottomPadding() + Spacing.lg,
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        userScrollEnabled = false,
    ) {
        items(8) {
            // Mirrors the new result card: a full-bleed poster with two top badge
            // placeholders, and the title + muted metadata line over the bottom
            // scrim (no glass body below the artwork).
            Surface(
                shape = Radius.cardShape,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .clip(Radius.cardShape)
                ) {
                    SkeletonBlock(
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 0.dp,
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(Spacing.sm)
                            .width(30.dp)
                            .height(14.dp),
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(Spacing.sm)
                            .width(34.dp)
                            .height(14.dp),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(Spacing.sm),
                    ) {
                        SkeletonBlock(modifier = Modifier.fillMaxWidth(0.85f).height(12.dp))
                        Spacer(Modifier.height(Spacing.xxs))
                        SkeletonBlock(modifier = Modifier.width(64.dp).height(9.dp))
                    }
                }
            }
        }
    }
}


@Composable
internal fun SearchEmptyState(onClearFilters: () -> Unit) {
    // Uses the canonical TenseiEmptyState component (matching the rest of the app's empty
    // states) instead of a hand-rolled Box + Column + Icon + Text stack. The action button
    // lets the user clear any active filters in one tap when a search returns no results.
    TenseiEmptyState(
        icon = Icons.Default.Search,
        title = stringResource(R.string.search_no_results),
        message = stringResource(R.string.search_try_adjusting),
        actionLabel = stringResource(R.string.search_clear_filters),
        onAction = onClearFilters,
        modifier = Modifier.fillMaxSize(),
    )
}


@Composable
internal fun DiscoveryPill(
    label: String,
    isOled: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
) {
    // Same tonal rimmed chip as the filter row, so the discovery view reads as
    // one system with the controls above it.
    Surface(
        shape = Radius.chipShape,
        color = searchContainerColor(isOled),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(Spacing.xs))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
