package com.blissless.tensei.ui.screens.settings

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.highlightAccentColor
import com.blissless.tensei.util.toast
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.clearNonEssentialCaches
import com.blissless.tensei.viewmodel.getVideoCacheSize
import kotlinx.coroutines.launch

// Cache settings: sizes and clearing of the various caches.



// â”€â”€â”€ Cache Management â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Composable
internal fun CacheSettingsPage(
    viewModel: MainViewModel,
    context: Context,
    onBack: () -> Unit
) {
    var videoCacheSize by remember { mutableLongStateOf(0L) }
    var showClearCacheConfirmation by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // The size is computed on a background thread; the row shows it when it is ready.
    LaunchedEffect(Unit) {
        videoCacheSize = viewModel.getVideoCacheSize(context)
    }

    SettingsPageScaffold(title = stringResource(R.string.settings_group_cache), onBack = onBack) {
        SectionHeader(stringResource(R.string.settings_section_storage))
        SettingsCard {
            CacheRow(
                icon = Icons.Default.PlayArrow,
                title = stringResource(R.string.settings_video_cache),
                size = formatFileSize(videoCacheSize),
                onClear = { showClearCacheConfirmation = "video" }
            )
        }
    }

    if (showClearCacheConfirmation != null) {
        val isVideo = showClearCacheConfirmation == "video"
        if (isVideo) {
            AlertDialog(
                onDismissRequest = { showClearCacheConfirmation = null },
                title = { Text(stringResource(R.string.settings_clear_video_cache)) },
                text = {
                    Text(stringResource(R.string.settings_clear_video_cache_msg))
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showClearCacheConfirmation = null
                            scope.launch {
                                viewModel.clearNonEssentialCaches(context)
                                videoCacheSize = 0L
                                context.toast(context.getString(R.string.settings_cache_cleared))
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) { Text(stringResource(R.string.common_clear)) }
                },
                dismissButton = { TextButton(onClick = { showClearCacheConfirmation = null }) { Text(stringResource(R.string.common_cancel)) } }
            )
        }
    }
}


@Composable
private fun CacheRow(
    icon: ImageVector,
    title: String,
    size: String,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val cacheAccent = highlightAccentColor()
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(Radius.controlShape)
                .background(cacheAccent.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = cacheAccent, modifier = Modifier.size(22.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(size, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
        }
        Button(
            onClick = onClear,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                contentColor = MaterialTheme.colorScheme.error
            ),
            shape = Radius.controlShape
        ) { Text(stringResource(R.string.common_clear)) }
    }
}
