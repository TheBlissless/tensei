package com.blissless.tensei.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.blissless.tensei.data.models.MangaMedia

/**
 * State holder for the manga navigation stack: the chain of open manga detail
 * screens, the reader dialog layered on top of them, and the "All characters /
 * staff / relations / recommendations" full-screen grids.
 *
 * Previously these were ~12 `remember` locals inside
 * [com.blissless.tensei.MainScreen]. Hoisting them into one class (mirroring
 * [com.blissless.tensei.player.playback.PlaybackState]) keeps snapshot-state
 * semantics while letting the manga UI live in its own host composable
 * ([MangaNavHost]) instead of the root screen body.
 *
 * The [currentManga] plus [showDetailScreen] / [showReader] flags describe the
 * full navigation layout; [overlayRestoreStack] keeps "All *" grids alive in
 * the back stack while a deeper detail screen is open (see
 * [restoreOverlayIfPending]).
 */
class MangaNavState {

    /** Stack of open manga details; the last entry is the visible one. */
    var detailStack by mutableStateOf<List<MangaMedia>>(emptyList())

    /** True while a manga detail screen is shown. */
    var showDetailScreen by mutableStateOf(false)

    /** True while the reader dialog is layered on top of the detail screen. */
    var showReader by mutableStateOf(false)

    /** Chapter the reader opens at (-1 = show the chapter list first). */
    var readerChapterIndex by mutableIntStateOf(0)

    /** True when the detail screen should start with the chapter list expanded. */
    var autoShowChapters by mutableStateOf(false)

    /** The currently open "All *" manga grid, or [MangaOverlay.None]. */
    var overlay by mutableStateOf<MangaOverlay>(MangaOverlay.None)

    /**
     * "All *" grids that were suspended while navigating deeper (e.g. tapping a
     * relation opens a new manga detail / anime detail). Restored when back
     * returns to the grid's owning manga so the grid stays in the back stack.
     */
    var overlayRestoreStack by mutableStateOf<List<MangaOverlay>>(emptyList())

    /**
     * A person or relation overlay ([OverlayState.CharacterDialog],
     * [OverlayState.StaffDialog], …) that was hidden while a manga opened from
     * it was pushed onto [detailStack]. Person overlays render above the manga
     * dialog, so opening a manga from them hides the overlay — this field
     * keeps it in the back stack. [backFromDetail] restores it when back
     * returns below the depth it was opened at.
     */
    var suspendedPersonOverlay by mutableStateOf<OverlayState?>(null)

    /**
     * The [detailStack] depth the [suspendedPersonOverlay] was hidden at; the
     * manga opened from the overlay sits at `depth + 1`. Back is only meant to
     * return to the overlay while that entry is being popped.
     */
    var suspendedPersonOverlayDepth by mutableIntStateOf(0)

    /** True when no manga source/extension is configured (drives the redirect dialog). */
    var showNoExtensionDialog by mutableStateOf(false)

    /** Manga parked while the user goes to Settings to configure a source; resumed on return. */
    var pendingAfterSettings by mutableStateOf<MangaMedia?>(null)

    /** Whether the parked [pendingAfterSettings] should resume at the last read chapter. */
    var pendingResumeAfterSettings by mutableStateOf(false)

    /** The visible (top-of-stack) manga, or null when no detail is open. */
    val currentManga: MangaMedia? get() = detailStack.lastOrNull()

    /**
     * True when [manga] is already the visible detail and no reader is on top,
     * i.e. re-opening it would show the exact same screen.
     */
    fun isTopDetail(manga: MangaMedia): Boolean =
        showDetailScreen && !showReader && currentManga?.id == manga.id

    /**
     * Pushes a manga detail onto the stack and makes it visible.
     *
     * Re-opening the manga that is already the top of the stack REPLACES the
     * entry instead of stacking a duplicate: a duplicate id made back pop an
     * invisible extra level, and with the detail's fetch effect keyed on the
     * id (which never re-ran) the re-shown screen stayed blank. The caller
     * keeps the loaded detail when the top detail is already visible (see
     * `MainScreen.openMangaDetail`); replacing matters when the detail screen
     * was hidden (suspended behind an anime detail), where it recomposes and
     * refetches anyway.
     */
    fun openDetail(manga: MangaMedia) {
        val top = detailStack.lastOrNull()
        if (top != null && top.id == manga.id) {
            detailStack = detailStack.dropLast(1) + manga
        } else {
            detailStack = detailStack + manga
        }
        showDetailScreen = true
    }

    /** Pops the top manga detail, restoring a suspended "All *" grid if it belongs to the now-top manga. Returns false when the stack was already empty. */
    fun popDetail(): Boolean {
        if (detailStack.isEmpty()) return false
        val remaining = detailStack.dropLast(1)
        detailStack = remaining
        if (remaining.isEmpty()) {
            showDetailScreen = false
            overlayRestoreStack = emptyList()
        } else {
            restoreOverlayIfPending()
        }
        return true
    }

    /** Suspends [overlay] while a manga opened from it is pushed onto the stack. */
    fun suspendPersonOverlay(overlay: OverlayState) {
        suspendedPersonOverlay = overlay
        suspendedPersonOverlayDepth = detailStack.size
    }

    /**
     * Handles a back press on the top manga detail, honouring a suspended
     * person overlay (see [suspendedPersonOverlay]):
     *
     *  - the overlay's own manga is still the visible detail (the user
     *    re-opened it from the overlay) — restore the overlay WITHOUT
     *    popping, keeping the detail and its loaded data underneath;
     *  - back returns to the depth the overlay was opened above — pop the
     *    manga opened from the overlay and reveal the overlay with it;
     *  - a deeper manga is on top — plain pop; the overlay stays suspended
     *    until back reaches its depth;
     *  - no suspension — a plain one-level pop.
     */
    fun backFromDetail(): DetailBackResult {
        val overlay = suspendedPersonOverlay
            ?: return DetailBackResult(popped = popDetail(), restoreOverlay = null)
        return when (detailStack.size) {
            suspendedPersonOverlayDepth -> {
                suspendedPersonOverlay = null
                // Nothing was pushed when this overlay opened, so the "All *" grid
                // suspended alongside it never gets its pop-triggered restore —
                // bring it back here, together with the person overlay.
                restoreOverlayIfPending()
                DetailBackResult(popped = false, restoreOverlay = overlay)
            }
            suspendedPersonOverlayDepth + 1 -> {
                suspendedPersonOverlay = null
                DetailBackResult(popped = popDetail(), restoreOverlay = overlay)
            }
            else -> DetailBackResult(popped = popDetail(), restoreOverlay = null)
        }
    }

    /** Clears the whole manga navigation stack (details, reader and grids). */
    fun closeAll() {
        detailStack = emptyList()
        showDetailScreen = false
        showReader = false
        overlay = MangaOverlay.None
        overlayRestoreStack = emptyList()
        suspendedPersonOverlay = null
    }

    /** Restores the top suspended "All *" grid when back returns to its owning manga. */
    fun restoreOverlayIfPending() {
        val pending = overlayRestoreStack.lastOrNull() ?: return
        val current = detailStack.lastOrNull()
        if (current != null && overlay == MangaOverlay.None && pending.mangaId == current.id) {
            overlay = pending
            overlayRestoreStack = overlayRestoreStack.dropLast(1)
        }
    }
}

/** Outcome of a back press on the top manga detail: whether a level was popped and which person overlay to restore. */
data class DetailBackResult(
    val popped: Boolean,
    val restoreOverlay: OverlayState?,
)
