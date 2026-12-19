package com.blissless.tensei.ui.screens.settings

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.blissless.tensei.R
import com.blissless.tensei.data.prefs.UserPreferences
import com.blissless.tensei.mal.LoginProvider
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.highlightAccentColor
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.crossProviderReviewLoading
import com.blissless.tensei.viewmodel.loginWithAniList
import com.blissless.tensei.viewmodel.loginWithMal
import com.blissless.tensei.viewmodel.logoutProvider
import com.blissless.tensei.viewmodel.setAutoCrossSync
import com.blissless.tensei.viewmodel.setAutoCrossSyncDirection
import com.blissless.tensei.viewmodel.setDiscordHideButtons
import com.blissless.tensei.viewmodel.setDiscordHideSmallImage
import com.blissless.tensei.viewmodel.setDiscordRichPresence
import com.blissless.tensei.viewmodel.setHideContinueAfterSync
import com.blissless.tensei.viewmodel.setMangaSyncThreshold
import com.blissless.tensei.viewmodel.setTrackingPercentage
import com.blissless.tensei.viewmodel.showCrossProviderCopyDialog
import kotlin.math.round

// Account settings: AniList / MAL login cards, logout, sync threshold.





// â”€â”€â”€ Account â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
internal fun AccountSettingsPage(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    var showAniListLogoutConfirmation by remember { mutableStateOf(false) }
    var showMalLogoutConfirmation by remember { mutableStateOf(false) }
    // Opened when the user enables automatic sync without having picked a direction yet —
    // the choice is mandatory, cancelling keeps automatic sync off.
    var showSyncDirectionDialog by remember { mutableStateOf(false) }
    val loginProvider by viewModel.loginProvider.collectAsState(initial = LoginProvider.NONE)
    val trackingPercentage by viewModel.trackingPercentage.collectAsState(initial = 85)
    val mangaSyncThreshold by viewModel.mangaSyncThreshold.collectAsState()
    val hideContinueAfterSync by viewModel.hideContinueAfterSync.collectAsState(initial = false)
    val discordRichPresence by viewModel.discordRichPresence.collectAsState(initial = false)
    val discordHideSmallImage by viewModel.discordHideSmallImage.collectAsState(initial = false)
    val discordHideButtons by viewModel.discordHideButtons.collectAsState(initial = false)
    val autoCrossSync by viewModel.autoCrossSync.collectAsState(initial = false)
    val autoCrossSyncDirection by viewModel.autoCrossSyncDirection.collectAsState(initial = null)
    // One tap only: computing the provider diff is slow and repeated taps spawned parallel runs.
    val crossProviderReviewLoading by viewModel.crossProviderReviewLoading.collectAsState(initial = false)

    val userName by viewModel.userName.collectAsState()
    val userAvatar by viewModel.userAvatar.collectAsState()
    val malUsername by viewModel.malUsernameFlow.collectAsState()
    val malAvatar by viewModel.malAvatar.collectAsState()

    SettingsPageScaffold(title = stringResource(R.string.settings_group_account), onBack = onBack) {
        val anilistLogged = loginProvider == LoginProvider.ANILIST || loginProvider == LoginProvider.BOTH
        val malLogged = loginProvider == LoginProvider.MAL || loginProvider == LoginProvider.BOTH

        if (anilistLogged) {
            SectionHeader("ANILIST")
            SettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (userAvatar != null) {
                        TenseiImage(
                            model = userAvatar,
                            contentDescription = stringResource(R.string.settings_x_cd_anilist_avatar),
                            modifier = Modifier.size(52.dp).clip(Radius.controlShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(52.dp).clip(Radius.controlShape).background(highlightAccentColor().copy(alpha = 0.10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = highlightAccentColor(), modifier = Modifier.size(26.dp))
                        }
                    }
                    Column {
                        Text(userName ?: stringResource(R.string.settings_logged_in), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(stringResource(R.string.settings_via_anilist), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { showAniListLogoutConfirmation = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    shape = Radius.controlShape
                ) {
                    Text(stringResource(R.string.settings_logout_anilist))
                }
            }

            // When only AniList is logged in, offer adding MAL so the user can reach BOTH.
            if (loginProvider == LoginProvider.ANILIST) {
                Spacer(modifier = Modifier.height(8.dp))
                MalLoginButton(viewModel)
            }
        }

        if (malLogged) {
            Spacer(modifier = Modifier.height(8.dp))
            SectionHeader("MYANIMELIST")
            SettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (malAvatar != null) {
                        TenseiImage(
                            model = malAvatar,
                            contentDescription = stringResource(R.string.settings_x_cd_mal_avatar),
                            modifier = Modifier.size(52.dp).clip(Radius.controlShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(52.dp).clip(Radius.controlShape).background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(26.dp))
                        }
                    }
                    Column {
                        Text(malUsername ?: stringResource(R.string.settings_logged_in), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(stringResource(R.string.settings_via_mal), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { showMalLogoutConfirmation = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    shape = Radius.controlShape
                ) {
                    Text(stringResource(R.string.settings_logout_mal))
                }
            }

            // When only MAL is logged in, offer adding AniList so the user can reach BOTH.
            if (loginProvider == LoginProvider.MAL) {
                Spacer(modifier = Modifier.height(8.dp))
                AniListLoginButton(viewModel)
            }
        }

        if (loginProvider == LoginProvider.NONE) {
            SectionHeader(stringResource(R.string.settings_section_sign_in))
            SettingsCard {
                Spacer(modifier = Modifier.height(4.dp))
                AniListLoginButton(viewModel)
                Spacer(modifier = Modifier.height(8.dp))
                MalLoginButton(viewModel)
                Spacer(modifier = Modifier.height(4.dp))
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        SectionHeader(stringResource(R.string.settings_section_tracking_sync))
        SettingsCard {
            SettingsSliderRow(
                title = stringResource(R.string.settings_tracking_episode),
                description = stringResource(R.string.settings_tracking_episode_desc),
                value = trackingPercentage.toFloat(),
                valueRange = 50f..100f,
                valueLabel = stringResource(R.string.settings_value_percent, trackingPercentage),
                onValueChange = { viewModel.setTrackingPercentage((round(it / 5f) * 5f).toInt()) },
                minLabel = stringResource(R.string.settings_value_percent, 50),
                maxLabel = stringResource(R.string.settings_value_percent, 100)
            )
        }
        SettingsCard {
            SettingsSliderRow(
                title = stringResource(R.string.settings_tracking_manga),
                description = stringResource(R.string.settings_tracking_manga_desc),
                value = mangaSyncThreshold.toFloat(),
                valueRange = 75f..100f,
                valueLabel = stringResource(R.string.settings_value_percent, mangaSyncThreshold),
                onValueChange = { viewModel.setMangaSyncThreshold(it.toInt()) },
                minLabel = stringResource(R.string.settings_value_percent, 75),
                maxLabel = stringResource(R.string.settings_value_percent, 100)
            )
        }

        // Once an episode/chapter has been auto-synced, the resume card has served its
        // purpose for some users. Off by default so the established behaviour (keep the
        // card until the media actually finishes) is unchanged unless opted into.
        SettingsCard {
            SettingsToggle(
                title = stringResource(R.string.settings_hide_continue_after_sync_title),
                description = stringResource(R.string.settings_hide_continue_after_sync_desc),
                checked = hideContinueAfterSync,
                onCheckedChange = { viewModel.setHideContinueAfterSync(it) }
            )
        }

        // Automatic cross-provider sync: runs the copy in the chosen direction at startup /
        // after login instead of showing the direction dialog. The direction is mandatory —
        // enabling it without one opens the picker below.
        SettingsCard {
            SettingsToggle(
                title = stringResource(R.string.settings_auto_sync_title),
                description = stringResource(R.string.settings_auto_sync_desc),
                checked = autoCrossSync,
                onCheckedChange = { enabled ->
                    if (enabled && autoCrossSyncDirection == null) {
                        showSyncDirectionDialog = true
                    } else {
                        viewModel.setAutoCrossSync(enabled)
                    }
                }
            )
        }
        if (autoCrossSync) {
            SettingsCard {
                SettingsRadioItem(
                    selected = autoCrossSyncDirection == UserPreferences.AUTO_SYNC_DIRECTION_ANI_TO_MAL,
                    onClick = { viewModel.setAutoCrossSyncDirection(UserPreferences.AUTO_SYNC_DIRECTION_ANI_TO_MAL) },
                    icon = Icons.Filled.Sync,
                    title = stringResource(R.string.settings_auto_sync_direction_ani_to_mal),
                    description = stringResource(R.string.settings_auto_sync_direction_ani_to_mal_desc)
                )
                SettingsRadioItem(
                    selected = autoCrossSyncDirection == UserPreferences.AUTO_SYNC_DIRECTION_MAL_TO_ANI,
                    onClick = { viewModel.setAutoCrossSyncDirection(UserPreferences.AUTO_SYNC_DIRECTION_MAL_TO_ANI) },
                    icon = Icons.Filled.Sync,
                    title = stringResource(R.string.settings_auto_sync_direction_mal_to_ani),
                    description = stringResource(R.string.settings_auto_sync_direction_mal_to_ani_desc)
                )
            }
        }

        // Manual override: always opens the direction dialog with the pending changes, even
        // when automatic sync is enabled or both sides are already in sync.
        SettingsCard {
            ClickableSettingsRow(
                onClick = { viewModel.showCrossProviderCopyDialog(markDoneOnDismiss = false, forceShow = true) },
                icon = Icons.Filled.Sync,
                title = stringResource(R.string.settings_show_sync_dialog_title),
                subtitle = stringResource(R.string.settings_show_sync_dialog_desc),
                enabled = !crossProviderReviewLoading
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        SectionHeader("DISCORD")
        SettingsCard {
            SettingsToggle(
                title = stringResource(R.string.settings_discord_title),
                description = stringResource(R.string.settings_discord_desc),
                checked = discordRichPresence,
                onCheckedChange = { viewModel.setDiscordRichPresence(it) }
            )
            SettingsToggle(
                title = stringResource(R.string.settings_discord_hide_small_title),
                description = stringResource(R.string.settings_discord_hide_small_desc),
                checked = discordHideSmallImage,
                onCheckedChange = { viewModel.setDiscordHideSmallImage(it) }
            )
            SettingsToggle(
                title = stringResource(R.string.settings_discord_hide_buttons_title),
                description = stringResource(R.string.settings_discord_hide_buttons_desc),
                checked = discordHideButtons,
                onCheckedChange = { viewModel.setDiscordHideButtons(it) }
            )
        }
    }

    if (showSyncDirectionDialog) {
        AlertDialog(
            onDismissRequest = { showSyncDirectionDialog = false },
            title = { Text(stringResource(R.string.settings_auto_sync_dialog_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.settings_auto_sync_dialog_message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsRadioItem(
                        selected = autoCrossSyncDirection == UserPreferences.AUTO_SYNC_DIRECTION_ANI_TO_MAL,
                        onClick = {
                            viewModel.setAutoCrossSyncDirection(UserPreferences.AUTO_SYNC_DIRECTION_ANI_TO_MAL)
                            viewModel.setAutoCrossSync(true)
                            showSyncDirectionDialog = false
                        },
                        icon = Icons.Filled.Sync,
                        title = stringResource(R.string.settings_auto_sync_direction_ani_to_mal),
                        description = stringResource(R.string.settings_auto_sync_direction_ani_to_mal_desc)
                    )
                    SettingsRadioItem(
                        selected = autoCrossSyncDirection == UserPreferences.AUTO_SYNC_DIRECTION_MAL_TO_ANI,
                        onClick = {
                            viewModel.setAutoCrossSyncDirection(UserPreferences.AUTO_SYNC_DIRECTION_MAL_TO_ANI)
                            viewModel.setAutoCrossSync(true)
                            showSyncDirectionDialog = false
                        },
                        icon = Icons.Filled.Sync,
                        title = stringResource(R.string.settings_auto_sync_direction_mal_to_ani),
                        description = stringResource(R.string.settings_auto_sync_direction_mal_to_ani_desc)
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSyncDirectionDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (showAniListLogoutConfirmation) {
        AlertDialog(
            onDismissRequest = { showAniListLogoutConfirmation = false },
            title = { Text(stringResource(R.string.settings_logout_anilist)) },
            text = { Text(stringResource(R.string.settings_logout_anilist_msg)) },
            confirmButton = {
                Button(
                    onClick = { viewModel.logoutProvider(LoginProvider.ANILIST); showAniListLogoutConfirmation = false },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.settings_logout)) }
            },
            dismissButton = {
                TextButton(onClick = { showAniListLogoutConfirmation = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    if (showMalLogoutConfirmation) {
        AlertDialog(
            onDismissRequest = { showMalLogoutConfirmation = false },
            title = { Text(stringResource(R.string.settings_logout_mal)) },
            text = { Text(stringResource(R.string.settings_logout_mal_msg)) },
            confirmButton = {
                Button(
                    onClick = { viewModel.logoutProvider(LoginProvider.MAL); showMalLogoutConfirmation = false },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.settings_logout)) }
            },
            dismissButton = {
                TextButton(onClick = { showMalLogoutConfirmation = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}


@Composable
private fun AniListLoginButton(viewModel: MainViewModel) {
    Button(
        onClick = { viewModel.loginWithAniList() },
        modifier = Modifier.fillMaxWidth(),
        shape = Radius.controlShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = highlightAccentColor()
        )
    ) {
        TenseiImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(com.blissless.tensei.network.Endpoints.AniList.FAVICON)
                .crossfade(true).build(),
            contentDescription = stringResource(R.string.settings_x_cd_anilist),
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(stringResource(R.string.settings_login_anilist))
    }
}


@Composable
private fun MalLoginButton(viewModel: MainViewModel) {
    Button(
        onClick = { viewModel.loginWithMal() },
        modifier = Modifier.fillMaxWidth(),
        shape = Radius.controlShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = highlightAccentColor().copy(alpha = 0.85f)
        )
    ) {
        TenseiImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(com.blissless.tensei.network.Endpoints.Mal.FAVICON)
                .crossfade(true).build(),
            contentDescription = stringResource(R.string.settings_x_cd_mal),
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(stringResource(R.string.settings_login_mal))
    }
}
