package com.blissless.tensei.data.anime

import android.util.Log
import com.blissless.tensei.data.models.AnimeEpisodeCountResponse
import com.blissless.tensei.data.models.AnimeRecommendationsResponse
import com.blissless.tensei.data.models.AnimeRelation
import com.blissless.tensei.data.models.AnimeRelationsResponse
import com.blissless.tensei.data.models.TmdbEpisode
import com.blissless.tensei.data.models.TmdbSearchResponse
import com.blissless.tensei.data.models.TmdbSearchResult
import com.blissless.tensei.data.models.TmdbSeason
import com.blissless.tensei.data.models.TmdbSeasonDetails
import com.blissless.tensei.data.models.TmdbTvDetails
import com.blissless.tensei.network.Endpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

/**
 * TMDB episode metadata fetching logic for [AnimeRepository].
 *
 * Extracted from AnimeRepository.kt. This is the largest self-contained
 * concern in the repository: fetching and reconciling episode metadata
 * from TheMovieDB (TMDB) for anime titles.
 *
 * The flow:
 *   1. Search TMDB for the anime title (TV vs movie endpoint based on format)
 *   2. Pick the best match using title similarity + genre heuristics
 *   3. Fetch all seasons in parallel
 *   4. Calculate the episode offset (handles multi-season anime, prequel
 *      recursion via AniList, and Aniwatch fallback for ambiguous cases)
 *   5. Build a flat episode list with titles, descriptions, and airing status
 *
 * Public API unchanged. Internal helpers marked `internal` so they can be
 * shared across the file boundary while staying hidden from outside the
 * module.
 */

    // tmdbBearerToken and visitedOffsetIds remain in AnimeRepository.kt as internal vals.

