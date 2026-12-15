package com.blissless.tensei.ui.screens.profile

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.blissless.tensei.viewmodel.malMangaFavorites
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.blissless.tensei.viewmodel.toggleMalFavoriteById
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.blissless.tensei.util.LocaleDate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.R
import com.blissless.tensei.mal.LoginProvider
import com.blissless.tensei.data.models.UserAnimeStats
import com.blissless.tensei.ui.components.CountPill
import com.blissless.tensei.ui.components.SectionHeaderSkeleton
import com.blissless.tensei.ui.components.SkeletonBlock
import com.blissless.tensei.ui.components.TenseiDisclosureHeader
import com.blissless.tensei.ui.components.TenseiTopBar
import com.blissless.tensei.ui.components.anilistAnnotated
import com.blissless.tensei.ui.components.shimmer
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.SectionAccentWidth
import com.blissless.tensei.ui.theme.SectionStripeShape
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.TenseiType
import com.blissless.tensei.ui.theme.highlightAccentColor
import com.blissless.tensei.ui.theme.themeStatusColors
import com.blissless.tensei.ui.theme.statusColor
import com.blissless.tensei.ui.theme.StatusLabels
import com.blissless.tensei.ui.theme.MangaStatusLabels
import com.blissless.tensei.ui.theme.tenseiColors
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.Locale
// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import com.blissless.tensei.viewmodel.fetchAniListFavorites
import com.blissless.tensei.viewmodel.fetchUserActivity
import com.blissless.tensei.viewmodel.fetchUserStats
import com.blissless.tensei.viewmodel.loadAniListFavoritesFromStorage
import com.blissless.tensei.viewmodel.toggleAniListFavorite
import com.blissless.tensei.viewmodel.mangaContinueReading
import com.blissless.tensei.viewmodel.mangaPlanningToRead
import com.blissless.tensei.viewmodel.mangaCompleted
import com.blissless.tensei.viewmodel.mangaCurrentlyReading
import com.blissless.tensei.viewmodel.mangaPaused
import com.blissless.tensei.viewmodel.mangaDropped
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.data.models.MangaFavorite
import com.blissless.tensei.data.models.MangaActivityNode
import com.blissless.tensei.data.models.MangaActivityMedia
import com.blissless.tensei.data.models.MangaTitle
import com.blissless.tensei.data.models.MediaCoverImage
import com.blissless.tensei.data.models.MangaFuzzyDate
import com.blissless.tensei.data.models.MangaUserProfile
import com.blissless.tensei.viewmodel.mangaFavorites
import com.blissless.tensei.viewmodel.mangaActivity
import com.blissless.tensei.viewmodel.mangaUserProfile
import com.blissless.tensei.viewmodel.fetchMangaUserProfile
import com.blissless.tensei.viewmodel.toggleMangaFavorite

// About tab: user info, stats and library sections.



