package com.blissless.tensei.ui.screens.settings

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.blissless.tensei.R
import com.blissless.tensei.viewmodel.ExtensionsViewModel
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.loadAvailableMagnetExtensions
import com.blissless.tensei.viewmodel.loadAvailableStreamExtensions
import com.blissless.tensei.viewmodel.setBufferAheadSeconds
import com.blissless.tensei.viewmodel.setBufferSizeMb
import com.blissless.tensei.viewmodel.setDefaultExtensionPackage
import com.blissless.tensei.viewmodel.setDefaultMagnetExtension
import com.blissless.tensei.viewmodel.setDefaultStreamExtension
import com.blissless.tensei.viewmodel.setDefaultSubtitleLang
import com.blissless.tensei.viewmodel.setPreferredCategory
import com.blissless.tensei.viewmodel.setShowBufferIndicator
import com.blissless.tensei.viewmodel.setStreamMethod
import kotlin.math.round

// Streaming settings: stream method, extension pickers, sub/dub,
// buffering and proxy configuration. Rendered as the first sections of
// the merged Player settings page (stream and player used to be
// separate groups before they were combined into one).



// ─── Stream Settings ───────────────────────────────────────────────────────

/**
 * The stream-related sections of the merged Player settings page: stream
 * method, extension pickers, sub/dub, and buffering.
 *
 * Emits SectionHeader/SettingsCard rows (plus its pickers as dialogs), so it
 * composes directly into the Player settings page's scaffold column.
 */
