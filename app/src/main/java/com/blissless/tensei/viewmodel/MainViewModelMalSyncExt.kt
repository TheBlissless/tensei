package com.blissless.tensei.viewmodel

import androidx.lifecycle.viewModelScope
import com.blissless.tensei.data.anime.addAniListFavorite
import com.blissless.tensei.data.anime.deleteListEntry
import com.blissless.tensei.data.anime.removeAniListFavorite
import com.blissless.tensei.data.anime.updateProgress
import com.blissless.tensei.data.anime.updateScore
import com.blissless.tensei.data.anime.updateStatus
import com.blissless.tensei.data.models.AnimeMedia
import com.blissless.tensei.data.prefs.getMalFavorites
import com.blissless.tensei.data.prefs.saveMalFavorites
import android.content.Context
import com.blissless.tensei.mal.LoginProvider
import com.blissless.tensei.util.ErrorHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * MAL (MyAnimeList) sync logic for [MainViewModel].
 *
 * Extracted from MainViewModel.kt. Handles:
 * - The API retry loop (re-fetches explore data when API error + online)
 * - The debounced AniList/MAL sync queue (status, progress, score, delete, favorite)
 * - Status mapping between AniList format (CURRENT, PLANNING, …) and MAL format
 *   (watching, plan_to_watch, …)
 * - Fetching the MAL anime list and reconciling it with the cached detailed anime
 * - Toggling MAL favorites locally
 *
 * Public signatures preserved as extension functions; private helpers are
 * marked `internal` so they can be called across the file boundary while
 * still being hidden from outside the module.
 */

// ─── Active provider helpers ────────────────────────────────────────────────

/** True when the user is logged into AniList (alone or alongside MAL). */
internal val MainViewModel.isAniListActive: Boolean
    get() = _loginProvider.value == LoginProvider.ANILIST || _loginProvider.value == LoginProvider.BOTH

/** True when the user is logged into MAL (alone or alongside AniList). */
internal val MainViewModel.isMalActive: Boolean
    get() = _loginProvider.value == LoginProvider.MAL || _loginProvider.value == LoginProvider.BOTH

/** True when the user is logged into both AniList and MAL simultaneously. */
internal val MainViewModel.isBothActive: Boolean
    get() = _loginProvider.value == LoginProvider.BOTH

// ─── API retry loop ─────────────────────────────────────────────────────────

fun MainViewModel.startApiRetryLoop() {
    apiRetryJob?.cancel()
    apiRetryJob = viewModelScope.launch {
        // The wait doubles after every failed probe, so a long outage costs one request
        // every 15 minutes instead of one every 30 seconds.
        var waitMs = MainViewModel.ANILIST_RECOVERY_INTERVAL_MS
        while (true) {
            delay(waitMs)
            val anyFallback = exploreDataSource.value == "mal" ||
                mangaExploreSource.value == "mal" ||
                isScheduleOnFallback ||
                _apiError.value != null
            if (!anyFallback || _isOffline.value) {
                waitMs = MainViewModel.ANILIST_RECOVERY_INTERVAL_MS
                continue
            }
            if (!repository.isAniListReachable()) {
                waitMs = (waitMs * 2).coerceAtMost(MainViewModel.ANILIST_RECOVERY_MAX_INTERVAL_MS)
                continue
            }
            waitMs = MainViewModel.ANILIST_RECOVERY_INTERVAL_MS
            fetchExploreData(force = true)
            if (mangaExploreSource.value == "mal") fetchMangaExplore()
            if (isScheduleOnFallback) fetchAiringSchedule(force = true)
        }
    }
}

// ─── Debounced sync queue ───────────────────────────────────────────────────

/** The kinds of list changes that [executePendingSyncs] writes. Favorites have their own debounce. */
private val LIST_SYNC_KINDS = setOf("status", "progress", "score", "delete")

/** Waits before a failed write is tried again; the last wait is repeated until the write works. */
private val SYNC_RETRY_DELAYS_MS = longArrayOf(15_000L, 30_000L, 60_000L, 120_000L, 300_000L, 600_000L)

/** The queue is kept in a file of its own, so that unsent changes survive when the app is stopped. */
private const val PENDING_SYNC_PREFERENCES = "pending_syncs"
private const val PENDING_SYNC_KEY = "queue"

