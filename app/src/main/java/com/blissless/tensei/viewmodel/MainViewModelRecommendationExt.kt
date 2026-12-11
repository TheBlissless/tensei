package com.blissless.tensei.viewmodel

import androidx.lifecycle.viewModelScope
import com.blissless.tensei.data.models.AnimeMedia
import com.blissless.tensei.data.models.MangaMedia
import com.blissless.tensei.mal.MalMangaListEntry
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Recommendations driven by the user's own AniList/MAL lists.
 *
 * We count the genres of everything the user watches/reads (completed and currently
 * active entries weigh more than planning/paused ones, dropped entries are ignored)
 * and turn the ten strongest genres into Kitsu category rows. Kitsu uses category
 * slugs that differ slightly from AniList genre names, hence the mapping below.
 */
private val ANILIST_GENRE_TO_KITSU_SLUG: Map<String, String> = mapOf(
    "action" to "action",
    "adventure" to "adventure",
    "comedy" to "comedy",
    "drama" to "drama",
    "ecchi" to "ecchi",
    "fantasy" to "fantasy",
    "horror" to "horror",
    "mahou shoujo" to "magical-girl",
    "magical girl" to "magical-girl",
    "mecha" to "mecha",
    "music" to "music",
    "mystery" to "mystery",
    "psychological" to "psychological",
    "romance" to "romance",
    "sci-fi" to "science-fiction",
    "science fiction" to "science-fiction",
    "slice of life" to "slice-of-life",
    "sports" to "sports",
    "supernatural" to "supernatural",
    "thriller" to "thriller"
)

/** Status weights: finished/active tastes matter most, dropped entries not at all. */
private fun statusWeight(status: String): Int = when (status.uppercase()) {
    // AniList statuses and the MAL string statuses used by the MAL list endpoints.
    "CURRENT", "WATCHING", "READING", "COMPLETED" -> 3
    "PLANNING", "PLAN TO READ", "PLAN TO WATCH", "PLAN_TO_READ", "PLAN_TO_WATCH",
    "PAUSED", "ON HOLD", "ON_HOLD" -> 1
    else -> 0
}

private fun displayScore(raw: Int?): Int? = raw?.let { if (it > 10) it / 10 else it }

private fun addGenres(scores: MutableMap<String, Int>, genres: List<String>, weight: Int) {
    if (weight <= 0) return
    for (genre in genres) {
        val slug = ANILIST_GENRE_TO_KITSU_SLUG[genre.trim().lowercase()] ?: continue
        scores[slug] = (scores[slug] ?: 0) + weight
    }
}

/**
 * The five fixed genre rows shown above the personalized rows, in alphabetical order.
 * They stay available on both Explore screens even when list data is missing.
 */
internal val FIXED_GENRE_SLUGS = listOf("action", "comedy", "drama", "fantasy", "romance")

/**
 * Orders the fixed five alphabetical genre rows first, followed by up to [limit]
 * personalized genres. Returns an empty list when no personalized genre is left,
 * which makes the Explore screens fall back to their complete fixed row set.
 */
private fun orderGenreSlugs(slugs: List<String>, limit: Int = 10): List<String> {
    val personalized = slugs.filterNot { it in FIXED_GENRE_SLUGS }.distinct().take(limit)
    return if (personalized.isEmpty()) emptyList() else FIXED_GENRE_SLUGS + personalized
}

/** Normalizes a cached slug list into the display/fetch order used by Explore. */
internal fun normalizeGenreSlugs(slugs: List<String>, limit: Int = 10): List<String> =
    orderGenreSlugs(slugs, limit)

/**
 * The top [limit] Kitsu genre slugs that best describe the user's combined anime + manga
 * history, excluding the five fixed genre rows. Returns an empty list when there is no
 * usable list data (logged out/first run), which makes the Explore screens fall back to
 * their default genre rows.
 */
