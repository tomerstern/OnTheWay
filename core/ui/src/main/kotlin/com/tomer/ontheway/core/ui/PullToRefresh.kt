package com.tomer.ontheway.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Container size/spinner dimensions of M3's own [PullToRefreshDefaults.Indicator] - `internal` in
 * M3 (`SpinnerContainerSize`/`SpinnerSize`/`StrokeWidth` in `PullToRefreshDefaults`), so not
 * importable; mirrored here only to size [ExitingIndicatorClone] so it matches the real indicator's
 * look. Re-check these against M3's `PullToRefresh.kt` source if a future compose-bom bump changes
 * them.
 */
private val IndicatorContainerSize: Dp = 40.dp
private val IndicatorSpinnerSize: Dp = 16.dp
private val IndicatorStrokeWidth: Dp = 2.5.dp

/**
 * Drop-in replacement for Material 3's [PullToRefreshBox] whose indicator exits like Gmail's -
 * shrinking and fading into its own center in place - instead of the stock behavior of sliding up
 * and off-screen the instant [isRefreshing] goes false.
 *
 * The real [isRefreshing] is passed to the underlying [PullToRefreshBox] **unmodified and
 * undelayed** - this is deliberate. An earlier version of this wrapper held a locally-delayed copy
 * of `isRefreshing` true for the duration of the shrink before letting the real components see it
 * go false. That seemed harmless, but it isn't: M3's own nested-scroll connection refuses every
 * pull gesture while `state.isAnimating` is true, and `state`'s own hide-position animation only
 * *starts* once `isRefreshing` reaches it - so delaying that by even the length of our shrink
 * doubled how long gestures stayed blocked after each refresh, making a second/third pull on the
 * same screen do nothing (or land mid-animation and look cut off). With the real value passed
 * through immediately, gesture availability is back to exactly stock timing.
 *
 * The *visual* exit swaps the real [PullToRefreshDefaults.Indicator] for [ExitingIndicatorClone] the
 * instant a refresh ends ([PullToRefreshExitController.isExiting]), rather than trying to keep using
 * the real one with a compensating transform on top. That was tried first and doesn't work: the
 * real indicator's own position is driven by `state.distanceFraction` through a `translationY`
 * baked *inside* its own graphics layer, invisible to whatever this wrapper's outer layer does - a
 * `scaleX`/`scaleY` applied outside it pivots around this wrapper's own (untranslated) layout
 * bounds, nowhere near where the indicator visually sits, producing a lopsided "swallowed from the
 * top" shrink instead of "into its own center," regardless of how the position itself is frozen. A
 * static clone sidesteps this entirely: it owns its own position via a plain `Modifier.offset` fixed
 * once at freeze time (not tied to `state` at all, so nothing keeps moving underneath it), so a
 * default center-pivoted scale is correct without any compensation math.
 *
 * [isRefreshing] alone is **not** what drives this indicator - it only drives the real scan state
 * (and the top bar's own "סורק..." UI, owned by the caller). A scan started by the "סרוק עכשיו"
 * button or the periodic worker must show no pull indicator at all until the user actually pulls;
 * forwarding [isRefreshing] straight through (as earlier versions of this composable did) made
 * M3's own [PullToRefreshElement.update] animate the indicator into view the instant *any* refresh
 * started, regardless of gesture. [pullEngaged] tracks whether the user's own pull has crossed the
 * release threshold during the *current* refresh cycle (an idle pull sets it the moment it starts
 * the refresh itself; a pull partway through an already-running button/periodic scan sets it then,
 * letting the indicator catch up for the remainder of that same scan - never a second one, since
 * [onRefresh] re-invoking the already-running scan is a no-op by the caller's own
 * `ExistingWorkPolicy.KEEP`). [effectiveIsRefreshing] (`isRefreshing && pullEngaged`) is what
 * actually reaches the real [PullToRefreshBox] and the exit controller; it resets to false the
 * instant the real scan ends (via the separate effect below keyed on the raw [isRefreshing]), ready
 * for the next cycle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnTheWayPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    val exitScale = remember { Animatable(1f) }
    val exitAlpha = remember { Animatable(1f) }
    val density = LocalDensity.current
    val maxDistancePx = with(density) { PullToRefreshDefaults.IndicatorMaxDistance.toPx() }
    val containerSizePx = with(density) { IndicatorContainerSize.toPx() }
    val exitController = remember {
        PullToRefreshExitController(
            distanceFraction = { state.distanceFraction },
            maxDistancePx = maxDistancePx,
            containerSizePx = containerSizePx,
        )
    }

    var pullEngaged by remember { mutableStateOf(false) }
    val effectiveIsRefreshing = isRefreshing && pullEngaged

    // Keyed on the raw isRefreshing (not effectiveIsRefreshing) so this fires and clears pullEngaged
    // even for a scan the user never pulled during (effectiveIsRefreshing stayed false throughout).
    LaunchedEffect(isRefreshing) {
        if (!isRefreshing) pullEngaged = false
    }

    LaunchedEffect(effectiveIsRefreshing) {
        exitController.onRefreshingChanged(effectiveIsRefreshing, exitScale, exitAlpha)
    }

    PullToRefreshBox(
        isRefreshing = effectiveIsRefreshing,
        onRefresh = {
            pullEngaged = true
            onRefresh()
        },
        state = state,
        modifier = modifier,
        indicator = {
            if (exitController.isExiting) {
                val frozenOffsetDp = with(density) { exitController.frozenOffsetPx.toDp() }
                Box(
                    modifier = Modifier.align(Alignment.TopCenter).offset(y = frozenOffsetDp).graphicsLayer {
                        scaleX = exitScale.value
                        scaleY = exitScale.value
                        alpha = exitAlpha.value
                    },
                ) {
                    ExitingIndicatorClone(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                PullToRefreshDefaults.Indicator(
                    modifier = Modifier.align(Alignment.TopCenter),
                    state = state,
                    isRefreshing = effectiveIsRefreshing,
                    // One step lighter/more elevated than `surfaceContainerHigh` (the card/header/
                    // search-field navy) so the indicator stands out against them instead of
                    // blending in - a narrow per-component override, same reasoning as `color`
                    // below: `surfaceContainerHighest` itself still needs to stay available
                    // unchanged for the one other thing that reads it (a plain non-elevated Card).
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        content = content,
    )
}

/** A static (non-`state`-driven) visual match for [PullToRefreshDefaults.Indicator]'s container+spinner. */
@Composable
private fun ExitingIndicatorClone(containerColor: Color, color: Color) {
    Box(
        modifier = Modifier.size(IndicatorContainerSize).background(containerColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(strokeWidth = IndicatorStrokeWidth, color = color, modifier = Modifier.size(IndicatorSpinnerSize))
    }
}
