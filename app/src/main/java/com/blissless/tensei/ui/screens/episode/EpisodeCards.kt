package com.blissless.tensei.ui.screens.episode

import android.util.Log
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.R
import com.blissless.tensei.data.models.AnimeMedia
import com.blissless.tensei.data.models.TmdbEpisode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import com.blissless.tensei.viewmodel.clearMagnetEpisodes
import com.blissless.tensei.viewmodel.fetchMagnetEpisodes
import com.blissless.tensei.viewmodel.loadAvailableMagnetExtensions
import com.blissless.tensei.viewmodel.loadAvailableStreamExtensions
import com.blissless.tensei.viewmodel.setDefaultExtensionPackage
import com.blissless.tensei.viewmodel.setDefaultMagnetExtension
import com.blissless.tensei.viewmodel.setDefaultStreamExtension
import com.blissless.tensei.viewmodel.setStreamMethod
import com.blissless.tensei.util.toast
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.highlightAccentColor

// Episode list and the two episode card styles (simple + TMDB with
// titles/descriptions).



/**
 * Compact rich episode list shown below the video player when it is not in fullscreen.
 * Mirrors the rich episode screen styling but drops the anime banner header — the video
 * itself acts as the header. Its header stacks the anime name (big, bold), the current
 * episode as "EP<n>: <title>" and the episode description, which always shows here (the
 * "hide episode descriptions" setting only affects episode list cards). The list applies
 * an anti-spoiler cutoff on every open — watched episodes plus the next one — with a
 * Crunchyroll-style "All Episodes" button below the current episode card that expands
 * the list for the current session only (nothing is persisted; the next time the
 * minimized player opens, the cutoff applies again).
 */
