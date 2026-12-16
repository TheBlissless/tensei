package com.blissless.tensei.viewmodel

import androidx.lifecycle.viewModelScope
import com.blissless.tensei.viewmodel.MainViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// Kitsu rating lookup for the detailed anime / manga screens: resolves a media's
// Kitsu average rating (0-100) from its AniList id so the detail hero can show
// both ratings side by side. Fetched once per media id and kept in a small map;
// a failed lookup is remembered too so it is not retried on every recomposition.

/** Kitsu rating per AniList media id; null value = looked up, no rating found. */
private val _kitsuRatings = MutableStateFlow<Map<Int, Int?>>(emptyMap())

val MainViewModel.kitsuRatings: StateFlow<Map<Int, Int?>> get() = _kitsuRatings.asStateFlow()

/**
 * Fetches the Kitsu average rating for [anilistId] (an anime or manga id) and
 * stores it in [kitsuRatings]. Ids already present (including failed lookups,
 * stored as null) are skipped, so each detail screen fetches at most once.
 */
fun MainViewModel.fetchKitsuRating(anilistId: Int, mediaType: String = "anime") {
    if (anilistId <= 0) return
    if (_kitsuRatings.value.containsKey(anilistId)) return
    // Claim the slot immediately so a recomposition doesn't fire a second lookup.
    _kitsuRatings.value = _kitsuRatings.value + (anilistId to null)
    viewModelScope.launch {
        val rating = runCatching {
            kitsuExploreRepository?.fetchKitsuRatingForAniListId(anilistId, mediaType)
        }.getOrNull()
        _kitsuRatings.value = _kitsuRatings.value + (anilistId to rating)
    }
}
