package com.blissless.tensei.ui.screens.settings

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import com.blissless.tensei.R
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.components.appIconDrawable
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.highlightAccentColor
import com.blissless.tensei.update.UpdateViewModel
import com.blissless.tensei.util.compareVersions
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.setAutoUpdateExtensions
import com.blissless.tensei.viewmodel.setCheckUpdatesOnStart

// About settings: version, update check/download, links.



// â”€â”€â”€ About â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
internal fun AboutSettingsPage(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val updateViewModel: UpdateViewModel = viewModel()
    val updateState by updateViewModel.uiState.collectAsState()
    val checkOnStart by viewModel.checkUpdatesOnStart.collectAsState()
    val appIcon by viewModel.appIcon.collectAsState()
    val packageInfo = remember {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0)
    }
    val currentVersion = packageInfo.versionName ?: ""

    SettingsPageScaffold(title = stringResource(R.string.settings_group_about), onBack = onBack) {
        SectionHeader(stringResource(R.string.settings_section_app))
        SettingsCard {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(Radius.cardShape)
                        .background(highlightAccentColor().copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    TenseiImage(
                        model = appIconDrawable(appIcon),
                        contentDescription = stringResource(R.string.settings_a11y_app),
                        modifier = Modifier.size(40.dp).clip(CircleShape)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tensei", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    @Suppress("DEPRECATION")
                    Text(
                        stringResource(R.string.settings_version, currentVersion, packageInfo.versionCode),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
        }

        SectionHeader(stringResource(R.string.settings_section_updates))
        SettingsCard {
            val release = updateState.release
            val isChecking = updateState.isChecking
            val isDownloading = updateState.isDownloading
            val error = updateState.error
            val statusText = when {
                isChecking -> stringResource(R.string.settings_update_checking)
                isDownloading -> stringResource(R.string.settings_update_downloading, (updateState.downloadProgress * 100).toInt())
                error != null -> error
                release != null -> {
                    val tag = release.tagName.removePrefix("v")
                    if (compareVersions(tag, currentVersion) > 0) stringResource(R.string.settings_update_available, tag)
                    else stringResource(R.string.settings_update_uptodate, currentVersion)
                }
                else -> stringResource(R.string.settings_update_tap)
            }
            val hasUpdate = release != null && compareVersions(
                release.tagName.removePrefix("v"), currentVersion
            ) > 0

            Spacer(modifier = Modifier.height(2.dp))
            val aboutAccent = highlightAccentColor()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(Radius.controlShape)
                        .background(aboutAccent.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = aboutAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_check_updates), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                }
                if (isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                        color = aboutAccent
                    )
                } else if (isDownloading) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LinearProgressIndicator(
                            progress = { updateState.downloadProgress },
                            modifier = Modifier.width(80.dp).height(4.dp),
                            color = aboutAccent,
                            trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            stringResource(R.string.settings_value_percent, (updateState.downloadProgress * 100).toInt()),
                            style = MaterialTheme.typography.labelSmall,
                            color = aboutAccent
                        )
                    }
                } else {
                    Button(
                        onClick = {
                            if (hasUpdate) updateViewModel.downloadUpdate()
                            else updateViewModel.checkForUpdates()
                        },
                        shape = Radius.controlShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = aboutAccent.copy(alpha = 0.14f),
                            contentColor = aboutAccent
                        )
                    ) {
                        Text(
                            if (hasUpdate) stringResource(R.string.settings_update_action) else stringResource(R.string.settings_check_action),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
        }

        SectionHeader(stringResource(R.string.settings_section_automation))
        SettingsCard {
            SettingsToggle(
                title = stringResource(R.string.settings_check_updates_start),
                description = stringResource(R.string.settings_check_updates_start_desc),
                checked = checkOnStart,
                onCheckedChange = { viewModel.setCheckUpdatesOnStart(it) }
            )
        }

        val autoUpdateExts by viewModel.autoUpdateExtensions.collectAsState()
        SettingsCard {
            SettingsToggle(
                title = stringResource(R.string.settings_auto_update_exts),
                description = stringResource(R.string.settings_auto_update_exts_desc),
                checked = autoUpdateExts,
                onCheckedChange = { viewModel.setAutoUpdateExtensions(it) }
            )
        }

        SectionHeader(stringResource(R.string.settings_section_links))
        SettingsCard {
            val githubUrl = com.blissless.tensei.network.Endpoints.GitHub.TENSEI_REPO
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, githubUrl.toUri())
                            context.startActivity(intent)
                        }
                    )
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val githubAccent = highlightAccentColor()
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(Radius.controlShape)
                        .background(githubAccent.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Code,
                        contentDescription = null,
                        tint = githubAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_github_repo), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(githubUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                }
                Text(
                    stringResource(R.string.settings_open),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = githubAccent
                )
            }
        }
    }
}