fun MainViewModel.queueSync(
    mediaId: Int,
    type: String,
    malId: Int? = null,
    status: String? = null,
    progress: Int? = null,
    score: Int? = null,
    entryId: Int? = null,
    favoriteAdded: Boolean? = null,
) {
    val existingSync = pendingSyncs[mediaId]
    val resolvedMalId = malId ?: existingSync?.malId ?: cacheManager.detailedAnimeCache.value[mediaId]?.malId

    // One entry per anime holds every change made to it. Only the latest value of each
    // field is sent, but no kind of change replaces another: a status change followed by
    // a score within the debounce time sends both.
    pendingSyncs[mediaId] = MainViewModel.PendingSync(
        type = type,
        mediaId = mediaId,
        malId = resolvedMalId,
        status = status ?: existingSync?.status,
        progress = progress ?: existingSync?.progress,
        score = score ?: existingSync?.score,
        entryId = entryId ?: existingSync?.entryId,
        favoriteAdded = favoriteAdded ?: existingSync?.favoriteAdded,
        changes = (existingSync?.changes ?: emptySet()) + type,
    )
    persistPendingSyncs()

    // The writes run to the end even when a newer change cancels the wait, otherwise the
    // request in flight would be cut off and its change lost.
    if (type == "favorite") {
        favoriteSyncJob?.cancel()
        favoriteSyncJob = viewModelScope.launch {
            delay(MainViewModel.FAVORITE_DEBOUNCE_MS.milliseconds)
            withContext(NonCancellable) { executeFavoriteSyncs() }
        }
    } else {
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            delay(MainViewModel.SYNC_DEBOUNCE_MS.milliseconds)
            withContext(NonCancellable) { executePendingSyncs() }
        }
    }
}

/**
 * Takes the changes of [kinds] out of the queue. Changes of other kinds stay in the
 * queue for the executor that handles them.
 */
private fun MainViewModel.claimSyncs(kinds: Set<String>): List<MainViewModel.PendingSync> {
    val claimed = mutableListOf<MainViewModel.PendingSync>()
    for (mediaId in pendingSyncs.keys.toList()) {
        val entry = pendingSyncs[mediaId] ?: continue
        val changes = entry.changes.intersect(kinds)
        if (changes.isEmpty()) continue
        claimed += entry.copy(changes = changes)
        val remaining = entry.changes - changes
        if (remaining.isEmpty()) {
            pendingSyncs.remove(mediaId)
        } else {
            pendingSyncs[mediaId] = entry.copy(changes = remaining)
        }
    }
    return claimed
}

/** Puts changes that could not be written back into the queue, behind newer values queued meanwhile. */
private fun MainViewModel.requeueSyncs(failed: List<MainViewModel.PendingSync>) {
    for (sync in failed) {
        val newer = pendingSyncs[sync.mediaId]
        pendingSyncs[sync.mediaId] = if (newer == null) {
            sync
        } else {
            newer.copy(
                changes = newer.changes + sync.changes,
                status = newer.status ?: sync.status,
                progress = newer.progress ?: sync.progress,
                score = newer.score ?: sync.score,
                malId = newer.malId ?: sync.malId,
                entryId = newer.entryId ?: sync.entryId,
                favoriteAdded = newer.favoriteAdded ?: sync.favoriteAdded,
            )
        }
    }
}

/** Tries the queue again after a failed write, waiting longer each time (up to ten minutes). */
internal fun MainViewModel.scheduleSyncRetry() {
    if (pendingSyncs.isEmpty()) return
    syncRetryJob?.cancel()
    val waitMs = SYNC_RETRY_DELAYS_MS[syncRetryAttempt.coerceAtMost(SYNC_RETRY_DELAYS_MS.lastIndex)]
    syncRetryAttempt++
    syncRetryJob = viewModelScope.launch {
        delay(waitMs)
        withContext(NonCancellable) {
            executePendingSyncs()
            executeFavoriteSyncs()
        }
    }
}

