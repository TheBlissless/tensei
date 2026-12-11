package com.blissless.tensei.ui.screens.status

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.blissless.tensei.R
import com.blissless.tensei.data.models.AnimeMedia
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.ui.components.HomeAnimeCardBounds
import com.blissless.tensei.ui.components.HomeStatusColors
import com.blissless.tensei.ui.components.rememberCinematicAnimation
import com.blissless.tensei.ui.dialogs.userScoreToDisplay
import com.blissless.tensei.ui.theme.tenseiColors
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import com.blissless.tensei.ui.components.easeOutCubic

enum class SortOption(@StringRes val labelRes: Int, val icon: ImageVector) {
    LAST_UPDATED(R.string.lists_sort_last_updated, Icons.Default.Update),
    ALPHABETICAL_A_Z(R.string.lists_sort_a_z, Icons.AutoMirrored.Filled.Sort),
    ALPHABETICAL_Z_A(R.string.lists_sort_z_a, Icons.AutoMirrored.Filled.Sort),
    YEAR_NEWEST(R.string.lists_sort_year_desc, Icons.Default.DateRange),
    YEAR_OLDEST(R.string.lists_sort_year_asc, Icons.Default.DateRange),
    EPISODES_MOST(R.string.lists_sort_eps_desc, Icons.Default.PlayArrow),
    EPISODES_LEAST(R.string.lists_sort_eps_asc, Icons.Default.PlayArrow),
    SCORE_HIGH(R.string.lists_sort_score_desc, Icons.Default.Star),
    SCORE_LOW(R.string.lists_sort_score_asc, Icons.Default.Star);

