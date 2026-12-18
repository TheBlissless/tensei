package com.blissless.tensei.ui.screens.manga

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.Surface
import android.view.View
import android.view.Window
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

// Window helpers for the reader: rotation lock, fullscreen and dialog
// window/lookup utilities.



// Locks the screen to the current orientation family while the reader is open, and
// releases the lock (back to system auto-rotate) when disabled or on exit.
internal fun applyReaderRotationLock(activity: Activity?, enabled: Boolean) {
    if (activity == null) return
    if (!enabled) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        return
    }
    @Suppress("DEPRECATION")
    val rotation = activity.windowManager.defaultDisplay.rotation
    activity.requestedOrientation = when (rotation) {
        Surface.ROTATION_90, Surface.ROTATION_270 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }
}


// Hides/shows the system bars (status bar + navigation) on the DIALOG's window. The reader
// runs inside a Dialog, whose window is separate from the activity's — controlling the
// activity window has no visible effect while the dialog is on top. Falls back to the
// activity window only if the dialog window can't be resolved (e.g. pre-attachment).
internal fun applyReaderFullscreen(view: View, fullscreen: Boolean) {
    val window = view.findDialogWindow()
        ?: (view.context.findActivity()?.window)
        ?: return
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    if (fullscreen) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        WindowCompat.setDecorFitsSystemWindows(window, false)
    } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
        WindowCompat.setDecorFitsSystemWindows(window, true)
    }
}


// Walks the view parent chain looking for the DialogWindowProvider Compose installs in
// dialogs, returning its window (the dialog's own window).
internal tailrec fun View.findDialogWindow(): Window? = when (val parent = parent) {
    is DialogWindowProvider -> parent.window
    is View -> parent.findDialogWindow()
    else -> null
}


// Walks the ContextWrapper chain (e.g. a Dialog's ContextThemeWrapper) up to the host
// Activity. Returns null when no Activity is reachable.
internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
