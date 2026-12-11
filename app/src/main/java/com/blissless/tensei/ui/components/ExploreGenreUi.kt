package com.blissless.tensei.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SentimentSatisfied
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.blissless.tensei.R

/**
 * Shared Kitsu genre display data for the Explore screens.
 *
 * Personalized genre rows are keyed by Kitsu category slugs (e.g. "science-fiction"),
 * so both the anime and manga screens resolve their labels and icons through these
 * helpers instead of hard-coding one map per media type.
 */

@Composable
fun kitsuGenreLabel(slug: String): String = when (slug) {
    "action" -> stringResource(R.string.explore_genre_action)
    "adventure" -> stringResource(R.string.explore_genre_adventure)
    "comedy" -> stringResource(R.string.explore_genre_comedy)
    "drama" -> stringResource(R.string.explore_genre_drama)
    "ecchi" -> stringResource(R.string.explore_genre_ecchi)
    "fantasy" -> stringResource(R.string.explore_genre_fantasy)
    "horror" -> stringResource(R.string.explore_genre_horror)
    "magical-girl" -> stringResource(R.string.explore_genre_magical_girl)
    "mecha" -> stringResource(R.string.explore_genre_mecha)
    "music" -> stringResource(R.string.explore_genre_music)
    "mystery" -> stringResource(R.string.explore_genre_mystery)
    "psychological" -> stringResource(R.string.explore_genre_psychological)
    "romance" -> stringResource(R.string.explore_genre_romance)
    "science-fiction" -> stringResource(R.string.explore_genre_scifi)
    "seinen" -> stringResource(R.string.explore_genre_seinen)
    "slice-of-life" -> stringResource(R.string.explore_genre_slice_of_life)
    "sports" -> stringResource(R.string.explore_genre_sports)
    "supernatural" -> stringResource(R.string.explore_genre_supernatural)
    "thriller" -> stringResource(R.string.explore_genre_thriller)
    else -> slug.replace('-', ' ').replaceFirstChar { it.uppercase() }
}

fun kitsuGenreIcon(slug: String): ImageVector = when (slug) {
    "action" -> Icons.Default.Whatshot
    "adventure" -> Icons.Default.Landscape
    "comedy" -> Icons.Default.SentimentSatisfied
    "drama" -> Icons.Default.Theaters
    "ecchi" -> Icons.Default.Favorite
    "fantasy" -> Icons.Default.AutoAwesome
    "horror" -> Icons.Default.Warning
    "magical-girl" -> Icons.Default.AutoAwesome
    "mecha" -> Icons.Default.RocketLaunch
    "music" -> Icons.Default.MusicNote
    "mystery" -> Icons.Default.Search
    "psychological" -> Icons.Default.Psychology
    "romance" -> Icons.Default.Favorite
    "science-fiction" -> Icons.Default.Explore
    "seinen" -> Icons.AutoMirrored.Filled.MenuBook
    "slice-of-life" -> Icons.Default.LocalCafe
    "sports" -> Icons.Default.SportsSoccer
    "supernatural" -> Icons.Default.NightsStay
    "thriller" -> Icons.Default.Visibility
    else -> Icons.AutoMirrored.Filled.MenuBook
}
