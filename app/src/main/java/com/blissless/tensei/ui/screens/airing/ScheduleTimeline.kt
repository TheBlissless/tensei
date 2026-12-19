package com.blissless.tensei.ui.screens.airing

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blissless.tensei.R
import com.blissless.tensei.data.models.AiringScheduleAnime
import com.blissless.tensei.ui.components.SkeletonBlock
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.components.easeOutCubic
import com.blissless.tensei.ui.components.rememberCinematicAnimation
import com.blissless.tensei.ui.components.shimmer
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Sizes
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.StatusLabels
import com.blissless.tensei.ui.theme.TenseiType
import com.blissless.tensei.ui.theme.highlightAccentColor
import com.blissless.tensei.ui.theme.statusColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.absoluteValue

// Airing timeline list: day / hour headers, glass anime cards and the loading
// skeleton. Visual language matches the modern detail screens: a thin timeline
// spine with frosted accent beads, flat tonal chips and translucent rimmed
// cards instead of elevated surfaces.

/** X position of the vertical timeline spine, kept clear of the card content. */
private val TimelineStripeX = 21.dp

/** Diameter of the frosted accent bead that marks an hour on the spine. */
private val TimelineBeadSize = 14.dp

@Composable
internal fun TimelineScheduleList(
    timelineItems: List<TimelineItem>,
    currentDayOfWeek: Int,
    currentTime: Long,
    preferEnglishTitles: Boolean,
    animeStatusMap: Map<Int, String>,
    listState: LazyListState,
    isVisible: Boolean = true,
    onAnimeClick: (AiringScheduleAnime) -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val density = LocalDensity.current
    val translationYOffset = with(density) { (-30).dp.toPx() }
    val isScrolling by remember { derivedStateOf { listState.isScrollInProgress } }
    val cinematicProgress = rememberCinematicAnimation("schedule", isVisible, true)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        state = listState
    ) {
        itemsIndexed(
            items = timelineItems,
            key = { index, item -> when (item) { is TimelineItem.Anime -> "anime_${item.data.id}_${item.data.airingEpisode}_${item.data.airingAt}_$index"; is TimelineItem.DayHeader -> "day_${item.dayIndex}"; is TimelineItem.HourHeader -> "hour_${item.hour}_$index" } }
        ) { index, item ->
            when (item) {
                is TimelineItem.DayHeader -> DayHeaderItem(item.dayName, item.dayIndex == currentDayOfWeek)
                is TimelineItem.HourHeader -> HourHeaderItem(item.timeString)
                is TimelineItem.Anime -> {
                    val staggerDelay = minOf(index, 20) * 30f
                    val staggerMs = staggerDelay / 1000f
                    val rawProgress = ((cinematicProgress - staggerMs) / (1f - staggerMs))
                    val easedProgress = easeOutCubic(rawProgress.coerceAtLeast(0f).coerceAtMost(1f))
                    val introScale = 0.3f + easedProgress * 0.7f
                    val introAlpha = easedProgress.coerceAtLeast(0f)
                    val introTranslationY = translationYOffset * (1f - easedProgress)
                    val layoutInfo by remember { derivedStateOf { listState.layoutInfo } }
                    val visibleItems = layoutInfo.visibleItemsInfo
                    val itemInfo = visibleItems.find { it.index == index }
                    val centerOffset = if (itemInfo != null) { val ic = itemInfo.offset + itemInfo.size / 2; val sc = (layoutInfo.viewportSize.height / 2).toFloat(); (ic - sc) / sc } else 0f
                    val animatedOffset by animateFloatAsState(targetValue = if (isScrolling) centerOffset.coerceIn(-2f, 2f) else 0f, animationSpec = if (isScrolling) spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium) else spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow), label = "offset")
                    val scrollScale = 1f - (animatedOffset.absoluteValue * 0.2f).coerceAtMost(0.2f)
                    val scrollAlpha = 1f - (animatedOffset.absoluteValue * 0.4f).coerceAtMost(0.6f)
                    val scrollParallax = animatedOffset * 25f
                    val finalScale = scrollScale * introScale
                    val finalAlpha = (scrollAlpha * introAlpha).coerceIn(0f, 1f)
                    val finalTranslationY = scrollParallax + introTranslationY
                    TimelineAnimeItem(timeFormat.format(Date(item.data.airingAt * 1000L)), item.data, item.data.airingAt <= currentTime, currentTime,
                        preferEnglishTitles, animeStatusMap[item.data.id], finalScale, finalAlpha, finalTranslationY, onClick = { onAnimeClick(item.data) })
                }
            }
        }
        item { Spacer(Modifier.height(Sizes.listBottomNavClearance)) }
    }
}


