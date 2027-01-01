package com.tomer.ontheway.feature.details

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tomer.ontheway.core.ui.pkg.ShipmentProgressBar
import com.tomer.ontheway.core.ui.pkg.StatusPill
import com.tomer.ontheway.core.ui.pkg.displayProductName
import com.tomer.ontheway.core.ui.pkg.progressStep
import com.tomer.ontheway.core.ui.pkg.storeOrCarrierDisplayName
import com.tomer.ontheway.core.ui.theme.OnTheWayLightContent
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.PickupPoint

/**
 * The picture sent by "Share": the package and its pickup card as they look on screen, always in light
 * colours. It leaves out what is only true right now ("open now", days left), since it is read later.
 */
@Composable
internal fun PickupShareImage(pkg: Package, point: PickupPoint, productImage: ImageBitmap?) {
    OnTheWayLightContent {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.width(400.dp)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row {
                    if (productImage != null) {
                        Image(
                            bitmap = productImage,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 12.dp).size(64.dp).clip(MaterialTheme.shapes.medium),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        StatusPill(status = pkg.normalizedStatus, modifier = Modifier.padding(bottom = 6.dp))
                        ShipmentProgressBar(
                            step = pkg.normalizedStatus.progressStep(),
                            status = pkg.normalizedStatus,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        )
                        Text(text = displayProductName(pkg), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
                        listOfNotNull(
                            pkg.storeOrCarrierDisplayName(),
                            pkg.orderNumber?.let { stringResource(R.string.details_order_number, it) },
                        ).forEach {
                            Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlaceRow(point)
                        point.shelfCode?.let { ShelfCodeRow(it, point.courier) }
                        collectByText(point)?.let {
                            InfoRow(Icons.Filled.Event, stringResource(R.string.details_share_collect_by, it), MaterialTheme.colorScheme.onSurface)
                        }
                        point.details?.hours?.let { hours ->
                            Column {
                                InfoRow(Icons.Filled.Schedule, stringResource(R.string.details_pickup_hours_header), MaterialTheme.colorScheme.onSurface)
                                HoursTable(hours, point.courier)
                            }
                        }
                    }
                }
            }
        }
    }
}