@Composable
internal fun StreamSettingsSections(
    viewModel: MainViewModel,
    preferredCategory: String,
    onNavigateToExtensions: () -> Unit
) {
    val defaultExtPackage by viewModel.defaultExtensionPackage.collectAsState()
    val defaultSubtitleLang by viewModel.defaultSubtitleLang.collectAsState()
    val streamMethod by viewModel.streamMethod.collectAsState()
    val extViewModel: ExtensionsViewModel = viewModel()
    val extUiState by extViewModel.uiState.collectAsState()
    val magnetExtensions by viewModel.availableMagnetExtensions.collectAsState()
    val streamExtensions by viewModel.availableStreamExtensions.collectAsState()
    val defaultMagnetExtension by viewModel.defaultMagnetExtension.collectAsState()
    val defaultStreamExtension by viewModel.defaultStreamExtension.collectAsState()
    var showExtPicker by remember { mutableStateOf(false) }
    var showSubtitleLangPicker by remember { mutableStateOf(false) }
    val subtitleLanguages = listOf("English", "Arabic", "French", "German", "Italian", "Portuguese", "Russian", "Spanish", "Japanese", "Chinese", "Korean")
    LaunchedEffect(Unit) {
        viewModel.loadAvailableMagnetExtensions()
        viewModel.loadAvailableStreamExtensions()
    }

    SectionHeader(stringResource(R.string.settings_section_stream_method))
    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsChoiceChip(label = "Tensei", isSelected = streamMethod == "magnet", onClick = { viewModel.setStreamMethod("magnet") })
            SettingsChoiceChip(label = stringResource(R.string.settings_stream_external), isSelected = streamMethod == "direct", onClick = { viewModel.setStreamMethod("direct") })
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(R.string.settings_stream_method_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }

    SectionHeader(stringResource(R.string.settings_section_extensions))
    SettingsCard {
        ClickableSettingsRow(
            onClick = {
                if (streamMethod == "direct") {
                    if (defaultExtPackage.isEmpty() && extUiState.extensions.isEmpty()) {
                        onNavigateToExtensions()
                    } else {
                        showExtPicker = true
                    }
                } else {
                    showExtPicker = true
                }
            },
            icon = Icons.Default.Extension,
            title = stringResource(R.string.settings_default_extension),
            subtitle = if (streamMethod == "direct") {
                if (defaultExtPackage.isNotEmpty())
                    extUiState.extensions.find { it.packageName == defaultExtPackage }?.name ?: defaultExtPackage
                else stringResource(R.string.common_none)
            } else {
                val streamName = defaultStreamExtension?.takeIf { it.isNotBlank() }?.let { auth -> streamExtensions.find { it.second == auth }?.first }
                if (streamName != null) streamName
                else {
                    val name = defaultMagnetExtension?.takeIf { it.isNotBlank() }?.let { auth -> magnetExtensions.find { it.second == auth }?.first }
                    name ?: defaultMagnetExtension?.takeIf { it.isNotBlank() } ?: stringResource(R.string.common_none)
                }
            }
        )
    }
    SettingsCard {
        ClickableSettingsRow(
            onClick = { showSubtitleLangPicker = true },
            icon = Icons.Default.Subtitles,
            title = stringResource(R.string.settings_default_subtitle_lang),
            subtitle = defaultSubtitleLang
        )
    }

    SectionHeader(stringResource(R.string.settings_section_audio))
    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsChoiceChip(label = "SUB", isSelected = preferredCategory == "sub", onClick = { viewModel.setPreferredCategory("sub") })
            SettingsChoiceChip(label = "DUB", isSelected = preferredCategory == "dub", onClick = { viewModel.setPreferredCategory("dub") })
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(R.string.settings_preferred_audio_category),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            stringResource(R.string.settings_preferred_audio_category_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }

    if (showExtPicker) {
        AlertDialog(
            onDismissRequest = { showExtPicker = false },
            title = { Text(stringResource(R.string.settings_default_extension)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (streamMethod == "direct") {
                        val standardExtensions = extUiState.extensions.filter {
                            !com.blissless.tensei.extensions.ExtensionDetector.isBlisslessStreamExtension(it.packageName) &&
                            !com.blissless.tensei.extensions.ExtensionDetector.isBlisslessTorrentExtension(it.packageName) &&
                            !com.blissless.tensei.extensions.ExtensionDetector.isBlisslessMangaExtension(it.packageName)
                        }
                        if (standardExtensions.isNotEmpty()) {
                            Text(
                                stringResource(R.string.settings_stream_external),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        standardExtensions.forEach { ext ->
                            val isSelected = ext.packageName == defaultExtPackage
                            TextButton(
                                // Keep the saved Tensei (stream/magnet) selection intact so
                                // switching between Tensei and external never deselects the
                                // other method's extension.
                                onClick = { viewModel.setDefaultExtensionPackage(ext.packageName); showExtPicker = false },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = null,
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = MaterialTheme.colorScheme.primary
                                        )
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            ext.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                        Text(
                                            ext.packageName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        if (streamExtensions.isNotEmpty()) {
                            Text(
                                stringResource(R.string.settings_stream_group),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        streamExtensions.forEach { (name, authority) ->
                            val isSelected = authority == defaultStreamExtension
                            TextButton(
                                // Only clear the torrent default (the other Tensei source
                                // slot); the external extension package stays saved so
                                // switching to external later keeps its selection.
                                onClick = { viewModel.setDefaultStreamExtension(authority); viewModel.setDefaultMagnetExtension(""); showExtPicker = false },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = null,
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = MaterialTheme.colorScheme.primary
                                        )
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                        Text(
                                            authority,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }
                                }
                            }
                        }
                        if (magnetExtensions.isNotEmpty()) {
                            if (streamExtensions.isNotEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            }
                            Text(
                                stringResource(R.string.settings_stream_torrent),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        magnetExtensions.forEach { (name, authority) ->
                            val isSelected = authority == defaultMagnetExtension
                            TextButton(
                                // Only clear the stream default (the other Tensei source
                                // slot); the external extension package stays saved so
                                // switching to external later keeps its selection.
                                onClick = { viewModel.setDefaultMagnetExtension(authority); viewModel.setDefaultStreamExtension(null); showExtPicker = false },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = null,
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = MaterialTheme.colorScheme.primary
                                        )
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                        Text(
                                            authority,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showExtPicker = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }

    if (showSubtitleLangPicker) {
        AlertDialog(
            onDismissRequest = { showSubtitleLangPicker = false },
            title = { Text(stringResource(R.string.settings_default_subtitle_lang)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    subtitleLanguages.forEach { lang ->
                        val isSelected = lang == defaultSubtitleLang
                        TextButton(
                            onClick = { viewModel.setDefaultSubtitleLang(lang); showSubtitleLangPicker = false },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                                Text(
                                    lang,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isSelected) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSubtitleLangPicker = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

// ─── Buffer Settings ────────────────────────────────────────────────────────

/**
 * The buffering sections of the merged Player settings page: buffer-ahead,
 * buffer size and the buffer indicator. Rendered at the very bottom of the
 * player page, below the playback sections.
 */
@Composable
internal fun BufferSettingsSections(viewModel: MainViewModel) {
    val bufferAheadSeconds by viewModel.bufferAheadSeconds.collectAsState(initial = 30)
    val bufferSizeMb by viewModel.bufferSizeMb.collectAsState(initial = 100)
    val showBufferIndicator by viewModel.showBufferIndicator.collectAsState(initial = true)

    SectionHeader(stringResource(R.string.settings_section_buffer))
    SettingsCard {
        SettingsSliderRow(
            title = stringResource(R.string.settings_buffer_ahead),
            description = stringResource(R.string.settings_buffer_ahead_desc),
            value = bufferAheadSeconds.toFloat(),
            valueRange = 0f..300f,
            valueLabel = stringResource(R.string.settings_value_seconds, bufferAheadSeconds),
            onValueChange = { viewModel.setBufferAheadSeconds((round(it / 10f) * 10f).toInt()) },
            minLabel = stringResource(R.string.settings_value_seconds, 0),
            maxLabel = stringResource(R.string.settings_value_seconds, 300),
            leadingIcon = Icons.Default.PlayArrow
        )
    }
    SettingsCard {
        SettingsSliderRow(
            title = stringResource(R.string.settings_buffer_size),
            description = stringResource(R.string.settings_buffer_size_desc),
            value = bufferSizeMb.toFloat(),
            valueRange = 50f..500f,
            valueLabel = stringResource(R.string.settings_value_mb, bufferSizeMb),
            onValueChange = { viewModel.setBufferSizeMb((round(it / 25f) * 25f).toInt()) },
            minLabel = stringResource(R.string.settings_value_mb, 50),
            maxLabel = stringResource(R.string.settings_value_mb, 500),
            leadingIcon = Icons.Default.Memory
        )
    }
    SettingsCard {
        SettingsToggle(
            title = stringResource(R.string.settings_buffer_indicator),
            description = stringResource(R.string.settings_buffer_indicator_desc),
            checked = showBufferIndicator,
            onCheckedChange = { viewModel.setShowBufferIndicator(it) }
        )
    }
}
