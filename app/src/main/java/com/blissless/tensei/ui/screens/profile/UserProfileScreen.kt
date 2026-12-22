package com.blissless.tensei.ui.screens.profile

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.data.models.MangaFavorite
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.data.models.MangaTitle
import com.blissless.tensei.data.models.MediaCoverImage
import com.blissless.tensei.mal.LoginProvider
import com.blissless.tensei.ui.components.TenseiTopBar
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.util.LocaleDate
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.viewmodel.fetchUserActivityBundle
import com.blissless.tensei.viewmodel.fetchUserProfileBundle
import com.blissless.tensei.viewmodel.loadAniListFavoritesFromStorage
import com.blissless.tensei.viewmodel.malMangaFavorites
import com.blissless.tensei.viewmodel.mangaActivity
import com.blissless.tensei.viewmodel.mangaCompleted
import com.blissless.tensei.viewmodel.mangaCurrentlyReading
import com.blissless.tensei.viewmodel.mangaDropped
import com.blissless.tensei.viewmodel.mangaFavorites
import com.blissless.tensei.viewmodel.mangaPaused
import com.blissless.tensei.viewmodel.mangaPlanningToRead
import com.blissless.tensei.viewmodel.mangaUserProfile
import com.blissless.tensei.viewmodel.toggleAniListFavorite
import com.blissless.tensei.viewmodel.toggleMalFavoriteById
import com.blissless.tensei.viewmodel.toggleMangaFavorite
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay


