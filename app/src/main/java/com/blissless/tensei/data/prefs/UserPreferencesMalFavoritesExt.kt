package com.blissless.tensei.data.prefs

import androidx.core.content.edit

// MAL favorites persistence (anime and manga).

fun UserPreferences.getMalFavorites(): Set<Int> {
    val saved = sharedPreferences.getStringSet(UserPreferences.KEY_MAL_FAVORITES, emptySet()) ?: emptySet()
    return saved.mapNotNull { it.toIntOrNull() }.toSet()
}

fun UserPreferences.saveMalFavorites(favorites: List<Int>) {
    sharedPreferences.edit {
        putStringSet(UserPreferences.KEY_MAL_FAVORITES, favorites.map { it.toString() }.toSet())
    }
}

fun UserPreferences.clearMalFavorites() {
    sharedPreferences.edit {
        remove(UserPreferences.KEY_MAL_FAVORITES)
    }
}
// ─── MAL Manga Favorites ──────────────────────────────────────────

fun UserPreferences.getMalMangaFavorites(): Set<Int> {
    val saved = sharedPreferences.getStringSet(UserPreferences.KEY_MAL_MANGA_FAVORITES, emptySet()) ?: emptySet()
    return saved.mapNotNull { it.toIntOrNull() }.toSet()
}

fun UserPreferences.saveMalMangaFavorites(favorites: List<Int>) {
    sharedPreferences.edit {
        putStringSet(UserPreferences.KEY_MAL_MANGA_FAVORITES, favorites.map { it.toString() }.toSet())
    }
}
