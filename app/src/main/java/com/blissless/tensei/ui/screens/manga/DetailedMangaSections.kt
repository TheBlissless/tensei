package com.blissless.tensei.ui.screens.manga

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blissless.tensei.R
import com.blissless.tensei.data.models.MangaCharacterNode
import com.blissless.tensei.data.models.MangaDetail
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.data.models.MangaRankingEntry
import com.blissless.tensei.data.models.MangaRelation
import com.blissless.tensei.data.models.MangaStaffEdge
import com.blissless.tensei.ui.components.BannerOverlayText
import com.blissless.tensei.ui.components.RelatedMediaCard
import com.blissless.tensei.ui.components.SkeletonPill
import com.blissless.tensei.ui.components.SkeletonTextLine
import com.blissless.tensei.ui.components.StaffEdgeJobText
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.components.asRelatedMedia
import com.blissless.tensei.ui.dialogs.userScoreToDisplay
import com.blissless.tensei.ui.screens.details.DetailRail
import com.blissless.tensei.ui.screens.details.DetailTonalChip
import com.blissless.tensei.ui.screens.details.RailAvatarCard
import com.blissless.tensei.ui.screens.details.TrackingIconAction
import com.blissless.tensei.ui.theme.MangaStatusLabels
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.statusAccentFor
import com.blissless.tensei.ui.theme.statusColor
import com.blissless.tensei.ui.theme.tenseiColors
import java.util.Locale

/**
 * The large content sections of the manga detail screen's LazyColumn — header,
 * read action, tracking card, relations / recommendations / characters / staff
 * rails and the rankings list. All sections share the modern flat vocabulary
 * with the anime detail screen (stripe headers, edge-to-edge rails, tonal
 * tracking bar), so the two detail experiences read as one system.
 */

