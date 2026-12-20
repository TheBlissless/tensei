package com.blissless.tensei.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import kotlinx.coroutines.delay

/**
 * The YouTube-style notification that pops up during playback.
 *
 * A small, dark, rounded pill that slides in at the bottom centre of the
 * player, holds for [HOLD_MILLIS] and slides back out — the same pattern
 * YouTube uses for in-playback notices like "Autoplay is on" or "Intro
 * skipped". It is an in-player overlay rather than a system toast, so it stays
 * out of the way of the Android notification shade and never interrupts the
 * video.
 *
 * Colours are fixed (dark scrim + white text) exactly like the player's other
 * glass chrome: the pill must stay legible over any video frame, in every app
 * theme.
 */
@Composable
internal fun PlayerNotificationOverlay(
    s: PlayerScreenState,
    modifier: Modifier = Modifier,
) {
    val notification = s.playbackNotification

    // Auto-dismiss: every new notification carries a fresh id, so this effect
    // restarts and the pill always disappears [HOLD_MILLIS] after it appeared.
    LaunchedEffect(notification?.id) {
        if (notification != null) {
            delay(HOLD_MILLIS)
            s.playbackNotification = null
        }
    }

    AnimatedVisibility(
        visible = notification != null,
        enter = slideInVertically(
            animationSpec = tween(220),
            initialOffsetY = { it / 2 },
        ) + fadeIn(animationSpec = tween(220)),
        exit = slideOutVertically(
            animationSpec = tween(180),
            targetOffsetY = { it / 2 },
        ) + fadeOut(animationSpec = tween(180)),
        modifier = modifier,
    ) {
        notification?.let { n ->
            Surface(
                shape = Radius.sheetShape,
                color = Color.Black.copy(alpha = 0.72f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    n.icon?.let { icon ->
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(Spacing.sm))
                    }
                    Text(
                        text = n.message,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** How long the notification stays on screen before sliding out. */
private const val HOLD_MILLIS = 2_500L

/** One in-player notification: message, optional leading icon and a per-show id. */
data class PlaybackNotification(
    val message: String,
    val icon: ImageVector? = null,
    val id: Long = System.nanoTime(),
)
