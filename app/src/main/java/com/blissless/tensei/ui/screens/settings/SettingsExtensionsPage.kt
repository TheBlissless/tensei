package com.blissless.tensei.ui.screens.settings

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.blissless.tensei.R
import com.blissless.tensei.extensions.manga.MangaExtensionManager
import com.blissless.tensei.ui.screens.extensions.ExtensionsScreen
import com.blissless.tensei.util.toast
import com.blissless.tensei.viewmodel.ExtensionsViewModel
import com.blissless.tensei.viewmodel.MainViewModel

// Extensions settings entry (opens the extension browser).



// â”€â”€â”€ Extensions â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
internal fun ExtensionsSettingsPage(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val extViewModel: ExtensionsViewModel = viewModel()
    var selectedRepoUrl by remember { mutableStateOf<String?>(null) }
    var showRemoveRepoDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val mangaManager = remember { MangaExtensionManager.get(context) }
    val uiState by extViewModel.uiState.collectAsState()

    val syncNow = {
        extViewModel.checkForUpdatesNow()
        mangaManager.refresh()
        mangaManager.fetchAvailable()
    }

    // Single header for the whole page: one back button that goes one screen
    // back (repo browser -> repo list -> settings root). When a repo is open,
    // the bar also carries the repo's copy / remove / sync actions instead of
    // the browser screen stacking a second header of its own.
    SettingsPageScaffold(
        title = stringResource(R.string.settings_group_extensions),
        onBack = { if (selectedRepoUrl != null) selectedRepoUrl = null else onBack() },
        scrollable = false,
        edgeToEdge = true,
        actions = {
            if (selectedRepoUrl == null) {
                IconButton(onClick = syncNow) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.settings_refresh))
                }
            } else {
                val url = selectedRepoUrl!!
                IconButton(
                    onClick = {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText(context.getString(R.string.extensions_repo_url), url)
                        )
                        context.toast(context.getString(R.string.extensions_url_copied))
                    }
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.extensions_copy_url))
                }
                IconButton(onClick = { showRemoveRepoDialog = true }) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.extensions_remove_repo))
                }
                IconButton(onClick = syncNow) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.settings_refresh))
                }
            }
        }
    ) {
        ExtensionsScreen(
            viewModel = extViewModel,
            selectedRepoUrl = selectedRepoUrl,
            onSelectRepo = { selectedRepoUrl = it }
        )
    }

    if (showRemoveRepoDialog && selectedRepoUrl != null) {
        val url = selectedRepoUrl!!
        val repoName = uiState.repos.firstOrNull { it.url == url }?.repo?.name ?: url
        AlertDialog(
            onDismissRequest = { showRemoveRepoDialog = false },
            title = { Text(stringResource(R.string.extensions_remove_repo_dialog_title)) },
            text = {
                Text(stringResource(R.string.extensions_remove_repo_browser_msg, repoName))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRemoveRepoDialog = false
                        if (uiState.repos.any { it.url == url }) {
                            extViewModel.removeRepo(url)
                        } else {
                            mangaManager.removeRepo(url)
                        }
                        selectedRepoUrl = null
                    }
                ) {
                    Text(stringResource(R.string.extensions_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveRepoDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}
