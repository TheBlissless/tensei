package com.blissless.tensei.ui.screens.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.ui.components.TenseiSectionHeader
import com.blissless.tensei.ui.components.animateRailItemOffset
import com.blissless.tensei.ui.components.navigationBarBottomPadding
import com.blissless.tensei.ui.components.railScrollTransforms
import com.blissless.tensei.ui.components.rememberCinematicAnimation
import com.blissless.tensei.ui.components.rememberRailItemCenterOffset
import com.blissless.tensei.ui.theme.Sizes
import com.blissless.tensei.ui.theme.Spacing

// Discovery view shown before any search: recent searches, trending
// rails and genre pills.



// ─────────────────────────────────────────────────────────────────────────
// Discovery (no query / no filters)
// ─────────────────────────────────────────────────────────────────────────

/**
 * Wraps a trending card with the same scroll-driven carousel motion used by
 * the home screen rails: stiff tracking while swiping, spring settle when the
 * row stops. The shared [railScrollTransforms] keeps the feel identical.
 */
@Composable
private fun SearchTrendingCardFrame(
    listState: LazyListState,
    index: Int,
    cameraDistancePx: Float,
    isScrolling: Boolean,
    label: String,
    content: @Composable () -> Unit,
) {
    val centerOffset = rememberRailItemCenterOffset(listState, index)
    val animatedOffset = animateRailItemOffset(centerOffset, isScrolling, label)
    val transforms = railScrollTransforms(animatedOffset)
    Box(
        modifier = Modifier
            .width(Sizes.railPosterWidth)
            .graphicsLayer {
                scaleX = transforms.scale
                scaleY = transforms.scale
                alpha = transforms.alpha
                translationX = transforms.translationX
                rotationY = transforms.rotationY
                cameraDistance = cameraDistancePx
            }
    ) {
        content()
    }
}

