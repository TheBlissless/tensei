package com.blissless.tensei.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.ui.theme.PillShape
import com.blissless.tensei.ui.theme.Sizes
import com.blissless.tensei.ui.theme.Spacing

/**
 * The shared header used by the main tabs.
 *
 * Every tab renders the same skeleton: a left-anchored identity slot (title +
 * subtitle on Schedule, profile pill on Home, app icon + scrolled title on
 * Explore) and a right-aligned action group (`Search` then `Settings`).
 *
 * When [center] is provided the bar switches to a triple-layout where [leading]
 * wraps its content and [center] fills the space between them. When [center] is
 * null (the default), [leading] takes the remaining width so long titles or
 * usernames ellipsize cleanly without pushing [trailing] off screen.
 *
 * Colours default to theme values so the bar is legible on a flat surface;
 * the carousels override them with translucent white because their header sits
 * on top of artwork.
 *
 * @param topPadding distance above the header, defaults to the shared value so
 *   every tab's header starts at the same vertical offset
 */
@Composable
fun ExploreTopBarRow(
    modifier: Modifier = Modifier,
    topPadding: Dp = exploreTopBarTopPadding(),
    startPadding: Dp = Spacing.xl,
    endPadding: Dp = Spacing.xl,
    leading: @Composable () -> Unit,
    center: (@Composable RowScope.() -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = startPadding, end = endPadding, top = topPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f, fill = center == null)
                .align(Alignment.Top)
                .padding(end = if (center == null) Spacing.sm else 0.dp),
            contentAlignment = Alignment.CenterStart,
        ) { leading() }
        if (center != null) {
            center()
        }
        Box(modifier = Modifier.align(Alignment.Top)) { trailing() }
    }
}

/**
 * Shared distance between the bottom of the status bar and the header row.
 *
 * The four tab headers used to sit a hardcoded 32dp from the *window* top and
 * consumed no status-bar inset at all (`setDecorFitsSystemWindows(false)` plus
 * a Scaffold with zero content insets), so the app icon and search circle were
 * 8dp below the status bar on a 24dp-bar device and underneath the clock on a
 * 40dp+ one. This resolves the real inset and adds one token on top, so the
 * row clears the status bar by the same amount everywhere.
 *
 * The token matches the gap between the header row and the schedule's day chips
 * on purpose: the space above the app icon / search circle mirrors the space
 * below them.
 */
@Composable
fun exploreTopBarTopPadding(): Dp =
    WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + Spacing.xs

/** Circular app icon matching the carousel header: 40dp circle, 32dp image. */
@Composable
fun AppIconCircle(
    appIcon: String,
    modifier: Modifier = Modifier,
    size: Dp = Sizes.iconButton,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    borderColor: Color = Color.Transparent,
) {
    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = containerColor,
        border = if (borderColor.alpha > 0f) BorderStroke(1.dp, borderColor) else null,
    ) {
        Box(contentAlignment = Alignment.Center) {
            TenseiImage(
                model = appIconDrawable(appIcon),
                contentDescription = stringResource(R.string.explore_app),
                modifier = Modifier
                    .size(size * 0.8f)
                    .clip(CircleShape),
            )
        }
    }
}

/**
 * Context-aware circular search action:
 *  - Over Explore hero artwork ([overArtwork] = true): dark frosted glass circle
 *    mirroring [AppIconCircle] for exact 1:1 symmetry.
 *  - On scrolled headers / flat surfaces ([overArtwork] = false): clean borderless
 *    rounded search icon with a circular touch ripple.
 */
@Composable
fun SearchCircleAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = stringResource(R.string.explore_search),
    size: Dp = Sizes.iconButton,
    overArtwork: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val colorSpec = tween<Color>(durationMillis = 180)

    val containerColor by animateColorAsState(
        targetValue = if (overArtwork) Color.Black.copy(alpha = 0.42f) else Color.Transparent,
        animationSpec = colorSpec,
        label = "searchActionBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (overArtwork) Color.White.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = colorSpec,
        label = "searchActionBorder",
    )
    val contentColor by animateColorAsState(
        targetValue = if (overArtwork) Color.White.copy(alpha = 0.96f) else scheme.onSurface.copy(alpha = 0.94f),
        animationSpec = colorSpec,
        label = "searchActionTint",
    )

    Surface(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = containerColor,
        border = if (borderColor.alpha > 0f) BorderStroke(1.dp, borderColor) else null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** Circular settings action used in tab headers. */
@Composable
fun SettingsCircleAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = stringResource(R.string.settings_title),
    size: Dp = Sizes.iconButton,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    borderColor: Color = Color.Transparent,
) {
    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = containerColor,
        border = if (borderColor.alpha > 0f) BorderStroke(1.dp, borderColor) else null,
        onClick = onClick,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}
