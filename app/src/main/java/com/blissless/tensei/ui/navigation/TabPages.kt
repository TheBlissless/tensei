package com.blissless.tensei.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.data.models.AnimeMedia
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.mal.LoginProvider
import com.blissless.tensei.ui.screens.airing.ScheduleScreen
import com.blissless.tensei.ui.screens.explore.AnimeScreen
import com.blissless.tensei.ui.screens.explore.MangaScreen
import com.blissless.tensei.ui.screens.games.MiniGamesScreen
import com.blissless.tensei.ui.screens.home.HomeScreen
import com.blissless.tensei.viewmodel.MainViewModel

/**
 * The five bottom-navigation tab pages of the root screen:
 *
 *  - page 0 — airing [ScheduleScreen]
 *  - page 1 — [MiniGamesScreen] (anime minigames hub)
 *  - page 2 — [HomeScreen] (continue watching / reading, lists)
 *  - page 3 — [AnimeScreen] (explore)
 *  - page 4 — [MangaScreen] (explore)
 *
 * Every page is kept in the composition while another tab is selected (hidden
 * via [TabPageSlot]) so each screen stays in navigation — its scroll
 * position, selections and loaded sections survive switching tabs, instead of
 * being rebuilt from scratch like the previous `when (currentPage)` switch
 * did. Inactive pages receive `isVisible = false`, which the screens already
 * use to pause refresh loops and carousel auto-scroll.
 */