@Composable
internal fun AboutMeContent(
    username: String,
    userAvatar: String? = null, userBanner: String? = null,
    userBio: String? = null,
    userCreatedAt: Long? = null, userStats: UserAnimeStats? = null,
    mangaUserProfile: MangaUserProfile? = null,
    animeLibrary: List<LibraryStatus> = emptyList(),
    mangaLibrary: List<LibraryStatus> = emptyList()
) {
    var showFullscreenAvatar by remember { mutableStateOf(false) }
    val accent = highlightAccentColor()

    Box(modifier = Modifier.fillMaxSize()) {
        // Banner with a scrim that dissolves into the page background, so the
        // avatar and name below stay legible no matter what the banner depicts.
        userBanner?.let { bannerUrl ->
            Box(modifier = Modifier.fillMaxWidth().height(196.dp)) {
                AsyncImage(
                    model = bannerUrl, contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, MaterialTheme.colorScheme.background)
                        )
                    )
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.gutter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(if (userBanner != null) 136.dp else Spacing.xl))

            userAvatar?.let { avatarUrl ->
                // Double ring: theme background separates the avatar from the
                // banner, accent ring ties it to the screen's accent colour.
                AsyncImage(
                    model = avatarUrl, contentDescription = stringResource(R.string.profile_avatar),
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .border(3.dp, MaterialTheme.colorScheme.background, CircleShape)
                        .padding(3.dp)
                        .border(2.dp, accent.copy(alpha = 0.65f), CircleShape)
                        .padding(2.dp)
                        .clickable { showFullscreenAvatar = true },
                    contentScale = ContentScale.Crop
                )
            }

            Spacer(modifier = Modifier.height(Spacing.md))

            Text(
                username,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )

            userCreatedAt?.let { timestamp ->
                Spacer(modifier = Modifier.height(Spacing.xs))
                Row(
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            Radius.chipShape
                        )
                        .padding(horizontal = Spacing.md, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    Text(
                        stringResource(R.string.profile_joined, formatDate(timestamp, LocaleDate.localeOf(LocalContext.current))),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            userBio?.let { bio ->
                if (bio.isNotBlank()) {
                    Spacer(modifier = Modifier.height(Spacing.lg))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = Radius.cardShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    ) {
                        Text(
                            anilistAnnotated(bio, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.primary),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(Spacing.cardPadding + Spacing.xs)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing.xl))

            if (userStats != null || animeLibrary.any { it.count > 0 }) {
                // No "Anime <count>" section header here: the first stat card
                // right below already states the tracked count, and the library
                // section further down carries its own "Anime Library" header.
                if (userStats != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        Box(Modifier.weight(1f)) {
                            StatCard(
                                value = userStats.count.toString(),
                                label = stringResource(R.string.profile_anime),
                                color = MaterialTheme.colorScheme.primary,
                                icon = Icons.Rounded.Movie
                            )
                        }
                        Box(Modifier.weight(1f)) {
                            StatCard(
                                value = formatEpisodes(userStats.episodesWatched),
                                label = stringResource(R.string.profile_episodes),
                                color = MaterialTheme.colorScheme.tertiary,
                                icon = Icons.Default.PlayArrow
                            )
                        }
                        Box(Modifier.weight(1f)) {
                            StatCard(
                                value = userStats.meanScore?.let { "%.1f".format(it / 10.0) } ?: "-",
                                label = stringResource(R.string.profile_mean),
                                color = MaterialTheme.colorScheme.secondary,
                                icon = Icons.Default.Star
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(Spacing.sm))

                    // Total watch time as an accent-tinted chip — it's a summary,
                    // not a stat of the same rank as the three cards above.
                    val minutesWatched = userStats.minutesWatched
                    val watchedHours = minutesWatched / 60
                    val watchedDays = watchedHours / 24
                    val watchedText = when {
                        watchedDays > 0 -> stringResource(R.string.profile_days, watchedDays)
                        watchedHours > 0 -> stringResource(R.string.profile_hours, watchedHours)
                        else -> stringResource(R.string.profile_min, minutesWatched)
                    }
                    Surface(
                        shape = Radius.controlShape,
                        color = accent.copy(alpha = 0.12f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = Spacing.md, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(Spacing.xs))
                            Text(
                                stringResource(R.string.profile_total, watchedText),
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(Spacing.lg))
                }

                LibrarySection(title = stringResource(R.string.profile_anime_library), statuses = animeLibrary, labels = StatusLabels, colors = themeStatusColors())
            }

            val mangaTotal = mangaLibrary.sumOf { it.count }
            if (mangaTotal > 0) {
                Spacer(modifier = Modifier.height(Spacing.section))

                LibrarySection(title = stringResource(R.string.profile_manga_library), statuses = mangaLibrary, labels = MangaStatusLabels, colors = themeStatusColors())
            }

            Spacer(modifier = Modifier.height(Spacing.section))
        }

        if (showFullscreenAvatar) {
            Dialog(onDismissRequest = { showFullscreenAvatar = false }) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(modifier = Modifier.fillMaxSize().clickable { showFullscreenAvatar = false })
                    userAvatar?.let { avatarUrl ->
                        AsyncImage(
                            model = avatarUrl, contentDescription = stringResource(R.string.profile_avatar),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(16.dp)
                        )
                    }
                }
            }
        }
    }
}


/**
 * Striped section label used above the library card — the same stripe +
 * [TenseiType.sectionLabel] language as [TenseiSectionHeader], minus its
 * rail gutter (the About column already provides the inset).
 */
@Composable
private fun ProfileLibraryHeader(title: String, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(SectionAccentWidth)
                .height(18.dp)
                .background(highlightAccentColor(), SectionStripeShape)
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(
            title,
            style = TenseiType.sectionLabel,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (count > 0) {
            Spacer(Modifier.width(Spacing.sm))
            CountPill(count = count, accent = highlightAccentColor())
        }
    }
}


@Composable
private fun StatCard(value: String, label: String, color: Color, icon: ImageVector) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = Radius.cardShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(value, style = TenseiType.statValue, color = color)
            Text(label, style = TenseiType.statLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}


internal data class LibraryStatus(val key: String, val count: Int)


private val StatusIcons = mapOf(
    "CURRENT" to Icons.Default.PlayArrow,
    "PLANNING" to Icons.Default.Bookmark,
    "COMPLETED" to Icons.Default.Check,
    "PAUSED" to Icons.Default.Pause,
    "DROPPED" to Icons.Default.Delete
)


@Composable
private fun LibrarySection(
    title: String,
    statuses: List<LibraryStatus>,
    labels: Map<String, String>,
    colors: Map<String, Color>
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ProfileLibraryHeader(
            title = title,
            count = statuses.sumOf { it.count }
        )
        Spacer(modifier = Modifier.height(Spacing.sm))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = Radius.cardShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        ) {
            val total = statuses.sumOf { it.count }.coerceAtLeast(1)
            Column(
                modifier = Modifier.fillMaxWidth().padding(Spacing.cardPadding),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                statuses.forEach { status ->
                    LibraryStatRow(
                        status = status,
                        total = total,
                        icon = StatusIcons[status.key] ?: Icons.Default.PlayArrow,
                        color = colors[status.key] ?: Color.Gray,
                        label = labels[status.key] ?: status.key
                    )
                }
            }
        }
    }
}


@Composable
private fun LibraryStatRow(status: LibraryStatus, total: Int, icon: ImageVector, color: Color, label: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Status icon in its own tinted tile so the colour reads as a badge,
        // not as free-floating icon colour next to a grey label.
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(color.copy(alpha = 0.14f), Radius.chipShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        }
        Spacer(modifier = Modifier.width(Spacing.sm))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(96.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(Spacing.sm))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(Radius.chipShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((status.count.toFloat() / total).coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(Radius.chipShape)
                    .background(color)
            )
        }
        Spacer(modifier = Modifier.width(Spacing.sm))
        Text(
            status.count.toString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.width(32.dp),
            textAlign = TextAlign.End
        )
    }
}


private fun formatEpisodes(episodes: Int): String = when {
    episodes >= 1000 -> "%.1fK".format(episodes / 1000.0)
    else -> episodes.toString()
}


private fun formatDate(timestamp: Long, locale: Locale): String =
    LocaleDate.formatLong(timestamp * 1000L, locale)
