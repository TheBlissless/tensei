package com.blissless.tensei.data.cache

import com.blissless.tensei.data.anime.json
import com.blissless.tensei.data.models.TmdbEpisode
import com.blissless.tensei.util.ErrorHandler
import kotlinx.coroutines.flow.update

// Episode titles from TMDB. Every anime is one file in the data cache, so saving one
// anime's titles rewrites only that file. Titles of anime that are in none of the user's
// lists expire after a day; titles of anime in a list are kept (see pruneTmdbEpisodeCache).

// Bumped when episode matching changes so stale empty/generic results are re-fetched.
// v7: reject TMDB movie-endpoint matches for TV series (e.g. One Piece wrong 4-ep cache).
internal const val TMDB_CACHE_VERSION = 7

private fun tmdbName(animeId: Int) = "$TMDB_FOLDER/$animeId"

fun CacheManager.getCachedTmdbEpisodes(animeId: Int, status: String? = null): List<TmdbEpisode>? {
    if (status == "RELEASING") return null
    val data = _tmdbEpisodeCache.value[animeId] ?: return null
    val savedAt = _tmdbCacheTimestamps[animeId] ?: return data
    if (animeId in _persistentTmdbIds) return data
    if (System.currentTimeMillis() - savedAt > TMDB_CACHE_MAX_AGE_MS) {
        _tmdbEpisodeCache.update { it - animeId }
        _tmdbCacheTimestamps.remove(animeId)
        store.removeAsync(tmdbName(animeId))
        return null
    }
    return data
}

fun CacheManager.cacheTmdbEpisodes(animeId: Int, episodes: List<TmdbEpisode>) {
    _tmdbEpisodeCache.update { it + (animeId to episodes) }
    _tmdbCacheTimestamps[animeId] = System.currentTimeMillis()
    store.writeAsync(tmdbName(animeId)) { json.encodeToString(episodes) }
}

fun CacheManager.clearTmdbEpisodeCache(animeId: Int) {
    _tmdbEpisodeCache.update { it - animeId }
    _tmdbCacheTimestamps.remove(animeId)
    _persistentTmdbIds.remove(animeId)
    store.removeAsync(tmdbName(animeId))
    savePersistentTmdbIds()
}

/**
 * Keeps the titles of the anime in [retainedIds] (the anime in the user's lists) for
 * another day and deletes the titles of other anime once they are a day old.
 */
fun CacheManager.pruneTmdbEpisodeCache(retainedIds: Set<Int>) {
    val now = System.currentTimeMillis()
    _persistentTmdbIds.clear()
    _persistentTmdbIds.addAll(retainedIds)
    retainedIds.forEach { id ->
        if (_tmdbEpisodeCache.value.containsKey(id)) {
            _tmdbCacheTimestamps[id] = now
            store.touchAsync(tmdbName(id))
        }
    }
    val expired = _tmdbEpisodeCache.value.keys.filter { id ->
        id !in retainedIds && now - (_tmdbCacheTimestamps[id] ?: 0L) > TMDB_CACHE_MAX_AGE_MS
    }
    if (expired.isNotEmpty()) {
        _tmdbEpisodeCache.update { map -> map.filterKeys { it !in expired } }
        expired.forEach { id ->
            _tmdbCacheTimestamps.remove(id)
            store.removeAsync(tmdbName(id))
        }
    }
    savePersistentTmdbIds()
}

/**
 * Loads the saved episode titles into memory. Call once at start, off the main thread:
 * every saved anime is one file.
 */
fun CacheManager.loadTmdbEpisodeCache() {
    try {
        // Drop the saved titles whenever their format changes (e.g. movie entries now
        // expanding to the anime's episode count).
        if (store.read(TMDB_VERSION_FILE)?.trim() != TMDB_CACHE_VERSION.toString()) {
            store.clearFolder(TMDB_FOLDER)
            store.remove(TMDB_IDS_FILE)
            store.write(TMDB_VERSION_FILE, TMDB_CACHE_VERSION.toString())
            return
        }
        store.read(TMDB_IDS_FILE)?.let { text ->
            runCatching { json.decodeFromString<List<Int>>(text) }
                .getOrNull()
                ?.forEach { _persistentTmdbIds.add(it) }
        }
        val now = System.currentTimeMillis()
        val restored = mutableMapOf<Int, List<TmdbEpisode>>()
        for (rawName in store.names(TMDB_FOLDER)) {
            val id = rawName.toIntOrNull() ?: continue
            val name = tmdbName(id)
            val savedAt = store.lastModified(name)
            if (id !in _persistentTmdbIds && now - savedAt > TMDB_CACHE_MAX_AGE_MS) {
                store.removeAsync(name)
                continue
            }
            val text = store.read(name) ?: continue
            val episodes = try {
                json.decodeFromString<List<TmdbEpisode>>(text)
            } catch (e: Exception) {
                ErrorHandler.ignore("CacheManager", "could not read saved episode titles", e)
                null
            }
            if (episodes == null) {
                store.removeAsync(name)
                continue
            }
            restored[id] = episodes
            _tmdbCacheTimestamps[id] = savedAt
        }
        _tmdbEpisodeCache.value = restored
    } catch (e: Exception) {
        ErrorHandler.ignore("CacheManager", "could not load saved episode titles", e)
    }
}

private fun CacheManager.savePersistentTmdbIds() {
    val ids = _persistentTmdbIds.toList()
    store.writeAsync(TMDB_IDS_FILE) { json.encodeToString(ids) }
}