suspend fun AnimeRepository.fetchTmdbEpisodes(
        animeTitle: String,
        animeId: Int,
        animeYear: Int? = null,
        animeFormat: String? = null,
        latestAiredEpisode: Int = Int.MAX_VALUE,
        animeEpisodes: Int? = null,
        alternateTitles: List<String> = emptyList()
    ): List<TmdbEpisode> = withContext(Dispatchers.IO) {
        try {
            // Detect format from title if not provided
            val detectedFormat = animeFormat ?: detectFormatFromTitle(animeTitle)

            // AniList's primary title is usually romaji, which TMDB indexes poorly. Try every
            // known title variant (and a punctuation-stripped form) until one produces results,
            // then score against that same variant so title similarity stays meaningful.
            val candidates = LinkedHashSet<String>()
            fun addCandidate(value: String?) {
                val trimmed = value?.trim().orEmpty()
                if (trimmed.isNotBlank()) candidates.add(trimmed)
                strippedTitle(trimmed).takeIf { it.isNotBlank() }?.let { candidates.add(it) }
            }
            addCandidate(extractBaseTitle(animeTitle))
            addCandidate(animeTitle)
            alternateTitles.forEach { addCandidate(it) }
            if (animeYear != null) {
                candidates.toList().forEach { addCandidate("$it $animeYear") }
            }

            var matchedTitle = animeTitle
            var searchResults = emptyList<TmdbSearchResult>()
            // Three candidates are searched at a time. The first one in the order above that
            // has results is used, as when they were searched one after the other; a title
            // that TMDB does not know in its first forms no longer pays for every attempt.
            for (wave in candidates.chunked(SEARCH_CANDIDATES_AT_ONCE)) {
                val found = coroutineScope {
                    wave.map { candidate ->
                        async { candidate to searchTmdb(candidate, detectedFormat) }
                    }.awaitAll()
                }.firstOrNull { it.second.isNotEmpty() }
                if (found != null) {
                    matchedTitle = found.first
                    searchResults = found.second
                    break
                }
            }
            if (searchResults.isEmpty()) {
                Log.w("TmdbDebug", "fetchTmdbEpisodes: no results for animeId=$animeId candidates=$candidates")
                return@withContext emptyList()
            }

            val rankedMatches = searchResults
                .mapNotNull { result ->
                    val name = result.name ?: result.title ?: result.original_name ?: return@mapNotNull null
                    val score = tmdbCandidateScore(result, matchedTitle, animeYear, animeEpisodes)
                    result to score
                }
                .sortedByDescending { it.second }
                .map { it.first }
                .ifEmpty { listOfNotNull(findBestMatch(searchResults, matchedTitle, animeYear)) }

            var bestMatch = rankedMatches.firstOrNull()
            if (bestMatch == null) {
                Log.w("TmdbDebug", "fetchTmdbEpisodes: no acceptable match for animeId=$animeId title=$matchedTitle results=${searchResults.size}")
                return@withContext emptyList()
            }
            Log.i("TmdbDebug", "fetchTmdbEpisodes: animeId=$animeId title=$matchedTitle year=$animeYear eps=$animeEpisodes latest=$latestAiredEpisode ranked: " +
                rankedMatches.take(3).joinToString(", ") { "${it.name ?: it.title ?: "?"}/${it.id}" })

            // Check if this is a movie (has title field) vs TV show (has name field)
            val isMovieResult = bestMatch.title != null && bestMatch.name == null
            val originalLower = animeTitle.lowercase()
            val wantsSpecial = listOf("special", "theater", "theatre", "gekijo", "??", "ova", "ona", "recap", "movie", "film").any { originalLower.contains(it) }
            val isTvSeries = (detectedFormat == null || detectedFormat == "TV") && ((animeEpisodes ?: 0) > 1 || !wantsSpecial)

            if (isMovieResult) {
                if (isTvSeries) {
                    // TV search returned nothing and we fell back to a movie endpoint result.
                    // Collapsing a long-running series into a handful of "movie" episodes is
                    // worse than showing no TMDB metadata (e.g. One Piece showing 4 eps).
                    Log.w("TmdbDebug", "fetchTmdbEpisodes: rejecting movie TMDB result for TV series animeId=$animeId title=$animeTitle match=${bestMatch.title} animeEpisodes=$animeEpisodes")
                    return@withContext emptyList()
                }
                // For movies, return a single "episode" - just fetch basic info.
                // Multi-part films (e.g. 5 Centimeters per Second = 3 segments) expand
                // to the anime's total episode count when they're listed with one on AniList.
                val movieEpCount = (animeEpisodes?.takeIf { it > 0 } ?: 1)
                return@withContext (1..movieEpCount).map { n ->
                    TmdbEpisode(
                        episode = n,
                        title = bestMatch.title,
                        description = bestMatch.overview ?: "",
                        image = bestMatch.poster_path?.let { Endpoints.Tmdb.imageUrl(it) }
                    )
                }
            }

            // Continue with TV show logic. If the top match is an implausibly small TV entry
            // for a long-running series (e.g. "One Piece Straw Hat Theater"), try other candidates.
            // AniList's `episodes` is null for long-running airing series (One Piece!), which
            // used to disable the "implausibly small" guard entirely — a 5-episode spin-off or
            // the 8-episode live-action could then be selected for a 1180-episode series. The
            // latest aired episode is a lower bound for the count, so feed it into the guard.
            val expectedEpisodes = maxOf(
                animeEpisodes ?: 0,
                if (latestAiredEpisode == Int.MAX_VALUE) 0 else latestAiredEpisode
            )
            var tvDetails: TmdbTvDetails? = null
            var selectedMatch: TmdbSearchResult? = null
            for ((index, candidate) in rankedMatches.take(8).withIndex()) {
                if (candidate.title != null && candidate.name == null) continue
                // A transient details failure on the TOP-ranked (most likely correct)
                // candidate must not silently fall through to a lower-ranked wrong
                // entry — a 5-episode spin-off winning this way is how "One Piece
                // shows 4 episodes" happened. Retry the top candidate once.
                val details = fetchTvDetails(candidate.id)
                    ?: (if (index == 0) fetchTvDetails(candidate.id) else null)
                    ?: continue
                val candidateName = (details.name ?: candidate.name ?: "").lowercase()
                val markedSpecial = listOf("theater", "theatre", "gekijo", "??", "special", "recap", "omake", "chibi", "straw hat", "mugiwara", "???").any { candidateName.contains(it) || (details.original_name ?: "").lowercase().contains(it) }
                val tooSmallForKnownSeries = isTvSeries && expectedEpisodes >= 50 && details.number_of_episodes in 1 until minOf(expectedEpisodes, 50)
                // Unaired future entries (e.g. an announced remake with 0 listed episodes)
                // can never supply episodes for a series we already know has some.
                val hasNoEpisodes = expectedEpisodes > 0 && details.number_of_episodes <= 0
                val looksLikeWrongSpecial = !wantsSpecial && markedSpecial && details.number_of_episodes < 100
                if (tooSmallForKnownSeries || hasNoEpisodes || looksLikeWrongSpecial) {
                    Log.w("TmdbDebug", "fetchTmdbEpisodes: skipping implausible TMDB candidate for animeId=$animeId title=$animeTitle candidate=${details.name}/${candidate.id} eps=${details.number_of_episodes} expected=${expectedEpisodes} markedSpecial=$markedSpecial")
                    continue
                }
                tvDetails = details
                selectedMatch = candidate
                break
            }
            if (tvDetails == null || selectedMatch == null) {
                Log.w("TmdbDebug", "fetchTmdbEpisodes: no plausible TMDB TV match for animeId=$animeId title=$animeTitle")
                return@withContext emptyList()
            }
            bestMatch = selectedMatch
            
            // Check if this looks like anime vs live action for Chinese titles
            val isChineseTitle = animeTitle.toCharArray().any { it.code in 0x4E00..0x9FFF || it.code in 0x3400..0x4DBF }
            val totalEpisodes = tvDetails.number_of_episodes
            
            // If it's a Chinese title with very few episodes (like 12), try to find one with more episodes
            if (isChineseTitle && totalEpisodes in 1..24 && searchResults.size > 1) {
                // Find result with highest ID (likely animation, higher ID = newer)
                val betterMatch = searchResults
                    .filter { it.id != bestMatch.id }
                    .maxByOrNull { it.id }
                if (betterMatch != null) {
                    val altTvDetails = fetchTvDetails(betterMatch.id)
                    if (altTvDetails != null && altTvDetails.number_of_episodes > totalEpisodes) {
                        // Use offset 0 since we already picked the correct entry (Season 1)
                        val betterSortedSeasons = altTvDetails.seasons.filter { it.season_number > 0 }.sortedBy { it.season_number }
                        val betterMaxEps = altTvDetails.number_of_episodes
                        val betterAllSeasonDetails = fetchAllSeasonsBounded(altTvDetails.id, betterSortedSeasons)

                        val result = buildEpisodesFromPool(betterAllSeasonDetails, 0, latestAiredEpisode, betterMaxEps)
                        return@withContext result
                    }
                }
            }

            // Fetch all seasons with BOUNDED concurrency. Firing every season request at
            // once — long-running shows have 20+ seasons, One Piece has 23 — saturates the
            // mobile connection pool, most requests time out, and the pool comes back
            // empty; the episode list then degraded to placeholder rows with no titles.
            // Four at a time still overlaps network latency but completes reliably.
            val sortedSeasons = tvDetails.seasons.filter { it.season_number > 0 }.sortedBy { it.season_number }
            val allSeasonDetails = fetchAllSeasonsBounded(tvDetails.id, sortedSeasons)

            val (episodeOffset, maxEpisodes) = calculateEpisodeOffset(tvDetails, allSeasonDetails, animeTitle, animeId, bestMatch.name, searchResults.size, animeEpisodes)

            val result = buildEpisodesFromPool(allSeasonDetails, episodeOffset, latestAiredEpisode, maxEpisodes)
            val expected = (animeEpisodes ?: 0).takeIf { it > 0 } ?: maxEpisodes
            if (expected >= 50 && result.size in 1 until minOf(expected, 25)) {
                Log.w("TmdbDebug", "fetchTmdbEpisodes: rejecting implausibly small TMDB episode list for animeId=$animeId title=$animeTitle expected=$expected got=${result.size} tmdb=${tvDetails.name}/${bestMatch.id}")
                return@withContext emptyList()
            }
            Log.i("TmdbDebug", "fetchTmdbEpisodes: animeId=$animeId title=$animeTitle episodes=${result.size} expected=$expected offset=$episodeOffset tmdb=${tvDetails.name}/${bestMatch.id}")
            result
        } catch (e: Exception) {
            Log.e("TmdbDebug", "fetchTmdbEpisodes failed for animeId=$animeId title=$animeTitle", e)
            emptyList()
        }
    }

