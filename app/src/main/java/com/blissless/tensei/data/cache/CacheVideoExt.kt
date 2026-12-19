package com.blissless.tensei.data.cache

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.OkHttpClient
import java.io.File

// Media3 video cache: the bytes of played videos, kept so that seeking back and watching
// again does not download them twice. The cache is opened when playback first needs it,
// with the limit of the "Max Buffer Size" setting.

private const val VIDEO_CACHE_FOLDER = "video_cache"
private const val MIN_VIDEO_CACHE_BYTES = 50L * 1024 * 1024
private const val MAX_VIDEO_CACHE_BYTES = 2L * 1024 * 1024 * 1024
private const val DEFAULT_VIDEO_CACHE_BYTES = 200L * 1024 * 1024

private val videoCacheLock = Any()

// The limit chosen in the settings (see setVideoCacheLimit) and the limit the open cache
// was created with. Read and written while holding videoCacheLock.
private var requestedVideoCacheLimitBytes = DEFAULT_VIDEO_CACHE_BYTES
private var appliedVideoCacheLimitBytes = 0L

// Whether a player is playing through the cache. Its limit cannot change meanwhile.
@Volatile
private var videoCacheInUse = false

/**
 * Sets the largest amount of video the cache may hold. An open cache keeps its limit while
 * a player uses it and is reopened with the new limit when the next playback starts.
 */
fun CacheManager.setVideoCacheLimit(limitBytes: Long) {
    requestedVideoCacheLimitBytes = limitBytes.coerceIn(MIN_VIDEO_CACHE_BYTES, MAX_VIDEO_CACHE_BYTES)
}

/** Tells the cache that no player is using it any more, so that a new limit can be applied. */
fun CacheManager.onPlaybackEnded() {
    videoCacheInUse = false
}

/**
 * Opens the cache if it is not open, with the requested limit. Returns null when the cache
 * could not be created; playback then works without caching.
 */
@OptIn(UnstableApi::class)
private fun openVideoCache(context: Context): SimpleCache? {
    synchronized(videoCacheLock) {
        if (CacheManager.isCacheInitialized) {
            if (videoCacheInUse || appliedVideoCacheLimitBytes == requestedVideoCacheLimitBytes) {
                return CacheManager.videoCache
            }
            closeVideoCache()
        }
        try {
            val cacheDir = File(context.cacheDir, VIDEO_CACHE_FOLDER)
            cacheDir.mkdirs()
            val limit = requestedVideoCacheLimitBytes
            val dbProvider = StandaloneDatabaseProvider(context)
            CacheManager.videoDbProvider = dbProvider
            CacheManager.videoCache = SimpleCache(cacheDir, LeastRecentlyUsedCacheEvictor(limit), dbProvider)
            CacheManager.isCacheInitialized = true
            appliedVideoCacheLimitBytes = limit
        } catch (_: Exception) {
            // Cache creation failed, continue without caching
        }
        return CacheManager.videoCache
    }
}

/** Releases the open cache; it is opened again when playback next needs it. */
internal fun closeVideoCache() {
    synchronized(videoCacheLock) {
        try {
            CacheManager.videoCache?.release()
        } catch (_: Exception) {
            // Cache release failed
        }
        CacheManager.videoCache = null
        CacheManager.videoDbProvider = null
        CacheManager.isCacheInitialized = false
    }
}

/**
 * A data source factory that reads video through the video cache, or null when caching is
 * not available. Streams are loaded with the extension's own client when it provides one,
 * otherwise with the app's media client, which checks server certificates.
 */
@OptIn(UnstableApi::class)
fun CacheManager.getCacheDataSourceFactory(referer: String, extensionClient: OkHttpClient? = null, extensionHeaders: Map<String, String> = emptyMap()): CacheDataSource.Factory? {
    val cache = openVideoCache(appContext) ?: return null
    videoCacheInUse = true
    val appClient = try {
        eu.kanade.tachiyomi.network.NetworkHelper.getInstance().mediaClient
    } catch (_: Exception) {
        null
    }
    val upstreamFactory = when {
        extensionClient != null && extensionHeaders.isNotEmpty() ->
            OkHttpDataSource.Factory(extensionClient).setDefaultRequestProperties(extensionHeaders)
        extensionClient != null ->
            OkHttpDataSource.Factory(extensionClient).setDefaultRequestProperties(mapOf("Referer" to referer))
        appClient != null && extensionHeaders.isNotEmpty() ->
            OkHttpDataSource.Factory(appClient).setDefaultRequestProperties(extensionHeaders)
        appClient != null ->
            OkHttpDataSource.Factory(appClient).setDefaultRequestProperties(mapOf("Referer" to referer))
        else -> return null
    }
    return CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(upstreamFactory)
}
