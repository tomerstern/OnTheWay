package com.tomer.ontheway.core.ui

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * Covers the bucketing math behind the "לפני דקה (1)"/"לפני שעה (1)" bug: the OS's own relative-time
 * plural resources (used by the `DateUtils.getRelativeTimeSpanString` call this replaced) were
 * broken on-device for Hebrew's singular/dual forms. [relativeTimeUnit] itself has no plural-string
 * concerns at all (that's [relativeTimeText]'s job, untestable here without Android resources) - just
 * the minutes/hours/days bucket and count, which is what actually decides which Hebrew plural
 * category (one/two/other) gets picked.
 */
class RelativeTimeTest {

    private val now = 1_000_000_000_000L

    @Test
    fun `under a minute is just now`() {
        assertThat(relativeTimeUnit(now - 59_000, now)).isEqualTo(RelativeTimeUnit.JustNow)
        assertThat(relativeTimeUnit(now, now)).isEqualTo(RelativeTimeUnit.JustNow)
    }

    @Test
    fun `exactly one minute is the singular minute bucket, not a count of 1 shown as text`() {
        assertThat(relativeTimeUnit(now - 60_000, now)).isEqualTo(RelativeTimeUnit.Minutes(1))
    }

    @Test
    fun `two minutes hits the Hebrew dual category`() {
        assertThat(relativeTimeUnit(now - 2 * 60_000, now)).isEqualTo(RelativeTimeUnit.Minutes(2))
    }

    @Test
    fun `three to fifty-nine minutes stay in the minutes bucket`() {
        assertThat(relativeTimeUnit(now - 3 * 60_000, now)).isEqualTo(RelativeTimeUnit.Minutes(3))
        assertThat(relativeTimeUnit(now - 59 * 60_000, now)).isEqualTo(RelativeTimeUnit.Minutes(59))
    }

    @Test
    fun `exactly one hour is the singular hour bucket`() {
        assertThat(relativeTimeUnit(now - 60 * 60_000L, now)).isEqualTo(RelativeTimeUnit.Hours(1))
    }

    @Test
    fun `two hours hits the Hebrew dual category`() {
        assertThat(relativeTimeUnit(now - 2 * 60 * 60_000L, now)).isEqualTo(RelativeTimeUnit.Hours(2))
    }

    @Test
    fun `twenty-three hours fifty-nine minutes stays in the hours bucket, not rounded up to a day`() {
        val diff = 23 * 60 * 60_000L + 59 * 60_000L
        assertThat(relativeTimeUnit(now - diff, now)).isEqualTo(RelativeTimeUnit.Hours(23))
    }

    @Test
    fun `exactly one day is the singular day bucket`() {
        assertThat(relativeTimeUnit(now - 24 * 60 * 60_000L, now)).isEqualTo(RelativeTimeUnit.Days(1))
    }

    @Test
    fun `two days hits the Hebrew dual category`() {
        assertThat(relativeTimeUnit(now - 2 * 24 * 60 * 60_000L, now)).isEqualTo(RelativeTimeUnit.Days(2))
    }

    @Test
    fun `many days stays in the days bucket`() {
        assertThat(relativeTimeUnit(now - 365 * 24 * 60 * 60_000L, now)).isEqualTo(RelativeTimeUnit.Days(365))
    }

    @Test
    fun `a time in the future clamps to just now instead of going negative`() {
        assertThat(relativeTimeUnit(now + 60_000, now)).isEqualTo(RelativeTimeUnit.JustNow)
    }
}
