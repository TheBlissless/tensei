package com.blissless.tensei.viewmodel

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// Kitsu rating lookup for the detailed anime / manga screens: resolves a media's
// Kitsu average rating (0-100) from its AniList id so the detail hero can show
// both ratings side by side. Fetched once per media id and type and kept in a map;
// a failed lookup is remembered too so it is not retried on every recomposition.
// The ratings that arrive with the rows of the explore screen are kept here as well,
// so a title that came from there needs no lookup of its own.

/**
 * Kitsu rating per key of an AniList media id; a null value means the lookup found no rating.
 * Anime and manga ids of AniList are counted separately, so the type is part of the key.
 */
private val _kitsuRatings = MutableStateFlow<Map<String, Int?>>(emptyMap())

val MainViewModel.kitsuRatings: StateFlow<Map<String, Int?>> get() = _kitsuRatings.asStateFlow()

/** The key under which the rating of [anilistId] of the given type is kept. */
fun kitsuRatingKey(anilistId: Int, mediaType: String): String = "$mediaType:$anilistId"

/**
 * Fetches the Kitsu average rating for [anilistId] (an anime or manga id) and
 * stores it in [kitsuRatings]. Ids already present (including failed lookups,
 * stored as null) are skipped, so each detail screen fetches at most once.
 */
fun MainViewModel.fetchKitsuRating(anilistId: Int, mediaType: String = "anime") {
    if (anilistId <= 0) return
    val key = kitsuRatingKey(anilistId, mediaType)
    if (_kitsuRatings.value.containsKey(key)) return
    // Claim the slot immediately so a recomposition doesn't fire a second lookup.
    _kitsuRatings.value = _kitsuRatings.value + (key to null)
    viewModelScope.launch {
        val rating = runCatching {
            kitsuExploreRepository?.fetchKitsuRatingForAniListId(anilistId, mediaType)
        }.getOrNull()
        _kitsuRatings.value = _kitsuRatings.value + (key to rating)
    }
}

/** Of the given AniList ids and ratings, the ones with an id and a rating. */
internal fun kitsuRatingsOf(scores: List<Pair<Int, Int?>>): Map<Int, Int> =
    scores.mapNotNull { (id, rating) -> rating?.takeIf { id > 0 }?.let { id to it } }.toMap()

/**
 * Keeps the Kitsu ratings that came with a row of the explore screen. The detail
 * screen of one of these titles finds the rating here and sends no request.
 */
internal fun rememberKitsuRatings(mediaType: String, ratings: Map<Int, Int>) {
    val known = _kitsuRatings.value
    val additions = ratings.filterKeys { !known.containsKey(kitsuRatingKey(it, mediaType)) }
    if (additions.isEmpty()) return
    _kitsuRatings.value = known + additions.mapKeys { (id, _) -> kitsuRatingKey(id, mediaType) }
}
