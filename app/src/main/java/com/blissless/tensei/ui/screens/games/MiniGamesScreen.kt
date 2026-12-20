package com.blissless.tensei.ui.screens.games

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.blissless.tensei.R
import com.blissless.tensei.ui.components.ExploreTopBarRow
import com.blissless.tensei.ui.components.SearchCircleAction
import com.blissless.tensei.ui.components.SettingsCircleAction
import com.blissless.tensei.ui.components.TenseiSectionHeader
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Sizes
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.TenseiType

/**
 * The minigames tab page.
 *
 * A hub listing the app's anime minigames (Anime Higher or Lower, Guess the
 * Anime Opening, Anime Quiz, …). Every game entry currently opens the shared
 * template screen ([MiniGameDetailScreen]) which shows the game's icon,
 * description and a "coming soon" note — the individual games themselves are
 * implemented on top of that template later.
 *
 * The screen deliberately uses only theme values (`MaterialTheme.colorScheme`,
 * `TenseiType`, [Radius], [Spacing]) so it renders correctly in every theme —
 * light, dark, OLED and the (semi-)monochrome colour modes.
 */
@Composable
fun MiniGamesScreen(
    onSearchClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    isVisible: Boolean = true,
) {
    // The selected game entry; non-null opens the template detail screen on top.
    var selectedGame by remember { mutableStateOf<MiniGameDef?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        ExploreTopBarRow(
            leading = { SettingsCircleAction(onClick = onSettingsClick) },
            center = {
                Column(
                    modifier = Modifier
                        .padding(horizontal = Spacing.sm),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.games_title),
                        style = TenseiType.screenTitle,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.games_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            trailing = { SearchCircleAction(onClick = onSearchClick) },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                bottom = Sizes.listBottomNavClearance +
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
        ) {
            item {
                Spacer(Modifier.height(Spacing.sm))
                TenseiSectionHeader(
                    title = stringResource(R.string.games_section_play),
                    subtitle = stringResource(R.string.games_section_play_hint),
                )
                Spacer(Modifier.height(Spacing.sm))
            }
            MINI_GAMES.forEach { game ->
                item(key = game.titleRes) {
                    MiniGameCard(
                        game = game,
                        onClick = { selectedGame = game },
                    )
                }
            }
            item {
                MiniGamesMoreCard()
            }
        }
    }

    selectedGame?.let { game ->
        MiniGameDetailScreen(
            game = game,
            onDismiss = { selectedGame = null },
        )
    }
}

/** One minigame entry of the hub. */
internal data class MiniGameDef(
    val icon: ImageVector,
    val titleRes: Int,
    val descRes: Int,
)

private val MINI_GAMES = listOf(
    MiniGameDef(
        icon = Icons.Rounded.CompareArrows,
        titleRes = R.string.games_higher_lower,
        descRes = R.string.games_higher_lower_desc,
    ),
    MiniGameDef(
        icon = Icons.Rounded.MusicNote,
        titleRes = R.string.games_guess_opening,
        descRes = R.string.games_guess_opening_desc,
    ),
    MiniGameDef(
        icon = Icons.Rounded.Quiz,
        titleRes = R.string.games_quiz,
        descRes = R.string.games_quiz_desc,
    ),
)

/**
 * A minigame list card: icon tile + title/description + status chip, in the
 * same glass-card language the person screens use for their sections.
 */
@Composable
private fun MiniGameCard(
    game: MiniGameDef,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.gutter, vertical = Spacing.xs),
        shape = Radius.cardShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        Radius.controlShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = game.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(game.titleRes),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(game.descRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            MiniGameStatusChip()
        }
    }
}

/** "Coming soon" pill shown on every game card while the games are in development. */
@Composable
private fun MiniGameStatusChip() {
    Surface(
        shape = Radius.chipShape,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
    ) {
        Text(
            text = stringResource(R.string.games_coming_soon),
            style = TenseiType.cardMeta,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 3.dp),
        )
    }
}

/** Closing hint card: more games will follow. */
@Composable
private fun MiniGamesMoreCard() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.gutter, vertical = Spacing.xs),
        shape = Radius.cardShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        Radius.controlShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Extension,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.games_more_coming),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.games_more_coming_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Template screen for a single minigame, opened from a hub card.
 *
 * This is the shared scaffold the concrete games will be built into: a
 * fullscreen page with the app's chrome (glass back button, icon tile, title
 * and description), and a body that currently carries the "coming soon"
 * notice. When a game gets implemented, its play UI replaces the body while
 * the chrome stays.
 */
@Composable
internal fun MiniGameDetailScreen(
    game: MiniGameDef,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            // Back is owned by the BackHandler above — leaving the dialog's own
            // auto-dismiss enabled made both fire for a single press (harmless
            // here since onDismiss is idempotent, but inconsistent).
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Box(
                modifier = Modifier.fillMaxWidth(),
            ) {
                androidx.compose.material3.IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .padding(
                            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp,
                            start = Spacing.lg,
                        )
                        .align(Alignment.TopStart),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.games_back),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.gutter),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(Spacing.xxxl))
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            Radius.featureShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = game.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp),
                    )
                }
                Spacer(Modifier.height(Spacing.lg))
                Text(
                    text = stringResource(game.titleRes),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = stringResource(game.descRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Spacing.lg))
                MiniGameStatusChip()
            }

            // Template body: the game's play UI will replace this card once the
            // minigame is implemented. Until then it explains the state.
            Spacer(Modifier.height(Spacing.xl))
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.gutter),
                shape = Radius.cardShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Casino,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    Text(
                        text = stringResource(R.string.games_coming_soon_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(Spacing.xxxl))
        }
    }
}
