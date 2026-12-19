package com.blissless.tensei.player.skip

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.blissless.tensei.data.models.EpisodeTimestamps
import com.blissless.tensei.data.models.Timestamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Local cache for storing computed OP/ED timestamps.
 *
 * This avoids re-computing fingerprints for episodes that have already been processed.
 * Timestamps are stored per anime/episode and persist across app restarts.
 *
 * The entries are kept in memory and read from disk once, so a lookup does not decode
 * anything. Saving an entry writes the whole list on a background thread. Every entry is
 * stored once, under its anime id when it has one and otherwise under its anime name; a
 * second in-memory index finds entries by name.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TimestampCache(private val context: Context) {

    companion object {
        private const val PREFS_NAME = "timestamp_cache"
        private const val KEY_CACHE_DATA = "cache_data"
        private const val KEY_CACHE_VERSION = "cache_version"

        // Increment this when cache format changes
        private const val CURRENT_VERSION = 1

        // The oldest entries are dropped above this number.
        private const val MAX_ENTRIES = 2000
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = false
    }

    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val lock = Any()

    // The entries by their key, or null before they were read. Guarded by [lock].
    private var entries: MutableMap<String, CachedTimestamp>? = null

    // Name key → key of the entry, for entries stored under their anime id. Guarded by [lock].
    private val nameKeys = HashMap<String, String>()

    // One worker, so that a later save is always written last.
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    init {
        // Read the saved entries before the first lookup, usually off the main thread.
        background.launch { synchronized(lock) { ensureLoaded() } }
    }

    /**
     * Cached timestamp entry
     */
    @Serializable
    data class CachedTimestamp(
        val animeId: Int,
        val animeName: String,
        val episodeNumber: Int,
        val introStart: Float? = null,  // in seconds
        val introEnd: Float? = null,
        val creditsStart: Float? = null,
        val creditsEnd: Float? = null,
        val source: String,              // "aniskip", "animethemes", "fingerprint", "animekai"
        val confidence: Float = 1.0f,    // 0.0 to 1.0
        val timestamp: Long = System.currentTimeMillis()
    ) {
        fun hasTimestamps(): Boolean = introStart != null || creditsStart != null
    }

    /**
     * Cache data structure
     */
    @Serializable
    data class CacheData(
        val entries: Map<String, CachedTimestamp> = emptyMap()
    )

    /**
     * Get cached timestamp for an anime/episode
     */
    fun getTimestamp(animeId: Int, episodeNumber: Int): CachedTimestamp? = synchronized(lock) {
        ensureLoaded()[idKey(animeId, episodeNumber)]
    }

    /**
     * Get cached timestamp by anime name (fallback when no ID)
     */
    fun getTimestampByName(animeName: String, episodeNumber: Int): CachedTimestamp? = synchronized(lock) {
        val loaded = ensureLoaded()
        loaded[nameKeys[nameKey(animeName, episodeNumber)]]
    }

    /**
     * Save timestamp to cache
     */
    fun saveTimestamp(timestamp: CachedTimestamp) {
        val snapshot: Map<String, CachedTimestamp> = synchronized(lock) {
            val loaded = ensureLoaded()
            val key = entryKey(timestamp)
            loaded[key] = timestamp
            nameKeys[nameKey(timestamp.animeName, timestamp.episodeNumber)] = key
            trimToLimit(loaded)
            loaded.toMap()
        }
        background.launch { persist(snapshot) }
    }

    /**
     * Save OP/ED timestamps from EpisodeTimestamps format.
     * This is the unified method for saving timestamps from any source.
     *
     * @param animeId The anime ID (can be MAL ID or AniList ID)
     * @param animeName The anime name for fallback lookups
     * @param episodeNumber The episode number
     * @param timestamps The timestamps to save
     * @param source The source identifier ("aniskip", "animethemes", "fingerprint", "animekai")
     */
    fun saveFromEpisodeTimestamps(
        animeId: Int,
        animeName: String,
        episodeNumber: Int,
        timestamps: EpisodeTimestamps,
        source: String
    ) {
        val cached = CachedTimestamp(
            animeId = animeId,
            animeName = animeName,
            episodeNumber = episodeNumber,
            introStart = timestamps.introStart?.toFloat(),
            introEnd = timestamps.introEnd?.toFloat(),
            creditsStart = timestamps.creditsStart?.toFloat(),
            creditsEnd = timestamps.creditsEnd?.toFloat(),
            source = source
        )
        saveTimestamp(cached)
    }

    /**
     * Convert CachedTimestamp to EpisodeTimestamps format.
     */
    fun toEpisodeTimestamps(cached: CachedTimestamp): EpisodeTimestamps {
        return EpisodeTimestamps(
            episodeNumber = cached.episodeNumber,
            introStart = cached.introStart?.toLong(),
            introEnd = cached.introEnd?.toLong(),
            creditsStart = cached.creditsStart?.toLong(),
            creditsEnd = cached.creditsEnd?.toLong(),
            recapStart = null,
            recapEnd = null,
            allTimestamps = buildList {
                if (cached.introStart != null && cached.introEnd != null) {
                    add(Timestamp(cached.introStart.toDouble(), "op", "op"))
                }
                if (cached.creditsStart != null) {
                    add(Timestamp(cached.creditsStart.toDouble(), "ed", "ed"))
                }
            }
        )
    }

    // Helper functions

    private fun idKey(animeId: Int, episodeNumber: Int): String = "$animeId|$episodeNumber"

    private fun nameKey(animeName: String, episodeNumber: Int): String = "name|${animeName.lowercase()}|$episodeNumber"

    /** The key an entry is stored under: its anime id when it has one, otherwise its anime name. */
    private fun entryKey(timestamp: CachedTimestamp): String =
        if (timestamp.animeId > 0) idKey(timestamp.animeId, timestamp.episodeNumber)
        else nameKey(timestamp.animeName, timestamp.episodeNumber)

    /** Reads the saved entries on the first call. Must hold [lock]. */
    private fun ensureLoaded(): MutableMap<String, CachedTimestamp> {
        entries?.let { return it }
        val loaded = HashMap<String, CachedTimestamp>()
        try {
            // A cache written in another format is dropped.
            if (prefs.getInt(KEY_CACHE_VERSION, 0) == CURRENT_VERSION) {
                prefs.getString(KEY_CACHE_DATA, null)?.let { text ->
                    // Older versions stored every entry twice, once more under its name;
                    // keying the values again keeps each of them once.
                    json.decodeFromString<CacheData>(text).entries.values.forEach { value ->
                        loaded[entryKey(value)] = value
                    }
                }
            }
        } catch (_: Exception) {
            loaded.clear()
            nameKeys.clear()
        }
        loaded.forEach { (key, value) -> nameKeys[nameKey(value.animeName, value.episodeNumber)] = key }
        trimToLimit(loaded)
        entries = loaded
        return loaded
    }

    /** Drops the oldest entries above [MAX_ENTRIES]. Must hold [lock]. */
    private fun trimToLimit(map: MutableMap<String, CachedTimestamp>) {
        if (map.size <= MAX_ENTRIES) return
        map.entries.sortedBy { it.value.timestamp }
            .take(map.size - MAX_ENTRIES)
            .forEach { (key, value) ->
                map.remove(key)
                val name = nameKey(value.animeName, value.episodeNumber)
                if (nameKeys[name] == key) nameKeys.remove(name)
            }
    }

    private fun persist(snapshot: Map<String, CachedTimestamp>) {
        try {
            val jsonString = json.encodeToString(CacheData(snapshot))
            prefs.edit {
                putString(KEY_CACHE_DATA, jsonString)
                    .putInt(KEY_CACHE_VERSION, CURRENT_VERSION)
            }
        } catch (_: Exception) {
        }
    }
}
