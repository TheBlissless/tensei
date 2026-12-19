package com.blissless.tensei.ui.screens.home

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.blissless.tensei.R
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.ui.components.RailCardTitle
import com.blissless.tensei.ui.components.TenseiCircleAction
import com.blissless.tensei.ui.components.TenseiImage
import com.blissless.tensei.ui.components.TenseiScrimChip
import com.blissless.tensei.ui.dialogs.userScoreToDisplay
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Sizes
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.TenseiType
import com.blissless.tensei.ui.theme.artworkGradient
import com.blissless.tensei.ui.theme.ratingBadgeColor

// Manga sections shown inside the Home screen.



@Composable
internal fun MangaHorizontalRow(
    mangaList: List<MangaMedia>,
    isOled: Boolean,
    preferEnglishTitles: Boolean = true,
    onMangaClick: (MangaMedia) -> Unit,
    onMangaInfoClick: (MangaMedia) -> Unit = {}
) {
    val context = LocalContext.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = Spacing.railGutter),
        horizontalArrangement = Arrangement.spacedBy(Spacing.railItem),
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(mangaList) { _, manga ->
            val displayTitle = if (preferEnglishTitles && !manga.titleEnglish.isNullOrEmpty()) manga.titleEnglish else manga.title
            // Ongoing series have no meaningful total: the track's count is whatever the
            // reader's chapter-list fetch ported over, so the rail shows the user's
            // current chapter over "?" instead of a possibly-stale number.
            val isOngoing = manga.status == "RELEASING"
            val progressText = when {
                isOngoing && manga.progress > 0 -> stringResource(R.string.home_chapters_progress_ongoing, manga.progress)
                isOngoing -> stringResource(R.string.home_ongoing)
                manga.totalChapters > 0 && manga.progress > 0 -> "${manga.progress} / ${manga.totalChapters}"
                manga.totalChapters > 0 -> stringResource(R.string.home_chapter_count, manga.totalChapters)
                manga.progress > 0 -> stringResource(R.string.home_chapter_number, manga.progress)
                else -> null
            }
            Column(modifier = Modifier.width(140.dp)) {
                Card(
                    // 4dp read as a near-square poster next to the Anime rail cards,
                    // which use the shared poster radius.
                    shape = Radius.posterShape,
                    modifier = Modifier
                        .height(195.dp)
                        .clip(Radius.posterShape)
                        .clickable { onMangaInfoClick(manga) }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TenseiImage(
                            model = ImageRequest.Builder(context)
                                .data(manga.cover)
                                .build(),
                            contentDescription = manga.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(50.dp)
                            .background(Brush.verticalGradient(colors = listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))))
                        Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(80.dp)
                            .background(Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))))

                        Box(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                            if (progressText != null) {
                                Surface(
                                    shape = Radius.chipShape,
                                    color = Color.Black.copy(alpha = 0.65f),
                                    modifier = Modifier.align(Alignment.TopStart)
                                ) {
                                    Text(
                                        text = progressText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            userScoreToDisplay(manga.userScore)?.takeIf { it > 0 }?.let { rating ->
                                TenseiScrimChip(
                                    text = rating.toString(),
                                    leadingIcon = Icons.Default.Star,
                                    color = ratingBadgeColor(),
                                    modifier = Modifier.align(Alignment.TopEnd)
                                )
                            }
                        }
                    }
                }
                RailCardTitle(title = displayTitle, modifier = Modifier.width(140.dp))
            }
        }
    }
}


@Composable
internal fun MangaContinueReadingRow(
    mangaList: List<MangaMedia>,
    isOled: Boolean,
    preferEnglishTitles: Boolean = true,
    onResumeClick: (MangaMedia) -> Unit,
    onDismissClick: (MangaMedia) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.railItem),
        contentPadding = PaddingValues(horizontal = Spacing.railGutter)
    ) {
        itemsIndexed(mangaList, key = { _, manga -> "manga_continue_${manga.id}" }) { _, manga ->
            MangaContinueReadingCard(
                manga = manga,
                isOled = isOled,
                preferEnglishTitles = preferEnglishTitles,
                onResumeClick = { onResumeClick(manga) },
                onDismissClick = { onDismissClick(manga) }
            )
        }
    }
}


