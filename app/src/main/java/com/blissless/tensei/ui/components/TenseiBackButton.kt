package com.blissless.tensei.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.ui.theme.GlassRim
import com.blissless.tensei.ui.theme.GlassScrim
import com.blissless.tensei.ui.theme.Spacing

/**
 * Distance between the top of the status bar and the top edge of every back button.
 */
internal val BackButtonTopOffset: Dp = 8.dp

/** Side and corner radius of every back button. */
val BackButtonSize: Dp = 40.dp

/**
 * The one back button of the app. Every screen that can be left draws this button,
 * at the same place and in the same size: 40dp, its top edge [BackButtonTopOffset]
 * below the status bar and its start edge [Spacing.lg] from the screen's start side
 * (see [backButtonPosition] / [backButtonInset]).
 *
 * @param onDark true when the button floats over imagery or video: white icon.
 *   False on themed surfaces: theme on-surface color.
 */
@Composable
fun TenseiBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.AutoMirrored.Filled.ArrowBack,
    contentDescription: String = stringResource(R.string.common_back),
    onDark: Boolean = true,
) {
    val contentColor = if (onDark) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    IconButton(
        onClick = onClick,
        modifier = modifier.size(BackButtonSize),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * Standard position of a back button that is overlaid on its screen: use on a
 * [TenseiBackButton] inside a `Box`, together with `align(Alignment.TopStart)`.
 * Applies the status-bar inset plus [BackButtonTopOffset] at the top and
 * [Spacing.lg] at the start.
 */
@Composable
fun Modifier.backButtonPosition(): Modifier = Modifier.padding(
    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + BackButtonTopOffset,
    start = Spacing.lg,
)

/**
 * Standard position of a back button whose parent already applies the status-bar
 * inset (a padded header row or column): [BackButtonTopOffset] at the top and
 * [Spacing.lg] at the start.
 */
fun Modifier.backButtonInset(): Modifier = Modifier.padding(
    top = BackButtonTopOffset,
    start = Spacing.lg,
)