internal fun AnimeRepository.searchTmdb(title: String, format: String? = null): List<TmdbSearchResult> {
        return try {
            val encodedTitle = URLEncoder.encode(title, "UTF-8")
            // Detect movie based on format or title patterns
            val isMovie = format == "MOVIE" || format == "OVA" || format == "ONA" || format == "SPECIAL" ||
                          title.contains("Movie", ignoreCase = true) ||
                          title.contains("OVA", ignoreCase = true) ||
                          title.contains("ONA", ignoreCase = true) ||
                          title.contains("Special", ignoreCase = true) ||
                          title.contains("Film", ignoreCase = true)
            
            val results = mutableListOf<TmdbSearchResult>()
            
            if (isMovie) {
                // Use search/movie endpoint for movies
                val movieUrl = URL(Endpoints.Tmdb.searchMovie(encodedTitle))
                val movieConnection = (movieUrl.openConnection() as HttpsURLConnection).apply {
                    readTimeout = 15000
                    connectTimeout = 15000
                    requestMethod = "GET"
                    setRequestProperty("Authorization", "Bearer $tmdbBearerToken")
                    setRequestProperty("accept", "application/json")
                }
                if (movieConnection.responseCode == 200) {
                    val response = movieConnection.inputStream.bufferedReader().readText()
                    val searchResponse = json.decodeFromString<TmdbSearchResponse>(response)
                    results.addAll(searchResponse.results)
                } else {
                    Log.w("TmdbDebug", "searchMovie HTTP ${movieConnection.responseCode} for '$title'")
                }
                movieConnection.disconnect()
                
                // If no movie results, try TV endpoint as fallback
                if (results.isEmpty()) {
                    val tvUrl = URL(Endpoints.Tmdb.searchTv(encodedTitle))
                    val tvConnection = (tvUrl.openConnection() as HttpsURLConnection).apply {
                        readTimeout = 15000
                        connectTimeout = 15000
                        requestMethod = "GET"
                        setRequestProperty("Authorization", "Bearer $tmdbBearerToken")
                        setRequestProperty("accept", "application/json")
                    }
                    if (tvConnection.responseCode == 200) {
                        val response = tvConnection.inputStream.bufferedReader().readText()
                        results.addAll(json.decodeFromString<TmdbSearchResponse>(response).results)
                    } else {
                        Log.w("TmdbDebug", "searchTv HTTP ${tvConnection.responseCode} for '$title'")
                    }
                    tvConnection.disconnect()
                }
            } else {
                // Use search/tv endpoint for TV series - this searches by title properly
                val tvUrl = URL(Endpoints.Tmdb.searchTv(encodedTitle))
                val tvConnection = (tvUrl.openConnection() as HttpsURLConnection).apply {
                    readTimeout = 15000
                    connectTimeout = 15000
                    requestMethod = "GET"
                    setRequestProperty("Authorization", "Bearer $tmdbBearerToken")
                    setRequestProperty("accept", "application/json")
                }
                if (tvConnection.responseCode == 200) {
                    val response = tvConnection.inputStream.bufferedReader().readText()
                    results.addAll(json.decodeFromString<TmdbSearchResponse>(response).results)
                } else {
                    Log.w("TmdbDebug", "searchTv HTTP ${tvConnection.responseCode} for '$title'")
                }
                tvConnection.disconnect()
                
                // If no TV results, try movie endpoint as fallback
                if (results.isEmpty()) {
                    val movieUrl = URL(Endpoints.Tmdb.searchMovie(encodedTitle))
                    val movieConnection = (movieUrl.openConnection() as HttpsURLConnection).apply {
                        readTimeout = 15000
                        connectTimeout = 15000
                        requestMethod = "GET"
                        setRequestProperty("Authorization", "Bearer $tmdbBearerToken")
                        setRequestProperty("accept", "application/json")
                    }
                    if (movieConnection.responseCode == 200) {
                        val response = movieConnection.inputStream.bufferedReader().readText()
                        results.addAll(json.decodeFromString<TmdbSearchResponse>(response).results)
                    } else {
                        Log.w("TmdbDebug", "searchMovie HTTP ${movieConnection.responseCode} for '$title'")
                    }
                    movieConnection.disconnect()
                }
            }
            
            results
        } catch (e: Exception) {
            Log.e("TmdbDebug", "searchTmdb failed for title='$title' format=$format", e)
            emptyList() 
        }
    }

