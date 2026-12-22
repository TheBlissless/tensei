package com.blissless.tensei.ui.screens.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.data.models.AnimeRelation
import com.blissless.tensei.data.models.DetailedAnimeCharacterNode
import com.blissless.tensei.data.models.DetailedAnimeData
import com.blissless.tensei.data.models.DetailedAnimeStaffEdge
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.ui.components.RelatedMediaCard
import com.blissless.tensei.ui.components.StaffEdgeJobText
import com.blissless.tensei.ui.components.asRelatedMedia
import com.blissless.tensei.ui.dialogs.userScoreToDisplay
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.StatusLabels
import com.blissless.tensei.ui.theme.statusColor
import com.blissless.tensei.ui.theme.tenseiColors

/**
 * The tracking card and the media rails (relations / recommendations /
 * characters / staff) of the anime detail screen.
 *
 * The tracking card keeps every action the old boxed card had — status change,
 * score sheet, favourite toggle — as a compact "library bar": the current
 * status chip, score pill and progress on one row, the three actions on the
 * next. The rails are now edge-to-edge [DetailRail]s introduced by a stripe
 * section header instead of boxed cards.
 */

@Composable
internal fun AnimeDetailStatusItem(
    anime: DetailedAnimeData,
    isLoggedIn: Boolean,
    effectiveIsFavorite: Boolean,
    effectiveUserScore: Int?,
    onFavoriteClick: () -> Unit,
    statusProgress: Int,
    statusToCheck: String?,
    onShowStatusDialogChange: (Boolean) -> Unit,
    onShowRatingSheetChange: (Boolean) -> Unit,
) {
    val totalEps = anime.episodes.takeIf { it > 0 } ?: anime.episodes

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
            // Current tracking state: status chip on the left, score + progress
            // on the right. Without a status the left side explains the card.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (statusToCheck != null) {
                    DetailTonalChip(
                        text = StatusLabels[statusToCheck] ?: statusToCheck,
                        accent = statusColor(statusToCheck),
                    )
                } else {
                    Column {
                        Text(
                            text = if (isLoggedIn) stringResource(R.string.anime_detail_add_to_list)
                            else stringResource(R.string.anime_detail_local_list),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!isLoggedIn) {
                            Text(
                                text = stringResource(R.string.anime_detail_offline),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            )
                        }
                    }
                }
                if (statusToCheck != null || effectiveUserScore != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (effectiveUserScore != null) {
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
                                        text = "${userScoreToDisplay(effectiveUserScore)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = tenseiColors.rating,
                                    )
                                }
                            }
                            Spacer(Modifier.width(Spacing.sm))
                        }
                        // An airing anime AniList has no final count for still shows
                        // progress over "?" — a fresh watch entry reads "0 / ?",
                        // a caught-up one "1180 / ?". Non-airing series keep the
                        // old behavior of hiding the readout when the count is
                        // unknown (nothing meaningful to show).
                        val airingUnknownTotal = totalEps <= 0 && anime.status == "RELEASING"
                        if (statusToCheck != null && (totalEps > 0 || airingUnknownTotal)) {
                            Text(
                                text = "$statusProgress",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = " / ${if (totalEps > 0) totalEps else "?"}",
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
                        Text(stringResource(R.string.anime_detail_change), fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(Spacing.sm))
                    TrackingIconAction(
                        icon = Icons.Default.Star,
                        active = effectiveUserScore != null && effectiveUserScore > 0,
                        activeColor = tenseiColors.rating,
                        contentDescription = stringResource(R.string.anime_detail_rate),
                        onClick = { onShowRatingSheetChange(true) },
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    TrackingIconAction(
                        icon = if (effectiveIsFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        active = effectiveIsFavorite,
                        activeColor = tenseiColors.favorite,
                        contentDescription = stringResource(R.string.anime_detail_remove_favorite),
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
                        Text(stringResource(R.string.anime_detail_add_to_list), fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(Spacing.sm))
                    TrackingIconAction(
                        icon = if (effectiveIsFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        active = effectiveIsFavorite,
                        activeColor = tenseiColors.favorite,
                        contentDescription = stringResource(R.string.anime_detail_remove_favorite),
                        onClick = onFavoriteClick,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AnimeDetailRelationsItem(
    displayData: DetailedAnimeData,
    cinematicProgress: Float,
    preferEnglishTitles: Boolean,
    onRelationClick: (AnimeRelation) -> Unit,
    onViewAllRelations: (Int, String, String?) -> Unit,
) {
    Spacer(Modifier.height(Spacing.section))
    DetailRail(
        title = stringResource(R.string.anime_detail_relations),
        subtitle = stringResource(R.string.anime_detail_connected_series),
        items = displayData.relations,
        intro = cinematicProgress,
        itemWidth = 116.dp,
        keyOf = { _, relation -> relation.id },
        onViewAll = { onViewAllRelations(displayData.id, displayData.title, displayData.titleEnglish) },
    ) { _, relation ->
        RelatedMediaCard(
            media = relation.asRelatedMedia(),
            preferEnglishTitle = preferEnglishTitles,
            titleHeight = 32.dp,
            modifier = Modifier.fillMaxWidth(),
            // The rail cards navigate exactly like the "All relations" grid
            // (anime -> anime detail, manga formats -> manga detail).
            onClick = { onRelationClick(relation) },
        )
    }
}

@Composable
internal fun AnimeDetailRecommendationsItem(
    displayData: DetailedAnimeData,
    cinematicProgress: Float,
    preferEnglishTitles: Boolean,
    onRecommendationClick: (ExploreAnime) -> Unit,
    onViewAllRecommendations: (Int, String, String?) -> Unit,
) {
    Spacer(Modifier.height(Spacing.section))
    DetailRail(
        title = stringResource(R.string.anime_detail_recommendations),
        subtitle = stringResource(R.string.anime_detail_you_might_also_enjoy),
        items = displayData.recommendations.take(20),
        intro = cinematicProgress,
        itemWidth = 116.dp,
        keyOf = { _, rec -> rec.id },
        onViewAll = { onViewAllRecommendations(displayData.id, displayData.title, displayData.titleEnglish) },
    ) { _, rec ->
        RelatedMediaCard(
            media = rec.asRelatedMedia(),
            preferEnglishTitle = preferEnglishTitles,
            titleHeight = 32.dp,
            modifier = Modifier.fillMaxWidth(),
            onClick = { onRecommendationClick(rec) },
        )
    }
}

@Composable
internal fun AnimeDetailCharactersItem(
    castList: List<DetailedAnimeCharacterNode>,
    cinematicProgress: Float,
    onCharacterClick: (Int) -> Unit,
    onViewAllCast: () -> Unit,
    // AniList's total cast size (pageInfo.total); null falls back to the page size.
    totalCount: Int? = null,
) {
    Spacer(Modifier.height(Spacing.section))
    val hasMore = when {
        totalCount != null -> totalCount > castList.size
        else -> castList.size >= 25
    }
    DetailRail(
        title = stringResource(R.string.anime_detail_cast),
        subtitle = stringResource(R.string.anime_detail_characters),
        items = castList,
        intro = cinematicProgress,
        itemWidth = 88.dp,
        keyOf = { _, character -> character.id },
        onViewAll = onViewAllCast,
        count = if (hasMore) null else castList.size,
        countLabel = if (hasMore) "25+" else null,
    ) { _, character ->
        RailAvatarCard(
            imageUrl = character.image?.large,
            name = character.name?.full ?: stringResource(R.string.anime_detail_unknown),
            onClick = { onCharacterClick(character.id) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun AnimeDetailStaffItem(
    staffList: List<DetailedAnimeStaffEdge>,
    cinematicProgress: Float,
    onStaffClick: (Int) -> Unit,
    onViewAllStaff: () -> Unit,
    // AniList's total staff size (pageInfo.total); null falls back to the page size.
    totalCount: Int? = null,
) {
    Spacer(Modifier.height(Spacing.section))
    val hasMore = when {
        totalCount != null -> totalCount > staffList.size
        else -> staffList.size >= 25
    }
    DetailRail(
        title = stringResource(R.string.anime_detail_staff),
        subtitle = stringResource(R.string.anime_detail_production_crew),
        items = staffList,
        intro = cinematicProgress,
        itemWidth = 88.dp,
        keyOf = { index, _ -> "staff_$index" },
        onViewAll = onViewAllStaff,
        count = if (hasMore) null else staffList.size,
        countLabel = if (hasMore) "25+" else null,
    ) { _, staffEdge ->
        staffEdge.node?.let { staff ->
            RailAvatarCard(
                imageUrl = staff.image?.large,
                name = staff.name?.full ?: stringResource(R.string.anime_detail_unknown),
                onClick = { onStaffClick(staff.id) },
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
