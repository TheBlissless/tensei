package com.blissless.tensei.ui.screens.search

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.blissless.tensei.R
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.ui.theme.statusColorOnArtwork

// Small label/formatting helpers for search result cards.

/**
 * Tint for the 3dp status stripe on a tracked title — the same status colour
 * indicator the explore rails use, now in place of a status text badge.
 * Returns [Color.Transparent] when the show-status-colours setting is off,
 * which is what hides the stripe on both result and trending cards.
 */
@Composable
internal fun resolvedStatusTint(status: String?, show: Boolean): Color =
    if (show && status != null) statusColorOnArtwork(status) else Color.Transparent


internal fun animeTitle(anime: ExploreAnime, preferEnglishTitles: Boolean): String = when {
    preferEnglishTitles && !anime.titleEnglish.isNullOrEmpty() -> anime.titleEnglish
    anime.title.isNotEmpty() -> anime.title
    !anime.titleEnglish.isNullOrEmpty() -> anime.titleEnglish
    else -> "Unknown"
}

/** Year for the top-left card badge. */
internal fun animeYear(anime: ExploreAnime): String? =
    anime.year?.takeIf { it > 0 }?.toString()

/** Year for the top-left card badge (AniList season year, with fuzzy start-date fallback). */
internal fun mangaYear(manga: MangaExploreMedia): String? =
    (manga.seasonYear ?: manga.startDate?.year)?.takeIf { it > 0 }?.toString()

/** Format + episode counter overlaid along the bottom of an anime cover. */
@Composable
internal fun animeCoverMeta(anime: ExploreAnime): String = listOfNotNull(
    anime.format?.replace("_", " "),
    when {
        anime.episodes > 0 && anime.format?.uppercase() != "MOVIE" ->
            stringResource(R.string.search_episode_count, anime.episodes)
        anime.status == "RELEASING" && anime.format?.uppercase() != "MOVIE" ->
            stringResource(R.string.search_ongoing)
        else -> null
    },
).joinToString("  \u2022  ")

/** Format + chapter counter overlaid along the bottom of a manga cover. */
@Composable
internal fun mangaCoverMeta(manga: MangaExploreMedia): String = listOfNotNull(
    manga.format?.replace("_", " "),
    // Ongoing manga show "Ongoing" in place of the chapter count — while a series
    // is releasing the count is provisional (and usually missing from AniList).
    if (manga.status == "RELEASING") stringResource(R.string.search_ongoing)
    else manga.chapters?.takeIf { it > 0 }?.let { stringResource(R.string.search_chapter_count, it) },
).joinToString("  \u2022  ")