@Composable
fun UserProfileScreen(
    viewModel: MainViewModel,
    preferEnglishTitles: Boolean = true,
    onBack: () -> Unit,
    onShowDetailedAnime: (animeId: Int, malId: Int) -> Unit,
    onMangaClick: (MangaMedia) -> Unit = {}
) {
    var selectedSection by remember { mutableStateOf(UserProfileSection.ABOUT_ME) }
    val context = LocalContext.current

    val loginProvider by viewModel.loginProvider.collectAsState()
    val malFavorites by viewModel.malFavorites.collectAsState()
    val aniListFavorites by viewModel.aniListFavorites.collectAsState()
    val userActivity by viewModel.userActivity.collectAsState()
    val userStats by viewModel.userStats.collectAsState()
    val userAvatar by viewModel.userAvatar.collectAsState()
    val userName by viewModel.userName.collectAsState()
    val userBanner by viewModel.userBanner.collectAsState()
    val userBio by viewModel.userBio.collectAsState()
    val userSiteUrl by viewModel.userSiteUrl.collectAsState()
    val userCreatedAt by viewModel.userCreatedAt.collectAsState()

    val mangaFavorites by viewModel.mangaFavorites.collectAsState()
    // MAL-local manga favorites — collected so the profile's manga favorites grid can render
    // them in MAL-only mode (where _mangaFavorites is empty because no AniList sync happens).
    // In ANILIST / BOTH mode this set is typically a subset of the AniList-sourced list, so
    // merging them is safe (the distinctBy { it.id } below deduplicates).
    val malMangaFavoriteIds by viewModel.malMangaFavorites.collectAsState()
    val mangaActivity by viewModel.mangaActivity.collectAsState()
    val mangaUserProfile by viewModel.mangaUserProfile.collectAsState()

    val mangaReading by viewModel.mangaCurrentlyReading.collectAsState()
    val mangaPlanning by viewModel.mangaPlanningToRead.collectAsState()
    val mangaFinished by viewModel.mangaCompleted.collectAsState()
    val mangaHeld by viewModel.mangaPaused.collectAsState()
    val mangaAbandoned by viewModel.mangaDropped.collectAsState()

    // Per-tab loading flags tied to the actual fetches that feed each tab. The old single
    // flag was cleared as soon as the (fire-and-forget) fetches were *launched*, so tabs
    // flashed their empty state while the requests were still in flight.
    var aboutLoading by remember { mutableStateOf(false) }
    var favoritesLoading by remember { mutableStateOf(false) }
    var historyLoading by remember { mutableStateOf(false) }

    LaunchedEffect(loginProvider) {
        if (loginProvider != LoginProvider.ANILIST && loginProvider != LoginProvider.BOTH) {
            // MAL-only profiles render from the already-loaded local list state.
            aboutLoading = false
            favoritesLoading = false
            historyLoading = false
            return@LaunchedEffect
        }

        if (viewModel.isProfileCacheFresh()) {
            aboutLoading = false
            favoritesLoading = false
            historyLoading = false
            return@LaunchedEffect
        }

        // Only show skeletons when nothing has been loaded in this session yet;
        // refreshes after the 5-minute TTL keep the cached content visible.
        val showSkeletons = viewModel.lastProfileRefreshTime == 0L
        aboutLoading = showSkeletons
        favoritesLoading = showSkeletons
        historyLoading = showSkeletons
        val startedAt = System.currentTimeMillis()

        // Avoid a one-frame skeleton flash when a response resolves immediately.
        suspend fun enforceMinSkeletonDuration() {
            if (!showSkeletons) return
            val remaining = ProfileSkeletonMinDurationMs - (System.currentTimeMillis() - startedAt)
            if (remaining > 0) delay(remaining)
        }

        try {
            viewModel.loadAniListFavoritesFromStorage()
            // Bundle 1 (Viewer + anime/manga stats + anime/manga favorites) and
            // Bundle 2 (aliased anime + manga activity feeds) collapse 7 AniList calls into 2.
            // When _userId is already known, fire both in parallel; otherwise wait for Bundle 1
            // so _userId is populated before fetching activity.
            val hadUserId = viewModel._userId.value != null
            var profileOk = false

            if (hadUserId) {
                coroutineScope {
                    val profileDeferred = async { viewModel.fetchUserProfileBundle() }
                    val activityJob = async { viewModel.fetchUserActivityBundle().join() }

                    profileOk = profileDeferred.await()
                    enforceMinSkeletonDuration()
                    aboutLoading = false
                    favoritesLoading = false

                    activityJob.await()
                    enforceMinSkeletonDuration()
                    historyLoading = false
                }
            } else {
                profileOk = viewModel.fetchUserProfileBundle()
                enforceMinSkeletonDuration()
                aboutLoading = false
                favoritesLoading = false

                viewModel.fetchUserActivityBundle().join()
                enforceMinSkeletonDuration()
                historyLoading = false
            }

            if (profileOk) {
                viewModel.markProfileRefreshed()
            }
        } finally {
            aboutLoading = false
            favoritesLoading = false
            historyLoading = false
        }
    }

    val favorites: List<ProfileFavorite> = when (loginProvider) {
        LoginProvider.ANILIST, LoginProvider.BOTH -> {
            aniListFavorites.map { aniListFavorite ->
                ProfileFavorite(
                    id = aniListFavorite.id,
                    malId = aniListFavorite.idMal ?: 0,
                    title = aniListFavorite.title.romaji ?: aniListFavorite.title.english ?: "",
                    titleEnglish = aniListFavorite.title.english,
                    cover = aniListFavorite.coverImage?.extraLarge ?: aniListFavorite.coverImage?.large ?: "",
                    year = aniListFavorite.seasonYear,
                    episodes = aniListFavorite.episodes,
                    averageScore = aniListFavorite.averageScore,
                    format = aniListFavorite.format,
                    status = aniListFavorite.status,
                    userScore = aniListFavorite.userScore
                )
            }
        }
        LoginProvider.MAL -> malFavorites.map { favorite ->
            ProfileFavorite(
                id = favorite.id,
                malId = favorite.malId ?: 0,
                title = favorite.title,
                titleEnglish = favorite.titleEnglish,
                cover = favorite.cover,
                year = favorite.year,
                episodes = favorite.totalEpisodes.takeIf { it > 0 },
                averageScore = favorite.averageScore,
                format = favorite.format,
                status = favorite.status.takeIf { it.isNotBlank() },
                userScore = favorite.userScore
            )
        }
        LoginProvider.NONE -> emptyList()
    }

    val historyData = when (loginProvider) {
        LoginProvider.ANILIST, LoginProvider.BOTH -> {
            val statuses = mutableListOf<String>()
            val progress = mutableListOf<String>()
            val entries = userActivity.take(50).map { activity ->
                val progressStr = activity.progress
                val episodeDisplay = progressStr?.let { prog ->
                    val nums =
                        Regex("\\d+").findAll(prog).map { it.value.toIntOrNull() }.filterNotNull().toList()
                    when {
                        nums.size >= 2 && nums[1] > nums[0] -> context.getString(R.string.profile_episode_range, nums[0], nums[1])
                        nums.isNotEmpty() -> context.getString(R.string.profile_episode, nums[0])
                        else -> prog.lowercase()
                    }
                }
                statuses.add(activity.status)
                progress.add(episodeDisplay ?: "")
                HistoryEntry(
                    malId = activity.mediaIdMal ?: 0,
                    aniListId = activity.mediaId,
                    title = activity.mediaTitle,
                    titleEnglish = activity.mediaTitleEnglish,
                    cover = activity.mediaCover,
                    date = formatTimestamp(activity.createdAt, LocaleDate.localeOf(context))
                )
            }
            HistoryData(entries, statuses, progress)
        }
        LoginProvider.MAL -> HistoryData(emptyList(), emptyList(), emptyList())
        LoginProvider.NONE -> HistoryData(emptyList(), emptyList(), emptyList())
    }

    val history = historyData.entries
    val statuses = historyData.statuses
    val progressDisplay = historyData.progressList

    val navigationBarsPadding = WindowInsets.navigationBars.asPaddingValues()

    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TenseiTopBar(
            title = when (selectedSection) {
                UserProfileSection.ABOUT_ME -> stringResource(R.string.profile_about_me)
                UserProfileSection.FAVORITES -> stringResource(R.string.profile_favorites)
                UserProfileSection.HISTORY -> stringResource(R.string.profile_history)
            },
            leadingIcon = Icons.AutoMirrored.Rounded.ArrowBack,
            onLeadingClick = onBack,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            bottomDivider = true,
            actions = {
                if (selectedSection == UserProfileSection.ABOUT_ME && userSiteUrl != null) {
                    IconButton(onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, userSiteUrl)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.profile_share_profile)))
                    }) {
                        Icon(
                            Icons.Default.Share,
                            contentDescription = stringResource(R.string.profile_share_profile_desc),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
        )

        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)
        ) {
            when (selectedSection) {
                UserProfileSection.ABOUT_ME -> if (aboutLoading) {
                    ProfileAboutSkeleton()
                } else AboutMeContent(
                    username = userName ?: stringResource(R.string.profile_user),
                    userAvatar = userAvatar, userBanner = userBanner,
                    userBio = userBio,
                    userCreatedAt = userCreatedAt, userStats = userStats,
                    mangaUserProfile = mangaUserProfile,
                    animeLibrary = listOf(
                        LibraryStatus("CURRENT", viewModel.currentlyWatching.value.size),
                        LibraryStatus("PLANNING", viewModel.planningToWatch.value.size),
                        LibraryStatus("COMPLETED", viewModel.completed.value.size),
                        LibraryStatus("PAUSED", viewModel.onHold.value.size),
                        LibraryStatus("DROPPED", viewModel.dropped.value.size)
                    ),
                    mangaLibrary = listOf(
                        LibraryStatus("CURRENT", mangaReading.size),
                        LibraryStatus("PLANNING", mangaPlanning.size),
                        LibraryStatus("COMPLETED", mangaFinished.size),
                        LibraryStatus("PAUSED", mangaHeld.size),
                        LibraryStatus("DROPPED", mangaAbandoned.size)
                    )
                )
                UserProfileSection.FAVORITES -> if (favoritesLoading) {
                    ProfileFavoritesSkeleton()
                } else {
                    val allManga = mangaReading + mangaPlanning + mangaFinished + mangaHeld + mangaAbandoned
                    val mangaScoreLookup = allManga.associate { it.id to it.userScore }
                    // Build MangaFavorite entries for MAL-local manga favorites by looking them
                    // up in the tracked manga lists (which carry the full metadata). Without this,
                    // MAL-only users would see an empty manga favorites grid even though they've
                    // favorited manga via the detail-screen heart. In ANILIST / BOTH mode this
                    // list is empty (or a subset of mangaFavorites), so the merge + distinctBy
                    // below is a no-op.
                    val malLocalMangaFavorites = allManga
                        .filter { it.id in malMangaFavoriteIds }
                        .map { mm ->
                            MangaFavorite(
                                id = mm.id,
                                title = MangaTitle(romaji = mm.title, english = mm.titleEnglish),
                                coverImage = MediaCoverImage(extraLarge = mm.cover),
                                chapters = mm.totalChapters.takeIf { it > 0 },
                                averageScore = mm.averageScore,
                                userScore = mm.userScore,
                                idMal = mm.malId
                            )
                        }
                    val enrichedMangaFavorites = (mangaFavorites + malLocalMangaFavorites)
                        .distinctBy { it.id }
                        .map { mf ->
                            mf.copy(userScore = mf.userScore ?: mangaScoreLookup[mf.id])
                        }
                    FavoritesContent(
                    favorites = favorites,
                    mangaFavorites = enrichedMangaFavorites,
                    preferEnglishTitles = preferEnglishTitles,
                    onAnimeClick = { anime ->
                        if (anime.id != 0) {
                            onShowDetailedAnime(anime.id, anime.malId)
                        } else if (anime.malId != 0) {
                            onShowDetailedAnime(anime.malId, anime.malId)
                        }
                    },
                        // Provide a remove callback for ALL logged-in providers:
                        //   - ANILIST / BOTH mode: route through toggleAniListFavorite, which handles
                        //     the AniList API push (and the BOTH-mode MAL-local mirror update via
                        //     Edit 2a). The favorite's `id` here is the AniList id (line 248-249).
                        //   - MAL-only mode: route through toggleMalFavoriteById, which is local-only
                        //     (no MAL favorite-write API exists). Without this branch, MAL-only users
                        //     had no way to remove their local anime favorites from the profile screen
                        //     — the remove button was suppressed entirely.
                        onRemoveFavorite = when (loginProvider) {
                            // Each branch returns a lambda (ProfileFavorite) -> Unit. The explicit
                            // `fav ->` parameter is required because a bare `{ ... }` after `->`
                            // in a when-branch is parsed as a code block (returning Unit), not a
                            // lambda — without the parameter, `it` is unresolved and the type
                            // mismatch surfaces as "actual type is Unit?".
                            LoginProvider.ANILIST, LoginProvider.BOTH -> { fav -> viewModel.toggleAniListFavorite(fav.id) }
                            LoginProvider.MAL -> { fav -> viewModel.toggleMalFavoriteById(fav.id) }
                            else -> null
                        },
                    onMangaClick = { manga ->
                        onMangaClick(
                            MangaMedia(
                                id = manga.id,
                                title = if (preferEnglishTitles) {
                                    manga.title?.english ?: manga.title?.romaji ?: context.getString(R.string.profile_unknown)
                                } else {
                                    manga.title?.romaji ?: manga.title?.english ?: context.getString(R.string.profile_unknown)
                                },
                                titleEnglish = manga.title?.english,
                                cover = manga.coverImage?.extraLarge ?: manga.coverImage?.large ?: "",
                                totalChapters = manga.chapters ?: 0,
                                averageScore = manga.averageScore,
                                siteUrl = manga.siteUrl,
                                malId = manga.idMal
                            )
                        )
                    },
                    onRemoveMangaFavorite = { manga ->
                        viewModel.toggleMangaFavorite(manga.id)
                    }
                )
                }
                UserProfileSection.HISTORY -> if (historyLoading) {
                    ProfileHistorySkeleton()
                } else HistoryContent(
                    history = history,
                    mangaHistory = mangaActivity,
                    preferEnglishTitles = preferEnglishTitles,
                    onAnimeClick = { entry ->
                        val id = entry.aniListId?.takeIf { it != 0 }
                            ?: entry.malId.takeIf { it != 0 }
                        if (id != null) {
                            onShowDetailedAnime(id, entry.malId)
                        }
                    },
                    onMangaClick = { node ->
                        node.media?.let { media ->
                            onMangaClick(
                                MangaMedia(
                                    id = media.id,
                                    title = if (preferEnglishTitles) {
                                        media.title?.english ?: media.title?.romaji ?: context.getString(R.string.profile_unknown)
                                    } else {
                                        media.title?.romaji ?: media.title?.english ?: context.getString(R.string.profile_unknown)
                                    },
                                    titleEnglish = media.title?.english,
                                    cover = media.coverImage?.extraLarge ?: media.coverImage?.large ?: "",
                                    totalChapters = media.chapters ?: 0,
                                    siteUrl = media.siteUrl,
                                    malId = media.idMal
                                )
                            )
                        }
                    },
                    statuses = statuses, progressList = progressDisplay
                )
            }
        }

        // Tab strip: opaque surface + hairline top divider, with the tab pills
        // rendered by [UserProfileNavButton] on top of it.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Column {
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Absorb taps in the gaps and below the section buttons (full hitbox of the
                        // row + its padding) so they don't fall through to the page content behind the
                        // profile overlay. Child button taps are unaffected.
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                        .padding(
                            start = Spacing.gutter,
                            end = Spacing.gutter,
                            top = Spacing.sm,
                            bottom = navigationBarsPadding.calculateBottomPadding() + Spacing.sm,
                        ),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UserProfileNavButton(
                        icon = Icons.Default.Person, title = stringResource(R.string.profile_about_me),
                        isSelected = selectedSection == UserProfileSection.ABOUT_ME,
                        onClick = { selectedSection = UserProfileSection.ABOUT_ME }
                    )
                    UserProfileNavButton(
                        icon = Icons.Default.Favorite, title = stringResource(R.string.profile_favorites),
                        isSelected = selectedSection == UserProfileSection.FAVORITES,
                        onClick = { selectedSection = UserProfileSection.FAVORITES },
                        badge = favorites.size + mangaFavorites.size
                    )
                    UserProfileNavButton(
                        icon = Icons.Default.History, title = stringResource(R.string.profile_history),
                        isSelected = selectedSection == UserProfileSection.HISTORY,
                        onClick = { selectedSection = UserProfileSection.HISTORY },
                        badge = history.size + mangaActivity.size
                    )
                }
            }
        }
    }
}
