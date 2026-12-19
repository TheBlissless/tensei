package com.blissless.tensei.data.cache

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.OptIn
import androidx.core.content.edit
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.SimpleCache
import com.blissless.tensei.data.models.CharacterData
import com.blissless.tensei.data.models.DetailedAnimeData
import com.blissless.tensei.data.models.DetailedAnimeStaffEdge
import com.blissless.tensei.data.models.StaffData
import com.blissless.tensei.data.models.TmdbEpisode
import com.blissless.tensei.util.ErrorHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory caches of the app, the saved data below the cache directory (see [CacheStore])
 * and the video cache.
 *
 * @param sharedPreferences the settings file. Versions before the data cache directory
 *   kept the saved data in it; [migrateSavedData] moves it out, once. That migration is
 *   the only place where this class touches the settings file.
 */
@UnstableApi
class CacheManager(
    private val sharedPreferences: SharedPreferences,
    context: Context,
) {

    companion object {
        internal const val CACHE_DURATION_MS = 7 * 24 * 60 * 60 * 1000L
        // Explore feeds change slowly and are cheap to keep; six hours keeps them fresh
        // without refetching on every app open.
        internal const val EXPLORE_CACHE_DURATION_MS = 6 * 60 * 60 * 1000L
        internal const val STREAM_CACHE_DURATION_MS = 24 * 60 * 60 * 1000L // 24 hours
        // Playback within this tail of the media counts as finished: no Continue Watching card.
        internal const val PLAYBACK_FINISHED_TAIL_MS = 10_000L

        // Folder of the saved data inside the cache directory.
        internal const val DATA_DIRECTORY = "data_cache"

        // Entry names in the data cache (the file's modification time is the time it was saved).
        internal const val CACHE_EXPLORE_DATA = "explore"
        internal const val CACHE_HOME_DATA = "home"
        internal const val CACHE_MANGA_EXPLORE_DATA = "manga_explore"
        internal const val CACHE_AIRING_DATA = "airing"
        internal const val CACHE_PLAYBACK_POSITIONS = "playback_positions"

        // Video cache: created when playback first needs it, with the limit of the
        // "Max Buffer Size" setting (see CacheVideoExt).
        internal var videoCache: SimpleCache? = null
        internal var videoDbProvider: StandaloneDatabaseProvider? = null
        internal var isCacheInitialized = false

        // One-time move of the saved data out of the settings file (see migrateSavedData).
        private const val DATA_MIGRATION_KEY = "data_cache_version"
        private const val DATA_MIGRATION_VERSION = 1

        // Keys of the settings file that held saved data before the data cache existed.
        private val LEGACY_KEYS = listOf(
            "cache_home_data", "cache_home_time", "cache_explore_data", "cache_explore_time",
            "cache_manga_explore_data", "cache_manga_explore_time", "cache_airing_data", "cache_airing_time",
            "cache_playback_positions", "cache_stream_data", "cache_extension_streams",
            TMDB_LEGACY_DATA_KEY, TMDB_PERSISTENT_IDS, TMDB_LEGACY_VERSION_KEY,
        )
    }

    internal val appContext = context.applicationContext

    /** Saved data, one file per entry. */
    internal val store = CacheStore(File(appContext.cacheDir, DATA_DIRECTORY))

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    init {
        migrateSavedData()
    }

    internal val _playbackPositions = MutableStateFlow<Map<String, Long>>(emptyMap())
    val playbackPositions: StateFlow<Map<String, Long>> = _playbackPositions.asStateFlow()

    internal val _playbackDurations = MutableStateFlow<Map<String, Long>>(emptyMap())
    val playbackDurations: StateFlow<Map<String, Long>> = _playbackDurations.asStateFlow()

    internal val _startedAt = MutableStateFlow<Map<String, Long>>(emptyMap())
    val startedAt: StateFlow<Map<String, Long>> = _startedAt.asStateFlow()

    // Episode titles from TMDB. Entries of anime that are in none of the user's lists
    // expire after a day; the others are kept (see CacheTmdbExt).
    internal val _tmdbEpisodeCache = MutableStateFlow<Map<Int, List<TmdbEpisode>>>(emptyMap())
    val tmdbEpisodeCache: StateFlow<Map<Int, List<TmdbEpisode>>> = _tmdbEpisodeCache.asStateFlow()
    internal val TMDB_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000L
    internal val _tmdbCacheTimestamps = ConcurrentHashMap<Int, Long>()
    internal val _persistentTmdbIds = ConcurrentHashMap.newKeySet<Int>()

    // Resolved streams of extensions, by "<animeId>_<episode>".
    internal val _extensionStreamCache = ConcurrentHashMap<String, com.blissless.tensei.data.models.CachedExtensionStream>()

    private val _detailedAnimeCache = MutableStateFlow<Map<Int, DetailedAnimeData>>(emptyMap())
    val detailedAnimeCache: StateFlow<Map<Int, DetailedAnimeData>> = _detailedAnimeCache.asStateFlow()

    private val _characterCache = MutableStateFlow<Map<Int, CharacterData>>(emptyMap())
    val characterCache: StateFlow<Map<Int, CharacterData>> = _characterCache.asStateFlow()

    private val _staffCache = MutableStateFlow<Map<Int, StaffData>>(emptyMap())
    val staffCache: StateFlow<Map<Int, StaffData>> = _staffCache.asStateFlow()

    private val _allCharactersCache = MutableStateFlow<Map<Int, List<CharacterData>>>(emptyMap())
    val allCharactersCache: StateFlow<Map<Int, List<CharacterData>>> = _allCharactersCache.asStateFlow()

    private val _allStaffCache = MutableStateFlow<Map<Int, List<DetailedAnimeStaffEdge>>>(emptyMap())
    val allStaffCache: StateFlow<Map<Int, List<DetailedAnimeStaffEdge>>> = _allStaffCache.asStateFlow()

    // The caches below are filled from IO coroutines and read on the main thread, so their
    // bookkeeping uses maps that are safe for several threads.
    private val _detailedAnimeCacheTimestamps = ConcurrentHashMap<Int, Long>()
    private val DETAILED_ANIME_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000L // 24 hours
    private val MAX_DETAILED_ANIME_CACHE_SIZE = 50

    fun cacheDetailedAnime(animeId: Int, data: DetailedAnimeData) {
        _detailedAnimeCache.value += (animeId to data)
        _detailedAnimeCacheTimestamps[animeId] = System.currentTimeMillis()
        trimDetailedAnimeCacheToLimit()
    }

    fun clearDetailedAnimeCache(animeId: Int) {
        val updated = _detailedAnimeCache.value.toMutableMap()
        updated.remove(animeId)
        _detailedAnimeCache.value = updated
        _detailedAnimeCacheTimestamps.remove(animeId)
    }

    fun clearExpiredDetailedAnimeCache() {
        val now = System.currentTimeMillis()
        val expiredKeys = _detailedAnimeCacheTimestamps.filter { (_, timestamp) ->
            (now - timestamp) > DETAILED_ANIME_CACHE_MAX_AGE_MS
        }.keys

        if (expiredKeys.isNotEmpty()) {
            val updated = _detailedAnimeCache.value.toMutableMap()
            expiredKeys.forEach { key ->
                updated.remove(key)
                _detailedAnimeCacheTimestamps.remove(key)
            }
            _detailedAnimeCache.value = updated
        }
    }

    private fun trimDetailedAnimeCacheToLimit() {
        if (_detailedAnimeCache.value.size > MAX_DETAILED_ANIME_CACHE_SIZE) {
            val sortedByTime = _detailedAnimeCacheTimestamps.entries.sortedBy { it.value }
            val keysToRemove = sortedByTime.take(_detailedAnimeCache.value.size - MAX_DETAILED_ANIME_CACHE_SIZE).map { it.key }

            val updated = _detailedAnimeCache.value.toMutableMap()
            keysToRemove.forEach { key ->
                updated.remove(key)
                _detailedAnimeCacheTimestamps.remove(key)
            }
            _detailedAnimeCache.value = updated
        }
    }

    // Character cache
    private val _characterCacheTimestamps = ConcurrentHashMap<Int, Long>()
    private val CHARACTER_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000L
    private val MAX_CHARACTER_CACHE_SIZE = 100

    fun cacheCharacter(characterId: Int, data: CharacterData) {
        _characterCache.value += (characterId to data)
        _characterCacheTimestamps[characterId] = System.currentTimeMillis()
        trimCharacterCacheToLimit()
    }

    fun getCachedCharacter(characterId: Int): CharacterData? {
        val timestamp = _characterCacheTimestamps[characterId] ?: return null
        if (System.currentTimeMillis() - timestamp > CHARACTER_CACHE_MAX_AGE_MS) {
            _characterCacheTimestamps.remove(characterId)
            val updated = _characterCache.value.toMutableMap()
            updated.remove(characterId)
            _characterCache.value = updated
            return null
        }
        return _characterCache.value[characterId]
    }

    private fun trimCharacterCacheToLimit() {
        if (_characterCache.value.size > MAX_CHARACTER_CACHE_SIZE) {
            val sortedByTime = _characterCacheTimestamps.entries.sortedBy { it.value }
            val keysToRemove = sortedByTime.take(_characterCache.value.size - MAX_CHARACTER_CACHE_SIZE).map { it.key }
            val updated = _characterCache.value.toMutableMap()
            keysToRemove.forEach { key ->
                updated.remove(key)
                _characterCacheTimestamps.remove(key)
            }
            _characterCache.value = updated
        }
    }

    // Staff cache
    private val _staffCacheTimestamps = ConcurrentHashMap<Int, Long>()
    private val STAFF_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000L
    private val MAX_STAFF_CACHE_SIZE = 100

    fun cacheStaff(staffId: Int, data: StaffData) {
        _staffCache.value += (staffId to data)
        _staffCacheTimestamps[staffId] = System.currentTimeMillis()
        trimStaffCacheToLimit()
    }

    fun getCachedStaff(staffId: Int): StaffData? {
        val timestamp = _staffCacheTimestamps[staffId] ?: return null
        if (System.currentTimeMillis() - timestamp > STAFF_CACHE_MAX_AGE_MS) {
            _staffCacheTimestamps.remove(staffId)
            val updated = _staffCache.value.toMutableMap()
            updated.remove(staffId)
            _staffCache.value = updated
            return null
        }
        return _staffCache.value[staffId]
    }

    private fun trimStaffCacheToLimit() {
        if (_staffCache.value.size > MAX_STAFF_CACHE_SIZE) {
            val sortedByTime = _staffCacheTimestamps.entries.sortedBy { it.value }
            val keysToRemove = sortedByTime.take(_staffCache.value.size - MAX_STAFF_CACHE_SIZE).map { it.key }
            val updated = _staffCache.value.toMutableMap()
            keysToRemove.forEach { key ->
                updated.remove(key)
                _staffCacheTimestamps.remove(key)
            }
            _staffCache.value = updated
        }
    }

    // All Characters cache (keyed by animeId)
    private val _allCharactersCacheTimestamps = ConcurrentHashMap<Int, Long>()
    private val ALL_CHARACTERS_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000L
    private val MAX_ALL_CHARACTERS_CACHE_SIZE = 50

    fun cacheAllCharacters(animeId: Int, data: List<CharacterData>) {
        _allCharactersCache.value += (animeId to data)
        _allCharactersCacheTimestamps[animeId] = System.currentTimeMillis()
        trimAllCharactersCacheToLimit()
    }

    fun getCachedAllCharacters(animeId: Int): List<CharacterData>? {
        val timestamp = _allCharactersCacheTimestamps[animeId] ?: return null
        if (System.currentTimeMillis() - timestamp > ALL_CHARACTERS_CACHE_MAX_AGE_MS) {
            _allCharactersCacheTimestamps.remove(animeId)
            val updated = _allCharactersCache.value.toMutableMap()
            updated.remove(animeId)
            _allCharactersCache.value = updated
            return null
        }
        return _allCharactersCache.value[animeId]
    }

    private fun trimAllCharactersCacheToLimit() {
        if (_allCharactersCache.value.size > MAX_ALL_CHARACTERS_CACHE_SIZE) {
            val sortedByTime = _allCharactersCacheTimestamps.entries.sortedBy { it.value }
            val keysToRemove = sortedByTime.take(_allCharactersCache.value.size - MAX_ALL_CHARACTERS_CACHE_SIZE).map { it.key }
            val updated = _allCharactersCache.value.toMutableMap()
            keysToRemove.forEach { key ->
                updated.remove(key)
                _allCharactersCacheTimestamps.remove(key)
            }
            _allCharactersCache.value = updated
        }
    }

    // All Staff cache (keyed by animeId)
    private val _allStaffCacheTimestamps = ConcurrentHashMap<Int, Long>()
    private val ALL_STAFF_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000L
    private val MAX_ALL_STAFF_CACHE_SIZE = 50

    fun cacheAllStaff(animeId: Int, data: List<DetailedAnimeStaffEdge>) {
        _allStaffCache.value += (animeId to data)
        _allStaffCacheTimestamps[animeId] = System.currentTimeMillis()
        trimAllStaffCacheToLimit()
    }

    fun getCachedAllStaff(animeId: Int): List<DetailedAnimeStaffEdge>? {
        val timestamp = _allStaffCacheTimestamps[animeId] ?: return null
        if (System.currentTimeMillis() - timestamp > ALL_STAFF_CACHE_MAX_AGE_MS) {
            _allStaffCacheTimestamps.remove(animeId)
            val updated = _allStaffCache.value.toMutableMap()
            updated.remove(animeId)
            _allStaffCache.value = updated
            return null
        }
        return _allStaffCache.value[animeId]
    }

    private fun trimAllStaffCacheToLimit() {
        if (_allStaffCache.value.size > MAX_ALL_STAFF_CACHE_SIZE) {
            val sortedByTime = _allStaffCacheTimestamps.entries.sortedBy { it.value }
            val keysToRemove = sortedByTime.take(_allStaffCache.value.size - MAX_ALL_STAFF_CACHE_SIZE).map { it.key }
            val updated = _allStaffCache.value.toMutableMap()
            keysToRemove.forEach { key ->
                updated.remove(key)
                _allStaffCacheTimestamps.remove(key)
            }
            _allStaffCache.value = updated
        }
    }

    /** Forgets every resolved stream, so that each episode is resolved again when it is opened. */
    fun invalidateAllStreamCaches() {
        _extensionStreamCache.clear()
        store.clearFolderAsync(EXTENSION_STREAM_FOLDER)
    }

    /**
     * Empties the in-memory caches and deletes the saved data. The settings are not
     * touched: they used to be erased as well, because the saved data lived in the
     * settings file.
     */
    fun clearAllCaches() {
        _detailedAnimeCache.value = emptyMap()
        _detailedAnimeCacheTimestamps.clear()
        _characterCache.value = emptyMap()
        _characterCacheTimestamps.clear()
        _staffCache.value = emptyMap()
        _staffCacheTimestamps.clear()
        _allCharactersCache.value = emptyMap()
        _allCharactersCacheTimestamps.clear()
        _allStaffCache.value = emptyMap()
        _allStaffCacheTimestamps.clear()
        _tmdbEpisodeCache.value = emptyMap()
        _tmdbCacheTimestamps.clear()
        _persistentTmdbIds.clear()
        _extensionStreamCache.clear()
        _playbackPositions.value = emptyMap()
        _playbackDurations.value = emptyMap()
        _startedAt.value = emptyMap()
        store.clearAsync()
    }

    // Remove a specific video URL from the ExoPlayer cache
    // CacheDataSource uses CacheKeyFactory.DEFAULT which keys by uri.toString()
    @OptIn(UnstableApi::class)
    fun removeFromVideoCache(videoUrl: String) {
        val cache = videoCache ?: return
        try {
            cache.removeResource(videoUrl)
        } catch (e: Exception) { ErrorHandler.ignore("CacheManager", "operation failed (best-effort)", e) }
    }

    // ExoPlayer video cache management
    @OptIn(UnstableApi::class)
    fun clearVideoCache(context: Context): Long {
        var bytesCleared = 0L

        // First release the cache if it exists
        closeVideoCache()

        // Clear from disk
        try {
            val cacheDir = File(context.cacheDir, "video_cache")
            if (cacheDir.exists()) {
                bytesCleared = videoCacheBytes(cacheDir)
                cacheDir.deleteRecursively()
            }
        } catch (_: Exception) {
            // Disk cleanup failed
        }

        return bytesCleared
    }

    /** The space used by the video cache on disk. Walks the folder, so call it off the main thread. */
    @OptIn(UnstableApi::class)
    fun getVideoCacheSize(context: Context): Long {
        return try {
            val cacheDir = File(context.cacheDir, "video_cache")
            if (cacheDir.exists()) videoCacheBytes(cacheDir) else 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun videoCacheBytes(cacheDir: File): Long =
        cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    // Clear all non-essential caches (for settings "Clear Cache" button)
    fun clearNonEssentialCaches(context: Context) {
        clearVideoCache(context)
        clearExpiredDetailedAnimeCache()
        trimDetailedAnimeCacheToLimit()

        // Clear character/staff/all caches but keep playback positions
        _characterCache.value = emptyMap()
        _characterCacheTimestamps.clear()
        _staffCache.value = emptyMap()
        _staffCacheTimestamps.clear()
        _allCharactersCache.value = emptyMap()
        _allCharactersCacheTimestamps.clear()
        _allStaffCache.value = emptyMap()
        _allStaffCacheTimestamps.clear()

        // Clear resolved streams but keep playback positions
        _extensionStreamCache.clear()
        store.clearFolderAsync(EXTENSION_STREAM_FOLDER)
    }

    /**
     * Moves the data that versions before the data cache directory kept as JSON strings in
     * the settings file into the store, then removes it from the settings file. Runs once;
     * the saved times are kept as the modification times of the new files.
     */
    private fun migrateSavedData() {
        val prefs = sharedPreferences
        if (prefs.getInt(DATA_MIGRATION_KEY, 0) >= DATA_MIGRATION_VERSION) return
        try {
            val now = System.currentTimeMillis()
            // name in the store → keys of the text and of the saved time in the settings file
            val entries = listOf(
                Triple(CACHE_HOME_DATA, "cache_home_data", "cache_home_time"),
                Triple(CACHE_EXPLORE_DATA, "cache_explore_data", "cache_explore_time"),
                Triple(CACHE_MANGA_EXPLORE_DATA, "cache_manga_explore_data", "cache_manga_explore_time"),
                Triple(CACHE_AIRING_DATA, "cache_airing_data", "cache_airing_time"),
                Triple(CACHE_PLAYBACK_POSITIONS, "cache_playback_positions", null),
            )
            for ((name, dataKey, timeKey) in entries) {
                val text = prefs.getString(dataKey, null) ?: continue
                if (store.lastModified(name) == 0L) {
                    store.write(name, text)
                    val savedAt = if (timeKey != null) prefs.getLong(timeKey, 0L) else now
                    store.setLastModified(name, if (savedAt > 0L) savedAt else now)
                }
            }

            // Resolved streams: one JSON string with all entries → one file per entry.
            prefs.getString("cache_extension_streams", null)?.let { raw ->
                runCatching { json.decodeFromString<Map<String, com.blissless.tensei.data.models.CachedExtensionStream>>(raw) }
                    .getOrNull()
                    ?.forEach { (key, value) ->
                        val name = "$EXTENSION_STREAM_FOLDER/$key"
                        if (store.lastModified(name) == 0L) {
                            store.write(name, json.encodeToString(value))
                            if (value.cachedAt > 0L) store.setLastModified(name, value.cachedAt)
                        }
                    }
            }

            // Episode titles are only kept when they were saved by a version that reads
            // the current format (see TMDB_CACHE_VERSION). They were one JSON string that
            // held the encoded list of each anime under "animeId|savedTime".
            if (prefs.getInt(TMDB_LEGACY_VERSION_KEY, 0) == TMDB_CACHE_VERSION) {
                prefs.getString(TMDB_LEGACY_DATA_KEY, null)?.let { raw ->
                    runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrNull()?.forEach { (key, value) ->
                        val parts = key.split("|")
                        val id = parts.getOrNull(0)?.toIntOrNull() ?: return@forEach
                        val savedAt = parts.getOrNull(1)?.toLongOrNull() ?: now
                        val name = "$TMDB_FOLDER/$id"
                        if (store.lastModified(name) == 0L) {
                            store.write(name, value)
                            store.setLastModified(name, savedAt)
                        }
                    }
                }
                prefs.getString(TMDB_PERSISTENT_IDS, null)?.let { ids ->
                    store.write(TMDB_IDS_FILE, ids)
                }
            }
            store.write(TMDB_VERSION_FILE, TMDB_CACHE_VERSION.toString())
        } catch (e: Exception) {
            ErrorHandler.ignore("CacheManager", "could not move saved data out of the settings", e)
        }
        prefs.edit {
            LEGACY_KEYS.forEach { remove(it) }
            putInt(DATA_MIGRATION_KEY, DATA_MIGRATION_VERSION)
        }
    }
}

// Folder and file names inside the data cache.
internal const val EXTENSION_STREAM_FOLDER = "extension_stream"
internal const val TMDB_FOLDER = "tmdb_episode"
internal const val TMDB_IDS_FILE = "tmdb_persistent_ids"
internal const val TMDB_VERSION_FILE = "tmdb_version"

// Names of the same data in the settings file, for the one-time move into the data cache.
internal const val TMDB_LEGACY_DATA_KEY = "tmdb_episode_cache"
internal const val TMDB_PERSISTENT_IDS = "tmdb_persistent_ids"
internal const val TMDB_LEGACY_VERSION_KEY = "tmdb_cache_version"