@Composable
internal fun MangaDetailHeaderItem(
    displayData: MangaDetail,
    formatDisplay: String,
    statusDisplay: String,
    isLoading: Boolean,
    resolvedChapterCount: Int?,
    isMalDetail: Boolean = false,
    onShowFullscreenImage: (String?) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.gutter),
        verticalAlignment = Alignment.Top,
    ) {
        Box {
            Surface(
                modifier = Modifier
                    .width(com.blissless.tensei.ui.screens.details.DetailCoverWidth)
                    .height(com.blissless.tensei.ui.screens.details.DetailCoverHeight)
                    .clickable { onShowFullscreenImage(displayData.cover) },
                shape = RoundedCornerShape(Radius.card),
                shadowElevation = 12.dp,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ) {
                TenseiImage(
                    model = displayData.cover,
                    contentDescription = displayData.title,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onShowFullscreenImage(displayData.cover) },
                )
            }
        }
        Spacer(Modifier.width(Spacing.lg))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(Radius.chipShape)
                    .clickable {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(
                            android.content.ClipData.newPlainText("Manga Title", displayData.title)
                        )
                    }
                    .padding(vertical = 2.dp),
            ) {
                BannerOverlayText(
                    // The title overlaps the backdrop, so it keeps its outline to stay
                    // readable on the image; off the image the outline is invisible.
                    text = displayData.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 10,
                    overflow = TextOverflow.Clip,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Default.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(start = Spacing.xs)
                        .size(15.dp)
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f), CircleShape)
                        .padding(3.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!displayData.titleEnglish.isNullOrEmpty() && displayData.titleEnglish != displayData.title) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(Radius.chipShape)
                        .clickable {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(
                                android.content.ClipData.newPlainText("Manga Title", displayData.titleEnglish)
                            )
                        }
                        .padding(vertical = 2.dp),
                ) {
                    BannerOverlayText(
                        text = displayData.titleEnglish,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 10,
                        overflow = TextOverflow.Clip,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (!displayData.titleNative.isNullOrEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(Radius.chipShape)
                        .clickable {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(
                                android.content.ClipData.newPlainText("Manga Title", displayData.titleNative)
                            )
                        }
                        .padding(vertical = 2.dp),
                ) {
                    BannerOverlayText(
                        text = displayData.titleNative,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 10,
                        overflow = TextOverflow.Clip,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier = Modifier.fillMaxWidth(),
            ) {
                displayData.averageScore?.let { score ->
                    Surface(
                        shape = Radius.chipShape,
                        color = tenseiColors.rating.copy(alpha = 0.16f),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                Icons.Default.Star,
                                contentDescription = null,
                                tint = tenseiColors.rating,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(Spacing.xs))
                            Text(
                                text = String.format(Locale.US, "%.1f", score / 10.0),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tenseiColors.rating,
                            )
                            // Source-labelled like the anime header's rating chip — AniList
                            // (MAL while the MAL fallback serves the page). The Kitsu rating
                            // moved down to the Information section's stat strip, which
                            // shows both sources side by side.
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isMalDetail) "MAL" else "AniList",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = tenseiColors.rating.copy(alpha = 0.75f),
                            )
                        }
                    }
                }
                if (displayData.averageScore == null && isLoading) {
                    SkeletonPill(width = 68.dp, height = 30.dp)
                }
                Surface(
                    shape = Radius.chipShape,
                    color = when {
                        displayData.status != null -> statusAccentFor(displayData.status).copy(alpha = 0.16f)
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    },
                ) {
                    Text(
                        text = statusDisplay,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            displayData.status != null -> statusAccentFor(displayData.status)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                val metaAlpha = MaterialTheme.colorScheme.onSurfaceVariant
                val dot = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                if (displayData.year != null) {
                    Text(displayData.year.toString(), style = MaterialTheme.typography.bodySmall, color = metaAlpha)
                }
                if (displayData.year != null && displayData.format != null) {
                    Text("•", style = MaterialTheme.typography.bodySmall, color = dot)
                }
                displayData.format?.let {
                    Text(formatDisplay, style = MaterialTheme.typography.bodySmall, color = metaAlpha)
                }
                val chapterCount = resolvedChapterCount
                // Releasing manga without a chapter count mirror the anime header:
                // the number is provisional, so an "Ongoing" label reads clearer
                // than a stale count fetched from the extension.
                val showOngoingChapters = chapterCount == null && displayData.status == "RELEASING"
                if (chapterCount != null || showOngoingChapters) {
                    Text("•", style = MaterialTheme.typography.bodySmall, color = dot)
                    Text(
                        if (chapterCount != null) {
                            stringResourceManga(R.string.manga_detail_chapters_short, chapterCount)
                        } else {
                            stringResourceManga(R.string.home_ongoing)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = metaAlpha,
                    )
                }
                if (displayData.year == null && displayData.format == null && resolvedChapterCount == null && !showOngoingChapters && isLoading) {
                    SkeletonTextLine(width = 96.dp, height = 11.dp)
                }
            }
        }
    }
}

