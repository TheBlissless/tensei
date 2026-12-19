package com.blissless.tensei.player.stream

import android.content.Context
import android.util.Log
import com.blissless.tensei.extensions.ExtensionDetector
import com.blissless.tensei.extensions.anime.AnimeExtensionManager
import com.blissless.tensei.extensions.anime.model.AnimeExtension
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException

/**
 * Upgraded SourceManager that subscribes to the new
 * `AnimeExtensionManager.installedExtensionsFlow` and maintains a live
 * `sourceId → SourceWithExt` map.
 *
 * REPLACES the old `com/blissless/tensei/stream/SourceManager.kt` that
 * loaded extensions ad-hoc via a synchronous `loadSources()` call.
 *
 * What's new vs the old version:
 *
 *   1. Constructor calls `AnimeExtensionManager.init(context)` to make
 *      sure the singleton is created (it's idempotent).
 *   2. `sources: StateFlow<List<SourceWithExt>>` is now reactive —
 *      whenever the `AnimeExtensionManager` installs/removes/trusts
 *      an extension, this manager's `sources` flow automatically
 *      re-emits with the new list. UIs that `.collectLatest` this
 *      flow will redraw without any manual refresh.
 *   3. The `loadSources()` suspend function waits for the manager's
 *      first load and then synchronises the local state with it.
 *   4. All the existing methods (`getEpisodes`, `getAnimeDetails`,
 *      `getHosters`, `getVideosFromHoster`, `getVideosDirect`,
 *      `search`) are kept with identical signatures so the rest of
 *      Tensei's code keeps working unchanged.
 */
class SourceManager(private val context: Context) {
    private val detector = ExtensionDetector(context)
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Backed by the new AnimeExtensionManager.installedExtensionsFlow. */
    private val _sources = MutableStateFlow<List<SourceWithExt>>(emptyList())
    val sources: StateFlow<List<SourceWithExt>> = _sources.asStateFlow()

    init {
        // Ensure the singleton is initialised (idempotent).
        AnimeExtensionManager.init(context)
        // Reactively rebuild the local source list whenever the
        // installed-extensions set changes.
        managerScope.launch {
            AnimeExtensionManager.get(context).installedExtensionsFlow
                .collectLatest { installedMap ->
                    val list = installedMap.values.flatMap { ext ->
                        ext.sources.filterIsInstance<AnimeCatalogueSource>().map { src ->
                            SourceWithExt(src, ext)
                        }
                    }
                    _sources.value = list
                    Log.i(TAG, "Rebuilt source list: ${list.size} source(s) from ${installedMap.size} extension(s)")
                }
        }
    }

    /**
     * A loaded source paired with the extension that provides it.
     * Kept as a data class to preserve API compatibility with the
     * old SourceManager.
     */
    data class SourceWithExt(
        val source: AnimeCatalogueSource,
        val extension: AnimeExtension.Installed,
    )

    /** Synchronous accessor for the current source list. */
    fun getSources(): List<SourceWithExt> = _sources.value

    /**
     * Rebuild `_sources` synchronously from `AnimeExtensionManager.installedExtensions`.
     *
     * This is the key fix for the "empty EpisodeSelection" bug: the
     * reactive `collectLatest` job in `init {}` is async, so it may not
     * have run yet by the time callers like `preFetchExtensionEpisodes`
     * call `getSources()`. Calling this function guarantees the local
     * source list is up-to-date with the manager before returning.
     */
    private fun syncSourcesFromManager() {
        val installedMap = AnimeExtensionManager.get(context)
            .installedExtensionsFlow.value
        val list = installedMap.values.flatMap { ext ->
            ext.sources.filterIsInstance<AnimeCatalogueSource>().map { src ->
                SourceWithExt(src, ext)
            }
        }
        _sources.value = list
        Log.i(TAG, "syncSourcesFromManager: ${list.size} source(s) from ${installedMap.size} extension(s)")
    }

