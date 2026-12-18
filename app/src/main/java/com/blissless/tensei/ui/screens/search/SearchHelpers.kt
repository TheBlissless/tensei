package com.blissless.tensei.ui.screens.search

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.blissless.tensei.R
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.ui.theme.MangaStatusLabels
import com.blissless.tensei.ui.theme.StatusLabels
import com.blissless.tensei.ui.theme.statusColorOnArtwork

// Small label/formatting helpers for search result cards.



// ─────────────────────────────────────────────────────────────────────────
// Small helpers
// ─────────────────────────────────────────────────────────────────────────

/**
 * Badge text for a tracked title, or `null` when the card should show no status
 * indicator at all — either the user disabled status colours or the title has no
 * list status. Returning `null` (rather than a grey fallback label) is what keeps
 * untracked cards free of a status stripe/chip.
 */
@Composable
internal fun resolvedStatusLabel(status: String?, isManga: Boolean, show: Boolean): String? {
    // The label is returned whenever the media has a tracked status, INDEPENDENTLY of the
    // show-status-colors setting. The setting only gates the colored stripe at the top of
    // the card (via resolvedStatusTint returning Color.Transparent when off); the chip
    // itself still renders with a white fallback color so the user can always see which of
    // their tracked media a search result is. Previously this helper returned null when
    // `show == false`, which made the chip disappear entirely along with the stripe.
    if (status == null) return null
    return (if (isManga) MangaStatusLabels[status] else StatusLabels[status]) ?: status
}


/** Status tint for a tracked title, or transparent when it should not be drawn. */
@Composable
internal fun resolvedStatusTint(status: String?, show: Boolean): Color =
    if (show && status != null) statusColorOnArtwork(status) else Color.Transparent


internal fun animeTitle(anime: ExploreAnime, preferEnglishTitles: Boolean): String = when {
    preferEnglishTitles && !anime.titleEnglish.isNullOrEmpty() -> anime.titleEnglish
    anime.title.isNotEmpty() -> anime.title
    !anime.titleEnglish.isNullOrEmpty() -> anime.titleEnglish
    else -> "Unknown"
}


@Composable
internal fun animeMeta(anime: ExploreAnime): String = listOfNotNull(
    anime.format?.replace("_", " "),
    anime.year?.toString(),
    when {
        anime.episodes > 0 && anime.format?.uppercase() != "MOVIE" ->
            stringResource(R.string.search_episode_count, anime.episodes)
        anime.status == "RELEASING" && anime.format?.uppercase() != "MOVIE" ->
            stringResource(R.string.search_ongoing)
        else -> null
    },
).joinToString("  \u2022  ")


@Composable
internal fun mangaMeta(manga: MangaExploreMedia): String = listOfNotNull(
    manga.format?.replace("_", " "),
    (manga.seasonYear ?: manga.startDate?.year)?.toString(),
    // Ongoing manga show "Ongoing" in place of the chapter count — while a series
    // is releasing the count is provisional (and usually missing from AniList).
    if (manga.status == "RELEASING") stringResource(R.string.search_ongoing)
    else manga.chapters?.takeIf { it > 0 }?.let { stringResource(R.string.search_chapter_count, it) },
).joinToString("  \u2022  ")
