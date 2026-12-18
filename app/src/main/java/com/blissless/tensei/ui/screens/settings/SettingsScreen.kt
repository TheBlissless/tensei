package com.blissless.tensei.ui.screens.settings

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.blissless.tensei.R
import com.blissless.tensei.viewmodel.MainViewModel

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    autoSkipOpening: Boolean = false,
    autoSkipEnding: Boolean = false,
    autoPlayNextEpisode: Boolean = true,
    preferredCategory: String = "sub",
    initialGroup: String? = null,
    onBack: () -> Unit = {}
) {
    var selectedGroup by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(initialGroup) {
        if (initialGroup != null) {
            selectedGroup = initialGroup
        }
    }

    LaunchedEffect(selectedGroup) {
        viewModel.setHideNavbar(selectedGroup != null)
    }

    val appIcon by viewModel.appIcon.collectAsState()

    val groups = listOf(
        SettingsGroup("appearance", stringResource(R.string.settings_group_appearance), stringResource(R.string.settings_group_appearance_desc), Icons.Default.Palette),
        SettingsGroup("account", stringResource(R.string.settings_group_account), stringResource(R.string.settings_group_account_desc), Icons.Default.Person),
        SettingsGroup("general", stringResource(R.string.settings_group_general), stringResource(R.string.settings_group_general_desc), Icons.Default.Settings),
        // Stream settings were merged into the player group: method, extensions,
        // audio and buffering now lead the player page, followed by playback.
        SettingsGroup("player", stringResource(R.string.settings_group_player), stringResource(R.string.settings_group_player_desc), Icons.Default.PlayArrow),
        SettingsGroup("reader", stringResource(R.string.settings_group_reader), stringResource(R.string.settings_group_reader_desc), Icons.Default.Bookmark),
        SettingsGroup("extensions", stringResource(R.string.settings_group_extensions), stringResource(R.string.settings_group_extensions_desc), Icons.Default.Extension),
        SettingsGroup("cache", stringResource(R.string.settings_group_cache), stringResource(R.string.settings_group_cache_desc), Icons.Default.Storage),
        SettingsGroup("about", stringResource(R.string.settings_group_about), stringResource(R.string.settings_group_about_desc), Icons.Default.Info)
    )

    AnimatedContent(
        targetState = selectedGroup,
        transitionSpec = {
            if (targetState == null) {
                (fadeIn(animationSpec = tween(220)) + slideInHorizontally(animationSpec = tween(220)) { -it / 8 })
                    .togetherWith(fadeOut(animationSpec = tween(220)) + slideOutHorizontally(animationSpec = tween(220)) { it / 8 })
            } else {
                (fadeIn(animationSpec = tween(220)) + slideInHorizontally(animationSpec = tween(220)))
                    .togetherWith(fadeOut(animationSpec = tween(220)) + slideOutHorizontally(animationSpec = tween(220)))
            }
        },
        label = "settingsNavigation"
    ) { targetGroup ->
        if (targetGroup == null) {
            SettingsLandingPage(
                groups = groups,
                appIcon = appIcon,
                onBack = onBack,
                onGroupClick = { selectedGroup = it }
            )
        } else {
            BackHandler { selectedGroup = null }
            when (targetGroup) {
                "appearance" -> AppearanceSettingsPage(viewModel = viewModel, onBack = { selectedGroup = null })
                "account" -> AccountSettingsPage(viewModel = viewModel, onBack = { selectedGroup = null })
                "general" -> GeneralSettingsPage(viewModel = viewModel, onBack = { selectedGroup = null })
                "player" -> PlayerSettingsPage(viewModel = viewModel,
                    preferredCategory = preferredCategory,
                    autoSkipOpening = autoSkipOpening, autoSkipEnding = autoSkipEnding, autoPlayNextEpisode = autoPlayNextEpisode,
                    onNavigateToExtensions = { selectedGroup = "extensions" }, onBack = { selectedGroup = null })
                "reader" -> ReaderSettingsPage(viewModel = viewModel, onBack = { selectedGroup = null })
                "extensions" -> ExtensionsSettingsPage(viewModel = viewModel, onBack = { selectedGroup = null })
                "cache" -> CacheSettingsPage(viewModel = viewModel, context = LocalContext.current, onBack = { selectedGroup = null })
                "about" -> AboutSettingsPage(viewModel = viewModel, onBack = { selectedGroup = null })
            }
        }
    }
}
