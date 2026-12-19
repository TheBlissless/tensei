package com.blissless.tensei.viewmodel

import android.content.Context
import com.blissless.tensei.data.cache.cacheExtensionStream
import com.blissless.tensei.data.cache.clearAllExtensionStreamCaches
import com.blissless.tensei.data.cache.clearAnimeExtensionStreamCaches
import com.blissless.tensei.data.cache.clearPlaybackPosition
import com.blissless.tensei.data.cache.getCacheDataSourceFactory
import com.blissless.tensei.data.cache.getCachedExtensionStream
import com.blissless.tensei.data.cache.getPlaybackPosition
import com.blissless.tensei.data.cache.invalidateExtensionStreamCache
import com.blissless.tensei.data.cache.onPlaybackEnded
import com.blissless.tensei.data.cache.removeContinueWatchingEntry
import com.blissless.tensei.data.cache.savePlaybackPosition
import com.blissless.tensei.data.models.CachedExtensionStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Cache and playback-position passthroughs for [MainViewModel].
 *
 * Extracted from MainViewModel.kt to reduce file size. All public signatures
 * are preserved as extension functions; existing call sites compile unchanged.
 */

// ─── Disk cache factory ─────────────────────────────────────────────────────

fun MainViewModel.getCacheDataSourceFactory(
    referer: String,
    extensionClient: OkHttpClient? = null,
    extensionHeaders: Map<String, String> = emptyMap(),
) = cacheManager.getCacheDataSourceFactory(referer, extensionClient, extensionHeaders)

/** The player was closed: the video cache may be reopened with a new limit from now on. */
fun MainViewModel.onPlaybackEnded() = cacheManager.onPlaybackEnded()

// ─── Playback position ──────────────────────────────────────────────────────

fun MainViewModel.savePlaybackPosition(
    animeId: Int,
    episode: Int,
    position: Long,
    duration: Long = 0L,
    isOffline: Boolean = false,
) = cacheManager.savePlaybackPosition(animeId, episode, position, duration, isOffline)

fun MainViewModel.getPlaybackPosition(
    animeId: Int,
    episode: Int,
    isOffline: Boolean = false,
) = cacheManager.getPlaybackPosition(animeId, episode, isOffline)

fun MainViewModel.clearPlaybackPosition(animeId: Int, episode: Int) =
    cacheManager.clearPlaybackPosition(animeId, episode)

fun MainViewModel.removeContinueWatchingEntry(animeId: Int, episode: Int) =
    cacheManager.removeContinueWatchingEntry(animeId, episode)

// ─── Stream cache invalidation ──────────────────────────────────────────────

fun MainViewModel.getCachedExtensionStream(animeId: Int, episode: Int): CachedExtensionStream? {
    return cacheManager.getCachedExtensionStream("${animeId}_$episode")
}

fun MainViewModel.cacheExtensionStream(animeId: Int, episode: Int, data: CachedExtensionStream) {
    cacheManager.cacheExtensionStream("${animeId}_$episode", data)
}

fun MainViewModel.invalidateExtensionStreamCache(animeId: Int, episode: Int) {
    cacheManager.invalidateExtensionStreamCache("${animeId}_$episode")
}

fun MainViewModel.clearAnimeExtensionStreamCaches(animeId: Int) {
    cacheManager.clearAnimeExtensionStreamCaches(animeId)
}

fun MainViewModel.clearAllExtensionStreamCaches() {
    cacheManager.clearAllExtensionStreamCaches()
}

fun MainViewModel.removeFromVideoCache(videoUrl: String) {
    cacheManager.removeFromVideoCache(videoUrl)
}

// ─── Video cache management ─────────────────────────────────────────────────

/** The space used by the video cache. The folder is walked on a background thread. */
suspend fun MainViewModel.getVideoCacheSize(context: Context): Long =
    withContext(Dispatchers.IO) { cacheManager.getVideoCacheSize(context) }

/** Clears the video cache and the detail caches. Runs on a background thread. */
suspend fun MainViewModel.clearNonEssentialCaches(context: Context) =
    withContext(Dispatchers.IO) { cacheManager.clearNonEssentialCaches(context) }
