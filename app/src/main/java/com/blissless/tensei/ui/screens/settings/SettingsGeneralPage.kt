package com.blissless.tensei.ui.screens.settings

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.util.AppLocale
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.setAppLanguage
import com.blissless.tensei.viewmodel.setMaxPerformance
import com.blissless.tensei.viewmodel.setPreferEnglishTitles
import com.blissless.tensei.viewmodel.setStartupScreen

// General settings.



// â”€â”€â”€ General â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
internal fun GeneralSettingsPage(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val startupScreenState by viewModel.startupScreen.collectAsState()
    val preferEnglishTitles by viewModel.preferEnglishTitles.collectAsState(initial = true)
    val appLanguage by viewModel.appLanguage.collectAsState()
    var showLanguagePicker by remember { mutableStateOf(false) }
    val context = LocalContext.current

    SettingsPageScaffold(title = stringResource(R.string.settings_group_general), onBack = onBack) {
        SectionHeader(stringResource(R.string.settings_language_header))
        Text(
            text = stringResource(R.string.settings_language_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 8.dp)
        )
        SettingsCard {
            ClickableSettingsRow(
                onClick = { showLanguagePicker = true },
                icon = Icons.Default.Language,
                title = stringResource(R.string.settings_language_title),
                subtitle = when (appLanguage) {
                    "en" -> stringResource(R.string.settings_language_en)
                    "de" -> stringResource(R.string.settings_language_de)
                    else -> stringResource(R.string.settings_language_system)
                }
            )
        }

        SectionHeader(stringResource(R.string.settings_section_launch))
        Text(
            text = stringResource(R.string.settings_launch_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 8.dp)
        )
        SettingsCard {
            SettingsRadioItem(
                selected = startupScreenState == 0,
                onClick = { viewModel.setStartupScreen(0) },
                icon = Icons.Default.CalendarMonth,
                title = stringResource(R.string.settings_startup_schedule),
                description = stringResource(R.string.settings_startup_schedule_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            SettingsRadioItem(
                selected = startupScreenState == 1,
                onClick = { viewModel.setStartupScreen(1) },
                icon = Icons.Default.SportsEsports,
                title = stringResource(R.string.settings_startup_games),
                description = stringResource(R.string.settings_startup_games_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            SettingsRadioItem(
                selected = startupScreenState == 2,
                onClick = { viewModel.setStartupScreen(2) },
                icon = Icons.Default.Home,
                title = stringResource(R.string.settings_startup_home),
                description = stringResource(R.string.settings_startup_home_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            SettingsRadioItem(
                selected = startupScreenState == 3,
                onClick = { viewModel.setStartupScreen(3) },
                icon = Icons.Default.Explore,
                title = stringResource(R.string.settings_startup_anime),
                description = stringResource(R.string.settings_startup_anime_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            SettingsRadioItem(
                selected = startupScreenState == 4,
                onClick = { viewModel.setStartupScreen(4) },
                icon = Icons.AutoMirrored.Filled.MenuBook,
                title = stringResource(R.string.settings_startup_manga),
                description = stringResource(R.string.settings_startup_manga_desc)
            )
        }
        SectionHeader(stringResource(R.string.settings_section_content))
        SettingsCard {
            SettingsToggle(
                title = stringResource(R.string.settings_english_titles),
                description = stringResource(R.string.settings_english_titles_desc),
                checked = preferEnglishTitles,
                onCheckedChange = { viewModel.setPreferEnglishTitles(it) }
            )
        }

        SectionHeader(stringResource(R.string.settings_section_performance))
        SettingsCard {
            val maxPerformanceState by viewModel.maxPerformance.collectAsState(initial = false)
            SettingsToggle(
                title = stringResource(R.string.settings_max_performance),
                description = stringResource(R.string.settings_max_performance_desc),
                checked = maxPerformanceState,
                onCheckedChange = { viewModel.setMaxPerformance(it) }
            )
        }
    }

    if (showLanguagePicker) {
        AlertDialog(
            onDismissRequest = { showLanguagePicker = false },
            title = { Text(stringResource(R.string.settings_language_title)) },
            text = {
                Column {
                    listOf(
                        AppLocale.SYSTEM to stringResource(R.string.settings_language_system),
                        "en" to "English",
                        "de" to "Deutsch"
                    ).forEach { (value, label) ->
                        val isSelected = value == appLanguage
                        TextButton(
                            onClick = {
                                viewModel.setAppLanguage(value)
                                AppLocale.onChange(context, value)
                                showLanguagePicker = false
                            },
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
                                    label,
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
            confirmButton = { TextButton(onClick = { showLanguagePicker = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}
