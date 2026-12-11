package com.blissless.tensei.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Shared frosted-glass chrome for floating controls over content (the player's
 * buttons over the video, the reader's chrome over the page).
 */

/** Frosted-glass scrim behind a floating control. */
val GlassScrim = Color.Black.copy(alpha = 0.3f)

/** Light rim that makes a floating control read as a glass panel over content. */
val GlassRim = Color.White.copy(alpha = 0.22f)

/** BorderStroke form of [GlassRim], for Material3 Surface buttons. */
val GlassBorder = BorderStroke(1.dp, GlassRim)

/**
 * Glassy chrome for a floating control: a translucent dark scrim plus a light
 * rim, so the control reads as a frosted-glass panel over whatever content is
 * behind it instead of a flat shape.
 */
fun Modifier.glass(shape: Shape): Modifier = this
    .background(GlassScrim, shape)
    .border(1.dp, GlassRim, shape)
