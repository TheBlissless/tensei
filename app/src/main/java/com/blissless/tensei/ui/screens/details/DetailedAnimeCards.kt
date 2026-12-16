package com.blissless.tensei.ui.screens.details

import android.content.Intent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.blissless.tensei.R
import com.blissless.tensei.data.models.DetailedAnimeData
import com.blissless.tensei.data.models.TagData
import com.blissless.tensei.ui.components.DetailSpecGridSkeleton
import com.blissless.tensei.ui.components.DetailStatStripSkeleton
import com.blissless.tensei.ui.components.TenseiSectionHeader
import com.blissless.tensei.ui.components.anilistAnnotated
import com.blissless.tensei.ui.components.cleanAniListText
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.tenseiColors
import java.util.Locale

// The flat content sections of the anime detail screen (information, trailer,
// genres, tags, synopsis) and the missing-extension dialog. Sections are no
// longer boxed cards: a stripe header (TenseiSectionHeader) introduces each
// block and the content flows directly on the page, which is what keeps the
// modern detail layout light.

/**
 * "No Default Extension" alert dialog.
 *
 * Shown when the user tries to watch an episode but no default
 * extension or magnet extension is configured. Offers to navigate
 * to settings or cancel.
 *
 * @param onDismiss  Called when the dialog is dismissed (Cancel or backdrop)
 * @param onGoToSettings Called when the user taps "Go to Settings"
 */
@Composable
internal fun NoDefaultExtensionDialog(
    onDismiss: () -> Unit,
    onGoToSettings: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.anime_detail_no_extension_selected)) },
        text = { Text(stringResource(R.string.anime_detail_no_extension_message)) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onGoToSettings()
            }) {
                Text(stringResource(R.string.anime_detail_go_to_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.anime_detail_close))
            }
        }
    )
}

/**
 * The Information section: a flat stat strip (episodes / AniList + Kitsu scores /
 * duration) over the bento spec grid built from the anime's metadata.
 *
 * @param displayData  The detailed anime data to show
 * @param userStatusDisplay The user's own list status (e.g. "Watching", "Completed"). Null when
 *   the user has not tracked this title. The series publication status is already shown as the
 *   header badge, so it is deliberately not repeated here.
 * @param kitsuScore The Kitsu average rating (0-100) for this title, or null when the lookup
 *   found no Kitsu entry — the Kitsu stat is simply omitted then.
 * @param isMalDetail True while the MAL fallback serves this page — the primary score stat is
 *   labelled "MAL" instead of "AniList".
 * @param isLoading True while the detail fetch is still running. Sections the list data already
 *   filled in are rendered normally; only the empty ones fall back to a skeleton.
 */
