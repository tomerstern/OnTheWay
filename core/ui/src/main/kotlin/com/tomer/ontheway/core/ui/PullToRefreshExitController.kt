package com.tomer.ontheway.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Standard CSS "ease-in" cubic-bezier, used for the exit shrink. */
internal val PullToRefreshExitEasing = CubicBezierEasing(0.42f, 0f, 1f, 1f)
internal const val PullToRefreshExitDurationMillis = 300
internal const val PullToRefreshExitFadeDurationMillis = 120
internal const val PullToRefreshExitFadeDelayMillis =
    PullToRefreshExitDurationMillis - PullToRefreshExitFadeDurationMillis

/**
 * Tracks the state machine behind [OnTheWayPullToRefreshBox]'s Gmail-style exit (shrink+fade in
 * place instead of M3's own slide-away). Kept separate from the composable, and with the actual
 * animation steps as injectable suspend functions, specifically so the *reset* behavior - does a
 * second/third/fourth refresh cycle on the same box come back to exactly the same clean idle state
 * as the first one - can be unit tested without a running Compose composition or a real frame
 * clock (the default [animateScale]/[animateAlpha] need one; a test can swap in an instant
 * `snapTo` instead).
 *
 * [isExiting]/[visualIsRefreshing]/[frozenOffsetPx] are Compose-state-backed (not plain fields)
 * because [OnTheWayPullToRefreshBox] reads them from composition to decide which indicator to
 * render, and a plain field wouldn't trigger that recomposition.
 */
internal class PullToRefreshExitController(
    private val distanceFraction: () -> Float,
    private val maxDistancePx: Float,
    private val containerSizePx: Float,
    private val animateScale: suspend (Animatable<Float, AnimationVector1D>) -> Unit = {
        it.animateTo(0f, tween(PullToRefreshExitDurationMillis, easing = PullToRefreshExitEasing))
    },
    private val animateAlpha: suspend (Animatable<Float, AnimationVector1D>) -> Unit = {
        it.animateTo(0f, tween(PullToRefreshExitFadeDurationMillis, delayMillis = PullToRefreshExitFadeDelayMillis))
    },
) {
    var visualIsRefreshing: Boolean by mutableStateOf(false)
        private set
    var isExiting: Boolean by mutableStateOf(false)
        private set

    /**
     * The real indicator's own `translationY` (`distanceFraction * maxDistancePx -
     * containerSizePx`, frozen at the instant a refresh ends) - the on-screen offset
     * [ExitingIndicatorClone] is pinned to for the whole shrink, so it appears exactly where the
     * real indicator was instead of jumping.
     */
    var frozenOffsetPx: Float by mutableFloatStateOf(0f)
        private set

    /**
     * Call from a `LaunchedEffect(isRefreshing)` (or an equivalent test coroutine) every time the
     * real refreshing state changes. On a rising edge, resets immediately to a fresh visible state
     * - no delay is introduced here, so the real `PullToRefreshBox`'s own gesture/position state
     * machine is never held back, which is what keeps a second/third pull working exactly like the
     * first. On a falling edge (and only if a refresh was actually showing - a no-op otherwise,
     * e.g. on first composition before any refresh ever happened), freezes the current
     * [distanceFraction] and plays the shrink+fade, then returns to a clean idle state.
     */
    suspend fun onRefreshingChanged(
        isRefreshing: Boolean,
        exitScale: Animatable<Float, AnimationVector1D>,
        exitAlpha: Animatable<Float, AnimationVector1D>,
    ) {
        if (isRefreshing) {
            isExiting = false
            visualIsRefreshing = true
            exitScale.snapTo(1f)
            exitAlpha.snapTo(1f)
        } else if (visualIsRefreshing) {
            frozenOffsetPx = distanceFraction() * maxDistancePx - containerSizePx
            isExiting = true
            coroutineScope {
                launch { animateScale(exitScale) }
                launch { animateAlpha(exitAlpha) }
            }
            isExiting = false
            visualIsRefreshing = false
        }
    }
}
