package com.blissless.tensei.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import com.blissless.tensei.R

// Raw status hues. Used only where a plain Map<Color> is required (library
// breakdowns). Prefer [statusColor], which is theme-aware.
val StatusCurrent = Color(0xFF60A5FA)
val StatusPlanning = Color(0xFFC084FC)
val StatusCompleted = Color(0xFF34D399)
val StatusPaused = Color(0xFFFBBF24)
val StatusDropped = Color(0xFFF87171)

val StatusColors = mapOf(
    "CURRENT" to StatusCurrent,
    "PLANNING" to StatusPlanning,
    "COMPLETED" to StatusCompleted,
    "PAUSED" to StatusPaused,
    "DROPPED" to StatusDropped
)

/** Canonical ordering of the five list statuses. */
val StatusOrder = listOf("CURRENT", "PLANNING", "COMPLETED", "PAUSED", "DROPPED")

/**
 * Theme-aware accent for a list status key.
 *
 * In the monochrome theme every status collapses onto the *same* neutral
 * `onSurface` tone. Distinguishing them with slightly different greys still
 * reads as "coloured lists" against a greyscale UI, so monochrome deliberately
 * gives up per-status differentiation and relies on the label text instead.
 */
@Composable
@ReadOnlyComposable
fun statusColor(status: String?): Color {
    val scheme = MaterialTheme.colorScheme
    if (tenseiColors.monochrome) {
        return scheme.onSurface
    }
    return StatusColors[status] ?: scheme.outline
}

/**
 * [statusColor] for badges drawn on top of cover art.
 *
 * Monochrome collapses to white rather than `onSurface`, because a dark grey
 * accent would be unreadable against unpredictable artwork.
 */
@Composable
@ReadOnlyComposable
fun statusColorOnArtwork(status: String?): Color =
    if (tenseiColors.monochrome) onArtworkColor() else statusColor(status)

/**
 * Rating accent for readouts drawn on top of cover art (carousel hero, grid
 * badges).
 *
 * Monochrome collapses to white instead of `onSurface`, because a dark grey
 * star would be unreadable against a dark scrim in the light theme.
 */
@Composable
@ReadOnlyComposable
fun ratingColorOnArtwork(): Color =
    if (tenseiColors.monochrome) onArtworkColor() else tenseiColors.rating

/**
 * The five list statuses resolved through [statusColor].
 *
 * For the few components that need a plain `Map<String, Color>` (the library
 * breakdowns on the profile screen) instead of a per-call lookup.
 */
@Composable
@ReadOnlyComposable
fun themeStatusColors(): Map<String, Color> =
    StatusOrder.associateWith { statusColor(it) }

/**
 * Human-readable label for a list-status key, respecting the anime/manga
 * wording ("Watching" vs "Reading") and the app language. The English labels
 * live in `strings_components.xml` / `strings_manga_detail.xml`, the German
 * ones in their `values-de` counterparts.
 */
@Composable
@ReadOnlyComposable
fun statusLabel(status: String?, isManga: Boolean = false): String = when (status) {
    "CURRENT" -> stringResource(
        if (isManga) R.string.manga_detail_status_reading else R.string.comp_status_watching
    )
    "PLANNING" -> stringResource(R.string.comp_status_planning)
    "COMPLETED" -> stringResource(R.string.comp_status_completed)
    "PAUSED" -> stringResource(R.string.comp_status_on_hold)
    "DROPPED" -> stringResource(R.string.comp_status_dropped)
    else -> status.orEmpty()
}

val SurfaceWhite = Color(0xFFF8F8F8)

/** The jigsaw piece blue of the app icon — brand accent for on-dark surfaces. */
val AppIconBlue = Color(0xFF1B6BA4)

/** Lighter variant of the app blue, used on dark surfaces. */
val AppIconBlueLight = Color(0xFF60A5FA)

/**
 * The player-scrubber blue, adjusted for the current surface lightness.
 *
 * The scrubber uses the dark brand blue on light panels; on dark panels the lighter
 * variant keeps the same accent readable. This mirrors the player's menu accent.
 */
@Composable
@ReadOnlyComposable
fun accentBlueOnSurface(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) AppIconBlue else AppIconBlueLight

/**
 * Highlight accent for section headers and schedule chrome.
 *
 * Semi-monochrome uses the player-scrubber blue; every other colour mode keeps
 * the Material primary so the existing palettes are unchanged.
 */
@Composable
@ReadOnlyComposable
fun highlightAccentColor(): Color =
    if (tenseiColors.semiMonochrome) accentBlueOnSurface() else MaterialTheme.colorScheme.primary

/** Rating-chip colour: yellow in semi-monochrome, plain white over artwork otherwise. */
@Composable
@ReadOnlyComposable
fun ratingBadgeColor(): Color =
    if (tenseiColors.semiMonochrome) tenseiColors.rating else onArtworkColor()

