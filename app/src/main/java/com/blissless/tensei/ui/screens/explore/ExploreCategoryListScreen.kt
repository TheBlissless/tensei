package com.blissless.tensei.ui.screens.explore

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.blissless.tensei.R
import com.blissless.tensei.ui.components.BackButtonSize
import com.blissless.tensei.ui.components.BackButtonTopOffset
import com.blissless.tensei.ui.components.TenseiBackButton
import com.blissless.tensei.ui.components.backButtonPosition
import com.blissless.tensei.ui.components.rememberSwipeToClose
import com.blissless.tensei.ui.components.swipeToClose
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.ui.components.AnimeCardBounds
import com.blissless.tensei.ui.components.TenseiSearchField
import com.blissless.tensei.ui.components.rememberCinematicAnimation
import com.blissless.tensei.ui.screens.status.SortOption
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.TenseiType
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreCategoryListScreen(
    title: String,
    icon: ImageVector,
    animeList: List<ExploreAnime> = emptyList(),
    mangaList: List<MangaExploreMedia> = emptyList(),
    isManga: Boolean = false,
    animeStatusMap: Map<Int, String> = emptyMap(),
    showStatusColors: Boolean = true,
    preferEnglishTitles: Boolean = true,
    onAnimeClick: (ExploreAnime, AnimeCardBounds?) -> Unit = { _, _ -> },
    onMangaClick: (MangaExploreMedia) -> Unit = {},
    onBackClick: () -> Unit = {},
    onDismiss: () -> Unit = {}
) {
    val iconTint = com.blissless.tensei.ui.theme.highlightAccentColor()
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current

    // Swipe down to close (the shared implementation, ui/components/SwipeToClose.kt).
    // Android back and the toolbar button run the same close animation.
    val swipeToClose = rememberSwipeToClose(onClose = onDismiss)
    BackHandler(onBack = { swipeToClose.close(onBackClick) })

    var selectedSort by rememberSaveable { mutableStateOf(SortOption.LAST_UPDATED) }
    var showSortSheet by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val displayAnimeList = remember(animeList, searchQuery, selectedSort) {
        val filtered = if (searchQuery.isBlank()) animeList
        else animeList.filter {
            val t = if (preferEnglishTitles && !it.titleEnglish.isNullOrEmpty()) it.titleEnglish else it.title
            t.contains(searchQuery, ignoreCase = true)
        }
        when (selectedSort) {
            SortOption.LAST_UPDATED -> filtered
            SortOption.ALPHABETICAL_A_Z -> filtered.sortedBy {
                (if (preferEnglishTitles && !it.titleEnglish.isNullOrEmpty()) it.titleEnglish else it.title).lowercase()
            }
            SortOption.ALPHABETICAL_Z_A -> filtered.sortedByDescending {
                (if (preferEnglishTitles && !it.titleEnglish.isNullOrEmpty()) it.titleEnglish else it.title).lowercase()
            }
            SortOption.YEAR_NEWEST -> filtered.sortedByDescending { it.year ?: Int.MIN_VALUE }
            SortOption.YEAR_OLDEST -> filtered.sortedBy { it.year ?: Int.MAX_VALUE }
            SortOption.EPISODES_MOST -> filtered.sortedByDescending {
                if (it.episodes > 0) it.episodes else it.latestEpisode ?: 0
            }
            SortOption.EPISODES_LEAST -> filtered.sortedBy {
                if (it.episodes > 0) it.episodes else it.latestEpisode ?: 0
            }
            SortOption.SCORE_HIGH -> filtered.sortedByDescending { it.averageScore ?: Int.MIN_VALUE }
            SortOption.SCORE_LOW -> filtered.sortedBy { it.averageScore ?: Int.MAX_VALUE }
        }
    }

    val displayMangaList = remember(mangaList, searchQuery, selectedSort) {
        fun titleOf(m: MangaExploreMedia): String =
            (if (preferEnglishTitles && !m.title.english.isNullOrBlank()) m.title.english else m.title.romaji) ?: context.getString(R.string.explore_unknown)
        val filtered = if (searchQuery.isBlank()) mangaList
        else mangaList.filter { titleOf(it).contains(searchQuery, ignoreCase = true) }
        when (selectedSort) {
            SortOption.LAST_UPDATED -> filtered
            SortOption.ALPHABETICAL_A_Z -> filtered.sortedBy { titleOf(it).lowercase() }
            SortOption.ALPHABETICAL_Z_A -> filtered.sortedByDescending { titleOf(it).lowercase() }
            SortOption.YEAR_NEWEST -> filtered.sortedByDescending {
                it.seasonYear ?: it.startDate?.year ?: Int.MIN_VALUE
            }
            SortOption.YEAR_OLDEST -> filtered.sortedBy {
                it.seasonYear ?: it.startDate?.year ?: Int.MAX_VALUE
            }
            SortOption.EPISODES_MOST -> filtered.sortedByDescending { it.chapters ?: it.volumes ?: 0 }
            SortOption.EPISODES_LEAST -> filtered.sortedBy { it.chapters ?: it.volumes ?: 0 }
            SortOption.SCORE_HIGH -> filtered.sortedByDescending { it.averageScore ?: Int.MIN_VALUE }
            SortOption.SCORE_LOW -> filtered.sortedBy { it.averageScore ?: Int.MAX_VALUE }
        }
    }

    val gridState = rememberLazyGridState()
    val isGridAtTop by remember {
        derivedStateOf {
            gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
        }
    }
    val scope = rememberCoroutineScope()
    val scrollToTop = {
        scope.launch { gridState.animateScrollToItem(0) }
    }

    Box(
        modifier = Modifier
            .swipeToClose(swipeToClose, isContentAtTop = { isGridAtTop })
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .pointerInput(Unit) {
                detectTapGestures { focusManager.clearFocus() }
            }
    ) {
        // The shared back button, at the same place as on every other screen.
        TenseiBackButton(
            onClick = { swipeToClose.close(onBackClick) },
            onDark = false,
            modifier = Modifier
                .backButtonPosition()
                .align(Alignment.TopStart)
                .zIndex(1f),
        )

        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            // Header row: tinted icon tile + title/count, mirroring the status
            // list header so every pushed list screen reads the same. It starts
            // after the back button and uses the same top offset.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = Spacing.lg + BackButtonSize + Spacing.md,
                        end = Spacing.xs,
                        top = BackButtonTopOffset,
                        bottom = Spacing.sm
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(iconTint.copy(alpha = 0.14f), Radius.controlShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(Spacing.sm))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { scrollToTop() }
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isManga) stringResource(R.string.explore_count_manga, mangaList.size) else stringResource(R.string.explore_count_anime, animeList.size),
                        style = TenseiType.cardMeta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { focusManager.clearFocus(); showSortSheet = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Sort,
                        contentDescription = stringResource(R.string.explore_sort),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            TenseiSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = stringResource(R.string.explore_search_in_list),
                clearContentDescription = stringResource(R.string.explore_clear_search),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.gutter, vertical = Spacing.xs)
            )

            if ((if (isManga) mangaList.size else animeList.size) == 0) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // Tinted icon disc, the shared empty-state language.
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .background(iconTint.copy(alpha = 0.10f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = iconTint.copy(alpha = 0.7f),
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(Spacing.md))
                        Text(
                            text = if (isManga) stringResource(R.string.explore_no_manga_in_list) else stringResource(R.string.explore_no_anime_in_list),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                val density = LocalDensity.current
                val translationYOffset = with(density) { (-30).dp.toPx() }

                val isScrolling by remember {
                    derivedStateOf { gridState.isScrollInProgress }
                }

                val cinematicProgress = rememberCinematicAnimation("exploreCategory_$title",
                    isVisible = true,
                    playOncePerSession = true
                )

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    contentPadding = PaddingValues(Spacing.gutter),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.railItem),
                    verticalArrangement = Arrangement.spacedBy(Spacing.gutter)
                ) {
                    if (isManga) {
                        itemsIndexed(items = displayMangaList, key = { _, manga -> "${title}_${manga.id}" }) { index, manga ->
                            val transform = rememberCategoryCardTransform(
                                index, gridState, isScrolling, cinematicProgress, translationYOffset
                            )
                            Box(modifier = Modifier.animateItem().then(transform)) {
                                ExploreCategoryMangaCard(
                                    manga = manga,
                                    preferEnglishTitles = preferEnglishTitles,
                                    onClick = { onMangaClick(manga) }
                                )
                            }
                        }
                    } else {
                        itemsIndexed(items = displayAnimeList, key = { _, anime -> "${title}_${anime.id}" }) { index, anime ->
                            val transform = rememberCategoryCardTransform(
                                index, gridState, isScrolling, cinematicProgress, translationYOffset
                            )
                            Box(modifier = Modifier.animateItem().then(transform)) {
                                ExploreCategoryAnimeCard(
                                    anime = anime,
                                    currentStatus = animeStatusMap[anime.id],
                                    showStatusColors = showStatusColors,
                                    preferEnglishTitles = preferEnglishTitles,
                                    onClick = { bounds -> onAnimeClick(anime, bounds) }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showSortSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showSortSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.padding(bottom = 32.dp)) {
                    Text(
                        stringResource(R.string.explore_sort_by),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                    )
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    SortOption.entries.forEach { option ->
                        val isSelected = option == selectedSort
                        // Selected option reads as a rounded, tinted row instead
                        // of a full-bleed band, matching the app's pill language.
                        Surface(
                            onClick = { focusManager.clearFocus(); selectedSort = option; showSortSheet = false; scrollToTop() },
                            color = if (isSelected) iconTint.copy(alpha = 0.12f) else Color.Transparent,
                            shape = Radius.controlShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.md, vertical = Spacing.xxs)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Spacing.lg, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                            ) {
                                Icon(
                                    imageVector = option.icon,
                                    contentDescription = null,
                                    tint = if (isSelected) iconTint else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    option.displayLabel(isManga),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) iconTint else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isSelected) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