    /**
     * Force a re-scan of installed extensions. Mostly a no-op now —
     * the manager auto-refreshes on package install/remove broadcasts.
     * Kept for backwards compatibility with Tensei's existing UI.
     */
    fun reloadSources() {
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            AnimeExtensionManager.get(context).initAnimeExtensions()
            // Synchronously refresh local state so callers see the new
            // set immediately, without waiting for the reactive subscription.
            syncSourcesFromManager()
        }
    }

    /**
     * Waits until the extension manager has loaded the installed extensions and copies its
     * list into `_sources`, so that a caller of [getSources] right after this call sees it.
     *
     * This keeps the fix for the "empty EpisodeSelection" race condition: the reactive
     * `collectLatest` job in the `init` block is asynchronous, so without the copy here a
     * caller could read an empty list and fall through to "extension not found".
     *
     * The manager loads the extensions when it starts and again whenever one is installed,
     * updated or removed. This function used to load them again on every call — at start,
     * whenever a title was opened and whenever playback began — and every load reads each
     * installed extension package.
     */
    suspend fun loadSources() {
        withContext(Dispatchers.IO) {
            AnimeExtensionManager.get(context).awaitExtensionsLoaded()
            syncSourcesFromManager()
        }
    }

    // ─── Source-querying methods ─────────────────────────────────────────────

    /**
     * Asks every source for [query] at the same time. A source that has not answered after
     * [SOURCE_SEARCH_TIMEOUT_MS] is given up. [onProgress] receives each answer as it
     * arrives, one answer at a time, so it does not need to be safe for concurrent use.
     */
    suspend fun search(
        query: String,
        sourceFilter: SourceWithExt? = null,
        onProgress: (SourceWithExt, List<SAnime>) -> Unit,
    ) {
        withContext(Dispatchers.IO) {
            val targets = if (sourceFilter != null) listOf(sourceFilter) else _sources.value
            coroutineScope {
                val answers = Channel<Pair<SourceWithExt, List<SAnime>>>(Channel.UNLIMITED)
                launch {
                    for ((source, animes) in answers) {
                        onProgress(source, animes)
                        animes.forEach { anime ->
                            Log.i(TAG, "  -> [${source.source.name}] ${anime.title} (${anime.url})")
                        }
                    }
                }
                targets.map { sw ->
                    async {
                        try {
                            val filters = sw.source.getFilterList()
                            val animes = withTimeoutOrNull(SOURCE_SEARCH_TIMEOUT_MS) {
                                sw.source.getSearchAnime(1, query, filters).animes
                            }
                            if (!animes.isNullOrEmpty()) answers.trySend(sw to animes)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Search failed for ${sw.source.name}", e)
                        }
                    }
                }.awaitAll()
                answers.close()
            }
        }
    }

    suspend fun getEpisodes(source: AnimeCatalogueSource, anime: SAnime): List<SEpisode> =
        extensionCall { source.getEpisodeList(anime) } ?: emptyList()

    suspend fun getAnimeDetails(source: AnimeCatalogueSource, anime: SAnime): SAnime =
        withContext(Dispatchers.IO) { source.getAnimeDetails(anime) }

    suspend fun getHosters(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        anime: SAnime? = null,
    ): List<Hoster>? {
        return withContext(Dispatchers.IO) {
            if (anime != null && source is AnimeHttpSource) {
                source.prepareNewEpisode(episode, anime)
            }
            try {
                extensionCall { source.getHosterList(episode) } ?: return@withContext null
            } catch (e: Throwable) {
                try {
                    val videos = extensionCall { source.getVideoList(episode) } ?: return@withContext null
                    if (videos.isNotEmpty()) {
                        videos.forEach { v ->
                        }
                        val derivedHosters = videos.map { video ->
                            Hoster(
                                hosterUrl = video.videoUrl,
                                hosterName = video.videoTitle.take(50),
                                videoList = listOf(video),
                                lazy = false,
                            )
                        }
                        return@withContext derivedHosters.distinctBy { it.hosterName }
                    }
                } catch (e2: Throwable) {
                }
                null
            }
        }
    }

    suspend fun getVideosFromHoster(source: AnimeCatalogueSource, hoster: Hoster): List<Video> {
        return withContext(Dispatchers.IO) {
            val videos = if (hoster.lazy) {
                extensionCall { source.getVideoList(hoster) } ?: emptyList()
            } else {
                hoster.videoList ?: extensionCall { source.getVideoList(hoster) } ?: emptyList()
            }
            videos.forEach { v ->
            }
            videos
        }
    }

    suspend fun getVideosDirect(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        anime: SAnime? = null,
    ): List<Video> {
        return withContext(Dispatchers.IO) {
            if (anime != null && source is AnimeHttpSource) {
                source.prepareNewEpisode(episode, anime)
            }
            try {
                extensionCall { source.getVideoList(episode) } ?: emptyList()
            } catch (e: Throwable) {
                emptyList()
            }
        }
    }

    /**
     * Look up a source by id. Returns null if no installed extension
     * provides it. Useful for the player: given an anime's `sourceId`,
     * resolve to the live `AnimeCatalogueSource` to call
     * `getVideoList(hoster)` etc.
     */
    fun getSource(sourceId: Long): AnimeCatalogueSource? {
        return _sources.value.find { it.source.id == sourceId }?.source
            ?: AnimeExtensionManager.get(context).getSource(sourceId) as? AnimeCatalogueSource
    }

    /**
     * Look up the extension that owns the given source id.
     */
    fun getExtensionForSource(sourceId: Long): AnimeExtension.Installed? {
        return _sources.value.find { it.source.id == sourceId }?.extension
            ?: AnimeExtensionManager.get(context).installedExtensions.find { ext ->
                ext.sources.any { it.id == sourceId }
            }
    }

    companion object {
        private const val TAG = "SourceManager"

        /** Longest wait for the answer of one source to a search. */
        private const val SOURCE_SEARCH_TIMEOUT_MS = 45_000L
    }
}