internal fun AnimeRepository.fetchTvDetails(tmdbId: Int): TmdbTvDetails? {
    return try {
        openTmdbConnection(URL(Endpoints.Tmdb.tvDetails(tmdbId))) { connection ->
            if (connection.responseCode == 200) {
                val response = connection.inputStream.bufferedReader().readText()
                json.decodeFromString<TmdbTvDetails>(response)
            } else {
                Log.w("TmdbDebug", "fetchTvDetails HTTP ${connection.responseCode} for tmdbId=$tmdbId")
                null
            }
        }
    } catch (e: Exception) {
        Log.e("TmdbDebug", "fetchTvDetails failed for tmdbId=$tmdbId", e)
        null
    }
}

internal suspend fun AnimeRepository.fetchSeason(tvId: Int, seasonNumber: Int): TmdbSeasonDetails? = withContext(Dispatchers.IO) {
    try {
        val urlStr = Endpoints.Tmdb.season(tvId, seasonNumber)
        openTmdbConnection(URL(urlStr)) { connection ->
            val responseCode = connection.responseCode
            if (responseCode == 200) {
                val response = connection.inputStream.bufferedReader().readText()
                json.decodeFromString<TmdbSeasonDetails>(response)
            } else {
                Log.w("TmdbDebug", "Season $seasonNumber: HTTP $responseCode for $urlStr")
                null
            }
        }
    } catch (e: Exception) {
        Log.e("TmdbDebug", "Season $seasonNumber error: ${e.message}")
        null
    }
}

/**
 * Fetch every season of a TMDB entry with BOUNDED concurrency (4 requests in flight),
 * plus one sequential retry pass for seasons that still failed.
 *
 * The old code launched ALL season requests at once. Long-running shows have 20+
 * seasons (One Piece: 23) — that burst saturates the mobile connection pool, most
 * requests time out, and [buildEpisodesFromPool] receives an empty pool, degrading
 * the whole episode list to placeholder rows without titles.
 */
internal suspend fun AnimeRepository.fetchAllSeasonsBounded(
    tvId: Int,
    sortedSeasons: List<TmdbSeason>
): List<TmdbSeasonDetails> {
    val fetched = mutableListOf<TmdbSeasonDetails>()
    for (chunk in sortedSeasons.chunked(4)) {
        val details = coroutineScope {
            chunk.map { season ->
                async { fetchSeason(tvId, season.season_number) }
            }.awaitAll()
        }
        fetched.addAll(details.filterNotNull())
    }
    // One sequential retry pass for seasons that failed in the burst — a transient
    // timeout must not permanently punch a hole in the episode pool.
    val have = fetched.map { it.season_number }.toSet()
    for (season in sortedSeasons) {
        if (season.season_number !in have) {
            fetchSeason(tvId, season.season_number)?.let { fetched.add(it) }
        }
    }
    return fetched.sortedBy { it.season_number }
}

internal fun AnimeRepository.buildEpisodesFromPool(
        allSeasonDetails: List<TmdbSeasonDetails>,
        episodeOffset: Int,
        latestAiredEpisode: Int,
        maxEpisodes: Int
    ): List<TmdbEpisode> {
        val allEpisodes = mutableListOf<TmdbEpisode>()
        var absoluteIndex = 1

        // First, collect all episodes from TMDB
        data class EpisodeData(val relativeNum: Int, val title: String?, val description: String?, val image: String?)
        val tmdbEpisodes = mutableListOf<EpisodeData>()
        
        for (season in allSeasonDetails) {
            for (episode in season.episodes) {
                val isTarget = if (maxEpisodes > 0) {
                    absoluteIndex > episodeOffset && absoluteIndex <= (episodeOffset + maxEpisodes)
                } else {
                    absoluteIndex > episodeOffset
                }

                if (isTarget) {
                    val relativeNum = absoluteIndex - episodeOffset
                    val title = if (episode.name != null && !episode.name.startsWith("Episode", ignoreCase = true)) {
                        episode.name
                    } else null
                    val image = episode.still_path?.let { Endpoints.Tmdb.imageUrl(it) }
                    
                    tmdbEpisodes.add(EpisodeData(relativeNum, title, episode.overview, image))
                }
                absoluteIndex++
            }
        }
        
        // Calculate how many episodes TMDB returned
        val tmdbEpisodeCount = tmdbEpisodes.size
        val expectedEpisodeCount = if (maxEpisodes > 0) maxEpisodes else tmdbEpisodeCount
        
        // Add TMDB episodes with proper airing status
        for ((relativeNum, title, description, image) in tmdbEpisodes) {
            val hasAired = latestAiredEpisode == Int.MAX_VALUE || relativeNum <= latestAiredEpisode
            
            allEpisodes.add(TmdbEpisode(
                episode = relativeNum,
                title = title ?: "Episode $relativeNum",
                description = if (hasAired) (description ?: "") else "",
                image = image
            ))
        }
        
        // If TMDB doesn't have enough episodes, generate placeholders for long-running series.
        // Cap to a sane window: some long-running titles (e.g. One Piece) can otherwise be
        // expanded to 1000+ placeholder rows from a stale/wrong episode-count source. Even
        // with the latest aired episode known, never fabricate more than 200 rows past the
        // real TMDB data.
        val safeExpected = if (expectedEpisodeCount > 2000) 0 else expectedEpisodeCount
        if (tmdbEpisodeCount < safeExpected) {
            val startEpisode = tmdbEpisodeCount + 1
            val placeholderCap = tmdbEpisodeCount + 200
            val latestKnown = latestAiredEpisode.takeIf { it != Int.MAX_VALUE } ?: 0
            val endEpisode = minOf(safeExpected, maxOf(placeholderCap, minOf(latestKnown, placeholderCap)))

            for (epNum in startEpisode..endEpisode) {
                val hasAired = latestAiredEpisode == Int.MAX_VALUE || epNum <= latestAiredEpisode
                
                allEpisodes.add(TmdbEpisode(
                    episode = epNum,
                    title = "Episode $epNum",
                    description = if (hasAired) "" else "Not yet aired",
                    image = null
                ))
            }
        }
        
        return allEpisodes
    }