/**
 * A day banner on the spine: an accent stripe, the uppercase day label in the
 * shared section-header typography, a tonal TODAY chip and a hairline rule
 * that fades the row out towards the trailing edge.
 */
@Composable
private fun DayHeaderItem(dayName: String, isToday: Boolean) {
    val accent = highlightAccentColor()
    val stripeColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = TimelineStripeX.toPx()
                drawLine(stripeColor, Offset(x, size.height), Offset(x, 0f), 2.dp.toPx())
            }
            .padding(start = 40.dp, end = 16.dp, top = 26.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(16.dp)
                .clip(Radius.chipShape)
                .background(accent)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            dayName.uppercase(),
            style = TenseiType.sectionLabel.copy(fontSize = 15.sp),
            color = MaterialTheme.colorScheme.onSurface
        )
        if (isToday) {
            Spacer(Modifier.width(10.dp))
            Surface(
                shape = Radius.chipShape,
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
            ) {
                Text(
                    stringResource(R.string.schedule_today),
                    style = TenseiType.badge,
                    color = accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        )
    }
}


/**
 * An hour marker on the spine: a frosted accent bead (translucent fill inside
 * a light accent ring) next to the bold time, replacing the old filled dot and
 * arrow chevron.
 */
@Composable
private fun HourHeaderItem(timeString: String) {
    val accent = highlightAccentColor()
    val stripeColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    var rowHeightPx by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = TimelineStripeX.toPx()
                val sw = 2.dp.toPx()
                val gap = 6.dp.toPx()
                val halfDot = (TimelineBeadSize / 2).toPx()
                val dotCenter = 10.dp.toPx() + rowHeightPx / 2f
                val dotTop = dotCenter - halfDot
                val dotBottom = dotCenter + halfDot
                drawLine(stripeColor, Offset(x, 0f), Offset(x, dotTop - gap), sw)
                drawLine(stripeColor, Offset(x, dotBottom + gap), Offset(x, size.height), sw)
            }
            .padding(top = 10.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { rowHeightPx = it.height.toFloat() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.width(TimelineStripeX - TimelineBeadSize / 2))
            Box(
                modifier = Modifier
                    .size(TimelineBeadSize)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f), CircleShape)
                    .border(1.dp, accent.copy(alpha = 0.55f), CircleShape)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                timeString,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}


/**
 * One airing entry: a translucent glass card (rimmed, un-elevated) holding
 * the cover, a two-line title, tonal episode / list-status chips, and a
 * bottom-anchored row with the countdown and the big time readout.
 */
