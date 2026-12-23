package com.blissless.tensei.data.anime

import android.util.Log
import com.blissless.tensei.BuildConfig
import com.blissless.tensei.data.cache.CacheManager
import com.blissless.tensei.data.models.AnimeRelationsMedia
import com.blissless.tensei.data.models.AnimeRelationsResponse
import com.blissless.tensei.data.models.BatchedExploreResponse
import com.blissless.tensei.data.models.DetailedAnimeMedia
import com.blissless.tensei.data.models.DetailedAnimeResponse
import com.blissless.tensei.data.models.ExploreMedia
import com.blissless.tensei.data.models.ExploreResponse
import com.blissless.tensei.data.models.MediaListResponse
import com.blissless.tensei.data.models.MediaTag
import com.blissless.tensei.data.models.MediaTagCollectionResponse
import com.blissless.tensei.data.models.UserStatsResponse
import com.blissless.tensei.data.models.ViewerResponse
import com.blissless.tensei.data.prefs.UserPreferences
import com.blissless.tensei.network.GraphQLClient
import com.blissless.tensei.network.GraphQLConfig
import com.blissless.tensei.util.ErrorHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Handles all API calls and data fetching.
 * Optimized to use GraphQLClient for high-performance AniList requests.
 */

internal val CLIENT_IDS = listOf(BuildConfig.CLIENT_ID_ANILIST)
/** Upper bound for the pages of one schedule fetch; the fetch stops earlier when the last page has no successor. */
internal const val MAX_AIRING_PAGES = 20
/** Entries per schedule page. Must match `perPage` in the query of [fetchAiringSchedule]. */
internal const val AIRING_SCHEDULE_PAGE_SIZE = 50
internal const val ANIME_SCHEDULE_TIMEOUT_MS = 15000

/**
 * Upper bound for the random-id draws of [fetchRandomAnimeBatch]. AniList ids are
 * dense but not gap-free; drawing past the current maximum only wastes ids, drawing
 * below it misses media. A ceiling slightly above the newest ids (they grow past
 * any fixed value eventually) misses at most the newest few entries, which is
 * acceptable for a recommender and keeps the draw a single cheap uniform sample.
 */
internal const val RANDOM_ANIME_ID_CEILING = 230_000