internal suspend fun AnimeRepository.calculateEpisodeOffset(
    tvDetails: TmdbTvDetails,
    allSeasonDetails: List<TmdbSeasonDetails>,
    animeTitle: String,
    animeId: Int,
    tmdbName: String?,
    tmdbResultsCount: Int = 1,
    animeEpisodes: Int? = null
): Pair<Int, Int> {

    // Always fetch AniList episode count first - it's the most reliable for anime.
    // The caller's locally stored count is the fallback when the live query fails
    // (rate limit / hiccup): without it "Dragon Ball Z" fell into the no-count
    // branch and the prequel offset shifted its list to episode 154.
    val recursiveOffset = calculateRecursiveOffset(animeId)
    val aniListMedia = fetchAnimeRelationsForOffset(animeId)
    val totalEps = aniListMedia?.episodes ?: animeEpisodes ?: 0

    // If AniList has episode count, use it (more reliable for long-running anime like Detective Conan)
    if (totalEps > 0) {
        // The prequel-sum offset only applies when the matched TMDB entry pools the
        // prequel seasons AND this anime's episodes — that means both live inside
        // the SAME entry (AniList splits them, TMDB doesn't, e.g. the "Kaguya-sama"
        // entry containing all seasons). The entry must therefore be large enough
        // to hold offset + this anime's episodes (small slack for TMDB listing a
        // few episodes more or less than AniList). When the entry only holds this
        // anime itself — "Dragon Ball Z": 291 on both sides, with the 153-episode
        // "Dragon Ball" prequel in its OWN entry — offsetting would start the list
        // halfway into the show ("Saiyans Emerge" as episode 1).
        if (recursiveOffset > 0) {
            val totalPoolEpisodes = allSeasonDetails.sumOf { it.episodes.size }
            val shortfall = recursiveOffset + totalEps - totalPoolEpisodes
            if (shortfall <= recursiveOffset / 10) {
                return Pair(recursiveOffset, totalEps)
            }
            return Pair(0, totalEps)
        }
        return Pair(0, totalEps)
    }

        // AniList doesn't know the episode count yet (common for a currently-airing
        // sequel season whose `episodes` field is still null). If this title has
        // prequel episodes, use their sum as the offset so we pick the correct
        // season out of the flattened TMDB pool instead of falling back to
        // episode 1 (which would show the previous season's episodes).
        // Only apply it when the matched TMDB entry actually has episodes beyond
        // the offset AND the offset is a meaningful share of the pooled entry
        // (>= ~5%). AniList chains can attach a tiny side-prequel to a long-running
        // series — One Piece's PREQUEL is the 1-episode ONA "MONSTERS" — and that
        // 1-episode "offset" just shifted the entire 1180-episode list by one,
        // hiding the real episode 1 (and turning a wrong 5-episode match into 4 rows).
        if (recursiveOffset > 0) {
            val totalPoolEpisodes = allSeasonDetails.sumOf { it.episodes.size }
            val remainingEpisodes = totalPoolEpisodes - recursiveOffset
            if (remainingEpisodes > 0 && recursiveOffset * 20 >= totalPoolEpisodes) {
                return Pair(recursiveOffset, remainingEpisodes)
            }
        }

        // Fallback to TMDB only if AniList doesn't have episode count
        // If TMDB name exactly matches the original title, skip Aniwatch fallback and use offset 0
        val normalizedOriginal = normalizeTitle(animeTitle)
        val normalizedTmdbName = normalizeTitle(tmdbName ?: "")
        if (normalizedTmdbName == normalizedOriginal) {
            return Pair(0, tvDetails.number_of_episodes)
        }
        
        // If there were multiple TMDB results, assume the best match (highest ID) is correct
        if (tmdbResultsCount > 1) {
            return Pair(0, tvDetails.number_of_episodes)
        }

        // Title matching via Aniwatch first episode title
        val (aniwatchOffset, hianimeCount) = fetchEpisodeOffsetFromAniwatch(animeTitle, allSeasonDetails)
        if (aniwatchOffset >= 0) {
            return Pair(aniwatchOffset, if (hianimeCount > 0) hianimeCount else tvDetails.number_of_episodes)
        }

        return Pair(0, tvDetails.number_of_episodes)
    }

internal suspend fun AnimeRepository.calculateRecursiveOffset(animeId: Int): Int {
        visitedOffsetIds.clear()
        val offset = getPrequelEpisodesSum(animeId)
        return offset
    }

internal suspend fun AnimeRepository.getPrequelEpisodesSum(animeId: Int): Int {
        if (visitedOffsetIds.contains(animeId)) return 0
        visitedOffsetIds.add(animeId)

        val media = fetchAnimeRelationsForOffset(animeId) ?: return 0

        // Find ALL PREQUEL relations.
        val prequels = media.relations?.edges?.filter {
            it.relationType == "PREQUEL" && it.node?.type == "ANIME"
        } ?: emptyList()

        var totalOffset = 0
        for (edge in prequels) {
            val node = edge.node ?: continue
            // Only add episodes for Series formats (TV, ONA, TV_SHORT)
            // But ALWAYS recurse, even into Movies/Specials, to find older seasons
            val isSeriesFormat = node.format == "TV" || node.format == "ONA" || node.format == "TV_SHORT"
            val episodes = if (isSeriesFormat) (node.episodes ?: 0) else 0

            totalOffset += episodes + getPrequelEpisodesSum(node.id)
        }

        return totalOffset
    }