/**
 * Context-aware Search + Settings actions:
 *  - On flat surfaces / scrolled headers ([overArtwork] = false): clean, borderless
 *    rounded icons with circular touch ripples (zero container fill or shadow).
 *  - Over Explore hero artwork ([overArtwork] = true): transitions smoothly into a
 *    dark frosted glass pill so icons remain crisp over photography.
 */
@Composable
fun SearchSettingsActions(
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    isOled: Boolean = false,
    overArtwork: Boolean = false,
    searchContentDescription: String = stringResource(R.string.explore_search),
    settingsContentDescription: String = stringResource(R.string.settings_title),
) {
    val scheme = MaterialTheme.colorScheme
    val colorSpec = tween<Color>(durationMillis = 180)
    val dpSpec = tween<Dp>(durationMillis = 180)

    val containerColor by animateColorAsState(
        targetValue = if (overArtwork) Color.Black.copy(alpha = 0.42f) else Color.Transparent,
        animationSpec = colorSpec,
        label = "actionPillBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (overArtwork) Color.White.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = colorSpec,
        label = "actionPillBorder",
    )
    val shadowElevation by animateDpAsState(
        targetValue = if (overArtwork) 4.dp else 0.dp,
        animationSpec = dpSpec,
        label = "actionPillElevation",
    )
    val iconTint by animateColorAsState(
        targetValue = if (overArtwork) {
            Color.White.copy(alpha = 0.96f)
        } else {
            scheme.onSurface.copy(alpha = 0.94f)
        },
        animationSpec = colorSpec,
        label = "actionPillIconTint",
    )
    val dividerColor by animateColorAsState(
        targetValue = if (overArtwork) Color.White.copy(alpha = 0.18f) else Color.Transparent,
        animationSpec = colorSpec,
        label = "actionPillDivider",
    )

    Surface(
        modifier = modifier,
        shape = PillShape,
        color = containerColor,
        border = if (borderColor.alpha > 0f) BorderStroke(1.dp, borderColor) else null,
        tonalElevation = 0.dp,
        shadowElevation = shadowElevation,
    ) {
        Row(
            modifier = Modifier
                .height(Sizes.iconButton)
                .padding(horizontal = if (overArtwork) Spacing.xxs else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(Sizes.iconButton)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onSearchClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = searchContentDescription,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp),
                )
            }
            if (dividerColor.alpha > 0f) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(dividerColor)
                )
            } else {
                Spacer(Modifier.width(Spacing.xxs))
            }
            Box(
                modifier = Modifier
                    .size(Sizes.iconButton)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onSettingsClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = settingsContentDescription,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** Pill-shaped page dots used by the featured carousels. */
@Composable
fun CarouselPageDots(
    count: Int,
    currentIndex: Int,
    modifier: Modifier = Modifier,
    activeColor: Color = Color.White,
    inactiveColor: Color = Color.White.copy(alpha = 0.4f),
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(CAROUSEL_DOT_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            Box(
                modifier = Modifier
                    .size(
                        width = if (index == currentIndex) CAROUSEL_DOT_ACTIVE_WIDTH else CAROUSEL_DOT_WIDTH,
                        height = CAROUSEL_DOT_HEIGHT,
                    )
                    .background(
                        if (index == currentIndex) activeColor else inactiveColor,
                        RoundedCornerShape(CAROUSEL_DOT_HEIGHT / 2),
                    )
            )
        }
    }
}

/**
 * Page-dot geometry.
 *
 * The dots were 16x5dp active / 5x5dp inactive at 5dp spacing, which read as
 * specks under the app icon and search circle rather than as a position
 * indicator. Sized up a little without turning them into pills.
 */
private val CAROUSEL_DOT_ACTIVE_WIDTH = 20.dp
private val CAROUSEL_DOT_WIDTH = 6.dp
private val CAROUSEL_DOT_HEIGHT = 6.dp
private val CAROUSEL_DOT_GAP = 6.dp
