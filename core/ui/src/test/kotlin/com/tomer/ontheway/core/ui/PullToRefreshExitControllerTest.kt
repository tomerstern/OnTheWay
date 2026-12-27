package com.tomer.ontheway.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * Covers the state-machine regression this project hit: an earlier version of
 * [OnTheWayPullToRefreshBox] delayed when the real `isRefreshing` reached the underlying
 * `PullToRefreshBox`, which left M3's own gesture state blocked for longer than stock after every
 * refresh - the second/third/fourth pull on the same screen did nothing or looked cut off. These
 * tests exercise [PullToRefreshExitController] directly (the part of that fix that's pure state,
 * no Compose composition or real frame clock needed) and assert that every refresh cycle ends in
 * exactly the same clean idle state as the first, so a following cycle behaves identically.
 */
class PullToRefreshExitControllerTest {

    private fun instantController(
        distanceFraction: () -> Float = { 0f },
        maxDistancePx: Float = 240f,
        containerSizePx: Float = 120f,
        onScaleAnimated: () -> Unit = {},
        onAlphaAnimated: () -> Unit = {},
    ) = PullToRefreshExitController(
        distanceFraction = distanceFraction,
        maxDistancePx = maxDistancePx,
        containerSizePx = containerSizePx,
        animateScale = {
            it.snapTo(0f)
            onScaleAnimated()
        },
        animateAlpha = {
            it.snapTo(0f)
            onAlphaAnimated()
        },
    )

    private fun scaleAnimatable() = Animatable(1f)
    private fun alphaAnimatable() = Animatable(1f)

    @Test
    fun `a falling edge with no prior refresh is a no-op`() = runTest {
        var scaleAnimated = false
        val controller = instantController(onScaleAnimated = { scaleAnimated = true })

        controller.onRefreshingChanged(false, scaleAnimatable(), alphaAnimatable())

        assertThat(controller.visualIsRefreshing).isFalse()
        assertThat(controller.isExiting).isFalse()
        assertThat(scaleAnimated).isFalse()
    }

    @Test
    fun `a single refresh cycle ends back at a clean idle state`() = runTest {
        val controller = instantController()
        val scale = scaleAnimatable()
        val alpha = alphaAnimatable()

        controller.onRefreshingChanged(true, scale, alpha)
        assertThat(controller.visualIsRefreshing).isTrue()
        assertThat(controller.isExiting).isFalse()

        controller.onRefreshingChanged(false, scale, alpha)
        assertThat(controller.visualIsRefreshing).isFalse()
        assertThat(controller.isExiting).isFalse()
        assertThat(scale.value).isEqualTo(0f)
        assertThat(alpha.value).isEqualTo(0f)
    }

    @Test
    fun `pull 2, 3 and 4 on the same box behave exactly like pull 1`() = runTest {
        var scaleRuns = 0
        var alphaRuns = 0
        val controller = instantController(
            onScaleAnimated = { scaleRuns++ },
            onAlphaAnimated = { alphaRuns++ },
        )

        repeat(4) { cycle ->
            val scale = scaleAnimatable()
            val alpha = alphaAnimatable()

            controller.onRefreshingChanged(true, scale, alpha)
            assertThat(controller.visualIsRefreshing).isTrue()
            assertThat(controller.isExiting).isFalse()
            assertThat(scale.value).isEqualTo(1f)
            assertThat(alpha.value).isEqualTo(1f)

            controller.onRefreshingChanged(false, scale, alpha)
            assertThat(controller.visualIsRefreshing).isFalse()
            assertThat(controller.isExiting).isFalse()
            assertThat(scale.value).isEqualTo(0f)
            assertThat(alpha.value).isEqualTo(0f)

            assertThat(scaleRuns).isEqualTo(cycle + 1)
            assertThat(alphaRuns).isEqualTo(cycle + 1)
        }
    }

    @Test
    fun `freezes the offset at the moment the refresh ends, not later`() = runTest {
        var liveFraction = 1f
        val controller = instantController(distanceFraction = { liveFraction }, maxDistancePx = 240f, containerSizePx = 120f)

        controller.onRefreshingChanged(true, scaleAnimatable(), alphaAnimatable())
        liveFraction = 0.73f
        controller.onRefreshingChanged(false, scaleAnimatable(), alphaAnimatable())
        liveFraction = 0f // the real position animation continues to move after this point

        // 0.73 * 240 - 120 = 55.2
        assertThat(controller.frozenOffsetPx).isWithin(0.01f).of(55.2f)
    }

    @Test
    fun `a new refresh interrupting an in-flight exit resets to a clean refreshing state`() = runTest {
        val scaleStarted = CompletableDeferred<Unit>()
        val controller = PullToRefreshExitController(
            distanceFraction = { 1f },
            maxDistancePx = 240f,
            containerSizePx = 120f,
            animateScale = {
                scaleStarted.complete(Unit)
                // Never completes on its own - only cancellation (a new rising edge replacing this
                // coroutine, exactly like LaunchedEffect(isRefreshing) does in production) ends it.
                CompletableDeferred<Unit>().await()
            },
            animateAlpha = { CompletableDeferred<Unit>().await() },
        )
        val scale = scaleAnimatable()
        val alpha = alphaAnimatable()

        controller.onRefreshingChanged(true, scale, alpha)
        val exitJob = launch { controller.onRefreshingChanged(false, scale, alpha) }
        scaleStarted.await()
        assertThat(controller.isExiting).isTrue()

        exitJob.cancel()
        controller.onRefreshingChanged(true, scale, alpha)

        assertThat(controller.visualIsRefreshing).isTrue()
        assertThat(controller.isExiting).isFalse()
        assertThat(scale.value).isEqualTo(1f)
        assertThat(alpha.value).isEqualTo(1f)
    }
}
