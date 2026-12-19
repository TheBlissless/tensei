package com.blissless.tensei.data.anime

import android.util.Log
import com.blissless.tensei.BuildConfig
import com.blissless.tensei.data.models.AiringScheduleAnime
import com.blissless.tensei.data.models.AiringScheduleEntry
import com.blissless.tensei.data.models.AiringSchedulePage
import com.blissless.tensei.data.models.AiringScheduleResponse
import com.blissless.tensei.data.models.AnimeScheduleTimetableEntry
import com.blissless.tensei.network.Endpoints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters

// Airing schedule fetching: AniList primary + AnimeSchedule.org fallback
// (with mapping of its timetable format to AiringScheduleAnime).

suspend fun AnimeRepository.fetchAiringSchedule(): List<AiringScheduleEntry> = withContext(Dispatchers.IO) {
    // The window edges are quantized to 30-minute buckets. The raw "now"-based edges made
    // the GraphQL client's cache key different on every call, so the 1-hour response
    // cache could never serve re-opens and the schedule refetched up to 5 requests each
    // time. With bucketed edges, every fetch within the same 30-minute bucket reuses the
    // cached pages. (The schedule refresh interval is 30 minutes anyway, so the extra
    // window drift is invisible.)
    val bucketSec = 30L * 60
    val nowSec = System.currentTimeMillis() / 1000
    val startTime = ((nowSec - 24 * 60 * 60) / bucketSec) * bucketSec
    val endTime = (((nowSec + 8 * 24 * 60 * 60) / bucketSec) + 1) * bucketSec
    val query = $$"""
        query ($page: Int, $startTime: Int, $endTime: Int) {
            Page(page: $page, perPage: 50) {
                pageInfo { hasNextPage }
                airingSchedules(airingAt_greater: $startTime, airingAt_lesser: $endTime, sort: TIME) {
                    id
                    airingAt
                    episode
                    timeUntilAiring
                    mediaId
                    media {
                        id
                        idMal
                        title { romaji english }
                        coverImage { extraLarge }
                        episodes
                        status
                        averageScore
                        genres
                        seasonYear
                        isAdult
                    }
                }
            }
        }
    """.trimIndent()
    // The request is sent without a login, so the user's list entry was always empty
    // and is no longer asked for. Pages are fetched two at a time: the first two go
    // out together and page k + 2 is requested only when page k says another page
    // follows. A page that fails is requested once more before it is skipped.
    val pages = ArrayList<AiringSchedulePage>()
    coroutineScope {
        var nextPage = 1
        val inFlight = ArrayDeque<Pair<Int, Deferred<AiringSchedulePage?>>>()
        fun queuePage() {
            val number = nextPage++
            inFlight.addLast(number to async { fetchAiringSchedulePage(query, startTime, endTime, number) })
        }
        queuePage()
        queuePage()
        try {
            while (inFlight.isNotEmpty()) {
                val (number, request) = inFlight.removeFirst()
                var page = request.await()
                if (page == null) page = fetchAiringSchedulePage(query, startTime, endTime, number)
                if (page == null) continue
                pages += page
                val hasMore = page.pageInfo?.hasNextPage ?: (page.airingSchedules.size >= AIRING_SCHEDULE_PAGE_SIZE)
                if (hasMore && nextPage <= MAX_AIRING_PAGES) queuePage()
            }
        } finally {
            inFlight.forEach { it.second.cancel() }
        }
    }
    // Every page failed to reach the AniList API (not just an empty window) — signal
    // the caller so it can fall back to the AnimeSchedule weekly timetable.
    if (pages.isEmpty()) {
        Log.e("AiringDebug", "fetchAiringSchedule: ALL pages failed — throwing AiringScheduleApiDownException")
        throw AiringScheduleApiDownException()
    }
    pages.flatMap { it.airingSchedules }
}

