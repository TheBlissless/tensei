package com.blissless.tensei.ui.screens.manga

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.ui.theme.GlassBorder
import com.blissless.tensei.ui.theme.GlassRim

/** Which reader bottom sheet is open (or none). */
enum class ReaderSheet { READING, DISPLAY }

private val ReaderChromeScrim = Color.Black.copy(alpha = 0.72f)
private val ReaderChromeScrimStrong = Color.Black.copy(alpha = 0.82f)

@Composable
internal fun ReaderChrome(
    visible: Boolean,
    pageIndicatorEnabled: Boolean,
    mangaTitle: String,
    chapterTitle: String?,
    currentPage: Int,
    totalPages: Int,
    readerMode: ReaderMode,
    lockRotation: Boolean,
    fullscreen: Boolean,
    openSheet: ReaderSheet?,
    onOpenSheet: (ReaderSheet?) -> Unit,
    onClose: () -> Unit,
    onPageChange: (Int) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    enabledPrevious: Boolean,
    enabledNext: Boolean,
    onReaderModeChange: (ReaderMode) -> Unit,
    onLockRotationToggle: () -> Unit,
    onFullscreenToggle: () -> Unit,
    onPageIndicatorToggle: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // ── Top bar (below cutout / status bar) ────────────────────────────
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.82f),
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f),
                                Color.Transparent,
                            )
                        )
                    )
                    // safeDrawing includes the display cutout (camera hole),
                    // the status bar, and horizontal insets — so the back
                    // button and title sit safely below the punch-hole.
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                        )
                    )
                    // Matches the chapter list's back button exactly: the list
                    // starts its header row at 16dp from the edge and 12dp below
                    // the status bar, so the reader's back arrow sits at the
                    // same spot in both screens.
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(1f),
                        shape = CircleShape,
                        color = ReaderChromeScrimStrong,
                        border = BorderStroke(1.dp, GlassRim),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(onClick = onClose),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.common_back),
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    // Frosted-glass pill behind the titles so the manga name
                    // stays legible in vertical mode (and everywhere else)
                    // even over a busy page behind the gradient.
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(horizontal = 8.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = ReaderChromeScrimStrong,
                        border = GlassBorder,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = mangaTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.86f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!chapterTitle.isNullOrBlank()) {
                                Text(
                                    text = chapterTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    // Symmetric spacer keeps the title centered.
                    Spacer(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(1f)
                    )
                }
            }
        }

        // ── Bottom area: page badge + pill ─────────────────────────────────
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val badgeGap by animateDpAsState(
                targetValue = if (visible) 8.dp else 0.dp,
                animationSpec = tween(durationMillis = 220),
                label = "readerBadgeGap",
            )

            // Floating page badge (independent of chrome visibility).
            AnimatedVisibility(
                visible = pageIndicatorEnabled && totalPages > 0,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ReaderChromeScrimStrong,
                    border = GlassBorder,
                    modifier = Modifier.padding(bottom = badgeGap),
                ) {
                    Text(
                        text = "$currentPage / $totalPages",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }

            // Pill (visible with chrome). Use expand/shrink (no vertical slide) so the
            // page badge above doesn't get a final positional jump when the pill collapses.
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(animationSpec = tween(180)) + expandVertically(
                    animationSpec = tween(220),
                    expandFrom = Alignment.Top,
                ),
                exit = fadeOut(animationSpec = tween(150)) + shrinkVertically(
                    animationSpec = tween(220),
                    shrinkTowards = Alignment.Top,
                ),
            ) {
                // Frosted-glass panel, same chrome as the player's floating
                // controls: translucent scrim plus light rim over the page.
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = ReaderChromeScrimStrong,
                    border = GlassBorder,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Row 1 — prev / slider / next
                        val maxPage = totalPages.coerceAtLeast(1)
                        var sliderValue by remember(maxPage) {
                            mutableFloatStateOf(currentPage.coerceIn(1, maxPage).toFloat())
                        }
                        var isScrubbing by remember { mutableStateOf(false) }
                        androidx.compose.runtime.LaunchedEffect(currentPage, isScrubbing, maxPage) {
                            if (!isScrubbing) {
                                sliderValue = currentPage.coerceIn(1, maxPage).toFloat()
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            ChromeIconButton(
                                icon = Icons.Filled.KeyboardArrowLeft,
                                contentDescription = stringResource(R.string.reader_previous_chapter),
                                enabled = enabledPrevious,
                                onClick = onPreviousChapter,
                                iconSize = 30.dp,
                                buttonSize = 48.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Slider(
                                    value = if (isScrubbing) sliderValue else currentPage.coerceIn(1, maxPage).toFloat(),
                                    onValueChange = {
                                        isScrubbing = true
                                        sliderValue = it
                                        val targetPage = it.toInt().coerceIn(1, maxPage)
                                        if (targetPage != currentPage) onPageChange(targetPage)
                                    },
                                    onValueChangeFinished = {
                                        isScrubbing = false
                                        val targetPage = sliderValue.toInt().coerceIn(1, maxPage)
                                        onPageChange(targetPage)
                                    },
                                    valueRange = 1f..maxPage.toFloat(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(36.dp),
                                    colors = SliderDefaults.colors(
                                        thumbColor = Color.White,
                                        activeTrackColor = Color.White,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                                        activeTickColor = Color.Transparent,
                                        inactiveTickColor = Color.Transparent,
                                    ),
                                )
                                Text(
                                    text = "$currentPage / $totalPages",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.82f),
                                    modifier = Modifier
                                        .align(Alignment.CenterHorizontally)
                                        .padding(top = 2.dp),
                                )
                            }
                            ChromeIconButton(
                                icon = Icons.Filled.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.reader_next_chapter),
                                enabled = enabledNext,
                                onClick = onNextChapter,
                                iconSize = 30.dp,
                                buttonSize = 48.dp,
                            )
                        }
                        // Row 2 — two glass buttons that open the sheets
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GlassPillButton(
                                label = stringResource(R.string.reader_sheet_reading),
                                icon = Icons.Filled.Tune,
                                modifier = Modifier.weight(1f),
                                onClick = { onOpenSheet(ReaderSheet.READING) },
                            )
                            GlassPillButton(
                                label = stringResource(R.string.reader_sheet_display),
                                icon = Icons.Filled.Settings,
                                modifier = Modifier.weight(1f),
                                onClick = { onOpenSheet(ReaderSheet.DISPLAY) },
                            )
                        }
                    }
                }
            }
        }

        // ── Sheet scrim ────────────────────────────────────────────────────
        AnimatedVisibility(
            visible = openSheet != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onOpenSheet(null) },
                    ),
            )
        }

        // ── Sheet panel ────────────────────────────────────────────────────
        AnimatedVisibility(
            visible = openSheet != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { /* consume taps inside panel */ },
                    ),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    // Drag handle
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(40.dp)
                            .height(4.dp)
                            .background(
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                RoundedCornerShape(2.dp),
                            )
                    )
                    when (openSheet) {
                        ReaderSheet.READING -> ReadingSheetContent(
                            readerMode = readerMode,
                            onReaderModeChange = onReaderModeChange,
                            onPreviousChapter = onPreviousChapter,
                            onNextChapter = onNextChapter,
                            enabledPrevious = enabledPrevious,
                            enabledNext = enabledNext,
                        )
                        ReaderSheet.DISPLAY -> DisplaySheetContent(
                            lockRotation = lockRotation,
                            fullscreen = fullscreen,
                            pageIndicatorEnabled = pageIndicatorEnabled,
                            onLockRotationToggle = onLockRotationToggle,
                            onFullscreenToggle = onFullscreenToggle,
                            onPageIndicatorToggle = onPageIndicatorToggle,
                        )
                        null -> {}
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadingSheetContent(
    readerMode: ReaderMode,
    onReaderModeChange: (ReaderMode) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    enabledPrevious: Boolean,
    enabledNext: Boolean,
) {
    Text(
        text = stringResource(R.string.reader_sheet_reading),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
    )
    // Reading-mode segmented control (large, three equal buttons)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ReadingModeChip(
            label = stringResource(R.string.reader_mode_vertical),
            icon = null,
            selected = readerMode == ReaderMode.VERTICAL_SCROLL,
            onClick = { onReaderModeChange(ReaderMode.VERTICAL_SCROLL) },
            modifier = Modifier.weight(1f),
        )
        ReadingModeChip(
            label = stringResource(R.string.reader_mode_ltr),
            icon = null,
            selected = readerMode == ReaderMode.LEFT_TO_RIGHT,
            onClick = { onReaderModeChange(ReaderMode.LEFT_TO_RIGHT) },
            modifier = Modifier.weight(1f),
        )
        ReadingModeChip(
            label = stringResource(R.string.reader_mode_rtl),
            icon = null,
            selected = readerMode == ReaderMode.RIGHT_TO_LEFT,
            onClick = { onReaderModeChange(ReaderMode.RIGHT_TO_LEFT) },
            modifier = Modifier.weight(1f),
        )
    }
    // Chapter navigation
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilledTonalButton(
            onClick = onPreviousChapter,
            enabled = enabledPrevious,
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Filled.KeyboardArrowLeft, null, Modifier.size(20.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.reader_previous_chapter))
        }
        FilledTonalButton(
            onClick = onNextChapter,
            enabled = enabledNext,
            modifier = Modifier.weight(1f),
        ) {
            Text(stringResource(R.string.reader_next_chapter))
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun DisplaySheetContent(
    lockRotation: Boolean,
    fullscreen: Boolean,
    pageIndicatorEnabled: Boolean,
    onLockRotationToggle: () -> Unit,
    onFullscreenToggle: () -> Unit,
    onPageIndicatorToggle: () -> Unit,
) {
    Text(
        text = stringResource(R.string.reader_sheet_display),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
    )
    ToggleRow(
        icon = if (lockRotation) Icons.Filled.Lock else Icons.Filled.LockOpen,
        label = stringResource(R.string.reader_toggle_rotation_lock),
        checked = lockRotation,
        onCheckedChange = { onLockRotationToggle() },
    )
    ToggleRow(
        icon = if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
        label = stringResource(R.string.reader_toggle_fullscreen),
        checked = fullscreen,
        onCheckedChange = { onFullscreenToggle() },
    )
    ToggleRow(
        icon = Icons.AutoMirrored.Filled.Article,
        label = stringResource(R.string.reader_toggle_page_indicator),
        checked = pageIndicatorEnabled,
        onCheckedChange = { onPageIndicatorToggle() },
    )
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ReadingModeChip(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val content = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = container,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = content, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = content,
            )
        }
    }
}

@Composable
private fun ChromeIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    active: Boolean = false,
    enabled: Boolean = true,
    iconSize: androidx.compose.ui.unit.Dp = 22.dp,
    buttonSize: androidx.compose.ui.unit.Dp = 40.dp,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(buttonSize),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            // The buttons sit inside the frosted-glass pill, so they keep
            // plain white glyphs like the player's compact controls.
            tint = when {
                !enabled -> Color.White.copy(alpha = 0.35f)
                active -> Color.White
                else -> Color.White.copy(alpha = 0.95f)
            },
            modifier = Modifier.size(iconSize),
        )
    }
}

/** A light glass insert button, used inside the reader's frosted-glass pill. */
@Composable
private fun GlassPillButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = Color.White.copy(alpha = 0.12f),
        border = GlassBorder,
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}