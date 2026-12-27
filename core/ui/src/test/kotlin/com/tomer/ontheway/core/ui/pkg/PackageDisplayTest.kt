package com.tomer.ontheway.core.ui.pkg

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.core.ui.theme.BrandSky
import com.tomer.ontheway.core.ui.theme.EmeraldDark
import com.tomer.ontheway.core.ui.theme.EmeraldLight
import com.tomer.ontheway.core.ui.theme.RoseDark
import com.tomer.ontheway.core.ui.theme.ProgressTrackLight
import com.tomer.ontheway.core.ui.theme.RoseLight
import com.tomer.ontheway.core.ui.theme.SlateContainerDark
import com.tomer.ontheway.core.ui.theme.SlateOnSurfaceVariantDark
import com.tomer.ontheway.core.ui.theme.SlateOnSurfaceVariantLight
import com.tomer.ontheway.core.ui.theme.VioletDark
import com.tomer.ontheway.core.ui.theme.VioletLight
import com.tomer.ontheway.domain.model.NormalizedStatus
import org.junit.jupiter.api.Test

class PackageDisplayTest {

    @Test
    fun `step 1 is info received and unresolved statuses`() {
        assertThat(NormalizedStatus.INFO_RECEIVED.progressStep()).isEqualTo(1)
        assertThat(NormalizedStatus.NOT_FOUND.progressStep()).isEqualTo(1)
        assertThat(NormalizedStatus.STALE.progressStep()).isEqualTo(1)
    }

    @Test
    fun `step 2 is in transit, including arrival in destination country and customs`() {
        assertThat(NormalizedStatus.IN_TRANSIT.progressStep()).isEqualTo(2)
        assertThat(NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY.progressStep()).isEqualTo(2)
        assertThat(NormalizedStatus.CUSTOMS.progressStep()).isEqualTo(2)
        assertThat(NormalizedStatus.EXCEPTION.progressStep()).isEqualTo(2)
    }

    @Test
    fun `step 3 is the final mile`() {
        assertThat(NormalizedStatus.READY_FOR_PICKUP.progressStep()).isEqualTo(3)
        assertThat(NormalizedStatus.OUT_FOR_DELIVERY.progressStep()).isEqualTo(3)
        assertThat(NormalizedStatus.FAILED_ATTEMPT.progressStep()).isEqualTo(3)
    }

    @Test
    fun `step 4 is delivered`() {
        assertThat(NormalizedStatus.DELIVERED.progressStep()).isEqualTo(4)
    }

    @Test
    fun `stage 1 fill color is a darker gray than the empty segment color, in both themes`() {
        assertThat(NormalizedStatus.INFO_RECEIVED.progressFillColor(isDark = false)).isEqualTo(SlateOnSurfaceVariantLight)
        assertThat(NormalizedStatus.INFO_RECEIVED.progressFillColor(isDark = true)).isEqualTo(SlateOnSurfaceVariantDark)
        assertThat(NormalizedStatus.STALE.progressFillColor(isDark = false)).isEqualTo(SlateOnSurfaceVariantLight)
        // "Noticeably darker/stronger than the empty-segment gray" per the product requirement.
        assertThat(NormalizedStatus.INFO_RECEIVED.progressFillColor(isDark = false)).isNotEqualTo(progressEmptyColor(isDark = false))
        assertThat(NormalizedStatus.INFO_RECEIVED.progressFillColor(isDark = true)).isNotEqualTo(progressEmptyColor(isDark = true))
    }

    @Test
    fun `stage 2 fill color is blue in both themes`() {
        assertThat(NormalizedStatus.IN_TRANSIT.progressFillColor(isDark = false)).isEqualTo(BrandSky)
        assertThat(NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY.progressFillColor(isDark = false)).isEqualTo(BrandSky)
        assertThat(NormalizedStatus.CUSTOMS.progressFillColor(isDark = false)).isEqualTo(BrandSky)
        assertThat(NormalizedStatus.IN_TRANSIT.progressFillColor(isDark = true)).isEqualTo(BrandSky)
    }

    @Test
    fun `stage 3 fill color is violet in both themes, distinct from stage 2's blue`() {
        assertThat(NormalizedStatus.READY_FOR_PICKUP.progressFillColor(isDark = false)).isEqualTo(VioletLight)
        assertThat(NormalizedStatus.OUT_FOR_DELIVERY.progressFillColor(isDark = false)).isEqualTo(VioletLight)
        assertThat(NormalizedStatus.READY_FOR_PICKUP.progressFillColor(isDark = true)).isEqualTo(VioletDark)
        assertThat(NormalizedStatus.READY_FOR_PICKUP.progressFillColor(isDark = false))
            .isNotEqualTo(NormalizedStatus.IN_TRANSIT.progressFillColor(isDark = false))
    }

    @Test
    fun `delivered fill color is green in both themes`() {
        assertThat(NormalizedStatus.DELIVERED.progressFillColor(isDark = false)).isEqualTo(EmeraldLight)
        assertThat(NormalizedStatus.DELIVERED.progressFillColor(isDark = true)).isEqualTo(EmeraldDark)
    }

    @Test
    fun `exception or failed attempt fill color is red in both themes, regardless of their own step`() {
        assertThat(NormalizedStatus.EXCEPTION.progressFillColor(isDark = false)).isEqualTo(RoseLight)
        assertThat(NormalizedStatus.FAILED_ATTEMPT.progressFillColor(isDark = false)).isEqualTo(RoseLight)
        assertThat(NormalizedStatus.EXCEPTION.progressFillColor(isDark = true)).isEqualTo(RoseDark)
        assertThat(NormalizedStatus.FAILED_ATTEMPT.progressFillColor(isDark = true)).isEqualTo(RoseDark)
    }

    @Test
    fun `empty segment color is the neutral slate container in both themes`() {
        assertThat(progressEmptyColor(isDark = false)).isEqualTo(ProgressTrackLight)
        assertThat(progressEmptyColor(isDark = true)).isEqualTo(SlateContainerDark)
    }

    @Test
    fun `the status pill's dot color always matches the progress bar's fill color for that status`() {
        for (status in NormalizedStatus.entries) {
            assertThat(status.progressFillColor(isDark = false)).isEqualTo(status.pillColors(isDark = false).dot)
            assertThat(status.progressFillColor(isDark = true)).isEqualTo(status.pillColors(isDark = true).dot)
        }
    }
}