@Composable
fun TabPages(
    viewModel: MainViewModel,
    currentPage: Int,
    isOled: Boolean,
    isLoggedIn: Boolean,
    preferEnglishTitles: Boolean,
    showStatusColors: Boolean,
    showMangaStatusColors: Boolean,
    settingsReturnVersion: Int,
    currentlyWatching: List<AnimeMedia>,
    planningToWatch: List<AnimeMedia>,
    completed: List<AnimeMedia>,
    onHold: List<AnimeMedia>,
    dropped: List<AnimeMedia>,
    malFavoriteIds: Set<Int>,
    aniListFavoriteIds: Set<Int>,
    playbackPositions: Map<String, Long>,
    playbackDurations: Map<String, Long>,
    startedAt: Map<String, Long>,
    onPlayEpisode: (AnimeMedia, Int, String?) -> Unit,
    onShowAnimeDialog: (com.blissless.tensei.data.models.ExploreAnime, com.blissless.tensei.data.models.ExploreAnime?) -> Unit,
    onShowDetailedAnimeFromMal: (Int) -> Unit,
    onShowDetailedAnimeFromAniList: (Int) -> Unit,
    onClearAnimeStack: () -> Unit,
    openCharacter: (Int) -> Unit,
    openStaff: (Int) -> Unit,
    openAllCast: (Int, String, String?) -> Unit,
    openAllStaff: (Int, String, String?) -> Unit,
    openAllRelations: (Int, String, String?) -> Unit,
    openAllRecommendations: (Int, String, String?) -> Unit,
    onSearchClick: () -> Unit,
    onNoExtension: () -> Unit,
    onNoMangaExtension: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onLoginClick: () -> Unit,
    onProfileClick: () -> Unit,
    onOverlayOpenChange: (Boolean) -> Unit,
    openMangaDetail: (MangaMedia) -> Unit,
    onMangaReadClick: (MangaMedia) -> Unit,
    onMangaClick: (MangaMedia) -> Unit,
    onMangaInfoClick: (MangaMedia) -> Unit,
    onMangaContinueReadingClick: (MangaMedia) -> Unit,
    onMangaDismissClick: (MangaMedia) -> Unit,
    onSetScheduleDialogOpen: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val favoriteIds = if (viewModel.loginProvider.collectAsState().value == LoginProvider.MAL) malFavoriteIds else aniListFavoriteIds

    // ─── Page 0: airing schedule ─────────────────────────────────────────
    TabPageSlot(visible = currentPage == 0) {
        ScheduleScreen(
            viewModel = viewModel,
            isOled = isOled,
            isVisible = currentPage == 0,
            preferEnglishTitles = preferEnglishTitles,
            isLoggedIn = isLoggedIn,
            onPlayEpisode = onPlayEpisode,
            onAnimeDialogOpen = { isOpen -> onSetScheduleDialogOpen(isOpen) },
            onCharacterClick = openCharacter,
            onStaffClick = openStaff,
            onViewAllCast = openAllCast,
            onViewAllStaff = openAllStaff,
            onViewAllRelations = openAllRelations,
            onViewAllRecommendations = openAllRecommendations,
            onNoExtension = onNoExtension,
            settingsReturnVersion = settingsReturnVersion,
            onAnimeDetailMangaClick = openMangaDetail,
            onSearchClick = onSearchClick,
            onSettingsClick = onNavigateToSettings
        )
    }

    // ─── Page 1: minigames hub ───────────────────────────────────────────
    TabPageSlot(visible = currentPage == 1) {
        MiniGamesScreen(
            onSearchClick = onSearchClick,
            onSettingsClick = onNavigateToSettings,
            isVisible = currentPage == 1,
        )
    }

    // ─── Page 2: home ─────────────────────────────────────────────────────
    TabPageSlot(visible = currentPage == 2) {
        HomeScreen(
            viewModel = viewModel,
            isLoggedIn = isLoggedIn,
            isOled = isOled,
            showStatusColors = showStatusColors,
            preferEnglishTitles = preferEnglishTitles,
            onOverlayOpenChange = onOverlayOpenChange,
            onNavigateToSettings = onNavigateToSettings,
            onNoExtension = onNoExtension,
            settingsReturnVersion = settingsReturnVersion,
            favoriteIds = favoriteIds,
            onPlayEpisode = onPlayEpisode,
            onLoginClick = onLoginClick,
            onShowAnimeDialog = onShowAnimeDialog,
            onShowDetailedAnimeFromMal = onShowDetailedAnimeFromMal,
            onShowDetailedAnimeFromAniList = onShowDetailedAnimeFromAniList,
            onCharacterClick = openCharacter,
            onStaffClick = openStaff,
            onViewAllCast = openAllCast,
            onViewAllStaff = openAllStaff,
            onViewAllRelations = openAllRelations,
            onViewAllRecommendations = openAllRecommendations,
            onNavigateToSearch = onSearchClick,
            onProfileClick = onProfileClick,
            playbackPositions = playbackPositions,
            onMangaClick = onMangaClick,
            onMangaInfoClick = onMangaInfoClick,
            onMangaContinueReadingClick = onMangaContinueReadingClick,
            onMangaDismissClick = onMangaDismissClick,
            onAnimeDetailMangaClick = openMangaDetail,
            playbackDurations = playbackDurations,
            startedAt = startedAt
        )
    }

    // ─── Page 3: anime explore ────────────────────────────────────────────
    TabPageSlot(visible = currentPage == 3) {
        AnimeScreen(
            viewModel = viewModel,
            isLoggedIn = isLoggedIn,
            isOled = isOled,
            showStatusColors = showStatusColors,
            preferEnglishTitles = preferEnglishTitles,
            favoriteIds = favoriteIds,
            onPlayEpisode = onPlayEpisode,
            currentlyWatching = currentlyWatching,
            planningToWatch = planningToWatch,
            completed = completed,
            onHold = onHold,
            dropped = dropped,
            isVisible = currentPage == 3,
            onClearAnimeStack = onClearAnimeStack,
            onCharacterClick = openCharacter,
            onStaffClick = openStaff,
            onViewAllCast = openAllCast,
            onViewAllStaff = openAllStaff,
            onViewAllRelations = openAllRelations,
            onViewAllRecommendations = openAllRecommendations,
            onSearchClick = onSearchClick,
            onSettingsClick = onNavigateToSettings,
            onNoExtension = onNoExtension,
            settingsReturnVersion = settingsReturnVersion,
            onAnimeDetailMangaClick = openMangaDetail
        )
    }

    // ─── Page 4: manga explore ────────────────────────────────────────────
    TabPageSlot(visible = currentPage == 4) {
        MangaScreen(
            viewModel = viewModel,
            isOled = isOled,
            showMangaStatusColors = showMangaStatusColors,
            preferEnglishTitles = preferEnglishTitles,
            isVisible = currentPage == 4,
            onSearchClick = onSearchClick,
            onSettingsClick = onNavigateToSettings,
            onMangaClick = { manga ->
                openMangaDetail(
                    MangaMedia(
                        id = manga.id,
                        title = manga.title.romaji ?: manga.title.english ?: context.getString(R.string.app_unknown),
                        titleEnglish = manga.title.english,
                        cover = manga.coverImage?.extraLarge ?: manga.coverImage?.large ?: "",
                        totalChapters = manga.chapters ?: 0,
                        averageScore = manga.averageScore,
                        malId = manga.idMal
                    )
                )
            },
            onMangaReadClick = { manga ->
                onMangaReadClick(
                    MangaMedia(
                        id = manga.id,
                        title = manga.title.romaji ?: manga.title.english ?: context.getString(R.string.app_unknown),
                        titleEnglish = manga.title.english,
                        cover = manga.coverImage?.extraLarge ?: manga.coverImage?.large ?: "",
                        totalChapters = manga.chapters ?: 0,
                        averageScore = manga.averageScore,
                        malId = manga.idMal
                    )
                )
            },
            onMangaNoExtension = onNoMangaExtension,
            settingsReturnVersion = settingsReturnVersion
        )
    }
}

/**
 * Keeps a tab page in the composition while it is not the selected tab.
 *
 * The page is laid out at zero size instead of being removed, so every
 * `remember`-based state inside it — scroll positions, selected days, search
 * fields — survives a tab switch, and returning to the tab restores the
 * screen exactly as the user left it. The zero-size box also removes the
 * page from hit-testing, so an inactive page can never consume touches.
 *
 * Only ONE of the two size modifiers may ever be in the chain:
 * `fillMaxSize().size(0.dp)` does NOT collapse (fillMaxSize measures its
 * child with forced min=max constraints, which override the preferred 0
 * size), so both branches must be alternatives.
 */
@Composable
private fun TabPageSlot(
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = if (visible) Modifier.fillMaxSize() else Modifier.size(0.dp),
    ) {
        content()
    }
}
