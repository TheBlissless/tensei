package com.blissless.tensei.player.skip

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/**
 * Service for fetching anime opening/ending videos from AnimeThemes API.
 * It uses the client of the app, so its requests share the connection pool.
 */
class AnimeThemesService {

    companion object {
        private const val API_BASE = com.blissless.tensei.network.Endpoints.AnimeThemes.API_BASE

        // The expressions of the slug helpers, compiled once.
        private val slugNoise = Regex("[^a-z0-9\\s-]")
        private val spaces = Regex("\\s+")
        private val dashes = Regex("-+")
        private val seasonWithColon = Regex(": season \\d+", RegexOption.IGNORE_CASE)
        private val season = Regex("season \\d+", RegexOption.IGNORE_CASE)
        private val afterDash = Regex(" - .+")
        private val afterColon = Regex(": .+")
    }

    private val client by lazy {
        eu.kanade.tachiyomi.network.NetworkHelper.getInstance().client
    }

    /** The slug that answered for a title, by name and year, so a title is looked up once. */
    private val knownSlugs = ConcurrentHashMap<String, String>()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun searchAnimeThemes(animeName: String, year: Int? = null): AnimeThemesResult? {
        return withContext(Dispatchers.IO) {
            try {
                val key = "$animeName|$year"
                knownSlugs[key]?.let { return@withContext getAnimeThemesBySlug(it) }

                val slug = convertToSlug(animeName)
                // The plain slug is the usual answer and is asked for alone. The other forms
                // of the name are requested at the same time, in a group of at most four.
                val found = getAnimeThemesBySlug(slug)?.let { slug to it }
                    ?: coroutineScope {
                        generateSlugVariations(animeName, year).map { variation ->
                            async { variation to getAnimeThemesBySlug(variation) }
                        }.awaitAll().firstNotNullOfOrNull { (variation, result) ->
                            result?.let { variation to it }
                        }
                    }
                if (found != null) knownSlugs[key] = found.first
                found?.second
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun getAnimeThemesBySlug(slug: String): AnimeThemesResult? = withContext(Dispatchers.IO) {
        try {
            val url = "$API_BASE/anime/$slug?include=animethemes.animethemeentries.videos"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "AnimeApp/1.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body.string()
                    run {
                        val data = json.decodeFromString<AnimeThemesApiResponse>(body)
                        extractThemesFromAnime(data.anime)
                    }
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun convertToSlug(name: String): String = name.lowercase()
        .replace(slugNoise, "")
        .replace(spaces, "-")
        .replace(dashes, "-")
        .trim('-')

    private fun generateSlugVariations(name: String, year: Int?): List<String> {
        val variations = mutableListOf<String>()
        val baseSlug = convertToSlug(name)
        if (year != null) variations.add("$baseSlug-$year")

        val cleanedName = name
            .replace(seasonWithColon, "")
            .replace(season, "")
            .replace(afterDash, "")
            .replace(afterColon, "")
            .trim()

        if (cleanedName != name) {
            val cleanedSlug = convertToSlug(cleanedName)
            variations.add(cleanedSlug)
            if (year != null) variations.add("$cleanedSlug-$year")
        }
        return variations.distinct()
    }

    private fun extractThemesFromAnime(anime: AnimeThemesAnime): AnimeThemesResult {
        val openings = mutableListOf<ThemeEntry>()
        val endings = mutableListOf<ThemeEntry>()

        anime.animethemes?.forEach { theme ->
            val isOp = theme.type?.startsWith("OP") == true || theme.slug?.startsWith("OP") == true
            val isEd = theme.type?.startsWith("ED") == true || theme.slug?.startsWith("ED") == true

            theme.animethemeentries?.forEach { entry ->
                entry.videos?.forEach { video ->
                    val themeEntry = ThemeEntry(
                        type = theme.type ?: "Unknown",
                        sequence = theme.sequence,
                        songTitle = null,
                        artist = null,
                        videoUrl = video.link,
                        audioUrl = null,
                        duration = 90,
                        size = video.size,
                        resolution = video.resolution
                    )
                    if (isOp) openings.add(themeEntry) else if (isEd) endings.add(themeEntry)
                }
            }
        }

        return AnimeThemesResult(anime.name, anime.slug, anime.year, openings, endings)
    }
}

@Serializable
data class AnimeThemesApiResponse(val anime: AnimeThemesAnime)

@Serializable
data class AnimeThemesAnime(
    val id: Int? = null,
    val name: String = "",
    val slug: String = "",
    val year: Int? = null,
    val animethemes: List<AnimeTheme>? = null
)

@Serializable
data class AnimeTheme(
    val id: Int? = null,
    val type: String? = null,
    val slug: String? = null,
    val sequence: Int? = null,
    val animethemeentries: List<AnimeThemeEntry>? = null
)

@Serializable
data class AnimeThemeEntry(
    val id: Int? = null,
    val videos: List<AnimeThemeVideo>? = null
)

@Serializable
data class AnimeThemeVideo(
    val id: Int? = null,
    val filename: String? = null,
    val link: String? = null,
    val resolution: Int? = null,
    val size: Int? = null
)

data class AnimeThemesResult(
    val animeName: String,
    val animeSlug: String,
    val year: Int?,
    val openings: List<ThemeEntry>,
    val endings: List<ThemeEntry>
)

data class ThemeEntry(
    val type: String,
    val sequence: Int?,
    val songTitle: String?,
    val artist: String?,
    val videoUrl: String?,
    val audioUrl: String?,
    val duration: Int?,
    val size: Int?,
    val resolution: Int?
)