internal val animeScheduleClient: OkHttpClient by lazy {
    eu.kanade.tachiyomi.network.NetworkHelper.getInstance().newClientBuilder()
        .connectTimeout(ANIME_SCHEDULE_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(ANIME_SCHEDULE_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .build()
}

internal val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

internal val tmdbBearerToken = BuildConfig.TMDB_API_KEY
internal val visitedOffsetIds = mutableSetOf<Int>()

// High-performance GraphQL client — ONE process-wide instance shared with the manga
// repository. A single client means ONE concurrency budget, ONE request-interval guard,
// ONE cache/dedup registry and ONE rate-limit state, instead of two independent
// clients bursting up to 10 concurrent requests into AniList's 30 req/min budget.
internal val graphQLClient = GraphQLClient(
    config = GraphQLConfig(
        maxConcurrentRequests = 5,
        minRequestIntervalMs = 150L,
        cacheDurationMs = 60 * 60 * 1000L, // 1 hour for public data
        userDataCacheDurationMs = 60 * 60 * 1000L // 1 hour for user data
    )
)

// Use longer cache for authenticated requests
internal val authCacheDuration get() = graphQLClient.getConfig().userDataCacheDurationMs

/**
 * When a public (authless) AniList call finds AniList rate limited, give up after this
 * long so the caller's MAL fallback can take over instead of waiting out the block
 * window. Public queries (search, explore, detail, schedule, tags) all have MAL
 * fallbacks wired in the viewmodels.
 *
 * Waiting in the queue, connecting and retrying are left to the client and its own
 * deadline: an outer limit of a few seconds used to cut off requests that were merely
 * slow, which on a slow connection sent every public call to the fallback.
 */
internal const val PUBLIC_QUERY_MAX_RATE_LIMIT_WAIT_MS = 2_500L

/**
 * Same limit for the requests behind a detail page the user just opened. These are
 * "priority" requests: they may use the reserve that bulk queries leave unused, and
 * when even that is spent (right after a real 429) they wait a little longer than a
 * background query before handing the screen to the MAL fallback — a detail page that
 * silently switches source is far more noticeable than a short spinner.
 */
internal const val DETAIL_QUERY_MAX_RATE_LIMIT_WAIT_MS = 20_000L

class AnimeRepository(
    internal val userPreferences: UserPreferences,
    internal val cacheManager: CacheManager
) {

    // ============================================
    // GraphQL Requests (Optimized via GraphQLClient)
    // ============================================

    suspend fun graphqlRequest(query: String, variables: Map<String, Any?>): String? {
        val token = userPreferences.authToken.value ?: return null

        val result = graphQLClient.execute(
            query = query,
            variables = variables,
            requiresAuth = true,
            authToken = token,
            clientIds = CLIENT_IDS,
            useCache = true,
            cacheDurationMs = authCacheDuration, // Use longer cache for user data
            // The previous login's token for the same account: when the primary token
            // draws a 429, the client transparently switches to it.
            fallbackAuthToken = userPreferences.secondaryAuthToken.value,
            parser = { it } // Return raw string for existing parsing logic
        )

        return result.data
    }

    suspend fun graphqlMutation(query: String, variables: Map<String, Any?>): String? {
        val token = userPreferences.authToken.value ?: return null

        val result = graphQLClient.execute(
            query = query,
            variables = variables,
            requiresAuth = true,
            authToken = token,
            clientIds = CLIENT_IDS,
            useCache = false, // Mutations should never be cached
            fallbackAuthToken = userPreferences.secondaryAuthToken.value,
            parser = { it }
        )

        return result.data
    }

    /**
     * @param priority true for a request the user is waiting in front of (a detail page):
     *   it may spend the limiter's reserve budget and waits longer before giving up.
     * @param maxRateLimitWaitMs longest rate-limit wait before the request gives up and
     *   the caller's fallback takes over.
     */
    suspend fun publicGraphqlRequest(
        query: String,
        variables: Map<String, Any?>,
        priority: Boolean = false,
        maxRateLimitWaitMs: Long? = PUBLIC_QUERY_MAX_RATE_LIMIT_WAIT_MS
    ): String? {
        val result = graphQLClient.execute(
            query = query,
            variables = variables,
            requiresAuth = false,
            clientIds = CLIENT_IDS,
            useCache = true,
            cacheDurationMs = 60 * 60 * 1000L, // 1 hour for public data
            // Fail fast when rate limited: the search/detail/explore/schedule callers
            // all have MAL fallbacks - hand over to them instead of waiting out the
            // block window with a spinner.
            maxRateLimitWaitMs = maxRateLimitWaitMs,
            priority = priority,
            parser = { it }
        )

        if (result.data == null) {
            Log.e(
                "GraphQLDebug",
                "Error code=${result.error?.code} message=${result.error?.message}" +
                    " isRateLimit=${result.error?.isRateLimit} retryCount=${result.retryCount}"
            )
        }
        return result.data
    }
    /**
     * True when AniList answers a minimal throwaway query right now. Deliberately cache-free
     * and auth-free: the fallback-recovery loop probes this while any source is stranded
     * on a MAL/AnimeSchedule fallback, so it must reflect the LIVE endpoint state rather
     * than a stale 1-hour cache or a token/session problem.
     */
    suspend fun isAniListReachable(): Boolean = withContext(Dispatchers.IO) {
        // While the rate limiter has an unexpired block, a probe would just queue behind
        // it (holding a concurrency slot) — report unreachable and let the recovery loop
        // retry after the window clears.
        if (graphQLClient.isCurrentlyLimited()) {
            Log.w("AniListRecovery", "probe skipped: client is currently rate limited")
            return@withContext false
        }
        val result = graphQLClient.execute(
            query = "query { Media(type: ANIME, sort: POPULARITY_DESC, perPage: 1) { id } }",
            variables = emptyMap(),
            requiresAuth = false,
            clientIds = CLIENT_IDS,
            useCache = false,
            maxRateLimitWaitMs = 5_000L,
            parser = { it }
        )
        val ok = result.data != null
        if (!ok) {
            Log.w("AniListRecovery", "probe failed: code=${result.error?.code} msg=${result.error?.message} rateLimit=${result.error?.isRateLimit}")
        }
        ok
    }

    // ============================================
    // User Operations
    // ============================================

    suspend fun fetchUser(): ViewerResponse? {
        val query = """
            query {
                Viewer {
                    id
                    name
                    about
                    avatar { medium large }
                    bannerImage
                    siteUrl
                    createdAt
                    statistics {
                        anime {
                            count
                            episodesWatched
                            minutesWatched
                            meanScore
                        }
                    }
                }
            }
        """.trimIndent()

        return graphqlRequest(query, emptyMap())?.let {
            try {
                json.decodeFromString<ViewerResponse>(it)
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun fetchUserStats(userId: Int): UserStatsResponse? {
        val query = $$"""
            query ($userId: Int) {
                User(id: $userId) {
                    statistics {
                        anime {
                            count
                            episodesWatched
                            minutesWatched
                            meanScore
                        }
                    }
                }
            }
        """.trimIndent()

        return graphqlRequest(query, mapOf("userId" to userId))?.let {
            try {
                json.decodeFromString<UserStatsResponse>(it)
            } catch (_: Exception) {
                null
            }
        }
    }

    // ============================================
    // Anime Lists
    // ============================================

    suspend fun fetchMediaLists(userId: Int): MediaListResponse? {
        val query = $$"""
            query ($userId: Int, $sort: [MediaListSort]) {
                MediaListCollection(userId: $userId, type: ANIME, sort: $sort) {
                    lists {
                        name
                        status
                        entries {
                            id
                            mediaId
                            progress
                            status
                            score
                            updatedAt
                            media {
                                id
                                idMal
                                title { romaji english }
                                coverImage { extraLarge }
                                bannerImage
                                episodes
                                nextAiringEpisode { episode airingAt }
                                status
                                averageScore
                                genres
                                seasonYear
                            }
                        }
                    }
                }
            }
        """.trimIndent()

        return graphqlRequest(query, mapOf("userId" to userId, "sort" to listOf("UPDATED_TIME_DESC")))?.let {
            try {
                json.decodeFromString<MediaListResponse>(it)
            } catch (_: Exception) {
                null
            }
        }
    }

    // ============================================
    // Explore Data
    // ============================================

    data class ExploreResult(val response: BatchedExploreResponse?, val error: String?)

    suspend fun fetchBatchedExploreWithError(useCache: Boolean = true): ExploreResult {
        val query = """
            query {
                // 50 entries so the search screen's trending rail and its
                // "see all" list screen (30) both fill from one batch with
                // headroom; matches the manga explore batch's page size.
                trendingNow: Page(page: 1, perPage: 50) {
                    media(type: ANIME, sort: TRENDING_DESC, isAdult: false) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        startDate { year }
                    }
                }
                featured: Page(page: 1, perPage: 10) {
                    media(type: ANIME, status: RELEASING, sort: POPULARITY_DESC) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        startDate { year }
                    }
                }
                seasonal: Page(page: 1, perPage: 50) {
                    media(type: ANIME, sort: POPULARITY_DESC, status: RELEASING) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        startDate { year }
                    }
                }
                topSeries: Page(page: 1, perPage: 50) {
                    media(type: ANIME, format: TV, sort: SCORE_DESC) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        startDate { year }
                    }
                }
                topMovies: Page(page: 1, perPage: 50) {
                    media(type: ANIME, format: MOVIE, sort: SCORE_DESC) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        startDate { year }
                    }
                }
                action: Page(page: 1, perPage: 50) {
                    media(type: ANIME, genre: "Action", sort: POPULARITY_DESC) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        startDate { year }
                    }
                }
                romance: Page(page: 1, perPage: 50) {
                    media(type: ANIME, genre: "Romance", sort: POPULARITY_DESC) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        startDate { year }
                    }
                }
                comedy: Page(page: 1, perPage: 50) {
                    media(type: ANIME, genre: "Comedy", sort: POPULARITY_DESC) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        startDate { year }
                    }
                }
                fantasy: Page(page: 1, perPage: 50) {
                    media(type: ANIME, genre: "Fantasy", sort: POPULARITY_DESC) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        startDate { year }
                    }
                }
                scifi: Page(page: 1, perPage: 50) {
                    media(type: ANIME, genre: "Sci-Fi", sort: POPULARITY_DESC) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        startDate { year }
                    }
                }
            }
        """.trimIndent()

        val rawResult = publicGraphqlRequestWithError(query, emptyMap(), useCache)
        return if (rawResult.data != null) {
            try {
                val response = json.decodeFromString<BatchedExploreResponse>(rawResult.data)
                ExploreResult(response, null)
            } catch (e: Exception) {
                ExploreResult(null, "JSON parse error: ${e.message}")
            }
        } else {
            ExploreResult(null, rawResult.error ?: "Unknown error")
        }
    }

    suspend fun publicGraphqlRequestWithError(query: String, variables: Map<String, Any?> = emptyMap(), useCache: Boolean = true): PublicGraphqlResult {
        val result = graphQLClient.execute(
            query = query,
            variables = variables,
            requiresAuth = false,
            clientIds = CLIENT_IDS,
            useCache = useCache,
            // Same fail-fast as publicGraphqlRequest: hand over to the MAL fallback
            // instead of spinning out the rate-limit window.
            maxRateLimitWaitMs = PUBLIC_QUERY_MAX_RATE_LIMIT_WAIT_MS,
            parser = { it }
        )

        return if (result.data != null) {
            PublicGraphqlResult(result.data, null)
        } else {
            PublicGraphqlResult(null, result.error?.message ?: "Unknown GraphQL error")
        }
    }

    data class PublicGraphqlResult(val data: String?, val error: String?)

    // ============================================
    // Airing Schedule
    // ============================================











    suspend fun searchAnime(searchQuery: String): List<ExploreMedia> {
        if (searchQuery.isBlank()) return emptyList()

        val query = $$"""
            query ($search: String) {
                Page(page: 1, perPage: 20) {
                    media(search: $search, type: ANIME, sort: POPULARITY_DESC) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        isAdult
                        startDate { year }
                        format
                    }
                }
            }
        """.trimIndent()

        return publicGraphqlRequest(query, mapOf("search" to searchQuery))?.let {
            try {
                val data = json.decodeFromString<ExploreResponse>(it)
                data.data.Page.media
            } catch (_: Exception) {
                emptyList()
            }
        } ?: emptyList()
    }

    suspend fun searchAnimeAdvanced(
        search: String? = null,
        genres: List<String>? = null,
        tags: List<String>? = null,
        format: String? = null,
        status: String? = null,
        season: String? = null,
        seasonYear: Int? = null,
        sort: String = "POPULARITY_DESC",
        isAdult: Boolean? = null,
        page: Int = 1,
        perPage: Int = 30
    ): List<ExploreMedia> {
        val varDeclarations = mutableListOf($$"$sort: [MediaSort]", $$"$page: Int",
            $$"$perPage: Int"
        )
        val varValues = mutableMapOf<String, Any?>(
            "sort" to listOf(sort),
            "page" to page,
            "perPage" to perPage
        )
        val mediaArgs = mutableListOf("type: ANIME", $$"sort: $sort")
        if (search != null) {
            varDeclarations.add(0, $$"$search: String")
            mediaArgs.add(0, $$"search: $search")
            varValues["search"] = search
        }

        fun addFilter(varName: String, varType: String, argName: String, value: Any?) {
            if (value != null) {
                varDeclarations.add($$"$$$varName: $$varType")
                mediaArgs.add($$"$$argName: $$$varName")
                varValues[varName] = value
            }
        }

        addFilter("genre_in", "[String]", "genre_in", genres)
        addFilter("tag_in", "[String]", "tag_in", tags)
        addFilter("season", "MediaSeason", "season", season)
        addFilter("seasonYear", "Int", "seasonYear", seasonYear)
        addFilter("format", "MediaFormat", "format", format)
        addFilter("status", "MediaStatus", "status", status)
        addFilter("isAdult", "Boolean", "isAdult", isAdult)

        val query = $$"""
            query ($${varDeclarations.joinToString(", ")}) {
                Page(page: $page, perPage: $perPage) {
                    media($${mediaArgs.joinToString("\n                        ")}) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        isAdult
                        startDate { year }
                        format
                    }
                }
            }
        """.trimIndent()

        val response = publicGraphqlRequest(query, varValues)
        // null when AniList could not be reached or its answer could not be read. An empty
        // list is a normal answer for a term that matches nothing, not a failed request.
        val parsed: List<ExploreMedia>? = response?.let {
            try {
                val data = json.decodeFromString<ExploreResponse>(it)
                data.data.Page.media
            } catch (e: Exception) {
                Log.e("SearchDebug", "Parse error: ${e.message}")
                Log.e("SearchDebug", "Response: ${it.take(1000)}")
                null
            }
        }
        if (parsed == null) {
            Log.e("SearchDebug", "AniList search failed — using the MAL fallback")
            if (search != null || genres != null || format != null || status != null || seasonYear != null) {
                if (genres == null && format == null && status == null && seasonYear == null && !tags.isNullOrEmpty()) {
                    Log.w("SearchDebug", "AniList search failed — MAL cannot filter by tags alone")
                    return emptyList()
                }
                Log.w("SearchDebug", "Using MAL filtered fallback for '$search'")
                return searchAnimeMalFiltered(search, genres, format, status, seasonYear, page, perPage)
            }
            Log.w("SearchDebug", "Using MAL ranking fallback")
            return searchAnimeMalRankingFallback(page, perPage)
        }
        return parsed
    }

    /**
     * Uniform random sample of the anime catalogue for the random recommender.
     *
     * AniList has no server-side random, and a plain Page browse always comes back
     * in id order, so any single page (or any sort) only ever covers the slice of
     * media that ordering favors — POPULARITY_DESC, the old default, kept the pick
     * inside the ~50 most popular shows. Instead we draw [idCount] uniform random
     * ids from the full id range and ask AniList for the ones that exist, with the
     * user's filters applied server-side. No sort: the match order is irrelevant
     * because the caller picks uniformly from the returned list.
     *
     * The year filter uses startDate bounds (year through year+1) rather than
     * seasonYear, so every release year on record (back to 1917) is selectable;
     * seasonYear is null for pre-seasonal entries and would drop them.
     */
    suspend fun fetchRandomAnimeBatch(
        genres: List<String>? = null,
        tags: List<String>? = null,
        format: String? = null,
        status: String? = null,
        startYear: Int? = null,
        endYear: Int? = null,
        isAdult: Boolean? = false,
        idCount: Int = 400
    ): List<ExploreMedia> {
        val varDeclarations = mutableListOf(
            $$"$idIn: [Int]", $$"$page: Int", $$"$perPage: Int"
        )
        val varValues = mutableMapOf<String, Any?>(
            "idIn" to List(idCount) { Random.nextInt(1, RANDOM_ANIME_ID_CEILING) },
            "page" to 1,
            "perPage" to idCount
        )
        val mediaArgs = mutableListOf("type: ANIME", $$"id_in: $idIn")

        fun addFilter(varName: String, varType: String, argName: String, value: Any?) {
            if (value != null) {
                varDeclarations.add($$"$$$varName: $$varType")
                mediaArgs.add($$"$$argName: $$$varName")
                varValues[varName] = value
            }
        }

        addFilter("genre_in", "[String]", "genre_in", genres)
        addFilter("tag_in", "[String]", "tag_in", tags)
        addFilter("format", "MediaFormat", "format", format)
        addFilter("status", "MediaStatus", "status", status)
        // Bounds are strictly greater/lesser FuzzyDateInts: the lower bound must
        // sit on Dec 31 of (year-1) so Jan 1 releases are included, and the upper
        // on Jan 1 of (year+1) so the year ends there.
        addFilter("startDate_greater", "FuzzyDateInt", "startDate_greater", startYear?.let { (it - 1) * 10_000 + 1231 })
        addFilter("startDate_lesser", "FuzzyDateInt", "startDate_lesser", endYear?.let { (it + 1) * 10_000 + 101 })
        addFilter("isAdult", "Boolean", "isAdult", isAdult)

        val query = $$"""
            query ($${varDeclarations.joinToString(", ")}) {
                Page(page: $page, perPage: $perPage) {
                    media($${mediaArgs.joinToString("\n                        ")}) {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        startDate { year }
                        isAdult
                        format
                    }
                }
            }
        """.trimIndent()

        val response = publicGraphqlRequest(query, varValues)
        return response?.let {
            try {
                val data = json.decodeFromString<ExploreResponse>(it)
                data.data.Page.media
            } catch (e: Exception) {
                Log.e("RandomAnime", "Random batch parse error: ${e.message}")
                emptyList()
            }
        } ?: emptyList()
    }

    /**
     * MAL search fallback that also honors year/format/genre/status filters.
     * MAL's v2 search endpoint silently ignores every filter except the text query,
     * so they are applied client-side against each returned node's metadata. Blank
     * queries use a ranking pool derived from the format/status filters so a
     * filtered browse still gets sensible seed data. AniList "tag" filters have no
     * MAL equivalent and are dropped here (caller guards tags-only queries).
     */














    suspend fun fetchAllTags(): List<MediaTag> {
        val response = publicGraphqlRequest(GraphqlQueries.GET_ALL_TAGS, emptyMap())
        return response?.let {
            try {
                json.decodeFromString<MediaTagCollectionResponse>(it).data.MediaTagCollection
            } catch (e: Exception) {
                Log.e("TagDebug", "Parse error: ${e.message}")
                emptyList()
            }
        } ?: emptyList()
    }
    
    suspend fun findAnimeByMalId(malId: Int): ExploreMedia? {
        val query = $$"""
            query ($malId: Int) {
                Page(page: 1, perPage: 1) {
                    media(type: ANIME, idMal: $malId) {
                        id
                        idMal
                        title { romaji english native }
                        coverImage { extraLarge }
                        bannerImage
                        episodes
                        nextAiringEpisode { episode airingAt }
                        status
                        averageScore
                        genres
                        seasonYear
                        isAdult
                        startDate { year }
                        format
                    }
                }
            }
        """.trimIndent()

        return publicGraphqlRequest(
            query,
            mapOf("malId" to malId),
            priority = true,
            maxRateLimitWaitMs = DETAIL_QUERY_MAX_RATE_LIMIT_WAIT_MS
        )?.let {
            try {
                val data = json.decodeFromString<ExploreResponse>(it)
                data.data.Page.media.firstOrNull()
            } catch (_: Exception) {
                null
            }
        }
    }

    // ============================================
    // Detailed Anime
    // ============================================

    /** Lightweight airing state for one anime: what episode airs next, when, and the total. */
    data class AiringProgress(
        val nextEpisode: Int?,
        val airingAt: Long?,
        val episodes: Int?
    )

    /**
     * Fetch the airing progress (next airing episode + episode count) for MANY anime in a
     * SINGLE request.
     *
     * refreshReleasingAnimeProgress used to call the full fetchDetailedAnime for EVERY
     * airing show — the heaviest query in the app (characters, staff, relations,
     * recommendations) fired once per show on every home load, easily eating a third of
     * AniList's 30 req/min budget just to read nextAiringEpisode. This query returns
     * exactly the two fields needed for up to 50 shows at once.
     */
    suspend fun fetchAiringProgressForMedia(ids: Collection<Int>): Map<Int, AiringProgress> {
        if (ids.isEmpty()) return emptyMap()
        val query = $$"""
            query ($ids: [Int]) {
                Page(page: 1, perPage: 50) {
                    media(id_in: $ids, type: ANIME) {
                        id
                        episodes
                        nextAiringEpisode { episode airingAt }
                    }
                }
            }
        """.trimIndent()

        val result = mutableMapOf<Int, AiringProgress>()
        ids.distinct().chunked(50).forEach { chunk ->
            val raw = publicGraphqlRequest(query, mapOf("ids" to chunk)) ?: return@forEach
            try {
                val root = json.parseToJsonElement(raw).jsonObject
                val mediaArray = root["data"]?.jsonObject?.get("Page")?.jsonObject?.get("media")?.jsonArray
                    ?: return@forEach
                for (element in mediaArray) {
                    val media = element.jsonObject
                    val id = media["id"]?.jsonPrimitive?.content?.toIntOrNull() ?: continue
                    val next = media["nextAiringEpisode"]?.jsonObject
                    result[id] = AiringProgress(
                        nextEpisode = next?.get("episode")?.jsonPrimitive?.content?.toIntOrNull(),
                        airingAt = next?.get("airingAt")?.jsonPrimitive?.content?.toLongOrNull(),
                        episodes = media["episodes"]?.jsonPrimitive?.content?.toIntOrNull()
                    )
                }
            } catch (e: Exception) {
                ErrorHandler.report("AnimeRepository", "fetchAiringProgressForMedia parse failed", e)
            }
        }
        return result
    }

    suspend fun fetchDetailedAnime(animeId: Int): DetailedAnimeMedia? {
        val query = $$"""
            query ($id: Int) {
                Media(id: $id, type: ANIME) {
                    id
                    idMal
                    title { romaji english native }
                    coverImage { extraLarge }
                    bannerImage
                    description(asHtml: false)
                    episodes
                    duration
                    status
                    averageScore
                    popularity
                    favourites
                    genres
                    tags {
                        name
                        rank
                        isMediaSpoiler
                        description
                        isAdult
                    }
                    season
                    seasonYear
                    format
                    source
                    studios(isMain: true) { nodes { id name } }
                    startDate { year month day }
                    endDate { year month day }
                    nextAiringEpisode { episode airingAt }
                    isAdult
                    # perPage caps the fetched page; pageInfo.total carries the real
                    # cast/staff size so the detail screen's count pill is not limited
                    # to the fetched page.
                    characters(perPage: 25) {
                        pageInfo { total }
                        nodes {
                            id
                            name { full }
                            image { large }
                        }
                    }
                    trailer {
                        id
                        site
                    }
                    staff(perPage: 25) {
                        pageInfo { total }
                        edges {
                            node {
                                id
                                name { full }
                                image { large }
                            }
                            role
                        }
                    }
                    relations {
                        edges {
                            relationType
                            node {
                                id
                                title { romaji english }
                                coverImage { extraLarge }
                                episodes
                                averageScore
                                format
                                nextAiringEpisode { episode }
                            }
                        }
                    }
                    recommendations(perPage: 20) {
                        nodes {
                            mediaRecommendation {
                                id
                                idMal
                                title { romaji english }
                                coverImage { extraLarge }
                                bannerImage
                                episodes
                                nextAiringEpisode { episode }
                                averageScore
                                genres
                                seasonYear
                                format
                            }
                        }
                    }
                }
            }
        """.trimIndent()

        // The user is waiting in front of this page: send it as a priority request so a
        // burst of background queries cannot push it onto the MAL fallback, and only hand
        // over to MAL when AniList really cannot answer (see publicGraphqlRequest).
        val response = publicGraphqlRequest(
            query,
            mapOf("id" to animeId),
            priority = true,
            maxRateLimitWaitMs = DETAIL_QUERY_MAX_RATE_LIMIT_WAIT_MS
        )
        if (response == null) {
            Log.w("AnimeDetailDebug", "fetchDetailedAnime failed for id=$animeId (handing over to MAL fallback)")
            return null
        }
        return response.let { body ->
            try {
                val data = json.decodeFromString<DetailedAnimeResponse>(body)
                data.data.Media
            } catch (e: Exception) {
                Log.e("AnimeDetailDebug", "fetchDetailedAnime PARSE FAILED id=$animeId: ${e::class.simpleName}: ${e.message}", e)
                null
            }
        }
    }

    suspend fun fetchAnimeRelationsForOffset(animeId: Int): AnimeRelationsMedia? {
        val query = $$"""
            query ($id: Int!) {
                Media(id: $id, type: ANIME) {
                    id
                    title { romaji english }
                    episodes
                    format
                    nextAiringEpisode { episode }
                    relations {
                        edges {
                            relationType
                            node {
                                id
                                title { romaji english }
                                episodes
                                type
                                format
                                nextAiringEpisode { episode }
                            }
                        }
                    }
                }
            }
        """.trimIndent()

        return publicGraphqlRequest(
            query,
            mapOf("id" to animeId),
            priority = true,
            maxRateLimitWaitMs = DETAIL_QUERY_MAX_RATE_LIMIT_WAIT_MS
        )?.let {
            try {
                json.decodeFromString<AnimeRelationsResponse>(it).data.Media
            } catch (e: Exception) { ErrorHandler.report("AnimeRepository", "operation failed, returning null", e); null }
        }
    }

    // ============================================
    // Mutations
    // ============================================





























        
}

class AiringScheduleApiDownException : Exception()
class AnimeScheduleUnavailableException : Exception()

