package com.blissless.tensei.ui.screens.details

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.blissless.tensei.R
import com.blissless.tensei.data.models.DetailedAnimeData
import com.blissless.tensei.ui.components.BannerOverlayText
import com.blissless.tensei.ui.components.SkeletonPill
import com.blissless.tensei.ui.components.SkeletonTextLine
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.statusAccentFor
import com.blissless.tensei.ui.theme.tenseiColors
import com.blissless.tensei.viewmodel.MainViewModel
import java.util.Locale

// Hero-section components of the anime detail screen: the cover + title header
// and the primary "Watch Now" action.

/** Cover size used by the detail header (also the shared-element target). */
internal val DetailCoverWidth = 140.dp
internal val DetailCoverHeight = 200.dp

/**
 * The detail header: cover poster (with the shared-element animation from the
 * tapped grid card), the three title lines (each tap-copies it), the AniList +
 * Kitsu score badges and the status badge, and the year / format / episodes
 * meta line.
 *
 * @param isMalDetail True while the MAL fallback serves this page — the primary
 *   rating chip is labelled "MAL" instead of "AniList".
 */
@Composable
internal fun AnimeDetailHeaderItem(
    initialCardBounds: MainViewModel.CardBounds?,
    alpha: Float,
    coverAnimationProgress: Animatable<Float, AnimationVector1D>,
    displayData: DetailedAnimeData,
    formatDisplay: String,
    statusDisplay: String,
    isLoadingDetails: Boolean,
    kitsuScore: Int?,
    isMalDetail: Boolean = false,
    onShowFullscreenImage: (String?) -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.gutter),
        verticalAlignment = Alignment.Top,
    ) {
        Box {
            Box(
                modifier = Modifier
                    .width(DetailCoverWidth)
                    .height(DetailCoverHeight)
                    // While the shared-element transition runs the cover floats above
                    // everything, then settles back into the header.
                    .zIndex(if (initialCardBounds != null && coverAnimationProgress.value < 1f) 100f else 0f)
                    .graphicsLayer {
                        if (initialCardBounds != null) {
                            val progress = FastOutSlowInEasing.transform(coverAnimationProgress.value)
                            val startX = initialCardBounds.bounds.left
                            val startY = initialCardBounds.bounds.top
                            val startWidth = initialCardBounds.bounds.width()
                            val startHeight = initialCardBounds.bounds.height()

                            val currentWidth = startWidth + (DetailCoverWidth.toPx() - startWidth) * progress
                            val currentHeight = startHeight + (DetailCoverHeight.toPx() - startHeight) * progress
                            val currentX = startX + (0.dp.toPx() - startX) * progress
                            val currentY = startY + (0.dp.toPx() - startY) * progress

                            scaleX = currentWidth / size.width
                            scaleY = currentHeight / size.height
                            translationX = currentX
                            translationY = currentY
                        }
                    }
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onShowFullscreenImage(displayData.cover) },
                    shape = RoundedCornerShape(Radius.card),
                    shadowElevation = 12.dp,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                ) {
                    AsyncImage(
                        model = displayData.cover,
                        contentDescription = displayData.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { onShowFullscreenImage(displayData.cover) },
                    )
                }
            }
        }
        Spacer(Modifier.width(Spacing.lg))
        Column(modifier = Modifier.weight(1f)) {
            // Main title — outlined so it stays legible where it overlaps the
            // backdrop; tapping copies it to the clipboard.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(Radius.chipShape)
                    .clickable {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(
                            android.content.ClipData.newPlainText(
                                context.getString(R.string.anime_detail_clip_anime_title),
                                displayData.title,
                            )
                        )
                    }
                    .padding(vertical = 2.dp),
            ) {
                BannerOverlayText(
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
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f), androidx.compose.foundation.shape.CircleShape)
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
                                android.content.ClipData.newPlainText(
                                    context.getString(R.string.anime_detail_clip_anime_title),
                                    displayData.titleEnglish,
                                )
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
                                android.content.ClipData.newPlainText(
                                    context.getString(R.string.anime_detail_clip_anime_title),
                                    displayData.titleNative,
                                )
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
                    // Two source-labelled chips instead of one combined badge, so
                    // the two numbers can't read as a single source's score. The
                    // primary rating is AniList (MAL while AniList is down and the
                    // MAL detail fallback serves the page).
                    val primaryLabel = if (isMalDetail) "MAL" else "AniList"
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
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = primaryLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = tenseiColors.rating.copy(alpha = 0.75f),
                            )
                        }
                    }
                }
                // Kitsu rating (0-100 on its API) normalized to the same 0-10
                // scale in its own labelled chip; hidden when the lookup found
                // no Kitsu entry for this title.
                kitsuScore?.let { kitsu ->
                    Surface(
                        shape = Radius.chipShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.1f", kitsu / 10.0),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Kitsu",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                            )
                        }
                    }
                }
                if (displayData.averageScore == null && isLoadingDetails) {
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
                val episodeCount = displayData.episodes.takeIf { it > 0 }
                val showOngoingEpisodes = episodeCount == null && displayData.status == "RELEASING"
                if (episodeCount != null || showOngoingEpisodes) {
                    Text("•", style = MaterialTheme.typography.bodySmall, color = dot)
                    Text(
                        text = if (episodeCount != null) {
                            stringResource(R.string.anime_detail_eps_count, episodeCount)
                        } else {
                            stringResource(R.string.home_ongoing)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = metaAlpha,
                    )
                }
                if (displayData.year == null && displayData.format == null && episodeCount == null && !showOngoingEpisodes && isLoadingDetails) {
                    SkeletonTextLine(width = 96.dp, height = 11.dp)
                }
            }
        }
    }
}

/**
 * The primary "Watch Now" action of the anime detail screen.
 *
 * A single full-width filled button — the old version wrapped its button in a
 * second card, which read as a nested container. The gating logic is
 * unchanged: the button is disabled for unaired anime, and a tap only reaches
 * [onShowEpisodeSelection] when the configured stream method has a default
 * extension behind it.
 *
 * @param status            The anime's airing status (e.g. "RELEASING", "NOT_YET_RELEASED")
 * @param streamMethod      The configured stream method ("magnet", "direct", etc.)
 * @param hasDefaultMagnetExt Whether a default magnet (torrent) extension is configured
 * @param hasDefaultStreamExt Whether a default stream extension is configured
 * @param hasDefaultExtPkg Whether a default extension package is configured
 * @param onNoDefaultExtension Called when no default extension is set
 * @param onShowEpisodeSelection Called when the button is clicked and an extension is configured
 */
@Composable
internal fun WatchNowButton(
    status: String?,
    streamMethod: String,
    hasDefaultMagnetExt: Boolean,
    hasDefaultStreamExt: Boolean,
    hasDefaultExtPkg: Boolean,
    onNoDefaultExtension: () -> Unit,
    onShowEpisodeSelection: () -> Unit,
) {
    val notYetAired = status == "NOT_YET_RELEASED"
    Button(
        onClick = {
            val hasDefault =
                streamMethod == "magnet" && (hasDefaultMagnetExt || hasDefaultStreamExt) ||
                    streamMethod == "direct" && hasDefaultExtPkg
            if (!hasDefault) {
                onNoDefaultExtension()
            } else {
                onShowEpisodeSelection()
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.gutter)
            .height(52.dp),
        shape = RoundedCornerShape(Radius.card),
        enabled = !notYetAired,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        ),
    ) {
        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(Spacing.sm))
        Text(
            stringResource(R.string.anime_detail_watch_now),
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}