    /** Label as shown in the sort sheet, with manga wording where it differs. */
    @Composable
    fun displayLabel(isManga: Boolean): String = if (!isManga) stringResource(labelRes) else when (this) {
        EPISODES_MOST -> stringResource(R.string.lists_sort_chapters_desc)
        EPISODES_LEAST -> stringResource(R.string.lists_sort_chapters_asc)
        else -> stringResource(labelRes)
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusListScreen(
    title: String,
    icon: ImageVector,
    animeList: List<AnimeMedia> = emptyList(),
    mangaList: List<MangaMedia> = emptyList(),
    listType: String,
    isManga: Boolean = false,
    showStatusColors: Boolean = true,
    preferEnglishTitles: Boolean = true,
    onAnimeClick: (AnimeMedia, HomeAnimeCardBounds?) -> Unit = { _, _ -> },
    onPlayClick: (AnimeMedia) -> Unit = {},
    onStatusClick: (AnimeMedia) -> Unit = {},
    onMangaClick: (MangaMedia) -> Unit = {},
    onMangaChaptersClick: (MangaMedia) -> Unit = {},
    onMangaStatusClick: (MangaMedia) -> Unit = {},
    onBackClick: () -> Unit = {},
    onDismiss: () -> Unit = {}
) {
    val iconTint = HomeStatusColors.getColor(listType)
    val focusManager = LocalFocusManager.current

    BackHandler(onBack = onBackClick)

    var offsetY by remember { mutableFloatStateOf(0f) }
    val animatedOffset by animateFloatAsState(
        targetValue = offsetY,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f),
        label = "offsetY"
    )

    var selectedSort by remember { mutableStateOf(SortOption.LAST_UPDATED) }
    var showSortSheet by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    // Which rating the cards show: the user's own list rating (default, hidden
    // while unrated) or the AniList/MAL average. Toggled from the app bar.
    var showUserRating by remember { mutableStateOf(true) }

    val displayAnimeList = remember(animeList, searchQuery, selectedSort, showUserRating) {
        val filtered = if (searchQuery.isBlank()) animeList
        else animeList.filter {
            val t = if (preferEnglishTitles && !it.titleEnglish.isNullOrEmpty()) it.titleEnglish else it.title
            t.contains(searchQuery, ignoreCase = true)
        }
        val sorted = when (selectedSort) {
            SortOption.LAST_UPDATED -> filtered.sortedByDescending { it.updatedAt }
            SortOption.ALPHABETICAL_A_Z -> filtered.sortedBy {
                (if (preferEnglishTitles && !it.titleEnglish.isNullOrEmpty()) it.titleEnglish else it.title).lowercase()
            }
            SortOption.ALPHABETICAL_Z_A -> filtered.sortedByDescending {
                (if (preferEnglishTitles && !it.titleEnglish.isNullOrEmpty()) it.titleEnglish else it.title).lowercase()
            }
            SortOption.YEAR_NEWEST -> filtered.sortedByDescending { it.year ?: Int.MIN_VALUE }
            SortOption.YEAR_OLDEST -> filtered.sortedBy { it.year ?: Int.MAX_VALUE }
            SortOption.EPISODES_MOST -> filtered.sortedByDescending {
                if (it.totalEpisodes > 0) it.totalEpisodes else it.latestEpisode ?: 0
            }
            SortOption.EPISODES_LEAST -> filtered.sortedBy {
                if (it.totalEpisodes > 0) it.totalEpisodes else it.latestEpisode ?: 0
            }
            // Score sorting follows the app-bar rating toggle: the user's own
            // rating while it is shown (unrated entries sink to the bottom),
            // the AniList/MAL average otherwise.
            SortOption.SCORE_HIGH ->
                if (showUserRating) filtered.sortedByDescending { userScoreToDisplay(it.userScore) ?: 0 }
                else filtered.sortedByDescending { it.averageScore ?: Int.MIN_VALUE }
            SortOption.SCORE_LOW ->
                if (showUserRating) filtered.sortedBy { userScoreToDisplay(it.userScore) ?: Int.MAX_VALUE }
                else filtered.sortedBy { it.averageScore ?: Int.MAX_VALUE }
        }
        // While the user's own ratings are shown, the entries they rated
        // always lead the list, whatever the sort; the unrated ones follow in
        // the chosen order.
        if (showUserRating) {
            val (rated, unrated) = sorted.partition { userScoreToDisplay(it.userScore) != null }
            rated + unrated
        } else sorted
    }

    val mangaTitleOf: (MangaMedia) -> String = { manga ->
        if (preferEnglishTitles && !manga.titleEnglish.isNullOrEmpty()) manga.titleEnglish else manga.title
    }

    val displayMangaList = remember(mangaList, searchQuery, selectedSort, preferEnglishTitles, showUserRating) {
        val filtered = if (searchQuery.isBlank()) mangaList
        else mangaList.filter { mangaTitleOf(it).contains(searchQuery, ignoreCase = true) }
        val sorted = when (selectedSort) {
            SortOption.LAST_UPDATED -> filtered.sortedByDescending { it.updatedAt }
            SortOption.ALPHABETICAL_A_Z -> filtered.sortedBy { mangaTitleOf(it).lowercase() }
            SortOption.ALPHABETICAL_Z_A -> filtered.sortedByDescending { mangaTitleOf(it).lowercase() }
            SortOption.YEAR_NEWEST -> filtered.sortedByDescending { it.year ?: Int.MIN_VALUE }
            SortOption.YEAR_OLDEST -> filtered.sortedBy { it.year ?: Int.MAX_VALUE }
            SortOption.EPISODES_MOST -> filtered.sortedByDescending {
                if (it.totalChapters > 0) it.totalChapters else it.latestChapter?.toInt() ?: 0
            }
            SortOption.EPISODES_LEAST -> filtered.sortedBy {
                if (it.totalChapters > 0) it.totalChapters else it.latestChapter?.toInt() ?: 0
            }
            // Score sorting follows the app-bar rating toggle (see the anime list).
            SortOption.SCORE_HIGH ->
                if (showUserRating) filtered.sortedByDescending { userScoreToDisplay(it.userScore) ?: 0 }
                else filtered.sortedByDescending { it.averageScore ?: Int.MIN_VALUE }
            SortOption.SCORE_LOW ->
                if (showUserRating) filtered.sortedBy { userScoreToDisplay(it.userScore) ?: Int.MAX_VALUE }
                else filtered.sortedBy { it.averageScore ?: Int.MAX_VALUE }
        }
        // While the user's own ratings are shown, the entries they rated
        // always lead the list, whatever the sort (see the anime list).
        if (showUserRating) {
            val (rated, unrated) = sorted.partition { userScoreToDisplay(it.userScore) != null }
            rated + unrated
        } else sorted
    }

    // The grid anchors its scroll to the first visible card's key, so a
    // re-order would drag the view along to wherever that card landed. A
    // fresh state per rating mode and sort always restarts at the top.
    val gridState = rememberSaveable(showUserRating, selectedSort, saver = LazyGridState.Saver) {
        LazyGridState()
    }
    val scope = rememberCoroutineScope()
    val scrollToTop = {
        scope.launch { gridState.animateScrollToItem(0) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .graphicsLayer {
                translationY = animatedOffset
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (offsetY > 150f) {
                            onDismiss()
                        }
                        offsetY = 0f
                    },
                    onVerticalDrag = { _, dragAmount ->
                        offsetY = (offsetY + dragAmount).coerceAtLeast(0f)
                    }
                )
            }
            .pointerInput(Unit) {
                detectTapGestures { focusManager.clearFocus() }
            }
    ) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { scrollToTop() }
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(
                                    if (isManga) R.string.lists_count_manga else R.string.lists_count_anime,
                                    if (isManga) mangaList.size else animeList.size
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                             imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                             contentDescription = stringResource(R.string.lists_back),
                             tint = MaterialTheme.colorScheme.onSurface
                         )
                    }
                },
                actions = {
                    // Rating switch, left of the sort button: the labeled
                    // You/Avg pill slides between the user's own rating and
                    // the AniList/MAL average on the cards.
                    RatingToggle(
                        showUserRating = showUserRating,
                        onUserSelected = { showUserRating = true },
                        onPublicSelected = { showUserRating = false },
                    )
                    IconButton(onClick = { focusManager.clearFocus(); showSortSheet = true }) {
                        Icon(
                             imageVector = Icons.AutoMirrored.Filled.Sort,
                             contentDescription = stringResource(R.string.lists_sort_by),
                             tint = MaterialTheme.colorScheme.onSurfaceVariant
                         )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                windowInsets = WindowInsets(0, 0, 0, 0)
            )

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                placeholder = { Text(stringResource(R.string.lists_search_in_this_list)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                 contentDescription = stringResource(R.string.lists_clear_search)
                             )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )

            if ((if (isManga) mangaList.size else animeList.size) == 0) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = iconTint.copy(alpha = 0.5f),
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                 text = if (isManga) stringResource(R.string.lists_no_manga_in_this_list) else stringResource(R.string.lists_no_anime_in_this_list),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                val density = LocalDensity.current
                val translationYOffset = with(density) { (-30).dp.toPx() }

                val isScrolling by remember {
                    derivedStateOf { gridState.isScrollInProgress }
                }

                val cinematicProgress = rememberCinematicAnimation("statusList_$listType",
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
                        itemsIndexed(items = displayMangaList, key = { _, manga -> "${listType}_${manga.id}" }) { index, manga ->
                            val staggerDelay = minOf(index, 20) * 30f
                            val staggerMs = staggerDelay / 1000f
                            val rawProgress = ((cinematicProgress - staggerMs) / (1f - staggerMs))
                            val easedProgress = easeOutCubic(rawProgress.coerceAtLeast(0f).coerceAtMost(1f))

                            val introScale = 0.3f + easedProgress * 0.7f
                            val introAlpha = easedProgress.coerceAtLeast(0f)
                            val introTranslationY = translationYOffset * (1f - easedProgress)

                            val centerOffset by remember {
                                derivedStateOf {
                                    val layoutInfo = gridState.layoutInfo
                                    val visibleItems = layoutInfo.visibleItemsInfo
                                    val itemInfo = visibleItems.find { it.index == index }
                                    if (itemInfo != null) {
                                        val itemCenter = itemInfo.offset.y + itemInfo.size.height / 2
                                        val screenCenter = (layoutInfo.viewportSize.height / 2).toFloat()
                                        (itemCenter - screenCenter) / screenCenter
                                    } else 0f
                                }
                            }

                            val animatedOffset by animateFloatAsState(
                                targetValue = if (isScrolling) centerOffset.coerceIn(-2f, 2f) else 0f,
                                animationSpec = if (isScrolling) {
                                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                                } else {
                                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
                                },
                                label = "centerOffset"
                            )

                            val scrollScale = 1f - (animatedOffset.absoluteValue * 0.15f).coerceAtMost(0.15f)
                            val scrollAlpha = 1f - (animatedOffset.absoluteValue * 0.3f).coerceAtMost(0.4f)
                            val scrollParallax = animatedOffset * 20f
                            val finalScale = scrollScale * introScale
                            val finalAlpha = (scrollAlpha * introAlpha).coerceIn(0f, 1f)
                            val finalTranslationY = scrollParallax + introTranslationY

                            Box(
                                modifier = Modifier
                                    .animateItem()
                                    .graphicsLayer {
                                        scaleX = finalScale
                                        scaleY = finalScale
                                        alpha = finalAlpha
                                        translationY = finalTranslationY
                                    }
                            ) {
                                StatusListMangaCard(
                                    manga = manga,
                                    listType = listType,
                                    showStatusColors = showStatusColors,
                                    preferEnglishTitles = preferEnglishTitles,
                                    showUserRating = showUserRating,
                                    onClick = { onMangaClick(manga) },
                                    onChaptersClick = { onMangaChaptersClick(manga) },
                                    onStatusClick = { onMangaStatusClick(manga) }
                                )
                            }
                        }
                    } else {
                        itemsIndexed(items = displayAnimeList, key = { _, anime -> "${listType}_${anime.id}" }) { index, anime ->
                            val staggerDelay = minOf(index, 20) * 30f
                            val staggerMs = staggerDelay / 1000f
                            val rawProgress = ((cinematicProgress - staggerMs) / (1f - staggerMs))
                            val easedProgress = easeOutCubic(rawProgress.coerceAtLeast(0f).coerceAtMost(1f))

                            val introScale = 0.3f + easedProgress * 0.7f
                            val introAlpha = easedProgress.coerceAtLeast(0f)
                            val introTranslationY = translationYOffset * (1f - easedProgress)

                            val centerOffset by remember {
                                derivedStateOf {
                                    val layoutInfo = gridState.layoutInfo
                                    val visibleItems = layoutInfo.visibleItemsInfo
                                    val itemInfo = visibleItems.find { it.index == index }
                                    if (itemInfo != null) {
                                        val itemCenter = itemInfo.offset.y + itemInfo.size.height / 2
                                        val screenCenter = (layoutInfo.viewportSize.height / 2).toFloat()
                                        (itemCenter - screenCenter) / screenCenter
                                    } else 0f
                                }
                            }

                            val animatedOffset by animateFloatAsState(
                                targetValue = if (isScrolling) centerOffset.coerceIn(-2f, 2f) else 0f,
                                animationSpec = if (isScrolling) {
                                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                                } else {
                                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
                                },
                                label = "centerOffset"
                            )

                            val scrollScale = 1f - (animatedOffset.absoluteValue * 0.15f).coerceAtMost(0.15f)
                            val scrollAlpha = 1f - (animatedOffset.absoluteValue * 0.3f).coerceAtMost(0.4f)
                            val scrollParallax = animatedOffset * 20f
                            val finalScale = scrollScale * introScale
                            val finalAlpha = (scrollAlpha * introAlpha).coerceIn(0f, 1f)
                            val finalTranslationY = scrollParallax + introTranslationY

                            Box(
                                modifier = Modifier
                                    .animateItem()
                                    .graphicsLayer {
                                        scaleX = finalScale
                                        scaleY = finalScale
                                        alpha = finalAlpha
                                        translationY = finalTranslationY
                                    }
                            ) {
                                StatusListAnimeCard(
                                    anime = anime,
                                    listType = listType,
                                    showStatusColors = showStatusColors,
                                    preferEnglishTitles = preferEnglishTitles,
                                    showUserRating = showUserRating,
                                    onClick = { bounds -> onAnimeClick(anime, bounds) },
                                    onPlayClick = { onPlayClick(anime) },
                                    onStatusClick = { onStatusClick(anime) }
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
                             stringResource(R.string.lists_sort_by),
                             style = MaterialTheme.typography.titleLarge,
                             fontWeight = FontWeight.Bold,
                             modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                         )
                    HorizontalDivider()
                    SortOption.entries.forEach { option ->
                        val isSelected = option == selectedSort
                        val displayLabel = option.displayLabel(isManga)
                        Surface(
                            onClick = { focusManager.clearFocus(); selectedSort = option; showSortSheet = false },
                            color = if (isSelected) iconTint.copy(alpha = 0.12f) else Color.Transparent,
                            shape = RoundedCornerShape(0.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(selectedColor = iconTint)
                                )
                                Icon(
                                    imageVector = option.icon,
                                    contentDescription = null,
                                    tint = if (isSelected) iconTint else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    displayLabel,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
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

/**
 * The app-bar rating switch: a labeled pill that slides its thumb between
 * the user's own rating ("You") and the AniList/MAL average ("Avg"). Tapping
 * a side selects it directly, so the thumb glides to the tapped side instead
 * of flipping an abstract on/off state.
 */
@Composable
private fun RatingToggle(
    showUserRating: Boolean,
    onUserSelected: () -> Unit,
    onPublicSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sideWidth = 42.dp
    val height = 34.dp
    // 0f = user side, 1f = public side; the spring makes the thumb glide
    // instead of snapping between the two states.
    val thumbProgress by animateFloatAsState(
        targetValue = if (showUserRating) 0f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "ratingToggleThumb",
    )
    Box(
        modifier = modifier
            .size(width = sideWidth * 2, height = height)
            .clip(RoundedCornerShape(height / 2))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    ) {
        // Sliding thumb under the active side's label.
        Box(
            modifier = Modifier
                .padding(3.dp)
                .offset(x = sideWidth * thumbProgress)
                .fillMaxHeight()
                .width(sideWidth - 6.dp)
                .clip(RoundedCornerShape((height - 6.dp) / 2))
                .background(MaterialTheme.colorScheme.primary),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            RatingToggleSide(
                label = stringResource(R.string.lists_rating_you),
                contentDescription = stringResource(R.string.lists_rating_show_user),
                selected = showUserRating,
                onClick = onUserSelected,
                modifier = Modifier.weight(1f),
            )
            RatingToggleSide(
                label = stringResource(R.string.lists_rating_avg),
                contentDescription = stringResource(R.string.lists_rating_show_public),
                selected = !showUserRating,
                onClick = onPublicSelected,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RatingToggleSide(
    label: String,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Crossfading tint keeps the label swap gentle when the thumb slides on.
    val tint by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "ratingToggleSideTint",
    )
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = tint,
        )
    }
}