@Composable
internal fun InfoCard(
    displayData: DetailedAnimeData,
    userStatusDisplay: String?,
    isLoading: Boolean = false,
    kitsuScore: Int? = null,
    isMalDetail: Boolean = false,
) {
    val locale = com.blissless.tensei.util.LocaleDate.localeOf(LocalContext.current)

    Spacer(Modifier.height(Spacing.section))
    TenseiSectionHeader(
        title = stringResource(R.string.anime_detail_information),
        subtitle = stringResource(R.string.anime_detail_overview_details),
    )
    Spacer(Modifier.height(Spacing.md))

    // ----- Stat strip (Episodes / AniList / Kitsu / Duration) -----
    val latestEp = displayData.latestEpisode?.takeIf { it > 0 }
    val totalEp = displayData.episodes.takeIf { it > 0 }
    // Releasing anime read "aired / ?": AniList has no final count while a series
    // airs, so the denominator is a question mark rather than the "Ongoing" label
    // (One Piece shows "1180 / ?"). No airing data at all yet reads "0 / ?".
    val epDisplay = when {
        latestEp != null && totalEp != null -> "$latestEp / $totalEp"
        latestEp != null && displayData.status == "RELEASING" -> "$latestEp / ?"
        latestEp != null -> "$latestEp"
        totalEp != null -> "$totalEp"
        displayData.status == "RELEASING" -> "0 / ?"
        else -> null
    }
    val durationMin = displayData.duration?.takeIf { it > 0 }
    val scoreValue = displayData.averageScore?.takeIf { it > 0 }

    val heroStats = listOfNotNull<DetailStat>(
        epDisplay?.let {
            DetailStat(
                value = it,
                label = stringResource(R.string.anime_detail_episodes),
                accent = MaterialTheme.colorScheme.primary,
            )
        },
        scoreValue?.let {
            DetailStat(
                value = String.format(Locale.US, "%.1f", it / 10.0),
                // Brand label, like the header chip — AniList unless the MAL fallback
                // serves the page, then MAL. (Kitsu follows in its own stat below.)
                label = if (isMalDetail) "MAL" else "AniList",
                accent = tenseiColors.rating,
                icon = Icons.Default.Star,
            )
        },
        kitsuScore?.let { kitsu ->
            DetailStat(
                value = String.format(Locale.US, "%.1f", kitsu / 10.0),
                label = "Kitsu",
                accent = tenseiColors.rating,
                icon = Icons.Default.Star,
            )
        },
        durationMin?.let {
            DetailStat(
                value = "${it}m",
                label = stringResource(R.string.anime_detail_duration),
                accent = MaterialTheme.colorScheme.tertiary,
            )
        },
    )

    if (heroStats.isNotEmpty()) {
        DetailStatStrip(stats = heroStats, modifier = Modifier.padding(horizontal = Spacing.gutter))
    }
    if (heroStats.isEmpty() && isLoading) {
        DetailStatStripSkeleton()
    }
    if (heroStats.isNotEmpty() || (heroStats.isEmpty() && isLoading)) {
        Spacer(Modifier.height(Spacing.md))
    }

    // ----- Bento spec grid -----
    val labelFormat = stringResource(R.string.anime_detail_format)
    val labelStatus = stringResource(R.string.anime_detail_status)
    val labelSeason = stringResource(R.string.anime_detail_season)
    val labelSource = stringResource(R.string.anime_detail_source)
    val labelStudio = stringResource(R.string.anime_detail_studio)
    val labelStarted = stringResource(R.string.anime_detail_started)
    val labelEnded = stringResource(R.string.anime_detail_ended)
    val specs = buildList {
        displayData.format?.let {
            add(
                SpecEntry(
                    label = labelFormat,
                    value = it.replace("_", " ")
                        .lowercase()
                        .replaceFirstChar { c -> c.uppercase() },
                    icon = Icons.Default.Category,
                )
            )
        }
        userStatusDisplay?.let {
            add(
                SpecEntry(
                    label = labelStatus,
                    value = it,
                    icon = Icons.Default.PlayCircle,
                )
            )
        }
        if (displayData.season != null && displayData.year != null) {
            add(
                SpecEntry(
                    label = labelSeason,
                    value = "${displayData.season.replace("_", " ").lowercase().replaceFirstChar { c -> c.uppercase() }} ${displayData.year}",
                )
            )
        }
        displayData.source?.let {
            add(
                SpecEntry(
                    label = labelSource,
                    value = it.replace("_", " ")
                        .lowercase()
                        .replaceFirstChar { c -> c.uppercase() },
                    icon = Icons.Default.Description,
                )
            )
        }
        if (displayData.studios.isNotEmpty()) {
            val studio = displayData.studios
                .filter { it.isAnimationStudio }
                .joinToString(", ") { it.name }
            if (studio.isNotEmpty()) {
                add(
                    SpecEntry(
                        label = labelStudio,
                        value = studio,
                        icon = Icons.Default.Group,
                        fullSpan = true,
                    )
                )
            }
        }
        displayData.startDate?.let {
            add(SpecEntry(label = labelStarted, value = formatDate(it, locale)))
        }
        if (displayData.status != "RELEASING" && displayData.status != "NOT_YET_RELEASED") {
            displayData.endDate?.let {
                add(SpecEntry(label = labelEnded, value = formatDate(it, locale)))
            }
        }
    }

    if (specs.isEmpty() && isLoading) {
        DetailSpecGridSkeleton()
    } else {
        SpecGrid(specs = specs, modifier = Modifier.padding(horizontal = Spacing.gutter))
    }
}

/**
 * The Trailer section: a full-width 16:9 thumbnail with a frosted-glass play
 * button. Tapping anywhere on it opens the trailer URL (usually YouTube) in
 * an external app via ACTION_VIEW.
 *
 * @param trailerUrl       The URL to open when clicked
 * @param trailerThumbnail The thumbnail image URL to display
 */
