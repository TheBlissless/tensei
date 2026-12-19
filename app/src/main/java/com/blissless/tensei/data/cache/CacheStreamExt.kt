package com.blissless.tensei.data.cache

import com.blissless.tensei.data.anime.json
import com.blissless.tensei.data.models.CachedExtensionStream
import com.blissless.tensei.util.ErrorHandler

// Resolved streams of extensions. Every resolved episode is one file in the data cache,
// read when it is first asked for and deleted a day after it was saved.

// A day of watching adds far fewer entries; the limit only stops a cache that grows
// without end when entries are not read again.
private const val MAX_SAVED_STREAMS = 2000

private fun streamName(key: String) = "$EXTENSION_STREAM_FOLDER/$key"

fun CacheManager.getCachedExtensionStream(key: String): CachedExtensionStream? {
    val cached = _extensionStreamCache[key] ?: readExtensionStream(key) ?: return null
    if (System.currentTimeMillis() - cached.cachedAt > CacheManager.STREAM_CACHE_DURATION_MS) {
        invalidateExtensionStreamCache(key)
        return null
    }
    return cached
}

/** Reads the saved stream of [key] into memory, or null when there is none or it is unreadable. */
private fun CacheManager.readExtensionStream(key: String): CachedExtensionStream? {
    val name = streamName(key)
    val text = store.read(name) ?: return null
    val cached = try {
        json.decodeFromString<CachedExtensionStream>(text)
    } catch (e: Exception) {
        ErrorHandler.ignore("CacheManager", "could not read a saved stream", e)
        null
    }
    if (cached == null) {
        store.removeAsync(name)
    } else {
        _extensionStreamCache[key] = cached
    }
    return cached
}

fun CacheManager.cacheExtensionStream(key: String, data: CachedExtensionStream) {
    _extensionStreamCache[key] = data
    store.writeAsync(streamName(key)) { json.encodeToString(data) }
}

fun CacheManager.invalidateExtensionStreamCache(key: String) {
    _extensionStreamCache.remove(key)
    store.removeAsync(streamName(key))
}

fun CacheManager.clearAnimeExtensionStreamCaches(animeId: Int) {
    val prefix = "${animeId}_"
    _extensionStreamCache.keys.filter { it.startsWith(prefix) }.forEach { _extensionStreamCache.remove(it) }
    store.removeMatchingAsync(EXTENSION_STREAM_FOLDER, prefix)
}

fun CacheManager.clearAllExtensionStreamCaches() {
    _extensionStreamCache.clear()
    store.clearFolderAsync(EXTENSION_STREAM_FOLDER)
}

/**
 * Deletes saved streams that are older than a day and, when there are more than
 * [MAX_SAVED_STREAMS], the oldest beyond that. Call once at start, off the main thread.
 */
fun CacheManager.deleteExpiredExtensionStreams() {
    val now = System.currentTimeMillis()
    val savedAtByKey = store.names(EXTENSION_STREAM_FOLDER)
        .associateWith { key -> store.lastModified(streamName(key)) }
    if (savedAtByKey.size > MAX_SAVED_STREAMS) {
        savedAtByKey.entries.sortedBy { it.value }
            .take(savedAtByKey.size - MAX_SAVED_STREAMS)
            .forEach { store.removeAsync(streamName(it.key)) }
    }
    savedAtByKey.forEach { (key, savedAt) ->
        if (now - savedAt > CacheManager.STREAM_CACHE_DURATION_MS) store.removeAsync(streamName(key))
    }
}
