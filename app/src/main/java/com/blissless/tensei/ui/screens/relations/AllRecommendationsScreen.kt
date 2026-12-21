package com.blissless.tensei.ui.screens.relations

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.blissless.tensei.R
import com.blissless.tensei.data.models.AnimeRelation
import com.blissless.tensei.ui.components.RelatedMediaCard
import com.blissless.tensei.ui.components.TenseiTopBar
import com.blissless.tensei.ui.components.asRelatedMedia
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.fetchAnimeRecommendations
import kotlinx.coroutines.delay

@Composable
fun AllRecommendationsScreen(
    animeId: Int,
    animeTitle: String,
    animeTitleEnglish: String? = null,
    preferEnglishTitles: Boolean = true,
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onNavigateBack: () -> Unit = onDismiss,
    onRecommendationClick: (AnimeRelation) -> Unit
) {
    var recommendations by remember { mutableStateOf<List<AnimeRelation>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    val navigationBarsPadding = WindowInsets.navigationBars.asPaddingValues()
    val displayTitle = if (preferEnglishTitles && !animeTitleEnglish.isNullOrBlank()) animeTitleEnglish else animeTitle

    LaunchedEffect(animeId) {
        isLoading = true
        recommendations = try {
            viewModel.fetchAnimeRecommendations(animeId) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        isLoading = false
    }

    // Auto-recovery: while the list is MAL-fallback data (AniList down), re-check AniList
    // every 60s (force = bypass the stored cache). When AniList answers, the fresh list
    // replaces the MAL one and the source flips back to "anilist".
    val animeDetailSource by viewModel.animeDetailSource.collectAsState()
    LaunchedEffect(animeId, animeDetailSource) {
        while (animeDetailSource == "mal") {
            delay(30_000)
            isLoading = true
            recommendations = try {
                viewModel.fetchAnimeRecommendations(animeId, force = true) ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
            isLoading = false
        }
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
                // hairline) instead of the old floating black back button.
                TenseiTopBar(
                    title = stringResource(R.string.lists_recommendations),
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
                } else if (recommendations.isEmpty()) {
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
                                    Icons.Default.ThumbUp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(Spacing.md))
                            Text(
                                text = stringResource(R.string.lists_no_recommendations_found),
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
                        items(recommendations) { rec ->
                            RelatedMediaCard(
                                media = rec.asRelatedMedia(),
                                preferEnglishTitle = preferEnglishTitles,
                                placeholderColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                onClick = { onRecommendationClick(rec) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}
