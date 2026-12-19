package com.blissless.tensei.data.cache

import com.blissless.tensei.data.anime.json
import com.blissless.tensei.data.models.PlaybackPositionCache
import com.blissless.tensei.util.ErrorHandler
import kotlinx.coroutines.flow.update

// Playback position persistence (resume points, durations, continue-watching entries):
// one small file in the data cache, rewritten on a background thread after each change.

fun CacheManager.loadPlaybackPositions() {
    try {
        val text = store.read(CacheManager.CACHE_PLAYBACK_POSITIONS) ?: return
        val cacheData = json.decodeFromString<PlaybackPositionCache>(text)
        _playbackPositions.value = cacheData.positions
        _playbackDurations.value = cacheData.durations
        _startedAt.value = cacheData.startedAt
    } catch (e: Exception) {
        ErrorHandler.ignore("CacheManager", "could not read the saved playback positions", e)
    }
}

/** Saves the three lists as they are now. */
private fun CacheManager.persistPlaybackPositions() {
    val positions = _playbackPositions.value
    val durations = _playbackDurations.value
    val started = _startedAt.value
    store.writeAsync(CacheManager.CACHE_PLAYBACK_POSITIONS) {
        json.encodeToString(PlaybackPositionCache.serializer(), PlaybackPositionCache(positions, durations, started))
    }
}

fun CacheManager.savePlaybackPosition(animeId: Int, episode: Int, position: Long, duration: Long = 0L, isOffline: Boolean = false) {
    val key = "${animeId}_$episode${if (isOffline) "_offline" else ""}"
    // Playback that reached the last few seconds is finished, not something to come back to:
    // never create a Continue Watching entry for it, and drop an existing one when the user
    // scrubs or watches to the end. Unknown duration (0) can't be judged, so it saves as usual.
    if (duration > 0L && position > 0L && duration - position <= CacheManager.PLAYBACK_FINISHED_TAIL_MS) {
        clearPlaybackPosition(animeId, episode, isOffline)
        return
    }
    _playbackPositions.update { it + (key to position) }
    if (duration > 0L) {
        _playbackDurations.update { it + (key to duration) }
    }
    if (!_startedAt.value.containsKey(key) && position > 0L) {
        _startedAt.update { it + (key to System.currentTimeMillis()) }
    }
    persistPlaybackPositions()
}

fun CacheManager.getPlaybackPosition(animeId: Int, episode: Int, isOffline: Boolean = false): Long = _playbackPositions.value["${animeId}_$episode${if (isOffline) "_offline" else ""}"] ?: 0L

fun CacheManager.getPlaybackDuration(animeId: Int, episode: Int, isOffline: Boolean = false): Long = _playbackDurations.value["${animeId}_$episode${if (isOffline) "_offline" else ""}"] ?: 0L

fun CacheManager.clearPlaybackPosition(animeId: Int, episode: Int, isOffline: Boolean = false) {
    val key = "${animeId}_$episode${if (isOffline) "_offline" else ""}"
    if (_playbackPositions.value.containsKey(key)) {
        _playbackPositions.update { it - key }
        _playbackDurations.update { it - key }
        _startedAt.update { it - key }
        persistPlaybackPositions()
    }
}

fun CacheManager.clearAllPlaybackPositionsForAnime(animeId: Int) {
    val prefix = "${animeId}_"
    _playbackPositions.update { map -> map.filterKeys { !it.startsWith(prefix) } }
    _playbackDurations.update { map -> map.filterKeys { !it.startsWith(prefix) } }
    _startedAt.update { map -> map.filterKeys { !it.startsWith(prefix) } }
    persistPlaybackPositions()
}

fun CacheManager.removeContinueWatchingEntry(animeId: Int, episode: Int, isOffline: Boolean = false) {
    clearPlaybackPosition(animeId, episode, isOffline)
}