internal fun MainViewModel.computeTopGenreSlugs(limit: Int = 10): List<String> {
    val scores = mutableMapOf<String, Int>()

    fun addAnimeList(list: List<AnimeMedia>, weight: Int) {
        // Dropped entries carry a weight of 0 and must not contribute, even when rated.
        if (weight <= 0) return
        for (anime in list) {
            // A high personal score is an extra signal that this show's genres fit the user.
            val bonus = if ((displayScore(anime.userScore) ?: 0) >= 8) 1 else 0
            addGenres(scores, anime.genres, weight + bonus)
        }
    }

    addAnimeList(_currentlyWatching.value, statusWeight("CURRENT"))
    addAnimeList(_completed.value, statusWeight("COMPLETED"))
    addAnimeList(_planningToWatch.value, statusWeight("PLANNING"))
    addAnimeList(_onHold.value, statusWeight("PAUSED"))
    addAnimeList(_dropped.value, statusWeight("DROPPED"))

    // Manga list entries are mirrored into local tracks, which don't carry genres.
    // fetchMangaLists() records the weighted genres from the AniList response instead.
    val mangaWeights = _mangaGenreWeights.value
    if (mangaWeights.isNotEmpty()) {
        mangaWeights.forEach { (slug, weight) ->
            scores[slug] = (scores[slug] ?: 0) + weight
        }
    } else {
        fun addMangaList(list: List<MangaMedia>, weight: Int) {
            if (weight <= 0) return
            for (manga in list) {
                val bonus = if ((displayScore(manga.userScore) ?: 0) >= 8) 1 else 0
                addGenres(scores, manga.genres, weight + bonus)
            }
        }
        addMangaList(_mangaCurrentlyReading.value, statusWeight("CURRENT"))
        addMangaList(_mangaCompleted.value, statusWeight("COMPLETED"))
        addMangaList(_mangaPlanningToRead.value, statusWeight("PLANNING"))
        addMangaList(_mangaPaused.value, statusWeight("PAUSED"))
        addMangaList(_mangaDropped.value, statusWeight("DROPPED"))
    }

    return orderGenreSlugs(
        scores.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key },
        limit
    )
}

/** Genre slugs to use for the next Kitsu fetch. */
internal fun MainViewModel.preferredGenreSlugsForFetch(): List<String> {
    val computed = computeTopGenreSlugs()
    if (computed.isNotEmpty() || hasLoadedUserLists) {
        _preferredGenreSlugs.value = computed
    }
    val current = _preferredGenreSlugs.value
    val normalized = normalizeGenreSlugs(current)
    if (normalized != current) _preferredGenreSlugs.value = normalized
    return normalized
}

/**
 * Recompute the user's top genres after the home lists were refreshed. When the set
 * changed, refetch both Explore screens so their genre rows follow the user's tastes.
 *
 * Anime and manga lists load separately (and in parallel on startup), so the refresh is
 * debounced: both list sources get a chance to update before the Explore feeds are hit.
 */
internal fun MainViewModel.refreshPersonalizedGenresIfNeeded() {
    if (!hasLoadedUserLists) return
    personalizationRefreshJob?.cancel()
    personalizationRefreshJob = viewModelScope.launch {
        delay(1200)
        val slugs = computeTopGenreSlugs()
        if (slugs == _preferredGenreSlugs.value) return@launch
        _preferredGenreSlugs.value = slugs
        fetchExploreData(force = true)
        fetchMangaExplore(force = true)
    }
}

/** Record the weighted genres of the latest AniList manga lists (raw, pre-local-track). */
internal fun MainViewModel.captureMangaGenreWeights(lists: Map<String, List<MangaMedia>>) {
    val weights = mutableMapOf<String, Int>()
    lists.forEach { (status, list) ->
        val weight = statusWeight(status)
        if (weight <= 0) return@forEach
        for (manga in list) {
            val bonus = if ((displayScore(manga.userScore) ?: 0) >= 8) 1 else 0
            addGenres(weights, manga.genres, weight + bonus)
        }
    }
    _mangaGenreWeights.value = weights
}

/** Same as [captureMangaGenreWeights], but for MAL list entries (which carry genres directly). */
internal fun MainViewModel.captureMalMangaGenreWeights(entries: List<MalMangaListEntry>) {
    val weights = mutableMapOf<String, Int>()
    entries.forEach { entry ->
        val weight = statusWeight(entry.list_status?.status ?: return@forEach)
        if (weight <= 0) return@forEach
        val bonus = if (entry.list_status.score >= 8) 1 else 0
        addGenres(weights, entry.node.genres, weight + bonus)
    }
    // Never let a genre-less (web-loader) MAL response wipe AniList-derived weights.
    if (weights.isNotEmpty()) _mangaGenreWeights.value = weights
}

/** Drop everything derived from the signed-in user's taste profile (on logout). */
internal fun MainViewModel.clearPersonalization() {
    personalizationRefreshJob?.cancel()
    personalizationRefreshJob = null
    hasLoadedUserLists = false
    _preferredGenreSlugs.value = emptyList()
    _mangaGenreWeights.value = emptyMap()
    _personalizedAnimeGenres.value = emptyList()
}
