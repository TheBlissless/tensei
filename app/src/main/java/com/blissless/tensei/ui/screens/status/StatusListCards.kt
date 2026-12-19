package com.blissless.tensei.ui.screens.status

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.blissless.tensei.R
import com.blissless.tensei.data.models.AnimeMedia
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.ui.components.HomeAnimeCardBounds
import com.blissless.tensei.ui.components.HomeStatusColors
import com.blissless.tensei.ui.components.RailCardTitle
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.components.TenseiScrimChip
import com.blissless.tensei.ui.components.animeEpisodeProgressText
import com.blissless.tensei.ui.dialogs.userScoreToDisplay
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.ratingBadgeColor
import com.blissless.tensei.ui.theme.tenseiColors

// Anime/manga cards for the status list screen.


@Composable
internal fun StatusListAnimeCard(
    anime: AnimeMedia,
    listType: String,
    showStatusColors: Boolean,
    preferEnglishTitles: Boolean,
    showUserRating: Boolean = true,
    onClick: (HomeAnimeCardBounds?) -> Unit,
    onPlayClick: () -> Unit,
    onStatusClick: () -> Unit
) {
    val context = LocalContext.current
    var cardBounds by remember { mutableStateOf<android.graphics.RectF?>(null) }
    val statusColor = HomeStatusColors.getColor(listType)

    val progressText = animeEpisodeProgressText(anime, listType)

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
                            HomeAnimeCardBounds(anime.id, anime.cover, cardBounds!!)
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

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(80.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))
                            )
                        )
                )

                // Top Row: Episode Counter (left) + Rating (right), both on the
                // shared scrim-chip recipe the Explore rails use.
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(Spacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    if (progressText.isNotEmpty()) {
                        TenseiScrimChip(text = progressText)
                    }

                    // Rating (right): the user's own list rating by default (none while
                    // unrated), or the AniList/MAL average when the toggle in the app bar
                    // switches the list to public ratings.
                    if (showUserRating) {
                        userScoreToDisplay(anime.userScore)?.takeIf { it > 0 }?.let { rating ->
                            TenseiScrimChip(
                                text = rating.toString(),
                                leadingIcon = Icons.Default.Star,
                                color = ratingBadgeColor()
                            )
                        }
                    } else if (anime.averageScore != null && anime.averageScore > 0) {
                        TenseiScrimChip(
                            text = String.format(java.util.Locale.US, "%.1f", anime.averageScore / 10.0),
                            leadingIcon = Icons.Default.Star,
                            color = tenseiColors.rating
                        )
                    }
                }

                if (showStatusColors) {
                    // Status stripe under the top badge row. Padding comes before
                    // height: the old order (height first) left the stripe with
                    // negative height, so it never rendered at all.
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(top = 52.dp)
                            .height(3.dp)
                            .background(statusColor)
                    )
                }

                // Bottom Row: Edit Status Button (left) + Play Button (right). The card
                // itself opens the detailed screen; the play button opens the episode list.
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.sm, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(
                        onClick = onStatusClick,
                        modifier = Modifier.size(32.dp),
                        shape = RoundedCornerShape(Radius.chip),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.6f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkAdd,
                             contentDescription = stringResource(R.string.lists_change_status),
                             modifier = Modifier.size(18.dp)
                         )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    FilledTonalIconButton(
                        onClick = onPlayClick,
                        modifier = Modifier.size(32.dp),
                        shape = RoundedCornerShape(Radius.chip),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.6f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.lists_play),
                            modifier = Modifier.size(18.dp)
                         )
                    }
                }
            }
        }

        val displayTitle = if (preferEnglishTitles && !anime.titleEnglish.isNullOrEmpty()) anime.titleEnglish else anime.title
        // Same title block the rails render, so a status-list poster and a rail
        // poster are typographically identical.
        RailCardTitle(title = displayTitle)
    }
}


@Composable
internal fun StatusListMangaCard(
    manga: MangaMedia,
    listType: String,
    showStatusColors: Boolean,
    preferEnglishTitles: Boolean,
    showUserRating: Boolean = true,
    onClick: () -> Unit,
    onChaptersClick: () -> Unit,
    onStatusClick: () -> Unit
) {
    val context = LocalContext.current
    val statusColor = HomeStatusColors.getColor(listType)
    val displayMangaTitle = if (preferEnglishTitles && !manga.titleEnglish.isNullOrEmpty()) manga.titleEnglish else manga.title
    val progressText = when (listType) {
        "CURRENT" -> if (manga.totalChapters > 0) "${manga.progress} / ${manga.totalChapters}" else "Ch. ${manga.progress}"
        "COMPLETED" -> if (manga.totalChapters > 0) "${manga.totalChapters} ch." else "Ch. ${manga.progress}"
        else -> if (manga.totalChapters > 0) "${manga.totalChapters} ch." else null
    }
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
                TenseiImage(
                    model = remember(manga.cover) {
                        ImageRequest.Builder(context)
                            .data(manga.cover)
                            .memoryCacheKey(manga.cover)
                            .diskCacheKey(manga.cover)
                            .crossfade(false)
                            .build()
                    },
                    contentDescription = displayMangaTitle,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(80.dp)
                        .background(Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))))
                )

                // Top Row: Chapter Counter (left) + Rating (right), both on the
                // shared scrim-chip recipe.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(Spacing.sm)
                ) {
                    if (progressText != null) {
                        TenseiScrimChip(
                            text = progressText,
                            modifier = Modifier.align(Alignment.TopStart)
                        )
                    }

                    // Rating (top right): the user's own list rating by default (none
                    // while unrated), or the AniList/MAL average when the toggle in the
                    // app bar switches the list to public ratings.
                    if (showUserRating) {
                        userScoreToDisplay(manga.userScore)?.takeIf { it > 0 }?.let { rating ->
                            TenseiScrimChip(
                                text = rating.toString(),
                                leadingIcon = Icons.Default.Star,
                                color = ratingBadgeColor(),
                                modifier = Modifier.align(Alignment.TopEnd)
                            )
                        }
                    } else if (manga.averageScore != null && manga.averageScore > 0) {
                        TenseiScrimChip(
                            text = String.format(java.util.Locale.US, "%.1f", manga.averageScore / 10.0),
                            leadingIcon = Icons.Default.Star,
                            color = tenseiColors.rating,
                            modifier = Modifier.align(Alignment.TopEnd)
                        )
                    }
                }

                if (showStatusColors) {
                    // Status stripe under the top badge row (padding before height —
                    // see the anime card).
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(top = 52.dp)
                            .height(3.dp)
                            .background(statusColor)
                    )
                }

                // Bottom Row: Edit Status Button (left) + Play Button (right). The card
                // itself opens the detailed screen; the play button opens the chapter list.
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.sm, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(
                        onClick = onStatusClick,
                        modifier = Modifier.size(32.dp),
                        shape = RoundedCornerShape(Radius.chip),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.6f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkAdd,
                             contentDescription = stringResource(R.string.lists_change_status),
                             modifier = Modifier.size(18.dp)
                         )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    FilledTonalIconButton(
                        onClick = onChaptersClick,
                        modifier = Modifier.size(32.dp),
                        shape = RoundedCornerShape(Radius.chip),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.6f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.lists_play),
                            modifier = Modifier.size(18.dp)
                         )
                    }
                }
            }
        }
        RailCardTitle(title = displayMangaTitle)
    }
}