@Composable
fun RichEpisodeList(
    episodeCount: Int,
    releasedCount: Int,
    currentEpisode: Int,
    currentProgress: Int = 0,
    isOled: Boolean = false,
    tmdbEpisodes: List<TmdbEpisode> = emptyList(),
    playbackPositions: Map<String, Long> = emptyMap(),
    playbackDurations: Map<String, Long> = emptyMap(),
    animeId: Int = 0,
    animeTitle: String = "",
    episodeTitle: String? = null,
    isMovie: Boolean = false,
    onEpisodeSelect: (Int) -> Unit,
    hideDescription: Boolean = false,
    /** Mirrors the "Always show full episode list" setting: when ON the list starts fully expanded. */
    alwaysShowEpisodes: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentEpisode - 1).coerceAtLeast(0))

    // The header sits on the player's page background (not on the video), so it must follow
    // the theme — white-on-white was unreadable in light mode while OLED stays true black.
    val headerContentColor = if (isOled) Color.White else MaterialTheme.colorScheme.onBackground

    // Anti-spoiler, applied fresh on every entry: the list shows the current episode
    // AND the next one right below it (so "what plays next" is always visible in the
    // minimized player); everything beyond that stays hidden (titles/thumbnails of
    // further episodes spoil future plot). "All Episodes" expands the list for this
    // session only — deliberately NOT persisted, so the cutoff returns the next time
    // the minimized player opens or another anime is played (remember(animeId)).
    // The only thing that makes the list start expanded is the Settings toggle, mirrored
    // in via alwaysShowEpisodes (seeded once per anime, then live-applied when it turns on).
    var showAllEpisodes by remember(animeId) { mutableStateOf(alwaysShowEpisodes) }
    LaunchedEffect(alwaysShowEpisodes) {
        if (alwaysShowEpisodes) showAllEpisodes = true
    }
    val spoilerCutoff = if (showAllEpisodes) Int.MAX_VALUE else currentProgress + 2
    val visibleCount = episodeCount.coerceAtMost(spoilerCutoff)

    // Keep the list anchored at the currently playing episode when it changes
    LaunchedEffect(currentEpisode) {
        val targetIndex = (currentEpisode - 1).coerceIn(0, (visibleCount - 1).coerceAtLeast(0))
        listState.scrollToItem(targetIndex)
    }

    Column(modifier.fillMaxSize().background(if (isOled) Color.Black else MaterialTheme.colorScheme.background)) {
        // Header (the minimized player screen's info block): the anime title as the big
        // heading, "EP<n>: <episode title>" beneath it, then the episode description.
        // The description always shows here — the "hide episode descriptions" setting
        // only applies to episode list cards.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            if (animeTitle.isNotEmpty()) {
                Text(
                    animeTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = headerContentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!isMovie) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Tonal accent chip for the playing episode number — the same
                    // chip language as the filter chips on the search screen.
                    Surface(
                        shape = Radius.chipShape,
                        color = highlightAccentColor().copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, highlightAccentColor().copy(alpha = 0.35f))
                    ) {
                        Text(
                            "EP$currentEpisode",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = highlightAccentColor(),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                    if (!episodeTitle.isNullOrEmpty()) {
                        Text(
                            ": ",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = headerContentColor
                        )
                        Text(
                            episodeTitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = headerContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
                val currentTmdbEpisode = tmdbEpisodes.find { it.episode == currentEpisode }
                val description = currentTmdbEpisode?.description
                if (!description.isNullOrBlank()) {
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = headerContentColor.copy(alpha = 0.65f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
        // A movie is a single video, so there is no episode list to show below the player.
        if (!isMovie) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // Same bottom clearance as the episode list screen: the last item
                // (the All Episodes button) must stay fully visible above the
                // system navigation bar instead of scrolling off screen.
                contentPadding = PaddingValues(
                    top = 8.dp,
                    bottom = 8.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                )
            ) {
                items(visibleCount) { index ->
                    val ep = index + 1
                    val tmdb = tmdbEpisodes.find { it.episode == ep }
                    val isWatched = ep <= currentProgress
                    val isCurrent = ep == currentEpisode
                    val hasAired = ep <= releasedCount
                    if (tmdb != null) {
                        RichTmdbEpisodeCard(
                            episodeNumber = ep,
                            title = tmdb.title,
                            description = tmdb.description,
                            image = tmdb.image,
                            isWatched = isWatched,
                            isCurrent = isCurrent,
                            hasAired = hasAired,
                            isOled = isOled,
                            hideDescription = hideDescription,
                            isSelected = isCurrent,
                            playbackPositions = playbackPositions,
                            playbackDurations = playbackDurations,
                            animeId = animeId,
                            onSelect = {},
                            onPlay = { onEpisodeSelect(ep) }
                        )
                    } else {
                        SimpleRichEpisodeCard(
                            episodeNumber = ep,
                            isWatched = isWatched,
                            isCurrent = isCurrent,
                            hasAired = hasAired,
                            isOled = isOled,
                            isSelected = isCurrent,
                            playbackPositions = playbackPositions,
                            playbackDurations = playbackDurations,
                            animeId = animeId,
                            onSelect = {},
                            onPlay = { onEpisodeSelect(ep) }
                        )
                    }
                }
                // Anti-spoiler reveal: the hidden episodes continue right below the
                // NEXT episode card (current + next stay visible). Session-only
                // expansion — pressing the button never writes the "always show full
                // episode list" setting; only the Settings toggle can make the list
                // start expanded.
                if (!showAllEpisodes && episodeCount > currentProgress + 2) {
                    item {
                        // Tonal accent chip — the same "reveal" action language as the
                        // search screen's load-more chip. Session-only expansion:
                        // pressing it never writes the "always show full episode
                        // list" setting; only the Settings toggle can make the list
                        // start expanded.
                        val accent = highlightAccentColor()
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = Radius.chipShape,
                                color = accent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                                onClick = { showAllEpisodes = true }
                            ) {
                                Text(
                                    text = stringResource(R.string.lists_all_episodes),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
internal fun SimpleRichEpisodeCard(
    episodeNumber: Int,
    isWatched: Boolean,
    isCurrent: Boolean,
    hasAired: Boolean,
    isOled: Boolean,
    isSelected: Boolean,
    playbackPositions: Map<String, Long> = emptyMap(),
    playbackDurations: Map<String, Long> = emptyMap(),
    animeId: Int = 0,
    onSelect: () -> Unit,
    onPlay: () -> Unit
) {
    val context = LocalContext.current
    val accent = highlightAccentColor()
    // Glass card recipe shared with the schedule timeline and search results:
    // translucent surface inside a hairline rim. The rim picks up the accent
    // for the current/selected episode; watched vs unaired states are carried
    // by content alpha instead of container tints.
    val isActive = isCurrent || isSelected
    val rimColor =
        if (isActive) accent.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    val contentAlpha = if (hasAired) 1f else 0.4f

    // Playback progress
    val epPlaybackKey = "${animeId}_$episodeNumber"
    val savedPos = playbackPositions[epPlaybackKey] ?: 0L
    val epDuration = playbackDurations[epPlaybackKey] ?: 0L
    val progressRatio = if (savedPos > 0 && epDuration > 0) (savedPos.toFloat() / epDuration).coerceIn(0f, 1f) else 0f
    val hasProgress = savedPos > 5000L

    AnimatedVisibility(visible = true, enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.95f), exit = fadeOut(tween(200))) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.gutter, vertical = 5.dp),
            shape = Radius.cardShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
            border = BorderStroke(1.dp, rimColor),
            onClick = {
                if (hasAired) {
                    onSelect()
                    onPlay()
                } else {
                                     context.toast(context.getString(R.string.lists_episode_has_not_aired_yet))
                }
            }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.md).alpha(if (isWatched) 0.55f else contentAlpha),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Episode-number tile: a tonal accent chip while this episode
                    // plays, a quiet tonal tile for the rest.
                    Box(
                        modifier = Modifier.size(44.dp).background(
                            if (isCurrent) accent.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                            Radius.controlShape
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isCurrent -> Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.lists_current), tint = accent, modifier = Modifier.size(24.dp))
                            else -> Text(
                                text = "$episodeNumber",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                             Text(
                                 text = stringResource(R.string.lists_episode, episodeNumber),
                                 style = MaterialTheme.typography.titleSmall,
                                 fontWeight = FontWeight.SemiBold,
                                 color = MaterialTheme.colorScheme.onSurface
                             )
                        }
                    }
                }
                // Progress bar only
                if (hasProgress) {
                    LinearProgressIndicator(
                        progress = { progressRatio },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = accent,
                        trackColor = if (isOled) Color(0xFF333333) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                        gapSize = 0.dp
                    )
                }
            }
        }
    }
}


@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RichTmdbEpisodeCard(
    episodeNumber: Int,
    title: String?,
    description: String?,
    image: String?,
    isWatched: Boolean,
    isCurrent: Boolean,
    hasAired: Boolean,
    isOled: Boolean,
    hideDescription: Boolean = false,
    isSelected: Boolean,
    playbackPositions: Map<String, Long> = emptyMap(),
    playbackDurations: Map<String, Long> = emptyMap(),
    animeId: Int = 0,
    onSelect: () -> Unit,
    onPlay: () -> Unit
) {
    val context = LocalContext.current
    val accent = highlightAccentColor()
    // Glass card (same recipe as the simple card): translucent surface + hairline
    // rim, accent rim while current/selected, content alpha carries the rest.
    val isActive = isCurrent || isSelected
    val rimColor =
        if (isActive) accent.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    val contentAlpha = if (hasAired) 1f else 0.4f

    // Inline expandable description (keeps cards compact until the user taps "More")
    var descriptionExpanded by remember { mutableStateOf(false) }
    var descriptionTruncated by remember { mutableStateOf(false) }

    // Playback progress
    val epPlaybackKey = "${animeId}_$episodeNumber"
    val savedPos = playbackPositions[epPlaybackKey] ?: 0L
    val epDuration = playbackDurations[epPlaybackKey] ?: 0L
    val progressRatio = if (savedPos > 0 && epDuration > 0) (savedPos.toFloat() / epDuration).coerceIn(0f, 1f) else 0f
    val hasProgress = savedPos > 5000L

    AnimatedVisibility(visible = true, enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.95f), exit = fadeOut(tween(200))) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.gutter, vertical = 4.dp),
            shape = Radius.cardShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
            border = BorderStroke(1.dp, rimColor),
            onClick = {
                if (hasAired) {
                    onSelect()
                    onPlay()
                } else {
                                     context.toast(context.getString(R.string.lists_episode_has_not_aired_yet))
                }
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().alpha(contentAlpha).padding(6.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Netflix-mobile-style horizontal thumbnail (left) with the continue-watching
                // indicator integrated into the bottom of the cover
                Box(
                    modifier = Modifier
                        .width(148.dp)
                        .aspectRatio(16f / 9f)
                        .clip(Radius.controlShape)
                        .alpha(if (isWatched) 0.45f else 1f)
                ) {
                        if (!image.isNullOrEmpty()) {
                            AsyncImage(model = image,                             contentDescription = stringResource(R.string.lists_episode, episodeNumber), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            // Gradient placeholder with a faint episode number watermark —
                            // theme-aware so it doesn't render as a black block in light mode.
                            Box(
                                modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(colors = listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surface)))
                            )
                            Text(
                                text = "$episodeNumber",
                                style = MaterialTheme.typography.displayMedium,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        // Bottom scrim
                        Box(
                            modifier = Modifier.fillMaxWidth().height(30.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                        )
                        if (hasAired) {
                            FilledTonalIconButton(
                                onClick = onPlay,
                                modifier = Modifier.align(Alignment.Center).size(36.dp),
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = Color.Black.copy(alpha = 0.6f),
                                    contentColor = Color.White
                                )
                            ) {
                                // Watched episodes get the watch-again icon so the play
                                // button reads as "re-watch", not "not started yet".
                                if (isWatched) {
                                    Icon(
                                        Icons.Default.Replay,
                                        contentDescription = stringResource(R.string.lists_watch_again),
                                        modifier = Modifier.size(22.dp)
                                    )
                                } else {
                                    Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.lists_play), modifier = Modifier.size(22.dp))
                                }
                            }
                        }
                        // Continue watching bar, flush with the bottom of the cover
                        // (the cover's clip rounds its ends)
                        if (hasProgress) {
                            LinearProgressIndicator(
                                progress = { progressRatio },
                                modifier = Modifier.fillMaxWidth().height(3.dp).align(Alignment.BottomCenter),
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.3f),
                                gapSize = 0.dp
                            )
                        }
                    }
                // Right side: title, status dot, progress, description
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f).padding(top = 2.dp).alpha(if (isWatched) 0.55f else 1f)
                ) {
                    if (hideDescription) {
                         Text(
                             text = stringResource(R.string.lists_episode, episodeNumber),
                             style = MaterialTheme.typography.titleSmall,
                             fontWeight = FontWeight.Bold,
                             maxLines = 1,
                             overflow = TextOverflow.Ellipsis,
                             color = MaterialTheme.colorScheme.onSurfaceVariant
                         )
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                    Text(
                         text = title?.ifEmpty { stringResource(R.string.lists_episode, episodeNumber) } ?: stringResource(R.string.lists_episode, episodeNumber),
                         style = MaterialTheme.typography.titleMedium,
                         fontWeight = FontWeight.SemiBold,
                         maxLines = 4,
                         overflow = TextOverflow.Ellipsis,
                         color = MaterialTheme.colorScheme.onSurface
                     )
                    if (!hideDescription && !description.isNullOrEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = if (descriptionExpanded) Int.MAX_VALUE else 2,
                            overflow = if (descriptionExpanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                            onTextLayout = { result ->
                                descriptionTruncated = result.isLineEllipsized((result.lineCount - 1).coerceAtLeast(0))
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (descriptionExpanded) {
                            Text(
                                 text = stringResource(R.string.lists_less),
                                 style = MaterialTheme.typography.labelMedium,
                                 fontWeight = FontWeight.SemiBold,
                                 color = MaterialTheme.colorScheme.primary,
                                 modifier = Modifier
                                     .padding(top = 2.dp)
                                     .clip(RoundedCornerShape(6.dp))
                                     .clickable { descriptionExpanded = false }
                                     .padding(horizontal = 4.dp, vertical = 2.dp)
                             )
                        } else if (descriptionTruncated) {
                            Text(
                                 text = stringResource(R.string.lists_more),
                                 style = MaterialTheme.typography.labelMedium,
                                 fontWeight = FontWeight.SemiBold,
                                 color = MaterialTheme.colorScheme.primary,
                                 modifier = Modifier
                                     .padding(top = 2.dp)
                                     .clip(RoundedCornerShape(6.dp))
                                     .clickable { descriptionExpanded = true }
                                     .padding(horizontal = 4.dp, vertical = 2.dp)
                             )
                        }
                    }
                }
            }
        }
    }
}
