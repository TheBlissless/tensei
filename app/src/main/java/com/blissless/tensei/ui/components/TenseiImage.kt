package com.blissless.tensei.ui.components

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.DefaultAlpha
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest

/** Size in pixels of AniList's medium cover copy. The large copy is 460 pixels wide. */
private val MediumCoverWidth = 230
private val MediumCoverHeight = 345

private val BrokenImageSide = 32.dp

/**
 * AniList keeps every cover in two sizes. Its answer names the large one (460 pixels wide);
 * the medium one has `medium` in place of `large` in the same address. Returns the medium
 * address for a picture shown in a place no larger than that copy, and null when the address
 * is not such a cover or the place is larger.
 */
internal fun smallAniListCover(cover: String, place: IntSize): String? {
    if (place.width <= 0 || place.height <= 0) return null
    if (place.width > MediumCoverWidth || place.height > MediumCoverHeight) return null
    if (!cover.contains("anilist.co/") || !cover.contains("/cover/large/")) return null
    return cover.replace("/cover/large/", "/cover/medium/")
}

/** The smaller copies of an anime poster of Kitsu, smallest first, with their size in pixels. */
private val KitsuPosterCopies = listOf(
    Triple(110, 156, "tiny"),
    Triple(284, 402, "small"),
    Triple(390, 554, "medium"),
    Triple(550, 780, "large")
)

private val KitsuOriginalPoster = Regex("""^(https?://[^/]*kitsu\.app/anime/poster_images/\d+/)original(\.[a-z]+)$""")

/**
 * Kitsu keeps the copies of an anime poster in one folder and names the size in the address
 * of each. Returns the address of the smallest copy that fills [place], and null when the
 * address is not the original of such a poster or the place needs the original.
 */
internal fun smallKitsuPoster(poster: String, place: IntSize): String? {
    if (place.width <= 0 || place.height <= 0) return null
    val match = KitsuOriginalPoster.matchEntire(poster) ?: return null
    val copy = KitsuPosterCopies.firstOrNull { (width, height, _) ->
        place.width <= width && place.height <= height
    } ?: return null
    return match.groupValues[1] + copy.third + match.groupValues[2]
}

/**
 * The request for the current state. [place] is null until the image has been laid out, and
 * [IntSize.Zero] when the layout gives it no size of its own, so that the picture decides how
 * large it is. A cover of AniList or an anime poster of Kitsu is requested in a smaller copy
 * when the place is no larger than that copy; otherwise the request or address is used as it
 * was given.
 */
private fun requestFor(context: Context, model: Any?, place: IntSize?): Any? {
    if (place == null) {
        return if (model is ImageRequest) ImageRequest.Builder(model, context).data(null).build() else null
    }
    val address = when (model) {
        is ImageRequest -> model.data as? String ?: return model
        is String -> model
        else -> return model
    }
    val smaller = smallAniListCover(address, place) ?: smallKitsuPoster(address, place) ?: return model
    // A request keeps the headers and other settings its builder was given.
    val builder = if (model is ImageRequest) ImageRequest.Builder(model, context) else ImageRequest.Builder(context)
    return builder
        .data(smaller)
        // Keys of its own: a request for the large picture must not be answered with this copy.
        .memoryCacheKey(smaller)
        .diskCacheKey(smaller)
        .build()
}

/**
 * The image view of the app. It takes the parameters of Coil's [AsyncImage] and adds two
 * things. A cover of AniList or an anime poster of Kitsu is requested in a smaller copy when
 * the place it is shown in is no larger than that copy, so that a row thumbnail does not
 * download the picture of a full card. When loading fails, a small symbol marks the place,
 * which used to stay empty with no sign that something went wrong.
 */
@Composable
fun TenseiImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholder: Painter? = null,
    error: Painter? = null,
    fallback: Painter? = null,
    onLoading: ((AsyncImagePainter.State.Loading) -> Unit)? = null,
    onSuccess: ((AsyncImagePainter.State.Success) -> Unit)? = null,
    onError: ((AsyncImagePainter.State.Error) -> Unit)? = null,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = DefaultAlpha,
    colorFilter: ColorFilter? = null,
    filterQuality: FilterQuality = FilterQuality.Low
) {
    val context = LocalContext.current
    // The place of the image is known after the first layout; until then nothing is requested.
    var place by remember(model) { mutableStateOf<IntSize?>(null) }
    var failed by remember(model) { mutableStateOf(false) }
    // An image that gives itself its size has no place after the first layout.
    LaunchedEffect(model) {
        withFrameNanos { }
        if (place == null) place = IntSize.Zero
    }
    val request = remember(model, place) { requestFor(context, model, place) }
    val symbolColor = MaterialTheme.colorScheme.onSurfaceVariant
    val symbol = rememberVectorPainter(Icons.Rounded.BrokenImage)

    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        placeholder = placeholder,
        error = error,
        fallback = fallback,
        onLoading = {
            failed = false
            onLoading?.invoke(it)
        },
        onSuccess = {
            failed = false
            onSuccess?.invoke(it)
        },
        onError = {
            failed = true
            onError?.invoke(it)
        },
        alignment = alignment,
        contentScale = contentScale,
        alpha = alpha,
        colorFilter = colorFilter,
        filterQuality = filterQuality,
        modifier = modifier
            .onSizeChanged { if (place == null && (it.width > 0 || it.height > 0)) place = it }
            .drawWithContent {
                drawContent()
                // The waiting request before the first layout also reports an error; it is not one.
                if (failed && place != null) {
                    val side = BrokenImageSide.toPx()
                    translate((size.width - side) / 2f, (size.height - side) / 2f) {
                        with(symbol) {
                            draw(size = Size(side, side), colorFilter = ColorFilter.tint(symbolColor))
                        }
                    }
                }
            }
    )
}
