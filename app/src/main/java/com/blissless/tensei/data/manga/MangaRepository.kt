package com.blissless.tensei.data.manga

import com.blissless.tensei.BuildConfig
import com.blissless.tensei.data.anime.graphQLClient
import com.blissless.tensei.data.models.MangaActivityNode
import com.blissless.tensei.data.models.MangaActivityResponse
import com.blissless.tensei.data.models.MangaCharacterName
import com.blissless.tensei.data.models.MangaCharacterNode
import com.blissless.tensei.data.models.MangaCharacters
import com.blissless.tensei.data.models.MangaDetail
import com.blissless.tensei.data.models.MangaDetailMedia
import com.blissless.tensei.data.models.MangaDetailResponse
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.data.models.MangaExploreResponse
import com.blissless.tensei.data.models.MangaFavorite
import com.blissless.tensei.data.models.MangaFavoritesResponse
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.data.models.MangaMediaListEntry
import com.blissless.tensei.data.models.MangaRelation
import com.blissless.tensei.data.models.MangaStaff
import com.blissless.tensei.data.models.MangaStaffEdge
import com.blissless.tensei.data.models.MangaUserListResponse
import com.blissless.tensei.data.models.MangaUserProfileResponse
import com.blissless.tensei.data.models.StartDate
import com.blissless.tensei.data.prefs.UserPreferences
import com.blissless.tensei.util.ErrorHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class MangaRepository(
    /**
     * Optional preferences handle: used to read the secondary AniList token so authed
     * manga requests can also rotate to the fallback key when the primary is rate limited.
     */
    private val userPreferences: UserPreferences? = null
) {

    // The manga side now shares the anime side's process-wide GraphQL client. Two separate
    // clients used to double the effective burst (2 × 5 concurrent slots, two independent
    // 100ms interval limiters, two caches that never deduped each other) against
    // AniList's 30 req/min budget — the main reason the app kept drawing 429s. One client
    // means one pacing state, one cache, one dedup registry for ALL AniList traffic.

    internal val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    companion object {
        private val CLIENT_IDS = listOf(BuildConfig.CLIENT_ID_ANILIST)
        private const val TAG = "MangaRepository"

        /** Seasonal carousel: raw page size before the popularity/score filter. */
        internal const val SEASONAL_FETCH_PER_PAGE = 25

        /** Seasonal carousel: minimum popularity for a score to be considered meaningful. */
        internal const val SEASONAL_MIN_POPULARITY = 100

        /** Seasonal carousel: final carousel size. */
        internal const val SEASONAL_CAROUSEL_SIZE = 10

        /**
         * Upper bound for the random-id draws of [fetchRandomMangaBatch]; see the
         * matching constant on the anime side for why a fixed ceiling is fine.
         */
        internal const val RANDOM_MANGA_ID_CEILING = 230_000

        /**
         * AniList's MediaFormat has no MANHWA/MANHUA/DOUJIN values (those are regional
         * manga types). Map them to format=MANGA plus a country of origin so the filter
         * actually returns results instead of silently matching nothing.
         */
        internal fun resolveMangaFormatFilter(format: String?): Pair<String?, String?> = when (format) {
            "MANHWA" -> "MANGA" to "KR"
            "MANHUA" -> "MANGA" to "CN"
            "DOUJIN" -> "MANGA" to "JP"
            "OEL" -> "MANGA" to null
            else -> format to null
        }
    }

    private suspend fun executeQuery(query: String, variables: Map<String, Any?> = emptyMap(), token: String? = null, useCache: Boolean = true): String? {
        // A public request that finds AniList rate limited gives up after 2.5 seconds so the
        // caller can fall back to another source; a slow answer is waited for.
        val result = if (token == null) {
            graphQLClient.execute(
                query = query,
                variables = variables,
                requiresAuth = false,
                authToken = null,
                clientIds = CLIENT_IDS,
                useCache = useCache,
                fallbackAuthToken = null,
                maxRateLimitWaitMs = 2_500L,
                parser = { it }
            )
        } else {
            graphQLClient.execute(
                query = query,
                variables = variables,
                requiresAuth = true,
                authToken = token,
                clientIds = CLIENT_IDS,
                useCache = useCache,
                // Same-account fallback key: used when the primary token draws a 429.
                fallbackAuthToken = userPreferences?.secondaryAuthToken?.value,
                parser = { it }
            )
        }
        if (result.data != null) {
            // GraphQL APIs return HTTP 200 with an "errors" array on failure, so a non-null
            // body doesn't mean the mutation succeeded. Log whether errors are buried in the body.
            val hasGraphQLErrors = result.data.contains("\"errors\"")
        }
        return result.data
    }

    suspend fun searchManga(search: String, page: Int = 1, perPage: Int = 30): List<MangaExploreMedia> {
        val query = """
            query (${'$'}search: String, ${'$'}page: Int, ${'$'}perPage: Int) {
                Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                    media(search: ${'$'}search, type: MANGA, isAdult: false) {
                        id idMal title { romaji english }
                        coverImage { extraLarge large }
                        bannerImage chapters volumes status averageScore genres
                        seasonYear startDate { year month day } isAdult format
                    }
                }
            }
        """.trimIndent()
        val vars = mapOf("search" to search, "page" to page, "perPage" to perPage)
        val raw = executeQuery(query, vars) ?: return emptyList()
        return try {
            json.decodeFromString<MangaExploreResponse>(raw).data.Page.media
        } catch (e: Exception) {
            ErrorHandler.ignore(TAG, "search parse failed", e); emptyList()
        }
    }

    /**
     * Seasonal Best-Rated Top 10 manga — data source for the explore screen's featured
     * carousel. Queries AniList for MANGA-format titles that started within the ACTIVE
     * season (date bounds computed per call, so the carousel always reflects the
     * current season), sorted by SCORE_DESC.
     *
     * SCORE_DESC surfaces brand-new entries with a high score from only a handful of
     * ratings, so the query fetches a larger page (25) and the caller-side filter drops
     * entries with no averageScore or popularity under [SEASONAL_MIN_POPULARITY] before
     * cutting the list down to 10. Returns an empty list on any network/parse failure —
     * the carousel is then simply hidden while the rest of the explore screen renders.
     */
    suspend fun fetchSeasonalTopManga(): List<MangaExploreMedia> {
        val query = """
            query (${'$'}perPage: Int, ${'$'}startMin: FuzzyDateInt, ${'$'}startMax: FuzzyDateInt) {
                Page(perPage: ${'$'}perPage) {
                    media(
                        type: MANGA
                        format: MANGA
                        startDate_greater: ${'$'}startMin
                        startDate_lesser: ${'$'}startMax
                        sort: SCORE_DESC
                    ) {
                        id
                        title {
                            romaji
                            english
                        }
                        coverImage {
                            extraLarge
                            large
                        }
                        startDate {
                            year
                            month
                            day
                        }
                        averageScore
                        popularity
                        status
                    }
                }
            }
        """.trimIndent()
        val (startMin, startMax) = seasonalDateBounds()
        val vars = mapOf(
            "perPage" to SEASONAL_FETCH_PER_PAGE,
            "startMin" to startMin,
            "startMax" to startMax
        )
        val raw = executeQuery(query, vars) ?: return emptyList()
        if (raw.contains("\"errors\"")) {
            android.util.Log.w(TAG, "fetchSeasonalTopManga: GraphQL errors in response")
            return emptyList()
        }
        return try {
            json.decodeFromString<MangaExploreResponse>(raw).data.Page.media
                .filter { !it.isAdult }
                .filter { (it.averageScore != null) && ((it.popularity ?: 0) >= SEASONAL_MIN_POPULARITY) }
                .take(SEASONAL_CAROUSEL_SIZE)
        } catch (e: Exception) {
            ErrorHandler.ignore(TAG, "seasonal top manga parse failed", e); emptyList()
        }
    }

    /**
     * Exclusive FuzzyDateInt bounds (YYYYMMDD) of the season the given date falls in:
     * Winter (Jan–Mar) wraps into the previous December, Fall (Oct–Dec) into the next
     * January. AniList's startDate_greater / startDate_lesser are both exclusive, so
     * the bounds are the day before the season starts and the day after it ends.
     */
    internal fun seasonalDateBounds(today: java.time.LocalDate = java.time.LocalDate.now()): Pair<Int, Int> {
        val year = today.year
        return when (today.monthValue) {
            // Winter: > (year-1)12-31 and < year04-01
            1, 2, 3 -> (year - 1) * 10_000 + 1231 to year * 10_000 + 401
            // Spring: > year03-31 and < year07-01
            4, 5, 6 -> year * 10_000 + 331 to year * 10_000 + 701
            // Summer: > year06-30 and < year10-01
            7, 8, 9 -> year * 10_000 + 630 to year * 10_000 + 1001
            // Fall: > year09-30 and < (year+1)01-01
            else -> year * 10_000 + 930 to (year + 1) * 10_000 + 101
        }
    }

    suspend fun fetchExploreSections(token: String? = null): Map<String, List<MangaExploreMedia>> {
        // Try the batched query first (single HTTP request for all 8 sections)
        val batched = fetchExploreSectionsBatched(token)
        if (batched.isNotEmpty()) return batched

        // Fallback: fetch sections individually if the batched query failed
        android.util.Log.w(TAG, "Batched explore query returned empty, falling back to individual fetches")
        return fetchExploreSectionsIndividual(token)
    }

    private suspend fun fetchExploreSectionsBatched(token: String? = null): Map<String, List<MangaExploreMedia>> {
        val query = """
            query {
                trending: Page(page: 1, perPage: 50) { media(sort: TRENDING_DESC, type: MANGA, isAdult: false) { id idMal title { romaji english } coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres seasonYear startDate { year month day } isAdult format } }
                popular: Page(page: 1, perPage: 50) { media(sort: POPULARITY_DESC, type: MANGA, isAdult: false) { id idMal title { romaji english } coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres seasonYear startDate { year month day } isAdult format } }
                topRated: Page(page: 1, perPage: 50) { media(sort: SCORE_DESC, type: MANGA, isAdult: false) { id idMal title { romaji english } coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres seasonYear startDate { year month day } isAdult format } }
                favourites: Page(page: 1, perPage: 50) { media(sort: FAVOURITES_DESC, type: MANGA, isAdult: false) { id idMal title { romaji english } coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres seasonYear startDate { year month day } isAdult format } }
                action: Page(page: 1, perPage: 50) { media(genre: "Action", sort: POPULARITY_DESC, type: MANGA, isAdult: false) { id idMal title { romaji english } coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres seasonYear startDate { year month day } isAdult format } }
                romance: Page(page: 1, perPage: 50) { media(genre: "Romance", sort: POPULARITY_DESC, type: MANGA, isAdult: false) { id idMal title { romaji english } coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres seasonYear startDate { year month day } isAdult format } }
                comedy: Page(page: 1, perPage: 50) { media(genre: "Comedy", sort: POPULARITY_DESC, type: MANGA, isAdult: false) { id idMal title { romaji english } coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres seasonYear startDate { year month day } isAdult format } }
                fantasy: Page(page: 1, perPage: 50) { media(genre: "Fantasy", sort: POPULARITY_DESC, type: MANGA, isAdult: false) { id idMal title { romaji english } coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres seasonYear startDate { year month day } isAdult format } }
                sciFi: Page(page: 1, perPage: 50) { media(genre: "Sci-Fi", sort: POPULARITY_DESC, type: MANGA, isAdult: false) { id idMal title { romaji english } coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres seasonYear startDate { year month day } isAdult format } }
                seinen: Page(page: 1, perPage: 50) { media(genre: "Seinen", sort: POPULARITY_DESC, type: MANGA, isAdult: false) { id idMal title { romaji english } coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres seasonYear startDate { year month day } isAdult format } }
            }
        """.trimIndent()
        val raw = executeWithRetry(query, emptyMap(), token)
        if (raw == null) {
            android.util.Log.w(TAG, "fetchExploreSectionsBatched: executeQuery returned null after retries")
            return emptyMap()
        }
        return try {
            val root = json.parseToJsonElement(raw).jsonObject
            // Check for GraphQL errors
            root["errors"]?.let { errors ->
                android.util.Log.w(TAG, "GraphQL errors in explore response: $errors")
            }
            val data = root["data"]?.jsonObject ?: run {
                android.util.Log.w(TAG, "No 'data' in explore response: ${raw.take(200)}")
                return emptyMap()
            }
            val sections = mutableMapOf<String, List<MangaExploreMedia>>()
            for ((key, value) in data) {
                val page = value.jsonObject["Page"]?.jsonObject ?: continue
                val mediaArray = page["media"]?.jsonArray ?: continue
                // GraphQL aliases cannot contain hyphens, so the Sci-Fi section is aliased
                // as "sciFi". Restore the "sci-fi" key the UI and the individual-fetch
                // fallback both expect.
                val sectionKey = if (key == "sciFi") "sci-fi" else key
                sections[sectionKey] = json.decodeFromJsonElement<List<MangaExploreMedia>>(mediaArray)
            }
            sections
        } catch (e: Exception) {
            ErrorHandler.ignore(TAG, "explore parse failed", e)
            emptyMap()
        }
    }

    /**
     * Fallback: fetch each explore section as a separate request.
     * Used when the batched query fails or returns empty.
     */
    private suspend fun fetchExploreSectionsIndividual(token: String? = null): Map<String, List<MangaExploreMedia>> = withContext(Dispatchers.IO) {
        val sections = mutableMapOf<String, List<MangaExploreMedia>>()
        val sectionDefs = listOf(
            "trending" to """sort: TRENDING_DESC""",
            "popular" to """sort: POPULARITY_DESC""",
            "topRated" to """sort: SCORE_DESC""",
            "favourites" to """sort: FAVOURITES_DESC""",
            "action" to """genre: "Action", sort: POPULARITY_DESC""",
            "romance" to """genre: "Romance", sort: POPULARITY_DESC""",
            "comedy" to """genre: "Comedy", sort: POPULARITY_DESC""",
            "fantasy" to """genre: "Fantasy", sort: POPULARITY_DESC""",
            "sci-fi" to """genre: "Sci-Fi", sort: POPULARITY_DESC""",
            "seinen" to """genre: "Seinen", sort: POPULARITY_DESC"""
        )
        // Fetch every section concurrently instead of sequentially. The shared GraphQL
        // client enforces the 5-concurrent/100ms rate limit, so this only cuts wall-clock
        // time (~10 round trips → ~1). Parsing also happens off the main thread.
        val results = coroutineScope {
            sectionDefs.map { (key, filter) ->
                async {
                    val query = """
                        query {
                            Page(page: 1, perPage: 50) {
                                media($filter, type: MANGA, isAdult: false) {
                                    id idMal title { romaji english }
                                    coverImage { extraLarge large }
                                    bannerImage chapters volumes status averageScore genres
                                    seasonYear startDate { year month day } isAdult format
                                }
                            }
                        }
                    """.trimIndent()
                    val raw = executeWithRetry(query, emptyMap(), token) ?: return@async null
                    try {
                        key to json.decodeFromString<MangaExploreResponse>(raw).data.Page.media
                    } catch (e: Exception) {
                        ErrorHandler.ignore(TAG, "individual section '$key' parse failed", e)
                        null
                    }
                }
            }.awaitAll()
        }
        results.forEach { pair -> pair?.let { sections[it.first] = it.second } }
        sections
    }

    /**
     * Execute a GraphQL query with one extra retry on failure.
     *
     * NOTE: this is a THIN layer on top of the shared GraphQL client, which already
     * retries transient failures internally (backoff attempts inside a 60s deadline,
     * with precise rate-limit pacing). The old default of TWO outer retries stacked on
     * that could stall a screen for minutes when AniList was rate limited — exactly
     * the "loads forever" symptom. One extra attempt covers a single stale
     * cache-miss/parse hiccup without multiplying the worst case.
     */
    private suspend fun executeWithRetry(
        query: String,
        variables: Map<String, Any?> = emptyMap(),
        token: String? = null,
        maxRetries: Int = 1,
        useCache: Boolean = true
    ): String? {
        // Public queries already fail fast (2.5s) and have MAL fallbacks upstream.
        // Retrying them just multiplies wait time before fallback kicks in.
        val effectiveMaxRetries = if (token == null) 0 else maxRetries
        var lastError: String? = null
        val attempts = (effectiveMaxRetries + 1).coerceAtLeast(1)
        repeat(attempts) { attempt ->
            val raw = executeQuery(query, variables, token, useCache)
            if (raw != null) return raw
            if (attempt >= effectiveMaxRetries) return@repeat
            val delayMs = 400L * (1 shl attempt)
            android.util.Log.w(TAG, "executeWithRetry: attempt ${attempt + 1}/${attempts} failed, retrying in ${delayMs}ms")
            kotlinx.coroutines.delay(delayMs)
            lastError = "Retries exhausted"
        }
        android.util.Log.w(TAG, "executeWithRetry: failed after ${attempts} attempt(s) ($lastError)")
        return null
    }

    suspend fun fetchMangaDetail(mangaId: Int, token: String? = null): MangaDetail? {
        val query = """
            query (${'$'}id: Int) {
                Media(id: ${'$'}id, type: MANGA) {
                    id idMal title { romaji english native }
                    coverImage { extraLarge large } bannerImage description
                    chapters volumes status averageScore meanScore popularity favourites
                    genres tags { name rank isMediaSpoiler description isAdult }
                    seasonYear startDate { year month day } endDate { year month day } format source isAdult
                    relations { edges { relationType node { id title { romaji english } coverImage { extraLarge } chapters episodes averageScore format } } }
                    characters(perPage: 25) { pageInfo { total } nodes { id name { full native } image { large } } }
                    staff(perPage: 25) { pageInfo { total } edges { node { id name { full native } image { large } } role } }
                    recommendations { nodes { mediaRecommendation { id idMal title { romaji english } coverImage { extraLarge } chapters volumes averageScore format } } }
                    rankings { id rank type context allTime season year }
                    synonyms externalLinks { url site }
                }
            }
        """.trimIndent()
        val raw = executeWithRetry(query, mapOf("id" to mangaId), token) ?: run {
            android.util.Log.w(TAG, "fetchMangaDetail: executeQuery returned null for mangaId=$mangaId after retries")
            return null
        }
        return try {
            val wrapper = json.decodeFromString<MangaDetailResponse>(raw)
            val media = wrapper.data.Media
            mapMangaDetail(media)
        } catch (e: Exception) {
            android.util.Log.e(TAG, "fetchMangaDetail: parse failed for mangaId=$mangaId: ${e.message}", e)
            android.util.Log.e(TAG, "fetchMangaDetail: raw response (first 500 chars): ${raw.take(500)}")
            ErrorHandler.ignore(TAG, "detail parse failed", e); null
        }
    }

    private fun StartDate?.toDateString(): String? {
        val y = this?.year ?: return null
        val m = month?.toString()?.padStart(2, '0')
        val d = day?.toString()?.padStart(2, '0')
        return when {
            m != null && d != null -> "$y-$m-$d"
            m != null -> "$y-$m"
            else -> "$y"
        }
    }

    private fun mapMangaDetail(media: MangaDetailMedia): MangaDetail {
        return MangaDetail(
            id = media.id,
            malId = media.idMal,
            title = media.title?.romaji ?: media.title?.english ?: "Unknown",
            titleEnglish = media.title?.english,
            titleNative = media.title?.native,
            cover = media.coverImage?.extraLarge ?: media.coverImage?.large ?: "",
            banner = media.bannerImage,
            description = media.description,
            chapters = media.chapters ?: 0,
            volumes = media.volumes,
            status = media.status,
            averageScore = media.averageScore,
            meanScore = media.meanScore,
            popularity = media.popularity,
            favourites = media.favourites,
            genres = media.genres ?: emptyList(),
            tags = media.tags ?: emptyList(),
            year = media.seasonYear ?: media.startDate?.year,
            endYear = media.endDate?.year,
            startDate = media.startDate?.toDateString(),
            endDate = media.endDate?.toDateString(),
            format = media.format,
            source = media.source,
            isAdult = media.isAdult,
            staff = media.staff?.let { MangaStaff(
                it.edges.map { e ->
                    MangaStaffEdge(
                        node = e.node?.let { n -> com.blissless.tensei.data.models.MangaStaffNode(n.id, n.name?.let { MangaCharacterName(it.full, it.native) }, n.image) },
                        role = e.role
                    )
                },
                pageInfo = it.pageInfo
            )},
            recommendations = media.recommendations?.nodes?.mapNotNull { r ->
                r.mediaRecommendation?.let { m ->
                    MangaMedia(
                        id = m.id, title = m.title.romaji ?: m.title.english ?: "",
                        titleEnglish = m.title.english, cover = m.coverImage?.extraLarge ?: "",
                        totalChapters = m.chapters ?: 0, averageScore = m.averageScore
                    )
                }
            } ?: emptyList(),
            characters = media.characters?.let { MangaCharacters(
                it.nodes.map { n -> MangaCharacterNode(n.id, n.name?.let { MangaCharacterName(it.full, it.native) }, n.image) },
                pageInfo = it.pageInfo
            )},
            relations = media.relations?.edges?.mapNotNull { e ->
                e.node?.let { node ->
                    MangaRelation(
                        id = node.id,
                        title = node.title?.english ?: node.title?.romaji ?: "Unknown",
                        titleRomaji = node.title?.romaji,
                        cover = node.coverImage?.extraLarge ?: "",
                        chapters = node.chapters,
                        episodes = node.episodes,
                        averageScore = node.averageScore,
                        format = node.format,
                        relationType = e.relationType ?: "UNKNOWN"
                    )
                }
            } ?: emptyList(),
            synonymTitles = media.synonyms ?: emptyList(),
            rankings = media.rankings ?: emptyList(),
            externalLinks = media.externalLinks ?: emptyList()
        )
    }

    suspend fun fetchMangaAllCharacters(mangaId: Int): List<MangaCharacterNode> {
        val query = """
            query (${'$'}id: Int, ${'$'}page: Int) {
                Media(id: ${'$'}id, type: MANGA) {
                    id
                    characters(page: ${'$'}page, perPage: 25, sort: ROLE) {
                        pageInfo { hasNextPage currentPage }
                        nodes { id name { full native } image { large } }
                    }
                }
            }
        """.trimIndent()

        val all = ArrayList<MangaCharacterNode>()
        var page = 1
        val maxPages = 10 // 250 chars max
        while (page <= maxPages) {
            val raw = executeWithRetry(query, mapOf("id" to mangaId, "page" to page)) ?: return all
            val connection = try {
                json.decodeFromString<MangaDetailResponse>(raw).data.Media.characters
            } catch (e: Exception) {
                ErrorHandler.ignore(TAG, "all characters parse failed", e); return all
            } ?: return all
            val nodes = connection.nodes.map { MangaCharacterNode(it.id, it.name, it.image) }
            all.addAll(nodes)
            if (connection.pageInfo?.hasNextPage != true || nodes.isEmpty()) return all.distinctBy { it.id }
            page++
        }
        return all.distinctBy { it.id }
    }

    suspend fun fetchMangaAllStaff(mangaId: Int): List<MangaStaffEdge> {
        val query = """
            query (${'$'}id: Int, ${'$'}page: Int) {
                Media(id: ${'$'}id, type: MANGA) {
                    id
                    staff(page: ${'$'}page, perPage: 25) {
                        pageInfo { hasNextPage currentPage }
                        edges { node { id name { full native } image { large } } role }
                    }
                }
            }
        """.trimIndent()

        val all = ArrayList<MangaStaffEdge>()
        var page = 1
        val maxPages = 10 // 250 edges max
        while (page <= maxPages) {
            val raw = executeWithRetry(query, mapOf("id" to mangaId, "page" to page)) ?: return all
            val connection = try {
                json.decodeFromString<MangaDetailResponse>(raw).data.Media.staff
            } catch (e: Exception) {
                ErrorHandler.ignore(TAG, "all staff parse failed", e); return all
            } ?: return all
            val edges = connection.edges
            all.addAll(edges)
            if (connection.pageInfo?.hasNextPage != true || edges.isEmpty()) return all
            page++
        }
        return all
    }

    suspend fun fetchMangaAllRelations(mangaId: Int): List<MangaRelation> {
        val query = """
            query (${'$'}id: Int) {
                Media(id: ${'$'}id, type: MANGA) {
                    id
                    relations {
                        edges {
                            relationType
                            node {
                                id title { romaji english }
                                coverImage { extraLarge }
                                chapters episodes averageScore format
                            }
                        }
                    }
                }
            }
        """.trimIndent()
        val raw = executeWithRetry(query, mapOf("id" to mangaId)) ?: return emptyList()
        return try {
            val media = json.decodeFromString<MangaDetailResponse>(raw).data.Media
            media.relations?.edges?.mapNotNull { e ->
                e.node?.let { node ->
                    MangaRelation(
                        id = node.id,
                        title = node.title?.english ?: node.title?.romaji ?: "Unknown",
                        titleRomaji = node.title?.romaji,
                        cover = node.coverImage?.extraLarge ?: "",
                        chapters = node.chapters,
                        episodes = node.episodes,
                        averageScore = node.averageScore,
                        format = node.format,
                        relationType = e.relationType ?: "UNKNOWN"
                    )
                }
            } ?: emptyList()
        } catch (e: Exception) {
            ErrorHandler.ignore(TAG, "all relations parse failed", e); emptyList()
        }
    }

    suspend fun fetchMangaAllRecommendations(mangaId: Int): List<MangaMedia> {
        val query = """
            query (${'$'}id: Int) {
                Media(id: ${'$'}id, type: MANGA) {
                    id
                    recommendations(perPage: 100) {
                        nodes {
                            mediaRecommendation {
                                id title { romaji english }
                                coverImage { extraLarge }
                                chapters averageScore format
                            }
                        }
                    }
                }
            }
        """.trimIndent()
        val raw = executeWithRetry(query, mapOf("id" to mangaId)) ?: return emptyList()
        return try {
            val media = json.decodeFromString<MangaDetailResponse>(raw).data.Media
            media.recommendations?.nodes?.mapNotNull { r ->
                r.mediaRecommendation?.let { m ->
                    MangaMedia(
                        id = m.id,
                        title = m.title.romaji ?: m.title.english ?: "Unknown",
                        titleEnglish = m.title.english,
                        cover = m.coverImage?.extraLarge ?: "",
                        totalChapters = m.chapters ?: 0,
                        averageScore = m.averageScore,
                        format = m.format
                    )
                }
            } ?: emptyList()
        } catch (e: Exception) {
            ErrorHandler.ignore(TAG, "all recommendations parse failed", e); emptyList()
        }
    }

    suspend fun fetchUserMangaLists(userId: Int, token: String): Map<String, List<MangaMedia>>? {
        val query = """
            query (${'$'}userId: Int, ${'$'}sort: [MediaListSort]) {
                MediaListCollection(userId: ${'$'}userId, type: MANGA, sort: ${'$'}sort) {
                    lists { name status entries { id mediaId progress progressVolumes score status updatedAt media { id idMal title { romaji english } coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres seasonYear format } } }
                }
            }
        """.trimIndent()
        val raw = executeQuery(query, mapOf("userId" to userId, "sort" to listOf("UPDATED_TIME_DESC")), token) ?: return null
        return try {
            val response = json.decodeFromString<MangaUserListResponse>(raw)
            response.data.MediaListCollection.lists.associate { list ->
                (list.status ?: list.name) to list.entries.map { entry -> mapMangaMedia(entry) }
            }
        } catch (e: Exception) {
            ErrorHandler.ignore(TAG, "user lists parse failed", e); null
        }
    }

    private fun mapMangaMedia(entry: MangaMediaListEntry): MangaMedia {
        val media = entry.media
        return MangaMedia(
            id = media.id,
            title = media.title.romaji ?: media.title.english ?: "Unknown",
            titleEnglish = media.title.english,
            cover = media.coverImage?.extraLarge ?: media.coverImage?.large ?: "",
            banner = media.bannerImage,
            progress = entry.progress ?: 0,
            totalChapters = media.chapters ?: 0,
            totalVolumes = media.volumes,
            status = media.status ?: "",
            averageScore = media.averageScore,
            genres = media.genres ?: emptyList(),
            listStatus = entry.status ?: "",
            listEntryId = entry.id,
            userScore = entry.score,
            year = media.seasonYear ?: media.startDate?.year,
            malId = media.idMal,
            format = media.format,
            updatedAt = (entry.updatedAt ?: 0L) * 1000L
        )
    }

    suspend fun searchMangaAdvanced(
        search: String? = null,
        genres: List<String> = emptyList(),
        tags: List<String>? = null,
        format: String? = null,
        status: String? = null,
        seasonYear: Int? = null,
        sort: String = "SEARCH_MATCH",
        page: Int = 1,
        perPage: Int = 30
    ): List<MangaExploreMedia> {
        val (resolvedFormat, countryOfOrigin) = Companion.resolveMangaFormatFilter(format)
        val query = """
            query (${'$'}search: String, ${'$'}genres: [String], ${'$'}tags: [String], ${'$'}format: MediaFormat, ${'$'}status: MediaStatus, ${'$'}seasonYear: Int, ${'$'}countryOfOrigin: CountryCode, ${'$'}sort: [MediaSort], ${'$'}page: Int, ${'$'}perPage: Int) {
                Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                    media(search: ${'$'}search, genre_in: ${'$'}genres, tag_in: ${'$'}tags, format: ${'$'}format, status: ${'$'}status, seasonYear: ${'$'}seasonYear, countryOfOrigin: ${'$'}countryOfOrigin, sort: ${'$'}sort, type: MANGA, isAdult: false) {
                        id idMal title { romaji english }
                        coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres
                        seasonYear startDate { year month day } isAdult format
                    }
                }
            }
        """.trimIndent()
        val vars = mutableMapOf<String, Any?>(
            "page" to page,
            "perPage" to perPage,
            "sort" to listOf(sort)
        )
        if (!search.isNullOrBlank()) vars["search"] = search
        if (genres.isNotEmpty()) vars["genres"] = genres
        if (!tags.isNullOrEmpty()) vars["tags"] = tags
        if (!resolvedFormat.isNullOrBlank()) vars["format"] = resolvedFormat
        if (!countryOfOrigin.isNullOrBlank()) vars["countryOfOrigin"] = countryOfOrigin
        if (!status.isNullOrBlank()) vars["status"] = status
        if (seasonYear != null) vars["seasonYear"] = seasonYear
        val raw = executeQuery(query, vars)
        val results = raw?.let { body ->
            try {
                json.decodeFromString<MangaExploreResponse>(body).data.Page.media
            } catch (e: Exception) {
                ErrorHandler.ignore(TAG, "advanced search parse failed", e); emptyList()
            }
        } ?: emptyList()
        // AniList unavailable: fall back to MAL. MAL's /manga search silently ignores
        // genre/status/format params, so those filters are applied locally against each
        // returned node's metadata. Blank queries (default "discover" browse) fall back
        // to the MAL top-manga ranking.
        if (results.isEmpty()) {
            if (!search.isNullOrBlank() || genres.isNotEmpty() || !format.isNullOrBlank() || !status.isNullOrBlank()) {
                android.util.Log.w(TAG, "AniList manga search failed/empty — using MAL filtered fallback for '$search'")
                return searchMangaMalFiltered(search, genres, format, status, page, perPage)
            }
            android.util.Log.w(TAG, "AniList manga browse failed/empty — using MAL ranking fallback")
            return searchMangaMalRankingFallback(page, perPage)
        }
        return results
    }

    /**
     * Uniform random sample of the manga catalogue for the random recommender —
     * manga twin of the anime repository's fetchRandomAnimeBatch. Draws random
     * ids from the full id range and asks AniList for the ones that exist, with
     * the user's filters applied server-side and no sort (order is irrelevant:
     * the caller picks uniformly from whatever comes back). The year filter uses
     * startDate bounds so every release year on record (manga goes back to 1923)
     * is selectable; seasonYear would silently drop pre-seasonal entries.
     */
    suspend fun fetchRandomMangaBatch(
        genres: List<String>? = null,
        tags: List<String>? = null,
        format: String? = null,
        status: String? = null,
        startYear: Int? = null,
        endYear: Int? = null,
        idCount: Int = 400
    ): List<MangaExploreMedia> {
        val (resolvedFormat, countryOfOrigin) = Companion.resolveMangaFormatFilter(format)
        val query = """
            query (${'$'}idIn: [Int], ${'$'}page: Int, ${'$'}perPage: Int, ${'$'}genres: [String], ${'$'}tags: [String], ${'$'}format: MediaFormat, ${'$'}status: MediaStatus, ${'$'}countryOfOrigin: CountryCode, ${'$'}startDateGreater: FuzzyDateInt, ${'$'}startDateLesser: FuzzyDateInt) {
                Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                    media(id_in: ${'$'}idIn, genre_in: ${'$'}genres, tag_in: ${'$'}tags, format: ${'$'}format, status: ${'$'}status, countryOfOrigin: ${'$'}countryOfOrigin, startDate_greater: ${'$'}startDateGreater, startDate_lesser: ${'$'}startDateLesser, type: MANGA, isAdult: false) {
                        id idMal title { romaji english }
                        coverImage { extraLarge large } bannerImage chapters volumes status averageScore genres
                        seasonYear startDate { year month day } isAdult format
                    }
                }
            }
        """.trimIndent()
        val vars = mutableMapOf<String, Any?>(
            "idIn" to List(idCount) { Random.nextInt(1, RANDOM_MANGA_ID_CEILING) },
            "page" to 1,
            "perPage" to idCount
        )
        if (!genres.isNullOrEmpty()) vars["genres"] = genres
        if (!tags.isNullOrEmpty()) vars["tags"] = tags
        if (!resolvedFormat.isNullOrBlank()) vars["format"] = resolvedFormat
        if (!countryOfOrigin.isNullOrBlank()) vars["countryOfOrigin"] = countryOfOrigin
        if (!status.isNullOrBlank()) vars["status"] = status
        // Bounds are strictly greater/lesser FuzzyDateInts: Dec 31 of (year-1)
        // includes Jan 1 releases; Jan 1 of (year+1) ends the year there.
        if (startYear != null) vars["startDateGreater"] = (startYear - 1) * 10_000 + 1231
        if (endYear != null) vars["startDateLesser"] = (endYear + 1) * 10_000 + 101
        val raw = executeQuery(query, vars, useCache = false) ?: return emptyList()
        return try {
            json.decodeFromString<MangaExploreResponse>(raw).data.Page.media
        } catch (e: Exception) {
            ErrorHandler.ignore(TAG, "random manga batch parse failed", e); emptyList()
        }
    }

    /**
     * MAL search fallback that also honors genre/format/status filters.
     * MAL's v2 search endpoint silently ignores every filter except the text query,
     * so they are applied client-side against each returned node's metadata. Blank
     * queries use a ranking pool derived from the format filter so a filtered browse
     * still gets sensible seed data. AniList "tag" filters have no MAL equivalent.
     */




    suspend fun fetchUserMangaFavorites(token: String): List<MangaFavorite> {
        val query = """
            query {
                Viewer {
                    favourites {
                        manga {
                            nodes {
                                id
                                idMal
                                title { romaji english }
                                coverImage { extraLarge large }
                                format
                                status
                                startDate { year }
                                chapters
                                averageScore
                                siteUrl
                            }
                        }
                    }
                }
            }
        """.trimIndent()
        val raw = executeQuery(query, token = token) ?: return emptyList()
        return try {
            json.decodeFromString<MangaFavoritesResponse>(raw).data.Viewer.favourites?.manga?.nodes ?: emptyList()
        } catch (e: Exception) {
            ErrorHandler.ignore(TAG, "favorites parse failed", e); emptyList()
        }
    }

    suspend fun fetchUserMangaActivity(userId: Int, token: String): List<MangaActivityNode> {
        val query = """
            query (${'$'}userId: Int) {
                Page(page: 1, perPage: 50) {
                    activities(userId: ${'$'}userId, type: MANGA_LIST, sort: ID_DESC) {
                        ... on ListActivity {
                            id
                            createdAt
                            status
                            progress
                            media {
                                id
                                idMal
                                title { romaji english }
                                coverImage { large }
                                chapters
                                siteUrl
                            }
                        }
                    }
                }
            }
        """.trimIndent()
        val raw = executeQuery(query, mapOf("userId" to userId), token) ?: return emptyList()
        return try {
            json.decodeFromString<MangaActivityResponse>(raw).data.Page.activities
        } catch (e: Exception) {
            ErrorHandler.ignore(TAG, "activity parse failed", e); emptyList()
        }
    }

    suspend fun fetchMangaUserProfile(token: String): com.blissless.tensei.data.models.MangaUserProfile? {
        val query = """
            query {
                Viewer { id name avatar { medium large } bannerImage siteUrl createdAt statistics { manga { count chaptersRead volumesRead meanScore } } }
            }
        """.trimIndent()
        val raw = executeQuery(query, token = token) ?: return null
        return try {
            json.decodeFromString<MangaUserProfileResponse>(raw).data.User
        } catch (e: Exception) {
            ErrorHandler.ignore(TAG, "user profile parse failed", e); null
        }
    }
    suspend fun updateMangaStatus(mediaId: Int, status: String, token: String, progress: Int? = null, progressVolumes: Int? = null, score: Int? = null): Boolean {
        val query = """
            mutation (${'$'}mediaId: Int, ${'$'}status: MediaListStatus, ${'$'}progress: Int, ${'$'}progressVolumes: Int, ${'$'}score: Float) {
                SaveMediaListEntry(mediaId: ${'$'}mediaId, status: ${'$'}status, progress: ${'$'}progress, progressVolumes: ${'$'}progressVolumes, score: ${'$'}score) { id }
            }
        """.trimIndent()
        val vars = mutableMapOf<String, Any?>("mediaId" to mediaId, "status" to status)
        if (progress != null) vars["progress"] = progress
        if (progressVolumes != null) vars["progressVolumes"] = progressVolumes
        if (score != null) vars["score"] = score
        val raw = executeQuery(query, vars, token, useCache = false)
        // AniList returns HTTP 200 with an "errors" array when the mutation is rejected,
        // so a non-null body alone is not success.
        val ok = raw != null && !raw.contains("\"errors\"")
        // Only user-specific cached queries are stale after this mutation — keep the
        // public data (details, search, explore) cached to protect the request budget.
        if (ok) graphQLClient.invalidateUserQueries()
        return ok
    }

    suspend fun deleteMangaListEntry(entryId: Int, token: String): Boolean {
        val query = """
            mutation (${'$'}id: Int) { DeleteMediaListEntry(id: ${'$'}id) { deleted } }
        """.trimIndent()
        val raw = executeQuery(query, mapOf("id" to entryId), token, useCache = false)
        val ok = raw != null && !raw.contains("\"errors\"")
        // Only user-specific cached queries are stale after this mutation — keep the
        // public data (details, search, explore) cached to protect the request budget.
        if (ok) graphQLClient.invalidateUserQueries()
        return ok
    }

    /**
     * Resolve an AniList manga Media from its MAL id. Used to translate manga that arrived
     * through a MAL fallback (search/explore/detail while AniList was down) — those entries
     * carry the MAL id as their own id, which is NOT a real AniList Media id, so status
     * pushes to AniList would otherwise fail forever. Returns null when AniList is
     * unreachable or no Media has that idMal.
     */
    suspend fun findMangaByMalId(malId: Int, token: String? = null): MangaExploreMedia? {
        val query = """
            query (${'$'}idMal: Int) {
                Media(idMal: ${'$'}idMal, type: MANGA) {
                    id
                    idMal
                    title { romaji english }
                    coverImage { extraLarge large }
                }
            }
        """.trimIndent()
        // Read queries are the part of AniList that gets rate-limited/disabled during stability
        // incidents, and authenticated reads are far more likely to pass than anonymous ones —
        // use the caller's token and retry a couple of times before giving up.
        val raw = executeWithRetry(query, mapOf("idMal" to malId), token) ?: return null
        if (raw.contains("\"errors\"")) return null
        return try {
            val media = json.decodeFromString<JsonObject>(raw)["data"]?.jsonObject?.get("Media")?.jsonObject ?: return null
            val id = media["id"]?.jsonPrimitive?.content?.toIntOrNull() ?: return null
            MangaExploreMedia(
                id = id,
                idMal = media["idMal"]?.jsonPrimitive?.content?.toIntOrNull(),
                title = com.blissless.tensei.data.models.MangaTitle(
                    romaji = media["title"]?.jsonObject?.get("romaji")?.jsonPrimitive?.content,
                    english = media["title"]?.jsonObject?.get("english")?.jsonPrimitive?.content
                ),
                coverImage = com.blissless.tensei.data.models.MediaCoverImage(
                    extraLarge = media["coverImage"]?.jsonObject?.get("extraLarge")?.jsonPrimitive?.content,
                    large = media["coverImage"]?.jsonObject?.get("large")?.jsonPrimitive?.content,
                    medium = null
                )
            )
        } catch (e: Exception) {
            ErrorHandler.ignore(TAG, "findMangaByMalId parse failed", e)
            null
        }
    }

    suspend fun toggleMangaFavorite(mediaId: Int, token: String): Boolean {
        // Selection must match what the Favourite.manga field actually exposes. The previous
        // query asked for `manga { favourites }`, but `Favourite.manga` returns a
        // `MediaConnection` (with `nodes`, `edges`, `pageInfo`) — there is NO `favourites`
        // field on it. AniList rejected the query with a 400 GraphQL error
        // ("Cannot query field 'favourites' on type 'MediaConnection'"), so the mutation never
        // actually toggled the favorite on the server, and the local optimistic update got
        // reverted (the heart would flip red for a moment then go grey again).
        // Mirrors the anime mutation's selection (`anime { nodes { id } }`).
        val query = """
            mutation (${'$'}mediaId: Int) { ToggleFavourite(mangaId: ${'$'}mediaId) { manga { nodes { id } } } }
        """.trimIndent()
        val raw = executeQuery(query, mapOf("mediaId" to mediaId), token, useCache = false)
        val ok = raw != null && !raw.contains("\"errors\"")
        // Only user-specific cached queries are stale after this mutation — keep the
        // public data (details, search, explore) cached to protect the request budget.
        if (ok) graphQLClient.invalidateUserQueries()
        return ok
    }

    // ============================================
    // MAL fallbacks (used when AniList is unavailable)
    // ============================================

    internal val malMangaClient = eu.kanade.tachiyomi.network.NetworkHelper.getInstance().newClientBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
}
