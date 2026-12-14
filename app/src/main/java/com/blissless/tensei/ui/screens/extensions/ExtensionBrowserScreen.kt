package com.blissless.tensei.ui.screens.extensions

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.blissless.tensei.R
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.highlightAccentColor
import com.blissless.tensei.util.toast
import com.blissless.tensei.extensions.repo.ExtensionType
import com.blissless.tensei.extensions.repo.RepoExtension
import com.blissless.tensei.extensions.repo.resolveIconUrl
import com.blissless.tensei.viewmodel.RepoState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionBrowserScreen(
    repoState: RepoState,
    installedPackages: Set<String>,
    installedNames: Set<String> = emptySet(),
    updatablePackageNames: Set<String> = emptySet(),
    updatableNames: Set<String> = emptySet(),
    installedPackageVersions: Map<String, String> = emptyMap(),
    installedNameVersions: Map<String, String> = emptyMap(),
    onInstall: (RepoExtension) -> Unit,
    onBack: () -> Unit,
    onRemoveRepo: (String) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var showRemoveDialog by remember { mutableStateOf(false) }

    if (showRemoveDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveDialog = false },
            title = { Text(stringResource(R.string.extensions_remove_repo_dialog_title)) },
            text = {
                Text(stringResource(R.string.extensions_remove_repo_browser_msg, repoState.repo?.name ?: repoState.url))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRemoveDialog = false
                        onRemoveRepo(repoState.url)
                        onBack()
                    }
                ) {
                    Text(stringResource(R.string.extensions_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    val extensions = repoState.repo?.extensions ?: emptyList()
    val installedNamesLower = installedNames.map { it.lowercase() }.toSet()
    val updatableNamesLower = updatableNames.map { it.lowercase() }.toSet()
    val filteredExtensions = if (searchQuery.isBlank()) {
        extensions
    } else {
        extensions.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
        }
    }

    Scaffold(
        topBar = {
            // Slim bar: navigation + actions only. The repo identity lives in the
            // glass hero card below, so the title slot stays empty.
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    val ctx = LocalContext.current
                    IconButton(
                        onClick = {
                            val clipboard =
                                ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText(ctx.getString(R.string.extensions_repo_url), repoState.url)
                            )
                            ctx.toast(ctx.getString(R.string.extensions_url_copied))
                        }
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.extensions_copy_url))
                    }
                    IconButton(onClick = { showRemoveDialog = true }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.extensions_remove_repo))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            // Repo hero header — the repository's identity card: icon tile, name,
            // description and a tonal availability chip, on the shared glass
            // recipe. The host is shown as quiet meta text so long repo URLs
            // can't push the layout around.
            val heroAccent = highlightAccentColor()
            val repoName = repoState.repo?.name ?: repoState.url
            val repoDescription = repoState.repo?.description
            val repoHost = remember(repoState.url) {
                Uri.parse(repoState.url).host?.takeIf { it.isNotBlank() } ?: repoState.url
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = Radius.cardShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(Radius.controlShape)
                                .background(heroAccent.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = heroAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(
                                text = repoName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!repoDescription.isNullOrBlank()) {
                                Text(
                                    text = repoDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (repoHost.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = repoHost,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = Radius.chipShape,
                        color = heroAccent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, heroAccent.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = stringResource(R.string.extensions_available_count, extensions.size),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = heroAccent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.extensions_filter)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                singleLine = true,
                shape = Radius.controlShape,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    focusedBorderColor = highlightAccentColor().copy(alpha = 0.55f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                ),
                leadingIcon = {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = stringResource(R.string.extensions_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.extensions_clear))
                        }
                    }
                }
            )

            if (repoState.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            repoState.error?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
            }

            if (filteredExtensions.isEmpty() && !repoState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Text(
                            text = if (searchQuery.isNotBlank()) stringResource(R.string.extensions_no_matching)
                            else stringResource(R.string.extensions_no_extensions_available),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            } else {
                // Each listing rides in its own glass card (the shared schedule
                // recipe) instead of a bare row with hairline dividers.
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredExtensions.size) { index ->
                        val ext = filteredExtensions[index]
                        ExtensionBrowserItem(
                            repoExtension = ext,
                            repoUrl = repoState.url,
                            isInstalled = ext.packageName in installedPackages || ext.name.lowercase() in installedNamesLower,
                            hasUpdate = ext.packageName in updatablePackageNames || ext.name.lowercase() in updatableNamesLower,
                            installedVersion = installedPackageVersions[ext.packageName]
                                ?: installedNameVersions[ext.name.lowercase()],
                            onInstall = { onInstall(ext) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtensionBrowserItem(
    repoExtension: RepoExtension,
    repoUrl: String,
    isInstalled: Boolean,
    hasUpdate: Boolean = false,
    installedVersion: String? = null,
    onInstall: () -> Unit
) {
    val accent = highlightAccentColor()
    val iconUrl = remember(repoUrl, repoExtension) {
        if (repoExtension.icon.isNotBlank()) {
            resolveIconUrl(repoUrl, repoExtension.icon)
        } else {
            resolveIconUrl(repoUrl, "${repoExtension.packageName}.png")
        }
    }

    // Glass listing card: translucent surface + hairline rim, the shared recipe.
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = Radius.cardShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(Radius.controlShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = repoExtension.name.take(1).uppercase(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                if (iconUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(iconUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = repoExtension.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = repoExtension.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    if (repoExtension.type != ExtensionType.UNKNOWN) {
                        val typeColor = when (repoExtension.type) {
                            ExtensionType.STREAM -> MaterialTheme.colorScheme.tertiary
                            ExtensionType.TORRENT -> MaterialTheme.colorScheme.secondary
                            ExtensionType.MANGA, ExtensionType.ANIME -> accent
                            ExtensionType.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            color = typeColor.copy(alpha = 0.12f),
                            shape = Radius.chipShape
                        ) {
                            Text(
                                text = when (repoExtension.type) {
                                    ExtensionType.STREAM -> stringResource(R.string.settings_stream_group)
                                    ExtensionType.TORRENT -> stringResource(R.string.settings_stream_torrent)
                                    else -> repoExtension.type.label
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = typeColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (repoExtension.lang.isNotBlank() && repoExtension.lang != "en") {
                        Text(
                            text = repoExtension.lang.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = accent.copy(alpha = 0.7f)
                        )
                    }
                    if (repoExtension.nsfw) {
                        Surface(
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                            shape = Radius.chipShape
                        ) {
                            Text(
                                text = "NSFW",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (repoExtension.sources.isNotEmpty()) {
                        Text(
                            text = if (repoExtension.sources.size == 1) {
                                stringResource(R.string.extensions_source_count_one)
                            } else {
                                stringResource(R.string.extensions_source_count_many, repoExtension.sources.size)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                }
                if (repoExtension.version.isNotBlank() || repoExtension.code > 0L) {
                    Text(
                        text = buildString {
                            if (repoExtension.version.isNotBlank()) append("v${repoExtension.version}")
                            if (repoExtension.version.isNotBlank() && repoExtension.code > 0L) append(" ")
                            if (repoExtension.code > 0L) append("(${repoExtension.code})")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (installedVersion != null) {
                    Text(
                        text = stringResource(R.string.extensions_installed_version, installedVersion),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent.copy(alpha = 0.8f)
                    )
                }
            }

            if (hasUpdate) {
                FilledTonalButton(
                    onClick = onInstall,
                    shape = Radius.chipShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = accent.copy(alpha = 0.14f),
                        contentColor = accent
                    )
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.extensions_update), style = MaterialTheme.typography.labelMedium)
                }
            } else if (isInstalled) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = accent.copy(alpha = 0.5f)
                    )
                    Text(
                        text = stringResource(R.string.extensions_installed),
                        style = MaterialTheme.typography.labelMedium,
                        color = accent.copy(alpha = 0.7f)
                    )
                }
            } else {
                FilledTonalButton(
                    onClick = onInstall,
                    shape = Radius.chipShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = accent.copy(alpha = 0.14f),
                        contentColor = accent
                    )
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.extensions_install), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