internal suspend fun MainViewModel.executeFavoriteSyncs() {
    val claimed = claimSyncs(setOf("favorite"))
    persistPendingSyncs()
    val failed = mutableListOf<MainViewModel.PendingSync>()
    for (sync in claimed) {
        val ok = try {
            if (sync.favoriteAdded == true) {
                repository.addAniListFavorite(sync.mediaId)
            } else {
                repository.removeAniListFavorite(sync.mediaId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ErrorHandler.report(MainViewModel.TAG, "favorite sync failed for anime ${sync.mediaId}", e)
            false
        }
        if (!ok) failed += sync
    }
    requeueSyncs(failed)
    persistPendingSyncs()
    if (failed.isNotEmpty()) scheduleSyncRetry()
}

internal suspend fun MainViewModel.executePendingSyncs() {
    val claimed = claimSyncs(LIST_SYNC_KINDS)
    persistPendingSyncs()
    if (claimed.isEmpty()) return

    var wroteSomething = false
    val failed = mutableListOf<MainViewModel.PendingSync>()
    for (sync in claimed) {
        val ok = try {
            writePendingSync(sync)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ErrorHandler.report(MainViewModel.TAG, "list sync failed for anime ${sync.mediaId}", e)
            false
        }
        if (ok) wroteSomething = true else failed += sync
    }
    requeueSyncs(failed)
    persistPendingSyncs()
    if (failed.isNotEmpty()) scheduleSyncRetry() else syncRetryAttempt = 0

    if (wroteSomething) {
        // After a write, refresh the home lists preferring AniList when it's logged in, falling
        // back to the other provider when AniList is unavailable.
        val malMain = isMalActive && !isAniListActive
        if (malMain) {
            val ok = fetchMalList()
            if (!ok && isAniListActive) fetchLists()
        } else if (isAniListActive) {
            val ok = fetchLists()
            if (!ok && isMalActive) fetchMalList()
        } else if (isMalActive) {
            fetchMalList()
        }
    }
}

/** Writes the changes of one entry to every provider the user is logged into; false when one of them failed. */
private suspend fun MainViewModel.writePendingSync(sync: MainViewModel.PendingSync): Boolean {
    val changes = sync.changes
    var ok = true

    // A removal is the last change made to the anime only when nothing newer followed it.
    if ("delete" in changes && sync.type == "delete") {
        sync.entryId?.let { entryId ->
            if (isAniListActive) ok = repository.deleteListEntry(entryId) && ok
        }
        sync.malId?.let { malId ->
            if (isMalActive) ok = malApiService.deleteAnimeFromList(malId) && ok
        }
        return ok
    }

    // The status write carries the progress and the score on both providers, so the other
    // two writes are only needed when the status did not change.
    val status = sync.status
    if ("status" in changes && status != null) {
        if (isAniListActive) ok = repository.updateStatus(sync.mediaId, status, sync.progress, sync.score) && ok
        val malStatus = mapToMalStatus(status)
        if (isMalActive && sync.malId != null && malStatus != null) {
            ok = malApiService.updateAnimeStatus(sync.malId, malStatus, sync.score, sync.progress) && ok
        }
        return ok
    }

    val progress = sync.progress
    if ("progress" in changes && progress != null) {
        if (isAniListActive) ok = repository.updateProgress(sync.mediaId, progress) && ok
        if (isMalActive && sync.malId != null) {
            ok = malApiService.updateAnimeStatus(sync.malId, null, null, progress) && ok
        }
    }

    val score = sync.score
    if ("score" in changes && score != null) {
        if (isAniListActive) ok = repository.updateScore(sync.mediaId, score) && ok
        if (isMalActive && sync.malId != null) {
            ok = malApiService.updateAnimeStatus(sync.malId, null, score, null) && ok
        }
    }
    return ok
}

/** Forgets every unsent change. Called when the user logs out. */
internal fun MainViewModel.clearPendingSyncs() {
    syncRetryJob?.cancel()
    syncJob?.cancel()
    favoriteSyncJob?.cancel()
    pendingSyncs.clear()
    persistPendingSyncs()
}

/** Puts the changes saved before the app was stopped back into the queue and tries them. */
internal fun MainViewModel.restorePendingSyncs() {
    val appContext = context
    viewModelScope.launch(Dispatchers.IO) {
        val saved = try {
            appContext.getSharedPreferences(PENDING_SYNC_PREFERENCES, Context.MODE_PRIVATE)
                .getString(PENDING_SYNC_KEY, null)
                ?.let { decodePendingSyncs(it) }
                ?: emptyList()
        } catch (e: Exception) {
            ErrorHandler.report(MainViewModel.TAG, "saved list changes could not be read", e)
            emptyList()
        }
        withContext(Dispatchers.Main.immediate) {
            if (saved.isEmpty()) return@withContext
            requeueSyncs(saved)
            persistPendingSyncs()
            syncRetryAttempt = 0
            scheduleSyncRetry()
        }
    }
}

private fun MainViewModel.persistPendingSyncs() {
    val prefs = try {
        context.getSharedPreferences(PENDING_SYNC_PREFERENCES, Context.MODE_PRIVATE)
    } catch (_: Exception) {
        return
    }
    val editor = if (pendingSyncs.isEmpty()) {
        prefs.edit().remove(PENDING_SYNC_KEY)
    } else {
        prefs.edit().putString(PENDING_SYNC_KEY, encodePendingSyncs(pendingSyncs.values))
    }
    editor.apply()
}

private fun encodePendingSyncs(syncs: Collection<MainViewModel.PendingSync>): String {
    val array = JSONArray()
    for (sync in syncs) {
        array.put(
            JSONObject()
                .put("mediaId", sync.mediaId)
                .put("type", sync.type)
                .put("changes", JSONArray(sync.changes.toList()))
                .put("malId", sync.malId ?: JSONObject.NULL)
                .put("status", sync.status ?: JSONObject.NULL)
                .put("progress", sync.progress ?: JSONObject.NULL)
                .put("score", sync.score ?: JSONObject.NULL)
                .put("entryId", sync.entryId ?: JSONObject.NULL)
                .put("favoriteAdded", sync.favoriteAdded ?: JSONObject.NULL)
        )
    }
    return array.toString()
}

private fun decodePendingSyncs(text: String): List<MainViewModel.PendingSync> = try {
    val result = mutableListOf<MainViewModel.PendingSync>()
    val array = JSONArray(text)
    for (i in 0 until array.length()) {
        val entry = array.optJSONObject(i) ?: continue
        val type = entry.optString("type")
        val changesArray = entry.optJSONArray("changes")
        val changes = if (changesArray != null) {
            buildSet {
                for (j in 0 until changesArray.length()) {
                    val value = changesArray.optString(j)
                    if (value.isNotEmpty()) add(value)
                }
            }
        } else {
            emptySet()
        }
        result += MainViewModel.PendingSync(
            type = type,
            mediaId = entry.optInt("mediaId"),
            malId = if (entry.isNull("malId")) null else entry.optInt("malId"),
            status = if (entry.isNull("status")) null else entry.optString("status"),
            progress = if (entry.isNull("progress")) null else entry.optInt("progress"),
            score = if (entry.isNull("score")) null else entry.optInt("score"),
            entryId = if (entry.isNull("entryId")) null else entry.optInt("entryId"),
            favoriteAdded = if (entry.isNull("favoriteAdded")) null else entry.optBoolean("favoriteAdded"),
            changes = if (changes.isEmpty()) setOf(type) else changes,
        )
    }
    result
} catch (_: Throwable) {
    emptyList()
}


// ─── Status mapping (AniList <-> MAL) ───────────────────────────────────────

internal fun MainViewModel.mapToMalStatus(status: String): String? {
    return when (status) {
        "CURRENT" -> "watching"
        "PLANNING" -> "plan_to_watch"
        "COMPLETED" -> "completed"
        "PAUSED" -> "on_hold"
        "DROPPED" -> "dropped"
        else -> null
    }
}

internal fun MainViewModel.mapFromMalStatus(malStatus: String?): String {
    return when (malStatus) {
        "watching" -> "CURRENT"
        "plan_to_watch" -> "PLANNING"
        "completed" -> "COMPLETED"
        "on_hold" -> "PAUSED"
        "dropped" -> "DROPPED"
        else -> "PLANNING"
    }
}

/** MAL sends `updated_at` as an ISO-8601 timestamp; convert it to epoch millis. */
internal fun parseMalUpdatedAt(value: String?): Long {
    if (value.isNullOrBlank()) return 0L
    // The MAL website list JSON reports `updated_at` as Unix seconds, while the /v2 API
    // reports an ISO-8601 timestamp. Support both so either source can order the lists.
    value.toLongOrNull()?.let { return if (it in 1..999_999_999_999L) it * 1000L else it }
    return runCatching { java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli() }
        .getOrDefault(0L)
}

// ─── MAL list fetch & reconciliation ────────────────────────────────────────

internal suspend fun MainViewModel.fetchMalList(): Boolean {
    if (!isMalActive) return false

    val entries = malApiService.getAnimeList()
    if (entries.isEmpty()) return false

    val currentlyWatching = mutableListOf<AnimeMedia>()
    val planningToWatch = mutableListOf<AnimeMedia>()
    val completed = mutableListOf<AnimeMedia>()
    val onHold = mutableListOf<AnimeMedia>()
    val dropped = mutableListOf<AnimeMedia>()

    entries.forEach { entry ->
        val malId = entry.node.id
        val status = entry.list_status?.status
        val progress = entry.list_status?.num_episodes_watched ?: 0
        val updatedAt = parseMalUpdatedAt(entry.list_status?.updated_at)

        // Find matching anime from cache by MAL ID
        val cachedAnime = cacheManager.detailedAnimeCache.value.values.find {
            it.malId == malId || it.id == malId
        }

        val anime = if (cachedAnime != null) {
            AnimeMedia(
                id = cachedAnime.id,
                title = cachedAnime.title,
                titleEnglish = cachedAnime.titleEnglish,
                cover = cachedAnime.cover,
                banner = cachedAnime.banner,
                progress = progress,
                totalEpisodes = cachedAnime.episodes,
                latestEpisode = cachedAnime.latestEpisode ?: cachedAnime.nextAiringEpisode?.let { it - 1 },
                status = cachedAnime.status ?: "",
                averageScore = cachedAnime.averageScore,
                genres = cachedAnime.genres.ifEmpty { entry.node.genres },
                listStatus = mapFromMalStatus(status),
                userScore = entry.list_status?.score?.takeIf { it > 0 },
                malId = malId,
                format = cachedAnime.format,
                updatedAt = updatedAt
            )
        } else {
            AnimeMedia(
                id = malId,
                title = entry.node.title,
                titleEnglish = entry.node.alternative_titles?.en ?: entry.node.title,
                cover = entry.node.main_picture?.large ?: entry.node.main_picture?.medium ?: "",
                progress = progress,
                totalEpisodes = entry.node.num_episodes,
                genres = entry.node.genres,
                listStatus = mapFromMalStatus(status),
                userScore = entry.list_status?.score?.takeIf { it > 0 },
                malId = malId,
                updatedAt = updatedAt
            )
        }

        when (mapFromMalStatus(status)) {
            "CURRENT" -> currentlyWatching.add(anime)
            "PLANNING" -> planningToWatch.add(anime)
            "COMPLETED" -> completed.add(anime)
            "PAUSED" -> onHold.add(anime)
            "DROPPED" -> dropped.add(anime)
            else -> planningToWatch.add(anime) // Default to planning for unknown status
        }
    }

    // Keep MAL's own ordering (most recently updated first). Re-sorting here by
    // averageScore would override the "Last Updated" default the list screens offer.
    _currentlyWatching.value = currentlyWatching
    _planningToWatch.value = planningToWatch
    _completed.value = completed
    _onHold.value = onHold
    _dropped.value = dropped

    // Diagnostic: per-status counts and duplicate/skip detection (compare against the MAL
    // website's own status counts; duplicates here indicate offset-pagination skips).
    val statusCounts = mutableMapOf<String, Int>()
    val seenIds = mutableSetOf<Int>()
    var duplicates = 0
    entries.forEach { entry ->
        val st = entry.list_status?.status ?: "unknown"
        statusCounts[st] = (statusCounts[st] ?: 0) + 1
        if (!seenIds.add(entry.node.id)) duplicates++
    }

    loadMalFavoritesFromCache()
    hasLoadedUserLists = true
    refreshPersonalizedGenresIfNeeded()
    saveHomeDataToCache()
    return true
}

internal fun MainViewModel.toggleMalFavoriteById(mediaId: Int) {
    val currentFavorites = _malFavorites.value.toMutableList()
    val existingIndex = currentFavorites.indexOfFirst { it.id == mediaId || it.malId == mediaId }
    if (existingIndex >= 0) {
        currentFavorites.removeAt(existingIndex)
    } else {
        // Try to find the anime in existing lists
        val allAnime = _currentlyWatching.value + _planningToWatch.value + _completed.value + _onHold.value + _dropped.value
        val anime = allAnime.find { it.id == mediaId || it.malId == mediaId }
        if (anime != null) {
            currentFavorites.add(anime)
        }
    }
    _malFavorites.value = currentFavorites
    userPreferences.saveMalFavorites(currentFavorites.map { it.id })
}

internal fun MainViewModel.loadMalFavoritesFromCache() {
    val favoriteIds = userPreferences.getMalFavorites()
    val allAnime = _currentlyWatching.value + _planningToWatch.value + _completed.value + _onHold.value + _dropped.value
    val favoriteAnimeList = mutableListOf<AnimeMedia>()
    for (id in favoriteIds) {
        val anime = allAnime.find { it.id == id || it.malId == id }
        if (anime != null) {
            favoriteAnimeList.add(anime)
        }
    }
    _malFavorites.value = favoriteAnimeList
}