@Composable
internal fun MangaDetailProgressItem(
    onStartReader: (chapterIndex: Int) -> Unit,
    liveProgress: Int,
) {
    Spacer(Modifier.height(Spacing.xl))
    Button(
        onClick = { onStartReader(-1) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.gutter)
            .height(52.dp),
        shape = RoundedCornerShape(Radius.card),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Spacing.sm))
        Text(
            if (liveProgress > 0) stringResourceManga(R.string.manga_detail_read_now) else stringResourceManga(R.string.manga_detail_start_reading),
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
internal fun MangaDetailStatusItem(
    isMangaFavorited: Boolean,
    liveScore: Int?,
    onFavoriteClick: () -> Unit,
    statusProgress: Int,
    statusToCheck: String?,
    totalCh: Int,
    seriesStatus: String?,
    onShowStatusDialogChange: (Boolean) -> Unit,
    onShowRatingSheetChange: (Boolean) -> Unit,
) {
    Spacer(Modifier.height(Spacing.lg))
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.gutter),
        shape = RoundedCornerShape(Radius.feature),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.08f)),
    ) {
        Column(modifier = Modifier.padding(Spacing.lg)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (statusToCheck != null) {
                    DetailTonalChip(
                        text = MangaStatusLabels[statusToCheck] ?: statusToCheck,
                        accent = statusColor(statusToCheck),
                    )
                } else {
                    Text(
                        text = stringResourceManga(R.string.manga_detail_add_to_list),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (statusToCheck != null || liveScore != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (liveScore != null) {
                            Surface(
                                shape = Radius.chipShape,
                                color = tenseiColors.rating.copy(alpha = 0.14f),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Star,
                                        contentDescription = null,
                                        tint = tenseiColors.rating,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        text = "${userScoreToDisplay(liveScore)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = tenseiColors.rating,
                                    )
                                }
                            }
                            Spacer(Modifier.width(Spacing.sm))
                        }
                        // A releasing manga has no final chapter count — AniList's
                        // number is only "published so far", so progress always
                        // reads over "?" ("371 / ?") for ongoing series instead
                        // of a total that looks final.
                        val releasing = seriesStatus == "RELEASING"
                        if (statusToCheck != null && (totalCh > 0 || releasing)) {
                            // A COMPLETED manga is fully read even if the tracker has a stale 0 progress
                            val completedProgress = if (statusToCheck == "COMPLETED" && totalCh > 0) totalCh else statusProgress.coerceAtLeast(0)
                            Text(
                                text = "$completedProgress",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (releasing) " / ?" else " / $totalCh",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Light,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(Spacing.lg))

            if (statusToCheck != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { onShowStatusDialogChange(true) },
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(Radius.control),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Icon(Icons.Outlined.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(stringResourceManga(R.string.manga_detail_change), fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(Spacing.sm))
                    TrackingIconAction(
                        icon = Icons.Default.Star,
                        active = liveScore != null && liveScore > 0,
                        activeColor = tenseiColors.rating,
                        contentDescription = stringResourceManga(R.string.manga_detail_rate),
                        onClick = { onShowRatingSheetChange(true) },
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    TrackingIconAction(
                        icon = if (isMangaFavorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        active = isMangaFavorited,
                        activeColor = tenseiColors.favorite,
                        contentDescription = stringResourceManga(R.string.manga_detail_remove_favorite_title),
                        onClick = onFavoriteClick,
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { onShowStatusDialogChange(true) },
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(Radius.control),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Icon(Icons.Outlined.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(stringResourceManga(R.string.manga_detail_add_to_list), fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(Spacing.sm))
                    TrackingIconAction(
                        icon = if (isMangaFavorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        active = isMangaFavorited,
                        activeColor = tenseiColors.favorite,
                        contentDescription = stringResourceManga(R.string.manga_detail_remove_favorite_title),
                        onClick = onFavoriteClick,
                    )
                }
            }
        }
    }
}

@Composable
internal fun MangaDetailRelationsItem(
    onRelationClick: (MangaRelation) -> Unit,
    onViewAllRelations: () -> Unit,
    preferEnglishTitles: Boolean,
    relations: List<MangaRelation>,
) {
    Spacer(Modifier.height(Spacing.section))
    DetailRail(
        title = stringResourceManga(R.string.manga_detail_relations),
        subtitle = stringResourceManga(R.string.manga_detail_connected_series),
        items = relations,
        intro = 1f,
        itemWidth = 116.dp,
        keyOf = { _, r -> r.id },
        onViewAll = onViewAllRelations,
    ) { _, relation ->
        RelatedMediaCard(
            media = relation.asRelatedMedia(),
            preferEnglishTitle = preferEnglishTitles,
            titleHeight = 32.dp,
            modifier = Modifier.fillMaxWidth(),
            // Same behaviour as the anime side: the handler decides whether
            // the target is a manga or an anime.
            onClick = { onRelationClick(relation) },
        )
    }
}

@Composable
internal fun MangaDetailRecommendationsItem(
    onViewAllRecommendations: () -> Unit,
    navigateToMangaDetail: (Int) -> Unit,
    preferEnglishTitles: Boolean,
    recommendations: List<MangaMedia>,
    intro: Float,
) {
    Spacer(Modifier.height(Spacing.section))
    DetailRail(
        title = stringResourceManga(R.string.manga_detail_recommendations),
        subtitle = stringResourceManga(R.string.manga_detail_you_might_also_enjoy),
        items = recommendations.take(20),
        intro = intro,
        itemWidth = 116.dp,
        keyOf = { _, rec -> rec.id },
        onViewAll = onViewAllRecommendations,
    ) { _, rec ->
        RelatedMediaCard(
            media = rec.asRelatedMedia(),
            preferEnglishTitle = preferEnglishTitles,
            titleHeight = 32.dp,
            modifier = Modifier.fillMaxWidth(),
            onClick = { navigateToMangaDetail(rec.id) },
        )
    }
}

@Composable
internal fun MangaDetailCharactersItem(
    onCharacterClick: (Int) -> Unit,
    onViewAllCharacters: () -> Unit,
    characters: List<MangaCharacterNode>,
    intro: Float,
    // AniList's total character count (pageInfo.total); null falls back to the page size.
    totalCount: Int? = null,
) {
    Spacer(Modifier.height(Spacing.section))
    val hasMore = when {
        totalCount != null -> totalCount > characters.size
        else -> characters.size >= 25
    }
    DetailRail(
        title = stringResourceManga(R.string.manga_detail_characters),
        subtitle = stringResourceManga(R.string.manga_detail_appearing_characters),
        items = characters,
        intro = intro,
        itemWidth = 88.dp,
        keyOf = { _, c -> c.id },
        onViewAll = onViewAllCharacters,
        count = if (hasMore) null else characters.size,
        countLabel = if (hasMore) "25+" else null,
    ) { _, character ->
        RailAvatarCard(
            imageUrl = character.image?.large,
            name = character.name?.full ?: stringResourceManga(R.string.manga_detail_unknown),
            onClick = { onCharacterClick(character.id) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun MangaDetailStaffItem(
    onStaffClick: (Int) -> Unit,
    onViewAllStaff: () -> Unit,
    staff: List<MangaStaffEdge>,
    intro: Float,
    // AniList's total staff count (pageInfo.total); null falls back to the page size.
    totalCount: Int? = null,
) {
    Spacer(Modifier.height(Spacing.section))
    val hasMore = when {
        totalCount != null -> totalCount > staff.size
        else -> staff.size >= 25
    }
    DetailRail(
        title = stringResourceManga(R.string.manga_detail_staff),
        subtitle = stringResourceManga(R.string.manga_detail_production_crew),
        items = staff,
        intro = intro,
        itemWidth = 88.dp,
        keyOf = { index, _ -> "staff_$index" },
        onViewAll = onViewAllStaff,
        count = if (hasMore) null else staff.size,
        countLabel = if (hasMore) "25+" else null,
    ) { _, staffEdge ->
        staffEdge.node?.let { staffNode ->
            RailAvatarCard(
                imageUrl = staffNode.image?.large,
                name = staffNode.name?.full ?: stringResourceManga(R.string.manga_detail_unknown),
                onClick = { onStaffClick(staffNode.id) },
                modifier = Modifier.fillMaxWidth(),
                roleContent = {
                    StaffEdgeJobText(
                        role = staffEdge.role,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    )
                },
            )
        }
    }
}

@Composable
internal fun MangaDetailRankingsItem(
    rankings: List<MangaRankingEntry>,
) {
    Spacer(Modifier.height(Spacing.section))
    Column(modifier = Modifier.fillMaxWidth()) {
        com.blissless.tensei.ui.components.TenseiSectionHeader(
            title = stringResourceManga(R.string.manga_detail_rankings),
            subtitle = stringResourceManga(R.string.manga_detail_community_performance),
        )
        Column(modifier = Modifier.padding(horizontal = Spacing.gutter)) {
        Spacer(Modifier.height(Spacing.md))
        rankings.forEachIndexed { index, ranking ->
            val rankingTypeLabel = when (ranking.type) {
                "RATED" -> stringResourceManga(R.string.manga_detail_highest_rated)
                "POPULAR" -> stringResourceManga(R.string.manga_detail_most_popular)
                else -> ranking.type ?: stringResourceManga(R.string.manga_detail_ranking)
            }
            val rawContext = ranking.context?.trim()?.uppercase()
            val rankingContextLabel = when {
                rawContext?.contains("ALL TIME") == true -> stringResourceManga(R.string.manga_detail_all_time)
                rawContext?.startsWith("SEASON") == true ->
                    rawContext.removePrefix("SEASON").trim().ifBlank { stringResourceManga(R.string.manga_detail_seasonal) }
                        .replaceFirstChar { it.uppercaseChar() }
                rawContext?.startsWith("YEAR") == true ->
                    rawContext.removePrefix("YEAR").trim().ifBlank { stringResourceManga(R.string.manga_detail_this_year) }
                rawContext?.startsWith("DECADE") == true ->
                    rawContext.removePrefix("DECADE").trim().ifBlank { stringResourceManga(R.string.manga_detail_this_decade) }
                rawContext?.startsWith("WEEK") == true ->
                    rawContext.removePrefix("WEEK").trim().ifBlank { stringResourceManga(R.string.manga_detail_this_week) }
                ranking.allTime == true -> stringResourceManga(R.string.manga_detail_all_time)
                ranking.season != null && ranking.year != null ->
                    "${ranking.season.lowercase().replaceFirstChar { it.uppercaseChar() }} ${ranking.year}"
                ranking.year != null -> ranking.year.toString()
                ranking.season != null -> ranking.season.lowercase().replaceFirstChar { it.uppercaseChar() }
                !rawContext.isNullOrBlank() -> rawContext.lowercase().replaceFirstChar { it.uppercaseChar() }
                else -> stringResourceManga(R.string.manga_detail_seasonal)
            }
            val isAllTime = ranking.allTime == true
            val allTimeAccent = tenseiColors.rating
            val allTimeRankText = if (tenseiColors.monochrome)
                MaterialTheme.colorScheme.onSurface else Color(0xFF1a1205)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            if (isAllTime && !tenseiColors.monochrome) {
                                Brush.linearGradient(listOf(Color(0xFFd97706), Color(0xFFfbbf24)))
                            } else if (isAllTime) {
                                Brush.linearGradient(listOf(
                                    allTimeAccent.copy(alpha = 0.18f),
                                    allTimeAccent.copy(alpha = 0.18f)
                                ))
                            } else {
                                Brush.linearGradient(listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                ))
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "#${ranking.rank ?: "-"}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = if (isAllTime) allTimeRankText else MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.width(Spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        rankingTypeLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isAllTime) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = null,
                                tint = allTimeAccent,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(Spacing.xs))
                        }
                        Text(
                            rankingContextLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isAllTime) allTimeAccent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        )
                    }
                }
            }
            if (index != rankings.lastIndex) {
                Spacer(Modifier.height(Spacing.md))
                androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.08f))
                Spacer(Modifier.height(Spacing.md))
            }
        }
        }
    }
}

@Composable
private fun stringResourceManga(id: Int, vararg args: Any): String =
    if (args.isEmpty()) androidx.compose.ui.res.stringResource(id)
    else androidx.compose.ui.res.stringResource(id, *args)
