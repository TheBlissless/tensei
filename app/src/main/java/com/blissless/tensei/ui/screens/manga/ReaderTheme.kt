package com.blissless.tensei.ui.screens.manga

import androidx.compose.ui.graphics.Color

// Reader mode enum and overlay palette.


enum class ReaderMode { VERTICAL_SCROLL, LEFT_TO_RIGHT, RIGHT_TO_LEFT }


// ─── Reader overlay palette ───────────────────────────────────────────────
// The reader's control overlays (top bar, bottom bar, loading and error states) always sit
// on a dark background, so they use fixed light colors instead of the app theme's: in the
// light app theme the theme's primary/onSurface tones are dark and would be unreadable on
// black, and over a white manga page the theme's light tones would vanish.
internal val ReaderAccent = Color(0xFF60A5FA)          // light blue accent (active states)

internal val ReaderTextStrong = Color.White

internal val ReaderTextMuted = Color.White.copy(alpha = 0.75f)

internal val ReaderTextFaint = Color.White.copy(alpha = 0.45f)

internal val ReaderScrim = Color.Black.copy(alpha = 0.85f)