@Composable
private fun TimelineAnimeItem(
    timeString: String,
    anime: AiringScheduleAnime,
    isPast: Boolean,
    currentTime: Long,
    preferEnglishTitles: Boolean,
    animeStatus: String?,
    cardScale: Float,
    cardAlpha: Float,
    cardTranslationY: Float,
    onClick: () -> Unit
) {
    val accent = highlightAccentColor()
    val contentAlpha = if (isPast) 0.55f else 1f
    val stripeColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = TimelineStripeX.toPx()
                drawLine(stripeColor, Offset(x, size.height), Offset(x, 0f), 2.dp.toPx())
            }
            .padding(end = 12.dp, top = 8.dp, bottom = 8.dp)
    ) {
        Surface(
            modifier = Modifier
                .padding(start = 38.dp)
                .height(132.dp)
                .graphicsLayer { scaleX = cardScale; scaleY = cardScale; alpha = cardAlpha; translationY = cardTranslationY },
            shape = RoundedCornerShape(Radius.card),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            onClick = onClick
        ) {
            Box(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = Spacing.md, top = Spacing.md, end = Spacing.md),
                    verticalAlignment = Alignment.Top
                ) {
                    TenseiImage(
                        model = anime.cover, contentDescription = anime.title, contentScale = ContentScale.Crop,
                        modifier = Modifier.width(68.dp).height(106.dp).clip(RoundedCornerShape(Radius.poster)).alpha(contentAlpha)
                    )

                    Spacer(Modifier.width(Spacing.md))

                    Column(modifier = Modifier.weight(1f)) {
                        val displayTitle = if (preferEnglishTitles && !anime.titleEnglish.isNullOrEmpty()) anime.titleEnglish else anime.title
                        Text(
                            displayTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
                        )

                        Spacer(Modifier.height(Spacing.sm))

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (anime.airingEpisode > 0) {
                                Surface(shape = Radius.chipShape, color = accent.copy(alpha = 0.12f)) {
                                    Text(stringResource(R.string.schedule_episode, anime.airingEpisode), style = MaterialTheme.typography.labelMedium, color = accent, fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                }
                            }
                            if (animeStatus != null) {
                                val listStatusColor = statusColor(animeStatus)
                                val statusLabel = StatusLabels[animeStatus] ?: animeStatus
                                Surface(shape = Radius.chipShape, color = listStatusColor.copy(alpha = 0.12f)) {
                                    Text(statusLabel, style = MaterialTheme.typography.labelMedium, color = listStatusColor, fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().align(Alignment.BottomStart).padding(start = 92.dp, end = Spacing.lg, bottom = Spacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isPast) {
                        val secSince = (currentTime - anime.airingAt).coerceAtLeast(0)
                        val elapsedText = remember(currentTime) {
                            val h = secSince / 3600; val m = (secSince % 3600) / 60
                            when { h > 24 -> "${h / 24}d ${h % 24}h"; h > 0 -> "${h}h ${m}m"; else -> "${m}m" }
                        }
                        Text(
                            stringResource(R.string.schedule_aired_ago, elapsedText),
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    } else {
                        val secUntil = (anime.airingAt - currentTime).coerceAtLeast(0)
                        val timeUntilText = remember(currentTime) {
                            val h = secUntil / 3600; val m = (secUntil % 3600) / 60
                            when { h > 24 -> "${h / 24}d ${h % 24}h"; h > 0 -> "${h}h ${m}m"; else -> "${m}m" }
                        }
                        Text(
                            stringResource(R.string.schedule_airing_in, timeUntilText),
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = accent
                        )
                    }
                    Text(
                        text = timeString,
                        style = TenseiType.statValue,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isPast) 0.4f else 1f)
                    )
                }
            }
        }
    }
}


/**
 * Loading placeholder mirroring the glass timeline: accent-stripe day banners,
 * frosted hour beads and rimmed glass cards, so nothing reflows when the data
 * lands.
 */
@Composable
internal fun ScheduleLoadingSkeleton() {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .shimmer(),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
    ) {
        items(3) {
            // Day banner: stripe + label + hairline rule
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 40.dp, end = 16.dp, top = 26.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBlock(Modifier.width(3.dp).height(16.dp), cornerRadius = Radius.chip)
                Spacer(Modifier.width(10.dp))
                SkeletonBlock(Modifier.width(110.dp).height(14.dp))
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                )
            }

            // Hour marker: bead + time
            Row(
                modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBlock(Modifier.size(TimelineBeadSize), cornerRadius = 7.dp)
                Spacer(Modifier.width(12.dp))
                SkeletonBlock(Modifier.width(48.dp).height(14.dp))
            }

            // Glass card
            Surface(
                modifier = Modifier
                    .padding(start = 38.dp, top = 8.dp, bottom = 8.dp)
                    .height(132.dp),
                shape = RoundedCornerShape(Radius.card),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing.md),
                    verticalAlignment = Alignment.Top
                ) {
                    SkeletonBlock(
                        Modifier
                            .width(68.dp)
                            .height(106.dp),
                        cornerRadius = Radius.poster
                    )
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        SkeletonBlock(
                            Modifier
                                .fillMaxWidth(0.85f)
                                .height(16.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        SkeletonBlock(
                            Modifier
                                .fillMaxWidth(0.55f)
                                .height(16.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        SkeletonBlock(
                            Modifier
                                .width(54.dp)
                                .height(22.dp),
                            cornerRadius = Radius.chip
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SkeletonBlock(Modifier.width(88.dp).height(14.dp))
                            SkeletonBlock(Modifier.width(56.dp).height(22.dp))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(Sizes.listBottomNavClearance)) }
    }
}
