package com.blissless.tensei.ui.screens.search

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.blissless.tensei.ui.theme.tenseiColors

// Search screen palette helpers.



// ─────────────────────────────────────────────────────────────────────────
// Theming helpers
// ─────────────────────────────────────────────────────────────────────────

/**
 * Filled container tone for the search screen (search field, segmented track,
 * filter chips, discovery pills).
 *
 * OLED flattens [androidx.compose.material3.ColorScheme.surfaceVariant] to pure
 * black, so an element filled with it would vanish into the OLED background.
 * OLED therefore uses the neutral surface-container tones instead, picking a
 * lighter one for elements drawn on top of a sheet ([raised]); every other theme
 * keeps the app-standard `surfaceVariant` fill.
 */
@Composable
internal fun searchContainerColor(isOled: Boolean, raised: Boolean = false): Color {
    val scheme = MaterialTheme.colorScheme
    return if (isOled) {
        if (raised) scheme.surfaceContainerHighest else scheme.surfaceContainerHigh
    } else {
        scheme.surfaceVariant
    }
}


/**
 * Container tone for a filter bottom sheet. Distinct from
 * [searchContainerColor] so elements drawn inside a sheet (search field, chips)
 * still read as raised against it in both OLED and the light/dark themes.
 */
@Composable
internal fun searchSheetColor(isOled: Boolean): Color =
    if (isOled) MaterialTheme.colorScheme.surfaceContainerHigh
    else MaterialTheme.colorScheme.surfaceContainerLow


/**
 * Theme-aware accent for the "Browse Genres" section header (and any other accent that
 * should follow the same rule). Mirrors the player's `playerAccentColor()` logic so the
 * search screen's accent matches the scrubber / floating controls in the player:
 *   - monochrome (full)        → neutral grey (Color(0xFFCFCFCF), same as player)
 *   - semi-monochrome           → the app's accent blue (Color(0xFF60A5FA), same as player)
 *   - Material                  → MaterialTheme.colorScheme.primary when it's light enough
 *                                  to read on a surface, else falls back to the accent blue
 *
 * Local to the search screen to avoid coupling the search package to the player package —
 * the player's `playerAccentColor()` is `internal` and conceptually belongs to playback UI,
 * not search. If this logic ever needs to be shared more broadly it should be promoted to
 * a `tenseiAccentColor()` helper in the theme package.
 */
@Composable
internal fun tenseiAccentColor(): Color {
    val colors = tenseiColors
    return when {
        colors.monochrome -> Color(0xFFCFCFCF)
        colors.semiMonochrome -> Color(0xFF60A5FA)
        else -> {
            val primary = MaterialTheme.colorScheme.primary
            if (primary.luminance() > 0.35f) primary else Color(0xFF60A5FA)
        }
    }
}
