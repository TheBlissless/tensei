package com.blissless.tensei.ui.screens.character

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import kotlin.math.absoluteValue
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.blissless.tensei.viewmodel.MainViewModel
import com.blissless.tensei.R
import com.blissless.tensei.data.models.CharacterData
import com.blissless.tensei.data.models.StaffData
import com.blissless.tensei.ui.components.CountPill
import com.blissless.tensei.ui.components.TenseiScrimChip
import com.blissless.tensei.ui.components.anilistAnnotated
import com.blissless.tensei.ui.components.rememberCinematicAnimation
import com.blissless.tensei.ui.screens.details.easeOut
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.TenseiType
import com.blissless.tensei.ui.theme.ratingColorOnArtwork
import com.blissless.tensei.viewmodel.fetchCharacter

// Character detail overlay screen (with the character's anime roles).


internal val RailTextTwoLines = 28.dp


@Composable
fun CharacterScreen(
    characterId: Int,
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onNavigateBack: () -> Unit = onDismiss,
    onMediaClick: (Int, String?) -> Unit,
    onCharacterClick: ((Int) -> Unit)? = null,
    onStaffClick: ((Int) -> Unit)? = null,
    stackDepth: Int = 1
) {
    var character by remember { mutableStateOf<CharacterData?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    val context = LocalContext.current
    val statusBarsPadding = WindowInsets.statusBars.asPaddingValues()
    val navigationBarsPadding = WindowInsets.navigationBars.asPaddingValues()

    LaunchedEffect(characterId) {
        isLoading = true
        character = viewModel.fetchCharacter(characterId)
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
            character?.let { char ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp + navigationBarsPadding.calculateBottomPadding())
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(280.dp + statusBarsPadding.calculateTopPadding())
                        ) {
                            AsyncImage(
                                model = char.image?.large,
                                contentDescription = char.name?.full,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            // Scrim in two jobs: dark at the top so the status bar
                            // and floating buttons stay legible over any artwork,
                            // then easing into the page background so the name
                            // block below blends in instead of colliding with the
                            // image's bottom edge.
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.0f to Color.Black.copy(alpha = 0.28f),
                                            0.25f to Color.Transparent,
                                            0.55f to MaterialTheme.colorScheme.background.copy(alpha = 0.35f),
                                            1.0f to MaterialTheme.colorScheme.background
                                        )
                                    )
                            )
                            IconButton(
                                onClick = { if (stackDepth > 2) onDismiss() else onNavigateBack() },
                                modifier = Modifier
                                    .padding(top = statusBarsPadding.calculateTopPadding() + 8.dp, start = 16.dp)
                                    .align(Alignment.TopStart)
                                    .size(40.dp)
                                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                    .zIndex(10f)
                            ) {
                                Icon(
                                    if (stackDepth > 2) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = if (stackDepth > 2) "Close" else "Back",
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    val shareText = buildString {
                                        char.name?.full?.let { append(it) }
                                        append("\n\n")
                                        append(com.blissless.tensei.network.Endpoints.AniList.characterPageUrl(char.id))
                                    }
                                    val sendIntent = Intent().apply {
                                        action = Intent.ACTION_SEND
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                        type = "text/plain"
                                    }
                                    val shareIntent = Intent.createChooser(sendIntent, null)
                                    context.startActivity(shareIntent)
                                },
                                modifier = Modifier
                                    .padding(top = statusBarsPadding.calculateTopPadding() + 8.dp, end = 16.dp)
                                    .align(Alignment.TopEnd)
                                    .size(40.dp)
                                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                    .zIndex(10f)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = stringResource(R.string.lists_share), tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.gutter)
                        ) {
                            Text(
                                text = char.name?.full ?: "Unknown",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            char.name?.native?.let { native ->
                                Text(
                                    text = native,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (!char.description.isNullOrEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(Spacing.xl))
                            // Glass card (translucent surface + hairline rim), the same
                            // recipe the detail pages use for their sections.
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.gutter),
                                shape = Radius.cardShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            ) {
                                Column(modifier = Modifier.padding(Spacing.lg)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(Spacing.sm))
                                        Text(
                                            stringResource(R.string.lists_about),
                                            style = TenseiType.sectionLabel,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(Spacing.sm))
                                    val charAnimeTitles = char.anime?.nodes?.flatMap { node ->
                                        listOfNotNull(
                                            node.title?.romaji?.let { it to node.id },
                                            node.title?.english?.let { it to node.id }
                                        )
                                    }?.toMap() ?: emptyMap()
                                    val annotatedBio = anilistAnnotated(
                                        char.description,
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                        MaterialTheme.colorScheme.primary,
                                        charAnimeTitles
                                    )
                                    @Suppress("DEPRECATION")
                                    ClickableText(
                                        text = annotatedBio,
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                        onClick = { offset ->
                                            val animeAnnot = annotatedBio.getStringAnnotations("ANIME", offset, offset).firstOrNull()
                                            if (animeAnnot != null) {
                                                // The bio's title mentions map to ids from this
                                                // character's ANIME roles, so they always route to
                                                // the anime detail ("ANIME" is a synthetic non-manga
                                                // format — openMedia sends anything non-manga to the
                                                // anime overlay).
                                                onMediaClick(animeAnnot.item.toInt(), "ANIME")
                                            } else {
                                                val urlAnnot = annotatedBio.getStringAnnotations("URL", offset, offset).firstOrNull()
                                                if (urlAnnot != null) {
                                                    val url = urlAnnot.item
                                                    // AniList deep links stay IN the app: characters,
                                                    // staff and media pages all have in-app equivalents
                                                    // (e.g. a bio linking anilist.co/anime/<id> opens
                                                    // the anime detail overlay, not the browser).
                                                    val charMatch = Regex("anilist\\.co/character/(\\d+)").find(url)
                                                    val staffMatch = Regex("anilist\\.co/staff/(\\d+)").find(url)
                                                    val animeMatch = Regex("anilist\\.co/anime/(\\d+)").find(url)
                                                    val mangaMatch = Regex("anilist\\.co/manga/(\\d+)").find(url)
                                                    when {
                                                        charMatch != null -> onCharacterClick?.invoke(charMatch.groupValues[1].toInt())
                                                        staffMatch != null -> onStaffClick?.invoke(staffMatch.groupValues[1].toInt())
                                                        // The URL itself names the media type, so the link
                                                        // routes exactly where it points — "ANIME" is a
                                                        // synthetic non-manga format token for the router.
                                                        animeMatch != null -> onMediaClick(animeMatch.groupValues[1].toInt(), "ANIME")
                                                        mangaMatch != null -> onMediaClick(mangaMatch.groupValues[1].toInt(), "MANGA")
                                                        else -> context.startActivity(
                                                            Intent(Intent.ACTION_VIEW, url.toUri())
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    char.anime?.nodes?.let { animeList ->
                        if (animeList.isNotEmpty()) {
                            item {
                                Spacer(modifier = Modifier.height(Spacing.xl))
                                // Glass card — see the About section above.
                                Surface(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.gutter),
                                    shape = Radius.cardShape,
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                ) {
                                    Column(modifier = Modifier.padding(Spacing.lg)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                stringResource(R.string.lists_appears_in),
                                                style = TenseiType.sectionLabel,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(Modifier.width(Spacing.sm))
                                            CountPill(
                                                count = animeList.size,
                                                accent = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(Spacing.sm))
                                        val appearsListState = rememberLazyListState()
                                        val isAppearsScrolling by remember {
                                            derivedStateOf { appearsListState.isScrollInProgress }
                                        }
                                        val appearsCinematic = rememberCinematicAnimation("character_appears_in", isVisible = true, playOncePerSession = true)
                                        val cameraDistancePx = with(LocalDensity.current) { 12.dp.toPx() }
                                        LazyRow(
                                            state = appearsListState,
                                            contentPadding = PaddingValues(start = 0.dp, end = 16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                                        ) {
                                            itemsIndexed(animeList) { index, anime ->
                                                val centerOffset = com.blissless.tensei.ui.components.rememberRailItemCenterOffset(
                                                    listState = appearsListState,
                                                    index = index,
                                                )
                                                val animatedOffset = com.blissless.tensei.ui.components.animateRailItemOffset(
                                                    centerOffset = centerOffset,
                                                    isScrolling = isAppearsScrolling,
                                                    label = "appearsCenterOffset",
                                                )
                                                val railTransforms = com.blissless.tensei.ui.components.railScrollTransforms(animatedOffset)
                                                val scrollScale = railTransforms.scale
                                                val scrollAlpha = railTransforms.alpha
                                                val scrollTranslationX = railTransforms.translationX
                                                val scrollRotationY = railTransforms.rotationY
                                                val indexFloat = index.toFloat()
                                                val staggeredProgress = ((appearsCinematic * 1000f - (indexFloat * 40f)) / 1000f).coerceIn(0f, 1f)
                                                val easedProgress = easeOut(staggeredProgress)
                                                val introScale = if (appearsCinematic >= 1f) 1f else 0.85f + easedProgress * 0.15f
                                                val introAlpha = if (appearsCinematic >= 1f) 1f else easedProgress
                                                Column(
                                                    modifier = Modifier
                                                        .width(100.dp)
                                                        .graphicsLayer {
                                                            scaleX = introScale * scrollScale
                                                            scaleY = introScale * scrollScale
                                                            this.alpha = introAlpha * scrollAlpha
                                                            translationX = scrollTranslationX
                                                            rotationY = scrollRotationY
                                                            cameraDistance = cameraDistancePx
                                                        }
                                                        .clickable { onMediaClick(anime.id, anime.format) },
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    Box(modifier = Modifier.aspectRatio(3f / 4f)) {
                                                        Surface(
                                                            shape = Radius.posterShape,
                                                            modifier = Modifier.fillMaxSize(),
                                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                                        ) {
                                                            AsyncImage(
                                                                model = anime.coverImage?.extraLarge,
                                                                contentDescription = anime.title?.romaji,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        }
                                                        anime.episodes?.takeIf { it > 0 }?.let { epCount ->
                                                            TenseiScrimChip(
                                                                text = if (epCount == 1) "1 ep" else "$epCount eps",
                                                                modifier = Modifier.padding(Spacing.sm).align(Alignment.TopStart)
                                                            )
                                                        }
                                                        anime.averageScore?.takeIf { it > 0 }?.let { score ->
                                                            TenseiScrimChip(
                                                                text = String.format(java.util.Locale.US, "%.1f", score / 10.0),
                                                                color = ratingColorOnArtwork(),
                                                                modifier = Modifier.padding(Spacing.sm).align(Alignment.TopEnd)
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    Text(
                                                        anime.title?.english ?: anime.title?.romaji ?: "Unknown",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        color = MaterialTheme.colorScheme.onBackground,
                                                        modifier = Modifier.fillMaxWidth().height(RailTextTwoLines)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(Spacing.xxxl)) }
                }
            }

            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