@Composable
internal fun TrailerCard(
    trailerUrl: String?,
    trailerThumbnail: String?,
) {
    val context = LocalContext.current
    Spacer(Modifier.height(Spacing.section))
    TenseiSectionHeader(
        title = stringResource(R.string.anime_detail_trailer),
        subtitle = stringResource(R.string.anime_detail_watch_the_trailer),
    )
    Spacer(Modifier.height(Spacing.md))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.gutter)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(Radius.feature))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .clickable {
                val intent = Intent(Intent.ACTION_VIEW, trailerUrl?.toUri())
                context.startActivity(intent)
            },
    ) {
        AsyncImage(
            model = trailerThumbnail ?: "",
            contentDescription = stringResource(R.string.anime_detail_trailer_thumbnail),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // Bottom scrim so the YouTube tag stays readable on any thumbnail.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                    )
                ),
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.PlayCircle,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(Spacing.xs))
            Text(
                text = stringResource(R.string.anime_detail_watch_on_youtube),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.85f),
            )
        }
        FilledIconButton(
            onClick = {
                val intent = Intent(Intent.ACTION_VIEW, trailerUrl?.toUri())
                context.startActivity(intent)
            },
            modifier = Modifier
                .align(Alignment.Center)
                .size(58.dp),
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = Color.Black.copy(alpha = 0.45f),
                contentColor = Color.White,
            ),
        ) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = stringResource(R.string.anime_detail_play_trailer),
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

/**
 * The Genres section: genre names as tonal chips.
 *
 * @param genres List of genre name strings to display
 */
@Composable
internal fun GenresCard(
    genres: List<String>,
) {
    Spacer(Modifier.height(Spacing.section))
    TenseiSectionHeader(
        title = stringResource(R.string.anime_detail_genres),
        subtitle = stringResource(R.string.anime_detail_categories_themes),
    )
    Spacer(Modifier.height(Spacing.md))
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.padding(horizontal = Spacing.gutter),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        genres.forEach { genre ->
            DetailTonalChip(
                text = genre,
                accent = MaterialTheme.colorScheme.primary,
                outlined = true,
            )
        }
    }
}

/**
 * The Tags section: tags as clickable chips (tapping one opens its
 * description sheet) with show more / less.
 *
 * @param tags            List of TagData to display
 * @param showAllTags     Whether to show all tags or just the first 2
 * @param onTagClick      Called when a tag chip is clicked
 * @param onToggleShowAll Called when "Show More"/"Show Less" is clicked
 */
@Composable
internal fun TagsCard(
    tags: List<TagData>,
    showAllTags: Boolean,
    onTagClick: (TagData) -> Unit,
    onToggleShowAll: () -> Unit,
) {
    val nonSpoilerTags = tags.filter { !it.isMediaSpoiler }
    val displayedTags = if (showAllTags) nonSpoilerTags else nonSpoilerTags.take(2)
    val remainingCount = nonSpoilerTags.size - 2

    Spacer(Modifier.height(Spacing.section))
    TenseiSectionHeader(
        title = stringResource(R.string.anime_detail_tags),
        subtitle = stringResource(R.string.anime_detail_labels_descriptors),
    )
    Spacer(Modifier.height(Spacing.md))
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.padding(horizontal = Spacing.gutter),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        displayedTags.forEach { tag ->
            DetailTonalChip(
                text = tag.name,
                accent = MaterialTheme.colorScheme.secondary,
                outlined = true,
                onClick = { onTagClick(tag) },
            )
        }
        if (remainingCount > 0 && !showAllTags) {
            DetailTonalChip(
                text = stringResource(R.string.anime_detail_more_tags, remainingCount),
                accent = MaterialTheme.colorScheme.secondary,
                onClick = onToggleShowAll,
            )
        }
    }
    if (remainingCount > 0) {
        TextButton(
            onClick = onToggleShowAll,
            modifier = Modifier.padding(horizontal = Spacing.gutter),
        ) {
            Text(
                if (showAllTags) stringResource(R.string.anime_detail_show_less) else stringResource(R.string.anime_detail_show_more),
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

/**
 * The Synopsis section: the description with read more / less.
 *
 * @param description        The raw description string (may contain HTML tags)
 * @param showFullDescription Whether to show the full description or truncate
 * @param onToggleShowFull   Called when "Read More"/"Show Less" is clicked
 */
@Composable
internal fun SynopsisCard(
    description: String,
    showFullDescription: Boolean,
    onToggleShowFull: () -> Unit,
) {
    Spacer(Modifier.height(Spacing.section))
    TenseiSectionHeader(
        title = stringResource(R.string.anime_detail_synopsis),
        subtitle = stringResource(R.string.anime_detail_story_summary),
    )
    Spacer(Modifier.height(Spacing.md))
    Column(modifier = Modifier.padding(horizontal = Spacing.gutter)) {
        val cleanDescription = cleanAniListText(description)
        Text(
            anilistAnnotated(description, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.primary),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (showFullDescription) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 22.sp,
        )
        if (cleanDescription.length > 250) {
            Spacer(Modifier.height(Spacing.xs))
            TextButton(
                onClick = onToggleShowFull,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp),
            ) {
                Text(
                    if (showFullDescription) stringResource(R.string.anime_detail_show_less) else stringResource(R.string.anime_detail_read_more),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
