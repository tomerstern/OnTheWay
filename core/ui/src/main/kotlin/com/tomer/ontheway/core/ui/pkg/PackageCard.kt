package com.tomer.ontheway.core.ui.pkg

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.tomer.ontheway.core.ui.relativeTimeText
import com.tomer.ontheway.core.ui.theme.LocalAppDarkTheme
import com.tomer.ontheway.domain.model.Package
import java.io.File
import java.net.URI

private const val IMAGE_LOG_TAG = "ProductImage"

/** Logs the stored URI and whether the underlying file actually exists on disk, for on-device debugging. */
private fun logCardImagePathOnce(pkgId: Long, storedPath: String?) {
    if (storedPath.isNullOrBlank()) {
        Log.d(IMAGE_LOG_TAG, "package $pkgId card: no stored image path")
        return
    }
    val exists = try {
        if (storedPath.startsWith("file:")) File(URI(storedPath)).exists() else File(storedPath).exists()
    } catch (e: Exception) {
        Log.w(IMAGE_LOG_TAG, "package $pkgId card: failed to check file existence for \"$storedPath\": ${e.message}")
        return
    }
    Log.d(IMAGE_LOG_TAG, "package $pkgId card: storedPath=\"$storedPath\" fileExists=$exists")
}

/**
 * Shared package card (design-ref/on_the_way.html), used by both the Packages and Archive screens
 * so the two can never visually drift apart: thumbnail (tap to enlarge, same full-screen [Dialog]
 * DetailsScreen's own header image uses) + name/store-chip/tracking-number header, then a status
 * pill + 4-step progress bar + relative last-update-time footer row. [actions], when non-null,
 * renders an extra row below that footer (Archive's own delete/restore buttons) - Packages passes
 * none, since archiving there is a swipe gesture instead of a card button.
 */
@Composable
fun PackageCard(
    pkg: Package,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    actions: (@Composable () -> Unit)? = null,
) {
    var showFullImage by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                LaunchedEffect(pkg.id, pkg.productImageLocalPath) {
                    logCardImagePathOnce(pkg.id, pkg.productImageLocalPath)
                }
                val imageModel = productImageModel(pkg.productImageLocalPath)
                if (imageModel != null) {
                    AsyncImage(
                        model = imageModel,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).clickable { showFullImage = true },
                        onState = { state ->
                            when (state) {
                                is AsyncImagePainter.State.Error ->
                                    Log.w(IMAGE_LOG_TAG, "package ${pkg.id} card: Coil failed to load image: ${state.result.throwable}")
                                is AsyncImagePainter.State.Success ->
                                    Log.d(IMAGE_LOG_TAG, "package ${pkg.id} card: Coil loaded image successfully")
                                else -> Unit
                            }
                        },
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(placeholderColorFor(pkg.storeId ?: pkg.trackingNumbers.firstOrNull()?.carrier?.name, LocalAppDarkTheme.current)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                    }
                }

                Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(
                        text = displayProductName(pkg),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        pkg.storeOrCarrierDisplayName()?.let { storeName ->
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.extraSmall) {
                                Text(
                                    text = storeName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                        // An order reference (Amazon's or another store's) is not a real
                        // tracking number to show here - the order number is more meaningful
                        // (matches DetailsScreen's own handling of the same case).
                        val realTrackingNumber = pkg.trackingNumbers.firstOrNull { !it.carrier.isOrderReference }
                        if (realTrackingNumber != null) {
                            TrackingNumberLabel(trackingNumber = realTrackingNumber.value)
                        } else {
                            pkg.orderNumber?.let { orderNumber -> TrackingNumberLabel(trackingNumber = orderNumber) }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StatusPill(status = pkg.normalizedStatus)
                ShipmentProgressBar(
                    step = pkg.normalizedStatus.progressStep(),
                    status = pkg.normalizedStatus,
                    modifier = Modifier.widthIn(max = 80.dp).weight(1f).padding(horizontal = 10.dp),
                )
                Text(
                    text = relativeTimeText(pkg.lastUpdateAtEpochMillis),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (actions != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    actions()
                }
            }
        }
    }

    if (showFullImage) {
        val imageModel = productImageModel(pkg.productImageLocalPath)
        if (imageModel != null) {
            Dialog(onDismissRequest = { showFullImage = false }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { showFullImage = false },
                ) {
                    AsyncImage(
                        model = imageModel,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
