package com.blissless.tensei.data.cache

import android.content.Context
import com.blissless.tensei.data.anime.json
import com.blissless.tensei.data.models.AiringCacheData
import com.blissless.tensei.data.models.AiringScheduleAnime
import com.blissless.tensei.data.models.ExploreCacheData
import com.blissless.tensei.data.models.HomeCacheData
import com.blissless.tensei.data.models.MangaExploreMedia
import com.blissless.tensei.util.ErrorHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// Saved home, explore, manga explore and airing-schedule data: one file per screen in the
// data cache. A file is valid for a set time after it was saved (its modification time).
// Loading decodes on a background thread; saving encodes and writes on a background thread,
// so [data] must not be changed after a save was requested.

/** Forgets the saved home screen, so that it is fetched again on the next refresh. */
fun CacheManager.invalidateUserCache() {
    store.remove(CacheManager.CACHE_HOME_DATA)
}

/** Whether the entry [name] exists and was saved less than [durationMs] ago. */
fun CacheManager.isCacheValid(name: String, durationMs: Long = CacheManager.CACHE_DURATION_MS): Boolean {
    val savedAt = store.lastModified(name)
    return savedAt > 0L && System.currentTimeMillis() - savedAt < durationMs
}

/** Whether an airing schedule has been saved, whatever its age. */
fun CacheManager.hasSavedAiringSchedule(): Boolean = store.lastModified(CacheManager.CACHE_AIRING_DATA) > 0L

private suspend inline fun <reified T> CacheManager.readEntry(name: String, durationMs: Long): T? {
    if (!isCacheValid(name, durationMs)) return null
    val text = store.read(name) ?: return null
    return withContext(Dispatchers.Default) {
        try {
            json.decodeFromString<T>(text)
        } catch (e: Exception) {
            ErrorHandler.report("CacheManager", "could not read the saved $name data, returning null", e)
            null
        }
    }
}

fun CacheManager.saveHomeDataToCache(data: HomeCacheData) {
    store.writeAsync(CacheManager.CACHE_HOME_DATA) { json.encodeToString(HomeCacheData.serializer(), data) }
}

/** The saved home screen when it is at most a week old. */
suspend fun CacheManager.loadHomeDataFromCache(): HomeCacheData? =
    readEntry(CacheManager.CACHE_HOME_DATA, CacheManager.CACHE_DURATION_MS)

fun CacheManager.saveExploreDataToCache(data: ExploreCacheData) {
    store.writeAsync(CacheManager.CACHE_EXPLORE_DATA) { json.encodeToString(ExploreCacheData.serializer(), data) }
}

/** The saved explore screen when it is at most six hours old. */
suspend fun CacheManager.loadExploreDataFromCache(): ExploreCacheData? =
    readEntry(CacheManager.CACHE_EXPLORE_DATA, CacheManager.EXPLORE_CACHE_DURATION_MS)

fun CacheManager.saveMangaExploreToCache(sections: Map<String, List<MangaExploreMedia>>) {
    store.writeAsync(CacheManager.CACHE_MANGA_EXPLORE_DATA) { json.encodeToString(sections) }
}

/** The saved manga explore screen when it is at most six hours old. */
suspend fun CacheManager.loadMangaExploreFromCache(): Map<String, List<MangaExploreMedia>>? =
    readEntry(CacheManager.CACHE_MANGA_EXPLORE_DATA, CacheManager.EXPLORE_CACHE_DURATION_MS)

fun CacheManager.saveAiringScheduleCache(scheduleByDay: Map<Int, List<AiringScheduleAnime>>, airingAnimeList: List<AiringScheduleAnime>) {
    store.writeAsync(CacheManager.CACHE_AIRING_DATA) {
        json.encodeToString(AiringCacheData.serializer(), AiringCacheData(scheduleByDay, airingAnimeList))
    }
}

/** The saved airing schedule, whatever its age. */
suspend fun CacheManager.loadAiringScheduleCache(): AiringCacheData? = readEntry<AiringCacheData>(CacheManager.CACHE_AIRING_DATA, Long.MAX_VALUE)

/**
 * The saved airing schedule and the time it was saved, for the home screen widget, which
 * has no [CacheManager] and reads on its own worker thread.
 */
fun readSavedAiringSchedule(context: Context): Pair<AiringCacheData, Long>? {
    val cache = CacheStore(File(context.applicationContext.cacheDir, CacheManager.DATA_DIRECTORY))
    val savedAt = cache.lastModified(CacheManager.CACHE_AIRING_DATA)
    if (savedAt <= 0L) return null
    val text = cache.read(CacheManager.CACHE_AIRING_DATA) ?: return null
    return try {
        json.decodeFromString<AiringCacheData>(text) to savedAt
    } catch (_: Exception) {
        null
    }
}
