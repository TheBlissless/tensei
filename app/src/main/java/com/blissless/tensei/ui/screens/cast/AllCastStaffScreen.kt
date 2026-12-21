package com.blissless.tensei.ui.screens.cast

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.blissless.tensei.R
import com.blissless.tensei.data.models.CharacterData
import com.blissless.tensei.data.models.DetailedAnimeStaffEdge
import com.blissless.tensei.ui.components.StaffEdgeJobText
import com.blissless.tensei.ui.components.StaffJobLinesUnlimited
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.components.TenseiTopBar
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.TenseiType
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.fetchAllCharacters
import com.blissless.tensei.viewmodel.fetchAllStaff

@Composable
fun AllCastScreen(
    animeId: Int,
    animeTitle: String,
    animeTitleEnglish: String? = null,
    preferEnglishTitles: Boolean = true,
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onNavigateBack: () -> Unit = onDismiss,
    onCharacterClick: (Int) -> Unit
) {
    var characters by remember { mutableStateOf<List<CharacterData>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    val navigationBarsPadding = WindowInsets.navigationBars.asPaddingValues()
    val displayTitle = if (preferEnglishTitles && !animeTitleEnglish.isNullOrBlank()) animeTitleEnglish else animeTitle

    LaunchedEffect(animeId) {
        isLoading = true
        characters = try {
            viewModel.fetchAllCharacters(animeId) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        isLoading = false
    }

    Dialog(
        onDismissRequest = onNavigateBack,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Column(modifier = Modifier.fillMaxSize()) {
                // The app's standard top bar (back + title + anime subtitle +
                // hairline) instead of the old floating black back button over an
                // opaque background.
                TenseiTopBar(
                    title = stringResource(R.string.lists_cast),
                    subtitle = displayTitle,
                    leadingIcon = Icons.AutoMirrored.Rounded.ArrowBack,
                    // Same action as Android back (the dialog's onNavigateBack).
                    onLeadingClick = onNavigateBack,
                    containerColor = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    bottomDivider = true
                )

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else if (characters.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            // Tinted icon disc, the shared empty-state language.
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(Spacing.md))
                            Text(
                                text = stringResource(R.string.lists_no_characters_found),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(
                            start = Spacing.gutter, end = Spacing.gutter, top = Spacing.sm,
                            bottom = Spacing.lg + navigationBarsPadding.calculateBottomPadding()
                        ),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(characters) { character ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onCharacterClick(character.id) }
                            ) {
                                Surface(
                                    shape = Radius.posterShape,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(0.75f),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                ) {
                                    TenseiImage(
                                        model = character.image?.large,
                                        contentDescription = character.name?.full,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Spacer(modifier = Modifier.height(Spacing.xs))
                                Text(
                                    text = character.name?.full ?: "Unknown",
                                    style = TenseiType.cardTitle,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AllStaffScreen(
    animeId: Int,
    animeTitle: String,
    animeTitleEnglish: String? = null,
    preferEnglishTitles: Boolean = true,
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onNavigateBack: () -> Unit = onDismiss,
    onStaffClick: (Int) -> Unit
) {
var staff by remember { mutableStateOf<List<DetailedAnimeStaffEdge>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    val navigationBarsPadding = WindowInsets.navigationBars.asPaddingValues()
    val displayTitle = if (preferEnglishTitles && !animeTitleEnglish.isNullOrBlank()) animeTitleEnglish else animeTitle

    LaunchedEffect(animeId) {
        isLoading = true
        staff = try {
            // One edge per job, so a person credited several times on this anime appears
            // once per job, the same way the detail rail lists them.
            viewModel.fetchAllStaff(animeId) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        isLoading = false
    }

    Dialog(
        onDismissRequest = onNavigateBack,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Column(modifier = Modifier.fillMaxSize()) {
                // The app's standard top bar — see AllCastScreen.
                TenseiTopBar(
                    title = stringResource(R.string.lists_staff),
                    subtitle = displayTitle,
                    leadingIcon = Icons.AutoMirrored.Rounded.ArrowBack,
                    // Same action as Android back (the dialog's onNavigateBack).
                    onLeadingClick = onNavigateBack,
                    containerColor = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    bottomDivider = true
                )

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else if (staff.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Work,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(Spacing.md))
                            Text(
                                text = stringResource(R.string.lists_no_staff_found),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(
                            start = Spacing.gutter, end = Spacing.gutter, top = Spacing.sm,
                            bottom = Spacing.lg + navigationBarsPadding.calculateBottomPadding()
                        ),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(staff) { index, edge ->
                            val member = edge.node ?: return@itemsIndexed
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onStaffClick(member.id) }
                            ) {
                                Surface(
                                    shape = Radius.posterShape,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(0.75f),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                ) {
                                    TenseiImage(
                                        model = member.image?.large,
                                        contentDescription = member.name?.full,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Spacer(modifier = Modifier.height(Spacing.xs))
                                Text(
                                    text = member.name?.full ?: "Unknown",
                                    style = TenseiType.cardTitle,
                                    // Names were clipped to a single line, which cut most
                                    // full names off at the third column's width.
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                StaffEdgeJobText(
                                    role = edge.role,
                                    // The grid row sizes itself to the tallest cell, so
                                    // every job fits; two lines was still cutting roles.
                                    maxLines = StaffJobLinesUnlimited
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

