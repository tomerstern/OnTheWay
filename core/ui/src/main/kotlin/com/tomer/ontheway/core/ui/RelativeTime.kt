package com.tomer.ontheway.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

/**
 * Which relative-time bucket [relativeTimeUnit] fell into, with the plain integer count needed to
 * pick the right plural form - pure data, no Android dependency, so the bucketing math itself
 * (the part that was actually breaking - see [relativeTimeUnit]'s doc) can be unit-tested directly
 * in a plain JVM test with no Robolectric/instrumented-test infra, which this project has none of.
 */
internal sealed interface RelativeTimeUnit {
    data object JustNow : RelativeTimeUnit
    data class Minutes(val count: Int) : RelativeTimeUnit
    data class Hours(val count: Int) : RelativeTimeUnit
    data class Days(val count: Int) : RelativeTimeUnit
}

/**
 * Replaces `android.text.format.DateUtils.getRelativeTimeSpanString` (previously used directly in
 * both `PackageCard` and `SuggestionsScreen`), which produced "לפני דקה (1)"/"לפני שעה (1)" instead
 * of the correct singular "לפני דקה"/"לפני שעה" - the OS's own bundled Hebrew plural resources for
 * these relative-time strings are themselves broken on this device (confirmed: this project doesn't
 * touch that resource at all, it's framework/OEM-internal), so the fix is to stop depending on them
 * and own the plural forms ourselves via `:core:ui`'s own `<plurals>` resources
 * (`relative_time_minutes`/`_hours`/`_days`, `values`/`values-en`), which use Android's real ICU
 * `PluralRules` for `he` correctly (confirmed by the unit tests on [relativeTimeUnit] covering 1, 2,
 * 3-10, and 11+ for every unit - Hebrew's CLDR "two" category, e.g. "לפני שעתיים"/"לפני יומיים", only
 * matches an exact count of 2).
 *
 * Floors (not rounds) to the next unit down, matching `DateUtils`' MINUTE_IN_MILLIS-resolution
 * behavior: 59 seconds is [JustNow][RelativeTimeUnit.JustNow], 61 seconds is 1 minute, 23h59m is 23
 * hours (not "1 day").
 */
internal fun relativeTimeUnit(epochMillis: Long, nowMillis: Long = System.currentTimeMillis()): RelativeTimeUnit {
    val diffMillis = (nowMillis - epochMillis).coerceAtLeast(0)
    val minutes = diffMillis / 60_000L
    if (minutes < 1) return RelativeTimeUnit.JustNow
    val hours = diffMillis / 3_600_000L
    if (hours < 1) return RelativeTimeUnit.Minutes(minutes.toInt())
    val days = diffMillis / 86_400_000L
    if (days < 1) return RelativeTimeUnit.Hours(hours.toInt())
    return RelativeTimeUnit.Days(days.toInt())
}

/** Compose-friendly relative-time string (e.g. "לפני 5 ימים"), replacing `DateUtils.getRelativeTimeSpanString`. */
@Composable
fun relativeTimeText(epochMillis: Long, nowMillis: Long = System.currentTimeMillis()): String =
    when (val unit = relativeTimeUnit(epochMillis, nowMillis)) {
        RelativeTimeUnit.JustNow -> stringResource(R.string.relative_time_just_now)
        is RelativeTimeUnit.Minutes -> pluralStringResource(R.plurals.relative_time_minutes, unit.count, unit.count)
        is RelativeTimeUnit.Hours -> pluralStringResource(R.plurals.relative_time_hours, unit.count, unit.count)
        is RelativeTimeUnit.Days -> pluralStringResource(R.plurals.relative_time_days, unit.count, unit.count)
    }
