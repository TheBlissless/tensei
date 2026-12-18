package com.blissless.tensei.ui.screens.details

import com.blissless.tensei.util.LocaleDate
import java.util.Locale

/**
 * Formats an ISO `yyyy-MM-dd` string as "1st October 2024".
 *
 * The month name follows the device locale (a German device still shows
 * "1st Oktober"), while the day always carries the English ordinal suffix.
 */
internal fun formatDate(dateStr: String, locale: Locale): String =
    LocaleDate.formatIsoDate(dateStr, locale)

internal fun easeOut(t: Float): Float {
    val t1 = t - 1f
    return t1 * t1 * t1 + 1f
}