@Composable
private fun MangaContinueReadingCard(
    manga: MangaMedia,
    isOled: Boolean,
    preferEnglishTitles: Boolean = true,
    onResumeClick: () -> Unit,
    onDismissClick: () -> Unit
) {
    val context = LocalContext.current
    val scrollProgress = manga.scrollProgress.coerceIn(0f, 1f)
    val hasScrollProgress = scrollProgress > 0f
    // Badge carries the chapter number and it is the last *tracked* chapter: the
    // chapter picked in the reader's chapter selection (scrollChapterNumber, which
    // can be a fraction like "20.5") never reaches the home screen.
    val trackedChapter = manga.progress.coerceAtLeast(1)
    val pageTotal = manga.currentChapterPages
    // The saved scroll fraction maps to the item index the reader restores to
    // (0-based); the on-screen page number is that index + 1.
    val currentPage = if (pageTotal > 0) {
        // scrollProgress is stored as currentScroll / maxScroll (top-of-viewport fraction).
        // Multiplying by (total - 1) and rounding to nearest recovers the best-overlap page
        // index — the page the reader was actually showing when the user exited. See
        // ReaderScreen vertical restore for the full derivation. Without this, a chapter
        // scrolled to show page 4 would display "page 3" on the card (off-by-one).
        ((scrollProgress * (pageTotal - 1) + 0.5f).toInt() + 1).coerceIn(1, pageTotal)
    } else {
        null
    }
    val overallProgress = if (manga.totalChapters > 0) {
        (manga.progress.toFloat() / manga.totalChapters.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val barFraction = if (hasScrollProgress) scrollProgress else overallProgress
    val progressLabel = when {
        currentPage != null -> stringResource(R.string.home_page_of, currentPage, pageTotal)
        hasScrollProgress -> stringResource(R.string.home_percent_read, (scrollProgress * 100).toInt())
        // Ongoing series: the user's chapter over "?" — the track's total is just the
        // count the reader's chapter-list fetch ported over, never a confirmed final.
        manga.status == "RELEASING" -> stringResource(R.string.home_chapters_progress_ongoing, manga.progress)
        manga.totalChapters > 0 -> stringResource(R.string.home_chapters_progress, manga.progress, manga.totalChapters)
        else -> stringResource(R.string.home_reading)
    }
    val progressColor = if (isOled) Color.White else MaterialTheme.colorScheme.primary
    val displayMangaTitle = if (preferEnglishTitles && !manga.titleEnglish.isNullOrEmpty()) manga.titleEnglish else manga.title

    Card(
        // Same geometry and inner layout as the Anime continue-watching card;
        // both rails used to be built from their own numbers and read as
        // different card families.
        shape = Radius.cardShape,
        modifier = Modifier
            .width(Sizes.continueCardWidth)
            .height(Sizes.continueCardHeight)
            .clip(Radius.cardShape)
            .clickable { onResumeClick() }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            TenseiImage(
                model = ImageRequest.Builder(context)
                    .data(manga.banner ?: manga.cover)
                    .build(),
                contentDescription = displayMangaTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(artworkGradient(0.25f, 0.9f))
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = Spacing.continueCardInset,
                        end = Spacing.continueCardInset,
                        top = Spacing.continueCardInset,
                        bottom = Spacing.continueCardInsetBottom
                    ),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    TenseiScrimChip(text = stringResource(R.string.home_chapter_number, trackedChapter))
                    TenseiCircleAction(
                        icon = Icons.Default.Close,
                        contentDescription = stringResource(R.string.home_remove_from_continue_reading),
                        onClick = onDismissClick,
                        size = Sizes.continueCardDismissSize,
                        containerColor = Color.Black.copy(alpha = 0.5f),
                        contentColor = Color.White.copy(alpha = 0.8f)
                    )
                }

                Column {
                    Text(
                        text = displayMangaTitle,
                        style = TenseiType.cardTitle,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = progressLabel,
                        style = TenseiType.cardMeta,
                        color = Color.White.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Sizes.continueCardBarHeight)
                            .clip(Radius.chipShape)
                            .background(Color.White.copy(alpha = 0.15f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(barFraction)
                                .clip(Radius.chipShape)
                                .background(progressColor)
                        )
                    }
                }
            }
        }
    }
}
