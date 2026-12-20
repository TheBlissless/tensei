package com.blissless.tensei.ui.screens.profile

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.data.models.MangaFavorite
import com.blissless.tensei.ui.components.RailCardTitle
import com.blissless.tensei.ui.components.TenseiDisclosureHeader
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.components.TenseiScrimChip
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Sizes
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.tenseiColors

// Favorites tab content and cards.



@Composable
internal fun FavoritesContent(
    favorites: List<ProfileFavorite>,
    mangaFavorites: List<MangaFavorite> = emptyList(),
    preferEnglishTitles: Boolean,
    onAnimeClick: (ProfileFavorite) -> Unit,
    onRemoveFavorite: ((ProfileFavorite) -> Unit)? = null,
    onMangaClick: (MangaFavorite) -> Unit = {},
    onRemoveMangaFavorite: ((MangaFavorite) -> Unit)? = null
) {
    if (favorites.isEmpty() && mangaFavorites.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Tinted icon disc instead of a bare glyph, so the empty state
                // reads as a designed placeholder rather than missing content.
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(tenseiColors.favorite.copy(alpha = 0.10f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Favorite, contentDescription = null,
                        tint = tenseiColors.favorite.copy(alpha = 0.7f),
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(Modifier.height(Spacing.md))
                Text(
                    stringResource(R.string.profile_no_favorites),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        var animeExpanded by remember { mutableStateOf(true) }
        var mangaExpanded by remember { mutableStateOf(true) }
        val listState = rememberLazyGridState()
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            contentPadding = PaddingValues(vertical = Spacing.sm, horizontal = Spacing.xs)
        ) {
            if (favorites.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ProfileSectionHeader(
                        title = stringResource(R.string.profile_anime),
                        icon = Icons.Rounded.Movie,
                        count = favorites.size,
                        expanded = animeExpanded,
                        onClick = { animeExpanded = !animeExpanded }
                    )
                }
                if (animeExpanded) {
                    items(favorites, key = { it.id }) { anime ->
                        Box(modifier = Modifier.animateItem()) {
                            FavoriteItem(
                                anime = anime,
                                preferEnglishTitles = preferEnglishTitles,
                                onClick = { onAnimeClick(anime) },
                                onRemove = { onRemoveFavorite?.invoke(anime) }
                            )
                        }
                    }
                }
            }
            if (mangaFavorites.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ProfileSectionHeader(
                        title = stringResource(R.string.profile_manga),
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        count = mangaFavorites.size,
                        expanded = mangaExpanded,
                        onClick = { mangaExpanded = !mangaExpanded }
                    )
                }
                if (mangaExpanded) {
                    items(mangaFavorites, key = { it.id }) { manga ->
                        Box(modifier = Modifier.animateItem()) {
                            MangaFavoriteItem(
                                manga = manga,
                                preferEnglishTitles = preferEnglishTitles,
                                onClick = { onMangaClick(manga) },
                                onRemove = { onRemoveMangaFavorite?.invoke(manga) }
                            )
                        }
                    }
                }
            }
        }
    }
}


/**
 * Expand/collapse header used by the favourites and history sections.
 *
 * Now delegates to [TenseiDisclosureHeader] so it shares the stripe + count
 * pill language of every other section header in the app.
 */
@Composable
internal fun ProfileSectionHeader(
    title: String,
    icon: ImageVector,
    count: Int,
    expanded: Boolean,
    onClick: () -> Unit
) {
    TenseiDisclosureHeader(
        title = title,
        icon = icon,
        count = count,
        expanded = expanded,
        accent = com.blissless.tensei.ui.theme.highlightAccentColor(),
        onClick = onClick,
    )
}


@Composable
private fun FavoriteItem(
    anime: ProfileFavorite,
    preferEnglishTitles: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null
) {
    var showRemoveDialog by remember { mutableStateOf(false) }
    val displayTitle = if (preferEnglishTitles && !anime.titleEnglish.isNullOrEmpty()) anime.titleEnglish else anime.title
    val displayScore = anime.userScore?.let { com.blissless.tensei.ui.dialogs.userScoreToDisplay(it) }?.takeIf { it > 0 }
    val format = anime.format
    val year = anime.year

    if (showRemoveDialog && onRemove != null) {
        AlertDialog(
            onDismissRequest = { showRemoveDialog = false },
            title = { Text(stringResource(R.string.profile_remove_favorite_title)) },
            text = { Text(stringResource(R.string.profile_remove_favorite_message, anime.title)) },
            confirmButton = {
                TextButton(onClick = { showRemoveDialog = false; onRemove() }) {
                    Text(stringResource(R.string.profile_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveDialog = false }) {
                    Text(stringResource(R.string.profile_cancel))
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box {
            TenseiImage(
                model = anime.cover, contentDescription = displayTitle,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(Radius.posterShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), Radius.posterShape),
                contentScale = ContentScale.Crop
            )
            if (year != null) {
                FavoriteCoverBadge(
                    text = year.toString(),
                    icon = null,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                )
            }
            if (displayScore != null) {
                FavoriteCoverBadge(
                    text = displayScore.toString(),
                    icon = Icons.Default.Star,
                    tintColor = tenseiColors.rating,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                )
            }
            format?.let { fmt ->
                FavoriteCoverBadge(
                    text = fmt,
                    icon = Icons.Default.PlayArrow,
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                )
            }
            if (onRemove != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(Sizes.overlayButton)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showRemoveDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Favorite, stringResource(R.string.profile_remove_from_favorites), tint = tenseiColors.favorite, modifier = Modifier.size(15.dp))
                }
            }
        }
        // Same title block the Home / Explore rails render, so a favourites
        // poster and a rail poster are typographically identical.
        RailCardTitle(title = displayTitle)
    }
}


@Composable
internal fun FavoriteCoverBadge(
    text: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    tintColor: Color = Color.White,
    scrim: Color = Color.Black.copy(alpha = 0.6f)
) {
    // Delegates to the shared chip so on-artwork badges stay identical to the
    // ones the Explore rails draw (same scrim, same badge typography).
    TenseiScrimChip(
        text = text,
        modifier = modifier,
        color = tintColor,
        containerColor = scrim,
        leadingIcon = icon
    )
}
