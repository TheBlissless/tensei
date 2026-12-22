package com.blissless.tensei.data.kitsu

import android.content.Context
import android.util.Log
import com.blissless.tensei.data.models.ExploreMedia
import com.blissless.tensei.data.models.FuzzyDate
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.data.models.MangaFuzzyDate
import com.blissless.tensei.data.models.MangaTitle
import com.blissless.tensei.data.models.MediaCoverImage
import com.blissless.tensei.data.models.MediaTitle
import com.blissless.tensei.network.Endpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

class KitsuExploreRepository(
    private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val cacheFile get() = File(context.filesDir, "fribb_kitsu_anilist_map.json")
    @Volatile private var kitsuToAniList: Map<String, Int>? = null

    private data class KitsuItem(
        val id: String,
        val title: String,
        val poster: String?,
        val rating: Int?,
        val count: Int?,
        val year: Int?,
        val status: String?,
        val format: String?,
        val anilistId: Int?
    )

    /**
     * The rows of the anime explore screen, one after another as they arrive. The four main
     * rows are requested first; a row without titles is not sent.
     */
    fun fetchAnimeExploreSections(genreSlugs: List<String> = emptyList()): Flow<Pair<String, List<ExploreMedia>>> = channelFlow {
        val (season, year) = currentSeason()
        val baseDefs = listOf(
            "featured" to mapOf("filter[status]" to "current", "sort" to "-user_count"),
            "seasonal" to mapOf("filter[season]" to season, "filter[seasonYear]" to year.toString(), "sort" to "-user_count"),
            "topSeries" to mapOf("filter[subtype]" to "TV", "sort" to "-average_rating"),
            "topMovies" to mapOf("filter[subtype]" to "movie", "sort" to "-average_rating")
        )
        val genreDefs = if (genreSlugs.isNotEmpty()) {
            // Personalized rows: one row per user favourite genre, keyed by Kitsu slug.
            genreSlugs.distinct().map { slug ->
                slug to mapOf("filter[categories]" to slug, "sort" to "-user_count")
            }
        } else {
            listOf(
                "action" to mapOf("filter[categories]" to "action", "sort" to "-user_count"),
                "adventure" to mapOf("filter[categories]" to "adventure", "sort" to "-user_count"),
                "comedy" to mapOf("filter[categories]" to "comedy", "sort" to "-user_count"),
                "drama" to mapOf("filter[categories]" to "drama", "sort" to "-user_count"),
                "fantasy" to mapOf("filter[categories]" to "fantasy", "sort" to "-user_count"),
                "mystery" to mapOf("filter[categories]" to "mystery", "sort" to "-user_count"),
                "romance" to mapOf("filter[categories]" to "romance", "sort" to "-user_count"),
                "scifi" to mapOf("filter[categories]" to "science-fiction", "sort" to "-user_count"),
                "sliceOfLife" to mapOf("filter[categories]" to "slice-of-life", "sort" to "-user_count"),
                "sports" to mapOf("filter[categories]" to "sports", "sort" to "-user_count"),
                "supernatural" to mapOf("filter[categories]" to "supernatural", "sort" to "-user_count")
            )
        }
        fetchSections(baseDefs + genreDefs, "anime") { key, items ->
            send(key to items.map { it.toExploreMedia() })
        }
    }
        .filter { it.second.isNotEmpty() }
        .flowOn(Dispatchers.IO)

    /** The rows of the manga explore screen, in the same manner as [fetchAnimeExploreSections]. */
    fun fetchMangaExploreSections(genreSlugs: List<String> = emptyList()): Flow<Pair<String, List<MangaExploreMedia>>> = channelFlow {
        val currentYear = LocalDate.now(ZoneOffset.UTC).year
        val baseDefs = listOf(
            // Kitsu manga has no reliable "start year" filter like anime seasonYear.
            // Fetch popular manga and prefer current-year entries for the carousel.
            "trending" to mapOf("sort" to "-user_count"),
            "popular" to mapOf("sort" to "-user_count"),
            "topRated" to mapOf("sort" to "-average_rating"),
            "favourites" to mapOf("sort" to "-favorites_count")
        )
        val genreDefs = if (genreSlugs.isNotEmpty()) {
            genreSlugs.distinct().map { slug ->
                slug to mapOf("filter[categories]" to slug, "sort" to "-user_count")
            }
        } else {
            listOf(
                "action" to mapOf("filter[categories]" to "action", "sort" to "-user_count"),
                "adventure" to mapOf("filter[categories]" to "adventure", "sort" to "-user_count"),
                "comedy" to mapOf("filter[categories]" to "comedy", "sort" to "-user_count"),
                "drama" to mapOf("filter[categories]" to "drama", "sort" to "-user_count"),
                "fantasy" to mapOf("filter[categories]" to "fantasy", "sort" to "-user_count"),
                "mystery" to mapOf("filter[categories]" to "mystery", "sort" to "-user_count"),
                "romance" to mapOf("filter[categories]" to "romance", "sort" to "-user_count"),
                "sci-fi" to mapOf("filter[categories]" to "science-fiction", "sort" to "-user_count"),
                "seinen" to mapOf("filter[categories]" to "seinen", "sort" to "-user_count"),
                "sliceOfLife" to mapOf("filter[categories]" to "slice-of-life", "sort" to "-user_count"),
                "sports" to mapOf("filter[categories]" to "sports", "sort" to "-user_count"),
                "supernatural" to mapOf("filter[categories]" to "supernatural", "sort" to "-user_count")
            )
        }
        fetchSections(baseDefs + genreDefs, "manga") { key, items ->
            val mapped = items.map { it.toMangaExploreMedia() }
            val result = if (key == "trending") {
                val currentYearItems = mapped.filter { (it.seasonYear ?: it.startDate?.year) == currentYear }
                when {
                    currentYearItems.isNotEmpty() -> currentYearItems
                    else -> mapped.filter { it.status == "RELEASING" }.ifEmpty { mapped }
                }
            } else {
                mapped
            }
            send(key to result)
        }
    }
        .filter { it.second.isNotEmpty() }
        .flowOn(Dispatchers.IO)

    /**
     * Requests the rows in the order of [defs] with at most [SECTION_CONCURRENCY] in flight
     * and hands each answer to [onSection] as soon as it is in. The main rows stand first,
     * so the screen shows them while the genre rows are still being requested. All fifteen
     * rows used to be requested at once and shown only after the last one had answered.
     */
    private suspend fun fetchSections(
        defs: List<Pair<String, Map<String, String>>>,
        mediaType: String,
        onSection: suspend (String, List<KitsuItem>) -> Unit
    ) = coroutineScope {
        val mapping = ensureMapping(mediaType)
        val slots = Semaphore(SECTION_CONCURRENCY)
        defs.map { (key, filters) ->
            async {
                slots.withPermit {
                    onSection(key, fetchSection(mediaType, filters, mapping))
                }
            }
        }.awaitAll()
    }

    private fun fetchSection(mediaType: String, filters: Map<String, String>, mapping: Map<String, Int>): List<KitsuItem> {
        return try {
            val countField = if (mediaType == "anime") "episodeCount" else "chapterCount"
            fun fetchPage(offset: Int): List<KitsuItem> {
                val params = linkedMapOf(
                    "page[limit]" to "20",
                    "page[offset]" to offset.toString(),
                    "include" to "mappings",
                    "fields[$mediaType]" to "canonicalTitle,titles,averageRating,posterImage,$countField,startDate,status,subtype,mappings",
                    "fields[mappings]" to "externalSite,externalId"
                )
                params.putAll(filters)
                val query = params.entries.joinToString("&") { (k, v) -> "${urlEncode(k)}=${urlEncode(v)}" }
                val req = Request.Builder()
                    .url("${Endpoints.Kitsu.API_BASE}/$mediaType?$query")
                    .header("Accept", "application/vnd.api+json")
                    .header("User-Agent", "Tensei/1.0")
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w(TAG, "Kitsu $mediaType $filters offset=$offset failed: HTTP ${resp.code}")
                        return emptyList()
                    }
                    val body = resp.body?.string() ?: return emptyList()
                    return parseItems(body, mediaType, mapping)
                }
            }

            val first = fetchPage(0)
            if (first.size < 20) return first
            // Pull a second page so genre/category rows have more to scroll and
            // the "View all" screen isn't artificially sparse.
            val second = fetchPage(20)
            (first + second).distinctBy { it.id }
        } catch (e: Exception) {
            Log.w(TAG, "Kitsu $mediaType fetch failed: ${e.message}")
            emptyList()
        }
    }

    private fun parseItems(body: String, mediaType: String, mapping: Map<String, Int>): List<KitsuItem> {
        val root = json.parseToJsonElement(body).jsonObject
        val included = root["included"]?.jsonArray.orEmpty()
        val validSites = setOf("anilist", "anilist/$mediaType")
        val anilistByMappingKey = mutableMapOf<String, Int>()
        for (item in included) {
            val obj = item.jsonObject
            if (obj["type"]?.jsonPrimitive?.contentOrNull != "mappings") continue
            val attrs = obj["attributes"]?.jsonObject ?: continue
            val site = attrs["externalSite"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: continue
            val extId = attrs["externalId"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: continue
            if (site in validSites) {
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
                anilistByMappingKey["mappings:$id"] = extId
            }
        }
        val countField = if (mediaType == "anime") "episodeCount" else "chapterCount"
        val data = root["data"]?.jsonArray.orEmpty()
        return data.mapNotNull { entry ->
            val obj = entry.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val attrs = obj["attributes"]?.jsonObject ?: return@mapNotNull null
            val titles = attrs["titles"]?.jsonObject
            val title = titles?.get("en")?.jsonPrimitive?.contentOrNull
                ?: titles?.get("en_jp")?.jsonPrimitive?.contentOrNull
                ?: attrs["canonicalTitle"]?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val poster = posterOf(attrs["posterImage"]?.jsonObject, mediaType)
            // Kitsu's averageRating is already on a 0-100 scale (e.g. 84.38 for
            // Attack on Titan), the same scale AniList's averageScore uses — no
            // conversion needed. Every consumer divides by 10 for the 0-10 readout.
            val rating = attrs["averageRating"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt()
            val count = attrs[countField]?.jsonPrimitive?.intOrNull
            val year = attrs["startDate"]?.jsonPrimitive?.contentOrNull?.take(4)?.toIntOrNull()
            val status = normalizeStatus(attrs["status"]?.jsonPrimitive?.contentOrNull)
            val format = normalizeFormat(attrs["subtype"]?.jsonPrimitive?.contentOrNull, mediaType)
            var anilistId: Int? = null
            val relMappings = obj["relationships"]?.jsonObject?.get("mappings")?.jsonObject?.get("data")?.jsonArray.orEmpty()
            for (rel in relMappings) {
                val relObj = rel.jsonObject
                val key = "${relObj["type"]?.jsonPrimitive?.contentOrNull}:${relObj["id"]?.jsonPrimitive?.contentOrNull}"
                anilistId = anilistByMappingKey[key]
                if (anilistId != null) break
            }
            if (anilistId == null) anilistId = mapping[id]
            KitsuItem(id, title, poster, rating, count, year, status, format, anilistId)
        }
    }

    /**
     * The address of the poster in the size the screens need. Kitsu keeps copies of about
     * 110, 284, 390 and 550 pixels width next to the original, which is often 920 pixels
     * wide and five times as large as the 550 copy. For anime the address of a copy names its
     * size, so the image view asks for a small copy when the card is small; the original is
     * kept for the large title picture. The copies of a manga poster carry a hash instead of
     * the size, so the 550 copy is used for manga.
     */
    private fun posterOf(poster: JsonObject?, mediaType: String): String? {
        val order = if (mediaType == "anime") ANIME_POSTER_COPIES else MANGA_POSTER_COPIES
        return order.firstNotNullOfOrNull { poster?.get(it)?.jsonPrimitive?.contentOrNull }
    }

    private fun KitsuItem.toExploreMedia(): ExploreMedia {
        val safeId = anilistId ?: -(100000000 + (id.toIntOrNull() ?: id.hashCode().and(Int.MAX_VALUE)))
        return ExploreMedia(
            id = safeId,
            idMal = null,
            title = MediaTitle(romaji = title, english = title),
            coverImage = poster?.let { MediaCoverImage(extraLarge = it, large = it) },
            bannerImage = null,
            episodes = count,
            nextAiringEpisode = null,
            status = status,
            averageScore = rating,
            genres = emptyList(),
            tags = null,
            seasonYear = year,
            startDate = year?.let { FuzzyDate(year = it, month = null, day = null) },
            isAdult = false,
            format = format
        )
    }

    private fun KitsuItem.toMangaExploreMedia(): MangaExploreMedia {
        val safeId = anilistId ?: -(100000000 + (id.toIntOrNull() ?: id.hashCode().and(Int.MAX_VALUE)))
        return MangaExploreMedia(
            id = safeId,
            idMal = null,
            title = MangaTitle(romaji = title, english = title),
            coverImage = poster?.let { MediaCoverImage(extraLarge = it, large = it) },
            bannerImage = null,
            chapters = count,
            volumes = null,
            status = status,
            averageScore = rating,
            genres = emptyList(),
            seasonYear = year,
            startDate = year?.let { MangaFuzzyDate(year = it, month = null, day = null) },
            isAdult = false,
            format = format
        )
    }

    private fun normalizeStatus(status: String?): String? = when (status?.lowercase()) {
        "current" -> "RELEASING"
        "finished" -> "FINISHED"
        "tba" -> "NOT_YET_RELEASED"
        "unreleased" -> "NOT_YET_RELEASED"
        "upcoming" -> "NOT_YET_RELEASED"
        "hiatus" -> "HIATUS"
        "cancelled" -> "CANCELLED"
        else -> status?.uppercase()
    }

    /**
     * Looks up a media's Kitsu average rating (0-100) from its AniList id via the
     * mappings endpoint (`filter[externalSite]=anilist/<type>&filter[externalId]=<id>`).
     * Returns null when the mapping or the Kitsu entry has no rating.
     */
    suspend fun fetchKitsuRatingForAniListId(anilistId: Int, mediaType: String = "anime"): Int? = withContext(Dispatchers.IO) {
        if (anilistId <= 0) return@withContext null
        try {
            val query = "filter[externalSite]=anilist/$mediaType&filter[externalId]=$anilistId&include=item" +
                "&fields[$mediaType]=averageRating"
            val req = Request.Builder()
                .url("${Endpoints.Kitsu.API_BASE}/mappings?$query")
                .header("Accept", "application/vnd.api+json")
                .header("User-Agent", "Tensei/1.0")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                val included = json.parseToJsonElement(body).jsonObject["included"]?.jsonArray.orEmpty()
                for (item in included) {
                    val attrs = item.jsonObject["attributes"]?.jsonObject ?: continue
                    val rating = attrs["averageRating"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                    if (rating != null) return@withContext rating.toInt()
                }
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Kitsu rating lookup failed for $mediaType/$anilistId: ${e.message}")
            null
        }
    }

    private fun normalizeFormat(subtype: String?, mediaType: String): String? {
        val s = subtype?.uppercase() ?: return null
        return when (s) {
            "TV" -> "TV"
            "MOVIE" -> "MOVIE"
            "OVA" -> "OVA"
            "ONA" -> "ONA"
            "SPECIAL" -> "SPECIAL"
            "MUSIC" -> "MUSIC"
            "MANGA" -> "MANGA"
            "NOVEL" -> "NOVEL"
            "ONE_SHOT", "ONESHOT" -> "ONE_SHOT"
            "DOUJIN" -> "MANGA"
            "MANHWA" -> "MANGA"
            "MANHUA" -> "MANGA"
            "OEL" -> "MANGA"
            else -> if (mediaType == "manga") "MANGA" else s
        }
    }

    private fun currentSeason(): Pair<String, Int> {
        val now = LocalDate.now(ZoneOffset.UTC)
        val season = when (now.monthValue) {
            1, 2, 3 -> "winter"
            4, 5, 6 -> "spring"
            7, 8, 9 -> "summer"
            else -> "fall"
        }
        return season to now.year
    }

    private fun ensureMapping(mediaType: String): Map<String, Int> {
        kitsuToAniList?.let { return it }
        synchronized(this) {
            kitsuToAniList?.let { return it }
            val fromDisk = readMappingCache()
            if (fromDisk.isNotEmpty()) {
                kitsuToAniList = fromDisk
                return fromDisk
            }
            val downloaded = downloadFribbMapping()
            kitsuToAniList = downloaded
            return downloaded
        }
    }

    private fun readMappingCache(): Map<String, Int> {
        return try {
            if (!cacheFile.exists()) return emptyMap()
            val obj = json.parseToJsonElement(cacheFile.readText()).jsonObject
            obj.mapNotNull { (k, v) -> v.jsonPrimitive.intOrNull?.let { k to it } }.toMap()
        } catch (_: Exception) { emptyMap() }
    }

    private fun downloadFribbMapping(): Map<String, Int> {
        val urls = listOf(
            "https://cdn.jsdelivr.net/gh/Fribb/anime-lists@master/anime-list-mini.json",
            "https://raw.githubusercontent.com/Fribb/anime-lists/master/anime-list-mini.json"
        )
        for (url in urls) {
            try {
                val req = Request.Builder().url(url).header("User-Agent", "Tensei/1.0").build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string() ?: return@use
                    val arr = json.parseToJsonElement(body).jsonArray
                    val map = mutableMapOf<String, Int>()
                    for (el in arr) {
                        val o = el.jsonObject
                        val kitsuId = o["kitsu_id"]?.jsonPrimitive?.intOrNull ?: continue
                        val anilistId = o["anilist_id"]?.jsonPrimitive?.intOrNull ?: continue
                        map[kitsuId.toString()] = anilistId
                    }
                    if (map.isNotEmpty()) {
                        runCatching {
                            cacheFile.writeText(buildString {
                                append('{')
                                var first = true
                                for ((k, v) in map) { if (!first) append(','); first = false; append('"'); append(k); append('"'); append(':'); append(v) }
                                append('}')
                            })
                        }
                        Log.i(TAG, "Loaded Fribb mapping: ${map.size} entries")
                        return map
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Fribb mapping download failed: ${e.message}")
            }
        }
        Log.w(TAG, "No Fribb mapping available; Kitsu explore will use Kitsu-only IDs")
        return emptyMap()
    }

    private fun urlEncode(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")

    companion object {
        private const val TAG = "KitsuExplore"

        /** Rows requested at the same time; the first four are the main rows. */
        private const val SECTION_CONCURRENCY = 4

        private val ANIME_POSTER_COPIES = listOf("original", "large", "medium", "small", "tiny")
        private val MANGA_POSTER_COPIES = listOf("large", "medium", "original", "small", "tiny")
    }
}
