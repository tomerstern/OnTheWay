package com.tomer.ontheway

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tomer.ontheway.core.ui.relativeTimeText
import com.tomer.ontheway.core.ui.theme.EmeraldLight
import com.tomer.ontheway.core.ui.theme.PillShape
import com.tomer.ontheway.feature.packages.ScanUiState
import com.tomer.ontheway.feature.packages.R as PackagesR

/**
 * Shared header across every main tab (design-ref/on_the_way.html's top bar): brand logo, a
 * last-sync subtitle, and a scan pill button whose icon spins while [scanState] is Running.
 */
@Composable
fun OnTheWayTopBar(
    lastSyncAtEpochMillis: Long?,
    scanState: ScanUiState,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isScanning = scanState is ScanUiState.Running
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Image(
                painter = painterResource(com.tomer.ontheway.core.ui.R.drawable.ic_on_the_way_logo_full),
                contentDescription = stringResource(R.string.app_brand_name),
                contentScale = ContentScale.Fit,
                modifier = Modifier.height(48.dp),
            )

            val infiniteTransition = rememberInfiniteTransition(label = "scan-icon-spin")
            val rotation by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(animation = tween(800, easing = LinearEasing), repeatMode = RepeatMode.Restart),
                label = "scan-icon-rotation",
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(EmeraldLight))
                    Text(
                        text = lastSyncAtEpochMillis?.let {
                            stringResource(R.string.app_last_synced, relativeTimeText(it))
                        } ?: stringResource(R.string.app_never_synced),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = PillShape,
                    // Theme-aware instead of a hardcoded BrandDark fill: that fixed navy was nearly
                    // the same shade as the dark theme's own top-bar surface color, so the button
                    // read as a dark blob barely distinguishable from its background ("dark on dark").
                    // primary/onPrimary gives a properly contrasting pill in both themes.
                    color = MaterialTheme.colorScheme.primary,
                    // A plain clickable Modifier instead of the Surface(onClick = ...) overload -
                    // that overload applies Modifier.minimumInteractiveComponentSize() internally
                    // (accessibility's 48dp touch-target floor), which silently kept this button
                    // 48dp tall no matter how small its padding/icon/font got, defeating the whole
                    // point of shrinking it to fit a shorter header once stacked under the sync text.
                    modifier = Modifier.clip(PillShape).clickable(onClick = onScanClick),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp).rotate(if (isScanning) rotation else 0f),
                        )
                        val runningState = scanState as? ScanUiState.Running
                        Text(
                            text = when {
                                runningState != null && runningState.total > 0 ->
                                    stringResource(R.string.app_scanning_progress, runningState.processed, runningState.total)
                                isScanning -> stringResource(R.string.app_scanning_label)
                                else -> stringResource(PackagesR.string.packages_scan_now)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        }
    }
}

/** A plain informational banner with no action, for messages like "not signed in". */
@Composable
fun AppMessageBanner(message: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.errorContainer) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

/** A slim dismissible-looking action banner for the sign-in/reconsent fix-it messages. */
@Composable
fun AppFixItBanner(message: String, actionLabel: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.errorContainer) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .clip(PillShape)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}