@Composable
internal fun SearchDiscovery(
    searchType: String,
    isOled: Boolean,
    recentSearches: List<String>,
    trendingAnime: List<ExploreAnime>,
    trendingManga: List<MangaExploreMedia>,
    preferEnglishTitles: Boolean,
    // Status tracking state — passed through from the parent so the trending cards on the
    // discovery view show the same status colour stripe as the actual search-result cards.
    // Without these, the discovery view's cards had no status indicator even when the user
    // had the media in their lists.
    savedAnimeMap: Map<Int, String>,
    savedAnimeByMalMap: Map<Int, String>,
    mangaTrackMap: Map<Int, String>,
    mangaTrackByMalMap: Map<Int, String>,
    showAnimeStatusColors: Boolean,
    showMangaStatusColors: Boolean,
    onQuerySelect: (String) -> Unit,
    onClearRecent: () -> Unit,
    onAnimeClick: (ExploreAnime) -> Unit,
    onMangaClick: (MangaExploreMedia) -> Unit,
    // "See all" affordance on the trending headers — opens the same list
    // screen the explore tabs use.
    onTrendingAnimeSeeAll: () -> Unit = {},
    onTrendingMangaSeeAll: () -> Unit = {},
) {
    val showAnimeTrending = searchType != "manga" && trendingAnime.isNotEmpty()
    val showMangaTrending = searchType != "anime" && trendingManga.isNotEmpty()

    // Staggered entrance for the discovery view — same cinematic language as the
    // schedule list: cards fade in, rise and settle 40ms apart as the screen opens.
    val intro = rememberCinematicAnimation("search_discovery", isVisible = true, playOncePerSession = true)

    // Trending rails use the home screen's scroll-driven carousel state: cards
    // track the swipe with a stiff spring and settle back with a soft one.
    val animeTrendingListState = rememberLazyListState()
    val mangaTrendingListState = rememberLazyListState()
    val animeTrendingScrolling by remember { derivedStateOf { animeTrendingListState.isScrollInProgress } }
    val mangaTrendingScrolling by remember { derivedStateOf { mangaTrendingListState.isScrollInProgress } }
    val trendingCameraDistancePx = with(LocalDensity.current) { 12.dp.toPx() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = navigationBarBottomPadding() + Spacing.lg),
    ) {
        if (recentSearches.isNotEmpty()) {
            item {
                TenseiSectionHeader(
                    title = stringResource(R.string.search_recent),
                    icon = Icons.Default.History,
                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Spacing.gutter),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    items(recentSearches) { query ->
                        DiscoveryPill(
                            icon = Icons.Default.History,
                            label = query,
                            isOled = isOled,
                            onClick = { onQuerySelect(query) },
                        )
                    }
                    item {
                        DiscoveryPill(
                            icon = Icons.Default.Clear,
                            label = stringResource(R.string.search_clear_recent),
                            isOled = isOled,
                            onClick = onClearRecent,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(Spacing.lg)) }
        }

        if (showAnimeTrending) {
            item {
                TenseiSectionHeader(
                    title = stringResource(R.string.search_trending_anime),
                    icon = Icons.Default.Whatshot,
                    accent = tenseiAccentColor(),
                    count = trendingAnime.size,
                    onClick = onTrendingAnimeSeeAll,
                )
            }
            item {
                LazyRow(
                    state = animeTrendingListState,
                    contentPadding = PaddingValues(horizontal = Spacing.gutter),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    itemsIndexed(trendingAnime, key = { _, anime -> anime.id }) { index, anime ->
                        // Look up the user's list status for this anime (by AniList id, with
                        // MAL-id fallback for MAL-source results). Mirrors the actual search
                        // result grid path so the discovery trending cards render the same
                        // status colour stripe.
                        val trackStatus = savedAnimeMap[anime.id] ?: savedAnimeByMalMap[anime.malId ?: anime.id]
                        SearchTrendingCardFrame(
                            listState = animeTrendingListState,
                            index = index,
                            cameraDistancePx = trendingCameraDistancePx,
                            isScrolling = animeTrendingScrolling,
                            label = "searchTrendingAnimeOffset",
                        ) {
                            SearchPosterCard(
                                title = animeTitle(anime, preferEnglishTitles),
                                cover = anime.cover,
                                score = anime.averageScore?.let { it / 10.0 },
                                year = animeYear(anime),
                                coverMeta = animeCoverMeta(anime),
                                statusTint = resolvedStatusTint(trackStatus, showAnimeStatusColors),
                                onClick = { onAnimeClick(anime) },
                                intro = intro,
                                introIndex = index,
                                titleLines = 2,
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(Spacing.lg)) }
        }

        if (showMangaTrending) {
            item {
                TenseiSectionHeader(
                    title = stringResource(R.string.search_trending_manga),
                    icon = Icons.Default.Whatshot,
                    accent = tenseiAccentColor(),
                    count = trendingManga.size,
                    onClick = onTrendingMangaSeeAll,
                )
            }
            item {
                LazyRow(
                    state = mangaTrendingListState,
                    contentPadding = PaddingValues(horizontal = Spacing.gutter),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    itemsIndexed(trendingManga, key = { _, manga -> manga.id }) { index, manga ->
                        val title = if (preferEnglishTitles && !manga.title.english.isNullOrBlank()) manga.title.english
                        else manga.title.romaji ?: stringResource(R.string.explore_unknown)
                        // Look up the user's list status for this manga (by AniList id, with
                        // MAL-id fallback). Mirrors the actual search result grid path so the
                        // discovery trending cards render the same status colour stripe.
                        val trackStatus = mangaTrackMap[manga.id] ?: mangaTrackByMalMap[manga.idMal]
                        SearchTrendingCardFrame(
                            listState = mangaTrendingListState,
                            index = index,
                            cameraDistancePx = trendingCameraDistancePx,
                            isScrolling = mangaTrendingScrolling,
                            label = "searchTrendingMangaOffset",
                        ) {
                            SearchPosterCard(
                                title = title,
                                cover = manga.coverImage?.large ?: manga.coverImage?.medium ?: "",
                                score = manga.averageScore?.let { it / 10.0 },
                                year = mangaYear(manga),
                                coverMeta = mangaCoverMeta(manga),
                                statusTint = resolvedStatusTint(trackStatus, showMangaStatusColors),
                                onClick = { onMangaClick(manga) },
                                intro = intro,
                                introIndex = index,
                                titleLines = 2,
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(Spacing.lg)) }
        }
    }
}
