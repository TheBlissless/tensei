package com.blissless.tensei.ui.screens.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.components.TenseiSectionHeader
import com.blissless.tensei.ui.components.animateRailItemOffset
import com.blissless.tensei.ui.components.railScrollTransforms
import com.blissless.tensei.ui.components.rememberRailItemCenterOffset
import com.blissless.tensei.ui.theme.GlassRim
import com.blissless.tensei.ui.theme.GlassScrim
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.TenseiType

/**
 * Shared visual chrome for the modern anime / manga detail screens.
 *
 * The old detail pages stacked every section inside its own boxed card (icon
 * tile + title + divider + content), which read as heavy "card soup". This file
 * holds the one shared vocabulary both screens now speak:
 *
 *  - a full-bleed cinematic backdrop that melts into the page background
 *    ([detailBackdropScrim]),
 *  - frosted-glass top-bar actions ([DetailGlassIconButton]) matching the
 *    player / reader chrome,
 *  - flat stat strips and bento spec grids ([DetailStat], [DetailStatStrip],
 *    [SpecEntry], [SpecCell]),
 *  - tonal chips ([DetailTonalChip]),
 *  - edge-to-edge rails with a staggered entrance ([DetailRail]),
 *  - circular tonal icon actions for the tracking bar ([TrackingIconAction]).
 */

/** Height of the hero backdrop rendered behind the detail sheet content. */
internal val DetailBackdropHeight: Dp = 300.dp

/** Where the scrolling content starts: overlaps the backdrop's lower scrim. */
internal val DetailContentTopPadding: Dp = 150.dp

/**
 * Scrim that keeps the backdrop cinematic but guarantees the page content and
 * glass buttons stay legible: a light darkening at the top (for the top bar),
 * a stronger one behind the title, and a final fade into the page background
 * so the artwork never ends on a hard edge.
 */
internal fun detailBackdropScrim(pageBackground: Color): Brush = Brush.verticalGradient(
    0.00f to Color.Black.copy(alpha = 0.30f),
    0.35f to Color.Black.copy(alpha = 0.22f),
    0.62f to Color.Black.copy(alpha = 0.42f),
    0.82f to pageBackground.copy(alpha = 0.85f),
    1.00f to pageBackground,
)

/**
 * A frosted-glass circular icon button used on the detail top bar.
 *
 * Same language as the player's and reader's floating chrome (dark scrim +
 * light rim), so the detail screens match the rest of the app's overlay style.
 */
@Composable
internal fun DetailGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(GlassScrim, CircleShape)
            .border(
                border = BorderStroke(1.dp, GlassRim),
                shape = CircleShape,
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** A small floating "still loading" pill shown over the backdrop. */
@Composable
internal fun DetailLoadingPill(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = Radius.chipShape,
        color = Color.Black.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, GlassRim),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = Color.White,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "···",
                style = TenseiType.badge,
                color = Color.White.copy(alpha = 0.9f),
            )
        }
    }
}

/** One cell of the flat stat strip: big value over a small uppercase label. */
internal data class DetailStat(
    val value: String,
    val label: String,
    val accent: Color,
    val icon: ImageVector? = null,
)

/**
 * The flat strip of headline numbers (episodes / score / duration for anime,
 * popularity / score / favourites for manga) that opens the Information section.
 */
@Composable
internal fun DetailStatStrip(
    stats: List<DetailStat>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f))
            .padding(vertical = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        stats.forEachIndexed { index, stat ->
            DetailStatCell(
                stat = stat,
                modifier = Modifier.weight(1f),
            )
            if (index < stats.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(30.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                )
            }
        }
    }
}

@Composable
private fun DetailStatCell(
    stat: DetailStat,
    modifier: Modifier = Modifier,
) {
    // Long values such as "113 / Ongoing" would overflow their third-width
    // cell at the full 22sp stat size, so paired / wordy values drop to a
    // compact readout while short ones ("8.1", "24m") keep the big style.
    val valueStyle = if (stat.value.length > 6) {
        TenseiType.statValue.copy(fontSize = 15.sp, lineHeight = 20.sp)
    } else {
        TenseiType.statValue
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            stat.icon?.let { icon ->
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = stat.accent,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = stat.value,
                style = valueStyle,
                color = stat.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(Spacing.xxs))
        Text(
            text = stat.label.uppercase(),
            style = TenseiType.statLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A single bento cell of the spec grid: small uppercase label, value below. */
internal data class SpecEntry(
    val label: String,
    val value: String,
    val icon: ImageVector? = null,
    val fullSpan: Boolean = false,
)

/**
 * The spec grid (format / source / studio / dates / ...) shared by the anime
 * and manga Information sections. Cells pair up two per row; [SpecEntry.fullSpan]
 * forces a row of its own for long values such as author lists.
 */
@Composable
internal fun SpecGrid(
    specs: List<SpecEntry>,
    modifier: Modifier = Modifier,
) {
    var i = 0
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        while (i < specs.size) {
            val current = specs[i]
            val next = specs.getOrNull(i + 1)
            if (next != null && !current.fullSpan) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    SpecCell(spec = current, modifier = Modifier.weight(1f))
                    SpecCell(spec = next, modifier = Modifier.weight(1f))
                }
                i += 2
            } else {
                SpecCell(spec = current, modifier = Modifier.fillMaxWidth())
                i += 1
            }
        }
    }
}

