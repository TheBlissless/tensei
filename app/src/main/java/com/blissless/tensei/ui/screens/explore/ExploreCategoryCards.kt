package com.blissless.tensei.ui.screens.explore

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.blissless.tensei.R
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.ui.components.AnimeCardBounds
import com.blissless.tensei.ui.components.RailCardTitle
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.components.TenseiScrimChip
import com.blissless.tensei.ui.components.easeOutCubic
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.ratingColorOnArtwork
import com.blissless.tensei.ui.theme.statusColor
import java.util.Locale
import kotlin.math.absoluteValue

// Poster cards (with shared-element transform) for the explore category
// lists.


@Composable
internal fun rememberCategoryCardTransform(
    index: Int,
    gridState: LazyGridState,
    isScrolling: Boolean,
    cinematicProgress: Float,
    translationYOffset: Float
): Modifier {
    val staggerDelay = minOf(index, 20) * 30f
    val staggerMs = staggerDelay / 1000f
    val rawProgress = ((cinematicProgress - staggerMs) / (1f - staggerMs))
    val easedProgress = easeOutCubic(rawProgress.coerceAtLeast(0f).coerceAtMost(1f))

    val introScale = 0.3f + easedProgress * 0.7f
    val introAlpha = easedProgress.coerceAtLeast(0f)
    val introTranslationY = translationYOffset * (1f - easedProgress)

    val centerOffset by remember {
        derivedStateOf {
            val layoutInfo = gridState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            val itemInfo = visibleItems.find { it.index == index }
            if (itemInfo != null) {
                val itemCenter = itemInfo.offset.y + itemInfo.size.height / 2
                val screenCenter = (layoutInfo.viewportSize.height / 2).toFloat()
                (itemCenter - screenCenter) / screenCenter
            } else 0f
        }
    }

    val animatedOffset by animateFloatAsState(
        targetValue = if (isScrolling) centerOffset.coerceIn(-2f, 2f) else 0f,
        animationSpec = if (isScrolling) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
        } else {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
        },
        label = "centerOffset"
    )

    val scrollScale = 1f - (animatedOffset.absoluteValue * 0.15f).coerceAtMost(0.15f)
    val scrollAlpha = 1f - (animatedOffset.absoluteValue * 0.3f).coerceAtMost(0.4f)
    val scrollParallax = animatedOffset * 20f
    val finalScale = scrollScale * introScale
    val finalAlpha = (scrollAlpha * introAlpha).coerceIn(0f, 1f)
    val finalTranslationY = scrollParallax + introTranslationY

    return Modifier.graphicsLayer {
        scaleX = finalScale
        scaleY = finalScale
        alpha = finalAlpha
        translationY = finalTranslationY
    }
}


@Composable
internal fun ExploreCategoryAnimeCard(
    anime: ExploreAnime,
    currentStatus: String?,
    showStatusColors: Boolean,
    preferEnglishTitles: Boolean,
    onClick: (AnimeCardBounds?) -> Unit
) {
    val context = LocalContext.current
    var cardBounds by remember { mutableStateOf<android.graphics.RectF?>(null) }
    val hasStatus = currentStatus != null
    // No status -> no top stripe; a null status would otherwise resolve to the theme outline.
    val listStatusColor = if (showStatusColors && hasStatus) statusColor(currentStatus) else Color.Transparent

    val episodeText = remember(anime.latestEpisode, anime.episodes) {
        when {
            anime.latestEpisode != null && anime.latestEpisode > 0 -> context.getString(R.string.explore_episode_short, anime.latestEpisode)
            anime.episodes > 0 -> context.getString(
                if (anime.episodes == 1) R.string.explore_episode_count_one else R.string.explore_episode_count_other,
                anime.episodes
            )
            // No episode count published yet -> the series is still airing.
            else -> context.getString(R.string.explore_ongoing)
        }
    }

    val imageRequest = remember(anime.cover) {
        ImageRequest.Builder(context)
            .data(anime.cover)
            .memoryCacheKey(anime.cover)
            .diskCacheKey(anime.cover)
            .crossfade(false)
            .build()
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Card(
            shape = Radius.posterShape,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(140f / 195f)
                .clip(Radius.posterShape)
                .clickable {
                    onClick(
                        if (cardBounds != null && cardBounds!!.width() > 0 && cardBounds!!.height() > 0) {
                            AnimeCardBounds(anime.id, anime.cover, cardBounds!!)
                        } else null
                    )
                }
                .onGloballyPositioned { coordinates ->
                    val position = coordinates.positionInRoot()
                    val size = coordinates.size
                    cardBounds = android.graphics.RectF(
                        position.x,
                        position.y,
                        position.x + size.width,
                        position.y + size.height
                    )
                }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                TenseiImage(
                    model = imageRequest,
                    contentDescription = anime.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Top row: episode count (or "Ongoing") on the left, rating on
                // the right — the only badges on the poster now.
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(Spacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    TenseiScrimChip(text = episodeText)

                    anime.averageScore?.takeIf { it > 0 }?.let { score ->
                        TenseiScrimChip(
                            text = String.format(Locale.US, "%.1f", score / 10.0),
                            color = ratingColorOnArtwork(),
                            leadingIcon = Icons.Default.Star
                        )
                    }
                }

                if (showStatusColors && listStatusColor != Color.Transparent) {
                    // Status stripe under the top badge row (padding before
                    // height — the old order left it with zero height, so it
                    // never rendered).
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(top = 52.dp)
                            .height(3.dp)
                            .background(listStatusColor)
                    )
                }
            }
        }

        val displayTitle = if (preferEnglishTitles && !anime.titleEnglish.isNullOrEmpty()) anime.titleEnglish else anime.title
        // Same title block the rails render.
        RailCardTitle(title = displayTitle)
    }
}


@Composable
internal fun ExploreCategoryMangaCard(
    manga: MangaExploreMedia,
    preferEnglishTitles: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val title = if (preferEnglishTitles && !manga.title.english.isNullOrBlank()) manga.title.english
               else manga.title.romaji ?: stringResource(R.string.explore_unknown)
    val coverUrl = manga.coverImage?.extraLarge ?: manga.coverImage?.large ?: manga.coverImage?.medium ?: ""

    Column(modifier = Modifier.fillMaxWidth()) {
        Card(
            shape = Radius.posterShape,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(140f / 195f)
                .clip(Radius.posterShape)
                .clickable(onClick = onClick)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (coverUrl.isNotEmpty()) {
                    TenseiImage(
                        model = remember(coverUrl) {
                            ImageRequest.Builder(context)
                                .data(coverUrl)
                                .memoryCacheKey(coverUrl)
                                .diskCacheKey(coverUrl)
                                .crossfade(false)
                                .build()
                        },
                        contentDescription = title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) { Text(stringResource(R.string.explore_na), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                // Top row, mirroring the anime card: chapter count (or
                // "Ongoing") on the left, rating on the right.
                TenseiScrimChip(
                    text = if (manga.chapters != null && manga.chapters > 0) {
                        stringResource(R.string.explore_chapter_short, manga.chapters)
                    } else {
                        stringResource(R.string.explore_ongoing)
                    },
                    modifier = Modifier.align(Alignment.TopStart).padding(Spacing.sm)
                )
                manga.averageScore?.takeIf { it > 0 }?.let { score ->
                    TenseiScrimChip(
                        text = String.format(Locale.US, "%.1f", score / 10.0),
                        color = ratingColorOnArtwork(),
                        leadingIcon = Icons.Default.Star,
                        modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.sm)
                    )
                }
            }
        }
        RailCardTitle(title = title)
    }
}