/** One schedule page, or null when the request or the decoding failed. */
private suspend fun AnimeRepository.fetchAiringSchedulePage(query: String, startTime: Long, endTime: Long, page: Int): AiringSchedulePage? {
    return try {
        val result = publicGraphqlRequestWithError(
            query,
            mapOf("page" to page, "startTime" to startTime, "endTime" to endTime)
        )
        result.data?.let { json.decodeFromString<AiringScheduleResponse>(it).data.Page }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
/**
 * Fallback airing schedule sourced from AnimeSchedule.net's weekly timetable
 * (https://animeschedule.net/api/v3/timetables/raw) when the AniList API is unavailable.
 * A single request returns the whole current ISO week, with real air times, episode
 * numbers, and cover images — no pagination or day synthesis required.
 */

suspend fun AnimeRepository.fetchAiringScheduleAnimeScheduleFallback(): List<AiringScheduleAnime> = withContext(Dispatchers.IO) {
    try {
        val now = System.currentTimeMillis() / 1000
        val results = requestAnimeScheduleWeek()
        if (results.isNullOrEmpty()) {
            Log.e("AiringDebug", "AnimeSchedule fallback: weekly timetable empty — schedule unreachable")
            throw AnimeScheduleUnavailableException()
        }
        val mapped = mapAnimeScheduleToAiring(results, now)
        mapped
    } catch (e: AnimeScheduleUnavailableException) {
        throw e
    } catch (e: Exception) {
        Log.e("AiringDebug", "AnimeSchedule fallback failed unexpectedly: ${e.message}", e)
        throw AnimeScheduleUnavailableException()
    }
}

suspend fun AnimeRepository.requestAnimeScheduleWeek(): List<AnimeScheduleTimetableEntry>? = try {
    val today = LocalDate.now()
    val mondayOfCurrentWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val tz = ZoneId.systemDefault().id
    val combined = mutableListOf<AnimeScheduleTimetableEntry>()
    // Fetch the current week AND the following week. The 7-day schedule grid starts
    // today and extends into next week (e.g. Mon/Tue/Wed columns when today is
    // Thursday), so the following week's timetable fills those trailing columns.
    // mapAnimeScheduleToAiring dedupes by route, keeping the earlier airing.
    for (offset in 0L..1L) {
        val mondayOfWeek = mondayOfCurrentWeek.plusWeeks(offset)
        val year = mondayOfWeek.get(IsoFields.WEEK_BASED_YEAR)
        val week = mondayOfWeek.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        val url = Endpoints.AnimeSchedule.timetableUrl(year, week, "raw", tz)
        val request = Request.Builder().url(url)
            .header("Authorization", "Bearer ${BuildConfig.ANIME_SCHEDULE_API_KEY}")
            .header("Accept", "application/json")
            .header("User-Agent", "Tensei/1.0")
            .build()
        val response = withContext(Dispatchers.IO) { animeScheduleClient.newCall(request).execute() }
        response.use {
            val code = it.code
            if (code == 200) {
                val body = it.body.string()
                combined.addAll(json.decodeFromString<List<AnimeScheduleTimetableEntry>>(body))
            } else {
                val errBody = it.body.string()
                Log.w("AiringDebug", "AnimeSchedule HTTP $code body=${errBody.take(300)}")
            }
        }
    }
    combined.ifEmpty { null }
} catch (e: Exception) {
    Log.e("AiringDebug", "AnimeSchedule request failed: ${e.message}", e)
    null
}

fun AnimeRepository.mapAnimeScheduleToAiring(entries: List<AnimeScheduleTimetableEntry>, now: Long): List<AiringScheduleAnime> {
    val result = mutableListOf<AiringScheduleAnime>()
    var droppedNoDate = 0
    var droppedBadDate = 0
    var droppedSeen = 0
    var airedShown = 0
    var airedSkipped = 0
    val seenRoutes = mutableSetOf<String>()
    fun parseDate(entry: AnimeScheduleTimetableEntry): Long? {
        val dateStr = entry.episodeDate
        if (dateStr.isNullOrBlank()) {
            droppedNoDate++
            Log.w("AiringDebug", "AnimeSchedule '${entry.title ?: entry.route}' dropped: no episodeDate")
            return null
        }
        return parseAnimeScheduleDate(dateStr).also { if (it == null) droppedBadDate++ }
    }
    fun build(entry: AnimeScheduleTimetableEntry, airingAt: Long) = AiringScheduleAnime(
        id = entry.route.hashCode(),
        title = entry.english ?: entry.romaji ?: entry.title ?: "Unknown",
        titleEnglish = entry.english ?: entry.romaji,
        cover = entry.imageVersionRoute?.let {
            "${Endpoints.AnimeSchedule.IMAGE_BASE_URL}/${it.trimStart('/')}"
        } ?: "",
        episodes = entry.episodes ?: 0,
        airingEpisode = entry.episodeNumber ?: 0,
        airingAt = airingAt,
        timeUntilAiring = airingAt - now,
        year = entry.episodeDate?.take(4)?.toIntOrNull(),
        isAdult = false
    )
    // Entries that haven't aired yet are matched first so a series with a later episode
    // in the fetched weeks keeps its countdown over an already-aired one.
    val upcoming = entries.filter { it.airingStatus != "aired" }
    for (entry in upcoming) {
        if (!seenRoutes.add(entry.route)) {
            droppedSeen++
            continue
        }
        val airingAt = parseDate(entry) ?: continue
        result.add(build(entry, airingAt))
    }
    // Already-aired episodes (e.g. a show that ran earlier today) are kept too so they
    // still appear in the timeline; the card shows how long ago they aired.
    for (entry in entries) {
        if (entry.airingStatus != "aired") continue
        if (!seenRoutes.add(entry.route)) {
            airedSkipped++
            continue
        }
        val airingAt = parseDate(entry) ?: continue
        result.add(build(entry, airingAt))
        airedShown++
    }
    return result.sortedWith(compareBy<AiringScheduleAnime> { it.airingAt }.thenBy { it.title.lowercase() })
}

fun AnimeRepository.parseAnimeScheduleDate(iso: String): Long? {
    return try {
        OffsetDateTime.parse(iso).toInstant().epochSecond
    } catch (e: Exception) {
        Log.w("AiringDebug", "AnimeSchedule bad episodeDate: '$iso' (${e::class.simpleName}: ${e.message})")
        null
    }
}
// ============================================
// Search
// ============================================