/**
 * Minimal AniList episode-count lookup for the episode sheet.
 *
 * AniList leaves `episodes` null for long-running airing series (One Piece), and
 * stale list entries can carry no `nextAiringEpisode` at all — the episode sheet
 * then collapsed to a single unusable card that even refused to play ("not aired
 * yet"). Returns (totalEpisodes, latestAiredEpisode); either may be null.
 */
suspend fun AnimeRepository.fetchAnimeEpisodeCount(animeId: Int): Pair<Int?, Int?>? {
    val query = GraphqlQueries.GET_ANIME_EPISODE_COUNT
    return publicGraphqlRequest(query, mapOf("id" to animeId))?.let {
        try {
            val media = json.decodeFromString<AnimeEpisodeCountResponse>(it).data?.Media
            media?.let { m -> m.episodes to m.nextAiringEpisode?.episode?.let { e -> e - 1 } }
        } catch (_: Exception) { null }
    }
}

suspend fun AnimeRepository.fetchAnimeRelationsList(animeId: Int): List<AnimeRelation>? {
    val query = GraphqlQueries.GET_ANIME_RELATIONS

        return publicGraphqlRequest(query, mapOf("id" to animeId))?.let {
            try {
                val data = json.decodeFromString<AnimeRelationsResponse>(it)
                data.data.Media.relations?.edges?.mapNotNull { edge ->
                    edge.node?.let { node ->
                        AnimeRelation(
                            id = node.id,
                            title = node.title?.english ?: node.title?.romaji ?: "Unknown",
                            titleRomaji = node.title?.romaji,
                            cover = node.coverImage?.extraLarge ?: "",
                            episodes = node.episodes,
                            averageScore = node.averageScore,
                            format = node.format,
                            relationType = edge.relationType ?: "UNKNOWN"
                        )
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

suspend fun AnimeRepository.fetchAnimeRecommendationsList(animeId: Int): List<AnimeRelation>? {
        val query = GraphqlQueries.GET_ANIME_RECOMMENDATIONS

        return publicGraphqlRequest(query, mapOf("id" to animeId))?.let {
            try {
                val data = json.decodeFromString<AnimeRecommendationsResponse>(it)
                data.data.Media.recommendations?.nodes?.mapNotNull { node ->
                    node.mediaRecommendation?.let { rec ->
                        AnimeRelation(
                            id = rec.id,
                            title = rec.title?.english ?: rec.title?.romaji ?: "Unknown",
                            titleRomaji = rec.title?.romaji,
                            cover = rec.coverImage?.extraLarge ?: "",
                            episodes = rec.episodes,
                            averageScore = rec.averageScore,
                            format = rec.format,
                            relationType = "RECOMMENDATION"
                        )
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

internal suspend fun AnimeRepository.fetchEpisodeOffsetFromAniwatch(
        animeTitle: String,
        allSeasonDetails: List<TmdbSeasonDetails>
    ): Pair<Int, Int> {
        return withContext(Dispatchers.IO) {
            try {
                val encodedTitle = URLEncoder.encode(animeTitle, "UTF-8")
                val searchResponse = openConnection(URL(Endpoints.Aniwatch.search(encodedTitle, 1))) { connection ->
                    if (connection.responseCode != 200) null else connection.inputStream.bufferedReader().readText()
                } ?: return@withContext Pair(-1, 0)

                val searchJson = json.parseToJsonElement(searchResponse)
                val animes = searchJson.jsonObject["data"]?.jsonObject?.get("animes")?.jsonArray ?: return@withContext Pair(-1, 0)

                val bestMatch = animes.firstOrNull()?.jsonObject ?: return@withContext Pair(-1, 0)
                val aniwatchId = bestMatch["id"]?.jsonPrimitive?.content ?: return@withContext Pair(-1, 0)

                val episodeResponse = openConnection(URL(Endpoints.Aniwatch.episodes(aniwatchId))) { connection ->
                    if (connection.responseCode != 200) null else connection.inputStream.bufferedReader().readText()
                } ?: return@withContext Pair(-1, 0)

                val epJson = json.parseToJsonElement(episodeResponse).jsonObject["data"]?.jsonObject
                val totalEps = epJson?.get("totalEpisodes")?.jsonPrimitive?.int ?: 0
                val firstEpTitle = epJson?.get("episodes")?.jsonArray?.firstOrNull()?.jsonObject?.get("title")?.jsonPrimitive?.content ?: return@withContext Pair(-1, 0)

                Pair(findTmdbEpisodeOffsetByTitle(allSeasonDetails, firstEpTitle), totalEps)
            } catch (_: Exception) { Pair(-1, 0) }
        }
    }

internal fun AnimeRepository.findTmdbEpisodeOffsetByTitle(allSeasonDetails: List<TmdbSeasonDetails>, targetTitle: String): Int {
        val normalizedTarget = normalizeTitle(targetTitle)
        if (normalizedTarget.startsWith("episode") && normalizedTarget.length < 12) return -1

        var absoluteIndex = 0
        for (season in allSeasonDetails) {
            for (episode in season.episodes) {
                val normalizedEpisode = normalizeTitle(episode.name ?: "")
                if (normalizedTarget == normalizedEpisode || (normalizedEpisode.isNotEmpty() && normalizedTarget.contains(normalizedEpisode))) {
                    return absoluteIndex
                }
                absoluteIndex++
            }
        }
        return -1
    }

internal fun AnimeRepository.tmdbCandidateScore(result: TmdbSearchResult, originalTitle: String, preferredYear: Int? = null, animeEpisodes: Int? = null): Int {
        val name = result.name ?: result.title ?: result.original_name ?: ""
        val normalizedOriginal = normalizeTitle(originalTitle)
        val normalizedName = normalizeTitle(name)
        val normalizedOrigName = normalizeTitle(result.original_name ?: "")
        var score = 0
        if (name.isEmpty() || name.length < 3) return -1000
        val lowerName = name.lowercase()
        val lowerOriginalName = (result.original_name ?: "").lowercase()
        val originalLower = originalTitle.lowercase()
        val wantsSpecial = listOf("special", "theater", "theatre", "gekijo", "??", "ova", "ona", "recap", "movie", "film").any { originalLower.contains(it) }
        val specialMarkers = listOf("theater", "theatre", "gekijo", "??", "special", "recap", "omake", "chibi", "straw hat", "mugiwara")
        val isSpecialLike = specialMarkers.any { lowerName.contains(it) || lowerOriginalName.contains(it) }
        if (lowerName == "family guy" || lowerName == "the simpsons" || lowerName == "american dad") return -500
        if (normalizedName == normalizedOriginal) {
            score += 500
        } else if (normalizedOrigName == normalizedOriginal) {
            score += 450
        }
        if (normalizedName.length > 2 && normalizedOriginal.length > 2) {
            if (normalizedOriginal in normalizedName || normalizedName in normalizedOriginal) {
                score += 100
            }
        }
        score += wordOverlapScore(normalizedOriginal, normalizedName)
        if (result.original_name != null) {
            score += wordOverlapScore(normalizedOriginal, normalizeTitle(result.original_name))
        }
        if (result.original_language == "ja") score += 30
        if (result.genre_ids.contains(16)) score += 200
        val resultYear = (result.release_date ?: result.first_air_date)?.take(4)?.toIntOrNull()
        if (preferredYear != null && resultYear == preferredYear) score += 150
        if (!wantsSpecial && isSpecialLike) score -= 700
        // For long-running series, prefer plain/base titles over spin-offs when names normalize equally.
        if ((animeEpisodes ?: 0) >= 100 && normalizedName == normalizedOriginal && !isSpecialLike) score += 250
        score += (result.popularity?.toInt() ?: 0) / 100
        return score
    }

internal fun AnimeRepository.wordOverlapScore(original: String, candidate: String): Int {
        val origWords = original.split(" ").filter { it.length > 2 }.toSet()
        val candWords = candidate.split(" ").filter { it.length > 2 }.toSet()
        if (origWords.isEmpty() || candWords.isEmpty()) return 0
        val common = origWords.intersect(candWords).size
        val extra = (candWords - origWords).size
        return common * 30 - extra * 50
    }

internal fun AnimeRepository.findBestMatch(results: List<TmdbSearchResult>, originalTitle: String, preferredYear: Int? = null): TmdbSearchResult? {
        val normalizedOriginal = normalizeTitle(originalTitle)
        
        // Check if original title might be Chinese (contains CJK characters)
        val isChineseTitle = originalTitle.toCharArray().any { it.code in 0x4E00..0x9FFF || it.code in 0x3400..0x4DBF }
        
        // First, try a quick match without fetching genres
        val quickMatch = results.maxByOrNull { result ->
            val name = result.name ?: result.title ?: result.original_name ?: ""
            val normalizedName = normalizeTitle(name)
            val normalizedOrigName = normalizeTitle(result.original_name ?: "")
            var score = 0
            
            // Skip invalid results
            if (name.isEmpty() || name.length < 3) {
                return@maxByOrNull -1000
            }
            
            // Skip Western cartoons for anime searches
            val lowerName = name.lowercase()
            if (lowerName == "family guy" || lowerName == "the simpsons" || lowerName == "american dad") {
                return@maxByOrNull -500
            }
            
            // Exact match - highest priority
            if (normalizedName == normalizedOriginal) {
                score += 500
                score += result.id / 1000  // tiebreaker
            } else if (normalizedOrigName == normalizedOriginal) {
                score += 500
                score += result.id / 1000
            }
            
            // Partial match (substring)
            if (normalizedName.length > 2 && normalizedOriginal.length > 2) {
                if (normalizedOriginal in normalizedName || normalizedName in normalizedOriginal) {
                    score += 100
                }
            }
            
            // Word overlap scoring
            score += wordOverlapScore(normalizedOriginal, normalizedName)
            if (result.original_name != null) {
                score += wordOverlapScore(normalizedOriginal, normalizeTitle(result.original_name))
            }
            
            // Prefer Japanese original language for anime
            if (result.original_language == "ja") score += 30
            
            // Strong anime bias: prefer entries tagged as Animation (anime vs live-action remake)
            if (result.genre_ids.contains(16)) score += 200
            
            // Prefer release-year match against the known anime year
            val resultYear = (result.release_date ?: result.first_air_date)?.take(4)?.toIntOrNull()
            if (preferredYear != null && resultYear == preferredYear) score += 150

            // Penalize spin-off/special/theater entries when the original title doesn't ask for them.
            val originalLower = originalTitle.lowercase()
            val wantsSpecial = listOf("special", "theater", "theatre", "gekijo", "??", "ova", "ona", "recap", "movie", "film").any { originalLower.contains(it) }
            if (!wantsSpecial) {
                val specialMarkers = listOf("theater", "theatre", "gekijo", "??", "special", "recap", "omake", "chibi")
                if (specialMarkers.any { lowerName.contains(it) }) score -= 400
            }
            
            // Prefer higher popularity
            score += (result.popularity?.toInt() ?: 0) / 100
            
            score
        }
        
        // If we have only one result, use it
        if (results.size == 1) {
            return quickMatch
        }
        
        // Check if there are multiple exact matches (need to differentiate by genre)
        val exactMatches = results.filter { result ->
            val name = result.name ?: result.title ?: ""
            normalizeTitle(name) == normalizedOriginal
        }
        
        // If there's exactly one exact match, use it
        if (exactMatches.size == 1) {
            return exactMatches.first()
        }
        
        // If there are multiple near-matches, prefer entries TMDB already tagged as
        // Animation. This disambiguates anime vs live-action remakes (e.g. the 2007
        // "5 Centimeters per Second" movie vs the 2023 live-action), and works for
        // movies too, where fetchTvDetails() below can't reach the movie endpoint.
        val animationById = results.filter { result -> result.genre_ids.contains(16) }
        if (animationById.isNotEmpty()) {
            return animationById.maxByOrNull { result ->
                val name = result.name ?: result.title ?: ""
                val normalizedName = normalizeTitle(name)
                var score = 0
                if (normalizedName == normalizedOriginal) score += 500
                score += wordOverlapScore(normalizedOriginal, normalizedName)
                if (result.original_name != null) {
                    score += wordOverlapScore(normalizedOriginal, normalizeTitle(result.original_name))
                }
                if (result.original_language == "ja") score += 30
                val resultYear = (result.release_date ?: result.first_air_date)?.take(4)?.toIntOrNull()
                if (preferredYear != null && resultYear == preferredYear) score += 150
                score += (result.popularity?.toInt() ?: 0) / 100
                score
            }
        }
        
        // If there are multiple exact matches (like Bartender anime vs live action),
        // or no exact match at all, fetch genres to differentiate
        if (results.size > 1) {
            // Fetch details for each result to check genres - do this in parallel
            val resultsWithGenres = results.mapNotNull { result ->
                val details = fetchTvDetails(result.id)
                if (details != null) {
                    result to details
                } else null
            }
            
            // Check if any result has Animation genre
            val animationResults = resultsWithGenres.filter { (_, details) ->
                details.genres.any { it.name == "Animation" }
            }
            
            if (animationResults.isNotEmpty()) {
                // Prefer animation result that matches the original title best
                return animationResults.maxByOrNull { (result, _) ->
                    val name = result.name ?: result.title ?: ""
                    val normalizedName = normalizeTitle(name)
                    var score = 0
                    if (normalizedName == normalizedOriginal) score += 500
                    score += wordOverlapScore(normalizedOriginal, normalizedName)
                    if (result.original_name != null) {
                        score += wordOverlapScore(normalizedOriginal, normalizeTitle(result.original_name))
                    }
                    if (result.original_language == "ja") score += 30
                    score += (result.popularity?.toInt() ?: 0) / 100
                    score
                }?.first
            }
            
            // For Chinese titles, also try higher ID as fallback
            if (isChineseTitle) {
                return results.maxByOrNull { it.id }
            }
        }
        
        return quickMatch
    }

internal fun AnimeRepository.normalizeTitle(title: String): String =
    title.lowercase().replace(titleNoise, "").replace(repeatedSpace, " ").trim()

/** Remove punctuation such as `!?` from a search query while preserving letters from any script. */
internal fun AnimeRepository.strippedTitle(title: String): String =
    title.replace(punctuation, " ").replace(repeatedSpace, " ").trim()

internal fun AnimeRepository.detectFormatFromTitle(title: String): String? {
    val lowerTitle = title.lowercase()
    return when {
        lowerTitle.contains("movie") || lowerTitle.contains("film") -> "MOVIE"
        lowerTitle.contains("ova") -> "OVA"
        lowerTitle.contains("ona") -> "ONA"
        lowerTitle.contains("special") -> "SPECIAL"
        lowerTitle.contains("season") -> "TV"
        else -> null
    }
}

internal fun AnimeRepository.extractBaseTitle(title: String): String {
    var baseTitle = title
    for (pattern in seasonSuffixes) baseTitle = baseTitle.replace(pattern, "")
    return baseTitle.replace(trailingSeparators, "").trim()
}

/** Candidate titles searched at the same time; see [AnimeRepository.fetchTmdbEpisodes]. */
private const val SEARCH_CANDIDATES_AT_ONCE = 3

// The expressions of the title helpers, compiled once.
private val titleNoise = Regex("[^a-z0-9\\s]")
private val repeatedSpace = Regex("\\s+")
private val punctuation = Regex("[^\\p{L}\\p{N}\\s]")
private val seasonSuffixes = listOf(
    Regex("""\s+\d+(?:st|nd|rd|th)\s*[Ss]eason.*$"""),
    Regex("""\s+[Ss]eason\s*\d+.*$"""),
    Regex("""\s+[Pp]art\s*\d+.*$"""),
    Regex("""\s+II+$"""),
    Regex("""\s+\d+$""")
)
private val trailingSeparators = Regex("""[\s:－-]+$""")

/**
 * Opens [url] with the timeouts of the TMDB requests, calls [read] with the answer and
 * closes the connection afterwards. The connections of these requests used to stay open
 * until the garbage collector found them.
 */
private inline fun <T> openConnection(url: URL, read: (HttpsURLConnection) -> T): T? {
    val connection = (url.openConnection() as HttpsURLConnection).apply {
        readTimeout = 15000
        connectTimeout = 15000
        requestMethod = "GET"
    }
    try {
        return read(connection)
    } finally {
        connection.disconnect()
    }
}

/** [openConnection] with the header that authorises a request to TMDB. */
private inline fun <T> openTmdbConnection(url: URL, read: (HttpsURLConnection) -> T): T? =
    openConnection(url) { connection ->
        connection.setRequestProperty("Authorization", "Bearer $tmdbBearerToken")
        read(connection)
    }

