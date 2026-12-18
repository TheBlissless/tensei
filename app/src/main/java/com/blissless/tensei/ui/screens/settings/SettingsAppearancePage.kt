package com.blissless.tensei.ui.screens.settings

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.ui.theme.ColorMode
import com.blissless.tensei.ui.theme.ThemeMode
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.setAlwaysShowAllEpisodes
import com.blissless.tensei.viewmodel.setAppIcon
import com.blissless.tensei.viewmodel.setColorMode
import com.blissless.tensei.viewmodel.setHideEpisodeDescription
import com.blissless.tensei.viewmodel.setShowMangaStatusColors
import com.blissless.tensei.viewmodel.setShowStatusColors
import com.blissless.tensei.viewmodel.setThemeMode

// Appearance settings: theme, OLED, app icon, status colors, titles.



// â”€â”€â”€ Appearance â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
internal fun AppearanceSettingsPage(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val showStatusColorsState by viewModel.showStatusColors.collectAsState(initial = true)
    val showMangaStatusColors by viewModel.showMangaStatusColors.collectAsState(initial = true)

    SettingsPageScaffold(title = stringResource(R.string.settings_group_appearance), onBack = onBack) {
        val currentThemeMode by viewModel.themeMode.collectAsState()
        val colorModeValue by viewModel.colorMode.collectAsState()
        val currentColorMode = remember(colorModeValue) { ColorMode.fromValue(colorModeValue) }

        SectionHeader(stringResource(R.string.settings_section_theme_mode))
        SettingsCard {
            SettingsRadioItem(
                selected = currentThemeMode == ThemeMode.SYSTEM.value,
                onClick = { viewModel.setThemeMode(ThemeMode.SYSTEM.value) },
                icon = Icons.Default.Settings,
                title = stringResource(R.string.settings_theme_system),
                description = stringResource(R.string.settings_theme_system_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            SettingsRadioItem(
                selected = currentThemeMode == ThemeMode.LIGHT.value,
                onClick = { viewModel.setThemeMode(ThemeMode.LIGHT.value) },
                icon = Icons.Default.LightMode,
                title = stringResource(R.string.settings_theme_light),
                description = stringResource(R.string.settings_theme_light_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            SettingsRadioItem(
                selected = currentThemeMode == ThemeMode.DARK.value,
                onClick = { viewModel.setThemeMode(ThemeMode.DARK.value) },
                icon = Icons.Default.DarkMode,
                title = stringResource(R.string.settings_theme_dark),
                description = stringResource(R.string.settings_theme_dark_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            SettingsRadioItem(
                selected = currentThemeMode == ThemeMode.OLED.value,
                onClick = { viewModel.setThemeMode(ThemeMode.OLED.value) },
                icon = Icons.Default.Storage,
                title = stringResource(R.string.settings_theme_oled),
                description = stringResource(R.string.settings_theme_oled_desc)
            )
        }

        SectionHeader(stringResource(R.string.settings_section_color_mode))
        SettingsCard {
            SettingsRadioItem(
                selected = currentColorMode == ColorMode.MATERIAL,
                onClick = { viewModel.setColorMode(ColorMode.MATERIAL.value) },
                icon = Icons.Default.Palette,
                title = stringResource(R.string.settings_color_material),
                description = stringResource(R.string.settings_color_material_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            SettingsRadioItem(
                selected = currentColorMode == ColorMode.SEMI_MONOCHROME,
                onClick = { viewModel.setColorMode(ColorMode.SEMI_MONOCHROME.value) },
                icon = Icons.Default.Contrast,
                title = stringResource(R.string.settings_color_semi_mono),
                description = stringResource(R.string.settings_color_semi_mono_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            SettingsRadioItem(
                selected = currentColorMode == ColorMode.MONOCHROME,
                onClick = { viewModel.setColorMode(ColorMode.MONOCHROME.value) },
                icon = Icons.Default.InvertColors,
                title = stringResource(R.string.settings_color_mono),
                description = stringResource(R.string.settings_color_mono_desc)
            )
        }

        val hideEpisodeDescription by viewModel.hideEpisodeDescription.collectAsState(initial = true)
        val alwaysShowAllEpisodes by viewModel.alwaysShowAllEpisodes.collectAsState(initial = false)

        SectionHeader(stringResource(R.string.settings_section_episodes))
        SettingsCard {
            SettingsToggle(
                title = stringResource(R.string.settings_hide_episode_desc),
                description = stringResource(R.string.settings_hide_episode_desc_detail),
                checked = hideEpisodeDescription,
                onCheckedChange = { viewModel.setHideEpisodeDescription(it) }
            )
            SettingsToggle(
                title = stringResource(R.string.settings_always_show_all_episodes_title),
                description = stringResource(R.string.settings_always_show_all_episodes_desc),
                checked = alwaysShowAllEpisodes,
                onCheckedChange = { viewModel.setAlwaysShowAllEpisodes(it) }
            )
        }

        val appIcon by viewModel.appIcon.collectAsState()

        SectionHeader(stringResource(R.string.settings_section_app_icon))
        SettingsCard {
            AppIconRadioItem(
                selected = appIcon == "default",
                onClick = { viewModel.setAppIcon("default") },
                previewRes = R.drawable.ic_icon_default,
                title = stringResource(R.string.settings_icon_default),
                description = stringResource(R.string.settings_icon_default_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            AppIconRadioItem(
                selected = appIcon == "wob",
                onClick = { viewModel.setAppIcon("wob") },
                previewRes = R.drawable.ic_icon_wob,
                title = stringResource(R.string.settings_icon_wob),
                description = stringResource(R.string.settings_icon_wob_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            AppIconRadioItem(
                selected = appIcon == "bow",
                onClick = { viewModel.setAppIcon("bow") },
                previewRes = R.drawable.ic_icon_bow,
                title = stringResource(R.string.settings_icon_bow),
                description = stringResource(R.string.settings_icon_bow_desc)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f),
                thickness = 0.5.dp
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    stringResource(R.string.settings_icon_restart_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }

        SectionHeader(stringResource(R.string.settings_section_display))
        SettingsCard {
            SettingsToggle(
                title = stringResource(R.string.settings_display_anime_status_colors),
                description = stringResource(R.string.settings_display_anime_status_colors_desc),
                checked = showStatusColorsState,
                onCheckedChange = { viewModel.setShowStatusColors(it) }
            )
            SettingsToggle(
                title = stringResource(R.string.settings_display_manga_status_colors),
                description = stringResource(R.string.settings_display_manga_status_colors_desc),
                checked = showMangaStatusColors,
                onCheckedChange = { viewModel.setShowMangaStatusColors(it) }
            )
        }
    }
}
