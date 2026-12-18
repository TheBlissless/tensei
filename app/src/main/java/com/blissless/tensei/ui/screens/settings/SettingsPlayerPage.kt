package com.blissless.tensei.ui.screens.settings

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.blissless.tensei.R
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.setAutoPlayNextEpisode
import com.blissless.tensei.viewmodel.setAutoSkipEnding
import com.blissless.tensei.viewmodel.setAutoSkipOpening
import com.blissless.tensei.viewmodel.setBackwardSkipSeconds
import com.blissless.tensei.viewmodel.setForwardSkipSeconds
import com.blissless.tensei.viewmodel.setSupportsPiP
import com.blissless.tensei.viewmodel.setSwipeBrightness
import com.blissless.tensei.viewmodel.setSwipeSwap
import com.blissless.tensei.viewmodel.setSwipeVolume
import kotlin.math.round

// Player settings: streaming sources, skip intro/outro, autoplay, swipe gestures.



// â”€â”€â”€ Player Settings â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
internal fun PlayerSettingsPage(
    viewModel: MainViewModel,
    preferredCategory: String,
    autoSkipOpening: Boolean,
    autoSkipEnding: Boolean,
    autoPlayNextEpisode: Boolean,
    onNavigateToExtensions: () -> Unit,
    onBack: () -> Unit
) {
    val forwardSkipSeconds by viewModel.forwardSkipSeconds.collectAsState(initial = 10)
    val backwardSkipSeconds by viewModel.backwardSkipSeconds.collectAsState(initial = 10)
    val swipeVolume by viewModel.swipeVolume.collectAsState(initial = false)
    val swipeBrightness by viewModel.swipeBrightness.collectAsState(initial = false)
    val swipeSwap by viewModel.swipeSwap.collectAsState(initial = false)
    val supportsPiP by viewModel.supportsPiP.collectAsState(initial = false)
    val context = LocalContext.current

    SettingsPageScaffold(title = stringResource(R.string.settings_group_player), onBack = onBack) {
        // Streaming sections first (method, extensions, audio) — the stream
        // group used to be a separate settings page before the merge. Buffering
        // closes the page (see BufferSettingsSections at the bottom).
        StreamSettingsSections(
            viewModel = viewModel,
            preferredCategory = preferredCategory,
            onNavigateToExtensions = onNavigateToExtensions
        )

        SectionHeader(stringResource(R.string.settings_section_automation))
        SettingsCard {
            SettingsToggle(
                title = stringResource(R.string.settings_auto_skip_opening),
                description = stringResource(R.string.settings_auto_skip_opening_desc),
                checked = autoSkipOpening,
                onCheckedChange = { viewModel.setAutoSkipOpening(it) }
            )
            SettingsToggle(
                title = stringResource(R.string.settings_auto_skip_ending),
                description = stringResource(R.string.settings_auto_skip_ending_desc),
                checked = autoSkipEnding,
                onCheckedChange = { viewModel.setAutoSkipEnding(it) }
            )
            SettingsToggle(
                title = stringResource(R.string.settings_auto_play_next),
                description = stringResource(R.string.settings_auto_play_next_desc),
                checked = autoPlayNextEpisode,
                onCheckedChange = { viewModel.setAutoPlayNextEpisode(it) }
            )
            SettingsToggle(
                title = stringResource(R.string.settings_pip),
                description = stringResource(R.string.settings_pip_desc),
                checked = supportsPiP,
                onCheckedChange = { viewModel.setSupportsPiP(it) }
            )
        }

        SectionHeader(stringResource(R.string.settings_section_skip_controls))
        SettingsCard {
            SettingsSliderRow(
                title = stringResource(R.string.settings_skip_forward),
                description = stringResource(R.string.settings_skip_forward_desc),
                value = forwardSkipSeconds.toFloat(),
                valueRange = 5f..30f,
                valueLabel = stringResource(R.string.settings_value_seconds, forwardSkipSeconds),
                onValueChange = { viewModel.setForwardSkipSeconds((round(it / 5f) * 5f).toInt()) },
                minLabel = stringResource(R.string.settings_value_seconds, 5),
                maxLabel = stringResource(R.string.settings_value_seconds, 30),
                leadingIcon = Icons.Default.FastForward
            )
        }
        SettingsCard {
            SettingsSliderRow(
                title = stringResource(R.string.settings_skip_backward),
                description = stringResource(R.string.settings_skip_backward_desc),
                value = backwardSkipSeconds.toFloat(),
                valueRange = 5f..30f,
                valueLabel = stringResource(R.string.settings_value_seconds, backwardSkipSeconds),
                onValueChange = { viewModel.setBackwardSkipSeconds((round(it / 5f) * 5f).toInt()) },
                minLabel = stringResource(R.string.settings_value_seconds, 5),
                maxLabel = stringResource(R.string.settings_value_seconds, 30),
                leadingIcon = Icons.Default.FastRewind
            )
        }

        SectionHeader(stringResource(R.string.settings_section_swipe))
        SettingsCard {
            SettingsToggle(
                title = stringResource(R.string.settings_swipe_volume),
                description = stringResource(R.string.settings_swipe_volume_desc),
                checked = swipeVolume,
                onCheckedChange = { viewModel.setSwipeVolume(it) }
            )
            SettingsToggle(
                title = stringResource(R.string.settings_swipe_brightness),
                description = stringResource(R.string.settings_swipe_brightness_desc),
                checked = swipeBrightness,
                onCheckedChange = { viewModel.setSwipeBrightness(it) }
            )
            SettingsToggle(
                title = stringResource(R.string.settings_swipe_swap),
                description = stringResource(R.string.settings_swipe_swap_desc),
                checked = swipeSwap,
                onCheckedChange = { viewModel.setSwipeSwap(it) }
            )
        }

        // Buffering closes the page — it is the most advanced fine-tuning.
        BufferSettingsSections(viewModel = viewModel)
    }
}