@Composable
private fun SpecCell(spec: SpecEntry, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.control))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f))
            .padding(Spacing.md),
    ) {
        Text(
            text = spec.label.uppercase(),
            style = TenseiType.statLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        )
        Spacer(Modifier.height(Spacing.xs))
        Row(verticalAlignment = Alignment.CenterVertically) {
            spec.icon?.let { icon ->
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(Spacing.xs))
            }
            Text(
                text = spec.value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * A tonal pill chip (genres, tags, status badges). Clickable when [onClick]
 * is provided.
 */
@Composable
internal fun DetailTonalChip(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    outlined: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.then(
            if (onClick != null) {
                Modifier
                    .clip(Radius.chipShape)
                    .androidClickable(onClick)
            } else Modifier
        ),
        shape = Radius.chipShape,
        color = accent.copy(alpha = 0.12f),
        border = if (outlined) BorderStroke(1.dp, accent.copy(alpha = 0.35f)) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(Spacing.xs))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = accent,
            )
        }
    }
}

/** Circular tonal icon action used for the rate / favourite tracking buttons. */
@Composable
internal fun TrackingIconAction(
    icon: ImageVector,
    active: Boolean,
    activeColor: Color,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .size(46.dp)
            .clip(CircleShape)
            .androidClickable(onClick),
        shape = CircleShape,
        color = if (active) activeColor.copy(alpha = 0.16f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = if (active) BorderStroke(1.dp, activeColor.copy(alpha = 0.35f)) else null,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * One edge-to-edge media rail: a stripe section header (with the item count
 * and a "view all" chevron when [onViewAll] is set) over a horizontally
 * scrolling row whose cards run under the screen edge.
 *
 * Two animations combine here, the same pair the staff screen's "worked on"
 * section uses:
 *
 *  - [intro] drives the staggered entrance (0 → 1): each card fades in and rises
 *    a few dp, staggered by index.
 *  - while the row scrolls, each card gets the carousel treatment from
 *    [rememberRailItemCenterOffset] / [animateRailItemOffset] /
 *    [railScrollTransforms]: cards shrink, fade, drift and rotate away toward
 *    the edges and settle back with a soft bounce when the scroll stops.
 */
@Composable
internal fun <T> DetailRail(
    title: String,
    subtitle: String?,
    items: List<T>,
    intro: Float,
    itemWidth: Dp,
    keyOf: (Int, T) -> Any,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    onViewAll: (() -> Unit)? = null,
    // Overrides the header's count pill. Cast/staff rails pass AniList's
    // pageInfo.total here — the fetched page is capped, so items.size (max 25)
    // understated the real number.
    count: Int? = null,
    itemContent: @Composable (Int, T) -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        TenseiSectionHeader(
            title = title,
            subtitle = subtitle,
            count = count ?: items.size,
            accent = accent,
            onClick = onViewAll,
        )
        Spacer(Modifier.height(Spacing.sm))
        val listState = rememberLazyListState()
        val isScrolling by remember { derivedStateOf { listState.isScrollInProgress } }
        val cameraDistancePx = with(LocalDensity.current) { 12.dp.toPx() }
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = Spacing.railGutter),
            horizontalArrangement = Arrangement.spacedBy(Spacing.railItem),
        ) {
            itemsIndexed(items, key = { index, item -> keyOf(index, item) }) { index, item ->
                val eased = easeOut(((intro * 1000f - index * 40f) / 1000f).coerceIn(0f, 1f))
                // Carousel scroll transforms — the same effect the staff screen's
                // "worked on" rail applies (see StaffScreen's media LazyRow).
                val centerOffset = rememberRailItemCenterOffset(
                    listState = listState,
                    index = index,
                )
                val animatedOffset = animateRailItemOffset(
                    centerOffset = centerOffset,
                    isScrolling = isScrolling,
                    label = "railCenterOffset_$index",
                )
                val railTransforms = railScrollTransforms(animatedOffset)
                Box(
                    modifier = Modifier
                        .width(itemWidth)
                        .graphicsLayer {
                            val progress = if (intro >= 1f) 1f else eased
                            alpha = progress * railTransforms.alpha
                            scaleX = (0.92f + 0.08f * progress) * railTransforms.scale
                            scaleY = (0.92f + 0.08f * progress) * railTransforms.scale
                            translationX = railTransforms.translationX
                            translationY = (1f - progress) * 12.dp.toPx()
                            rotationY = railTransforms.rotationY
                            cameraDistance = cameraDistancePx
                        }
                ) {
                    itemContent(index, item)
                }
            }
        }
    }
}

/**
 * A cast / staff avatar card: square rounded portrait with a two-line name
 * and an optional role line. [roleContent] overrides the plain [role] line
 * (used for staff, whose job lists get the shared StaffEdgeJobText treatment).
 */
@Composable
internal fun RailAvatarCard(
    imageUrl: String?,
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: String? = null,
    roleContent: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.poster))
            .androidClickable(onClick)
            .padding(Spacing.xs),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(Radius.poster))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        ) {
            TenseiImage(
                model = imageUrl,
                contentDescription = name,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            modifier = Modifier.height(28.dp),
        )
        if (roleContent != null) {
            roleContent()
        } else if (role != null) {
            Text(
                text = role,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
            )
        }
    }
}

/** `clickable` kept as a named helper so chip / avatar call sites read linearly. */
private fun Modifier.androidClickable(onClick: () -> Unit): Modifier =
    this.then(clickable(onClick = onClick))
