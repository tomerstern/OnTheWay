package com.tomer.ontheway.feature.details

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Satellite
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.tomer.ontheway.core.ui.R as CoreUiR
import com.tomer.ontheway.core.ui.pkg.ShipmentProgressBar
import com.tomer.ontheway.core.ui.pkg.StatusPill
import com.tomer.ontheway.core.ui.pkg.displayLabel
import com.tomer.ontheway.core.ui.pkg.displayProductName
import com.tomer.ontheway.core.ui.pkg.placeholderColorFor
import com.tomer.ontheway.core.ui.pkg.productImageModel
import com.tomer.ontheway.core.ui.pkg.progressStep
import com.tomer.ontheway.core.ui.pkg.storeOrCarrierDisplayName
import com.tomer.ontheway.core.ui.theme.BottomSheetShape
import com.tomer.ontheway.core.ui.theme.BrandAccent
import com.tomer.ontheway.core.ui.theme.InterFontFamily
import com.tomer.ontheway.core.ui.theme.LocalAppDarkTheme
import com.tomer.ontheway.core.ui.theme.PillShape
import com.tomer.ontheway.core.data.tracking.seventeentrack.SeventeenTrackProvider
import com.tomer.ontheway.core.data.tracking.ship24.Ship24Provider
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.TrackingEvent
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.usecase.AddTrackingNumberResult
import kotlinx.coroutines.launch
import java.io.File
import java.net.URI
import java.text.DateFormat
import java.util.Date

private const val IMAGE_LOG_TAG = "ProductImage"

/** Logs the stored URI and whether the underlying file actually exists on disk, for on-device debugging. */
private fun logImagePathOnce(pkgId: Long, storedPath: String?) {
    if (storedPath.isNullOrBlank()) {
        Log.d(IMAGE_LOG_TAG, "package $pkgId: no stored image path")
        return
    }
    val exists = try {
        if (storedPath.startsWith("file:")) File(URI(storedPath)).exists() else File(storedPath).exists()
    } catch (e: Exception) {
        Log.w(IMAGE_LOG_TAG, "package $pkgId: failed to check file existence for \"$storedPath\": ${e.message}")
        return
    }
    Log.d(IMAGE_LOG_TAG, "package $pkgId: storedPath=\"$storedPath\" fileExists=$exists")
}

/**
 * Rendered as a real Material3 `ModalBottomSheet` (design-ref/on_the_way.html's detail sheet),
 * called as a plain overlay composable from `OnTheWayAppContent` rather than as a NavHost
 * destination - a `composable()` destination replaces the previous one in the nav graph's
 * AnimatedContent, so the packages list behind it was disposed and the sheet's scrim had nothing
 * but the Scaffold's bare background to dim, rendering as a flash of white instead of the list
 * dimmed behind it. As a plain overlay, the list composable underneath is never disposed, so it
 * stays visible (and keeps its scroll position) behind the scrim, exactly like
 * design-ref/on_the_way.html's `#detailModal`. The caller is responsible for scoping a fresh
 * [DetailsViewModel] per [packageId] (see `OnTheWayApp.kt`'s `selectedPackageId` handling) and for
 * giving it its own `ViewModelStoreOwner` so it's cleared when the sheet closes rather than
 * leaking on the Activity's own ViewModelStore forever.
 *
 * The header mirrors the mockup's own compact layout: a small (56dp) thumbnail/placeholder next
 * to the status pill and title, not a large hero image - an earlier pass used a full-width 200dp
 * image here, which didn't match the mockup and pushed the tracking timeline off-screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsScreen(
    packageId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DetailsViewModel = hiltViewModel<DetailsViewModel, DetailsViewModel.Factory>(
        key = packageId.toString(),
        creationCallback = { factory -> factory.create(packageId) },
    ),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pkg = uiState.pkg
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showAddTrackingNumber by remember { mutableStateOf(false) }
    val trackingNumberAddedLabel = stringResource(R.string.details_add_tracking_number_added)
    val trackingNumberExistsLabel = stringResource(R.string.details_add_tracking_number_already_exists)
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val copiedLabel = stringResource(CoreUiR.string.tracking_number_copied)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun copyTracking(value: String) {
        clipboardManager.setText(AnnotatedString(value))
        coroutineScope.launch { snackbarHostState.showSnackbar(copiedLabel) }
    }

    if (pkg == null) return

    var showFullImage by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onBack,
        sheetState = sheetState,
        shape = BottomSheetShape,
        modifier = modifier,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // A plain scrollable Column, not LazyColumn: this content isn't a long list (a handful
            // of tracking numbers/timeline events at most), and LazyColumn's height-measurement
            // inside a sheet that sizes itself to content was silently truncating the timeline -
            // a scrollable Column has no such ambiguity and matches AddPackageBottomSheet's own
            // (working) pattern.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                LaunchedEffect(pkg.id, pkg.productImageLocalPath) {
                    logImagePathOnce(pkg.id, pkg.productImageLocalPath)
                }
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.Top) {
                    val imageModel = productImageModel(pkg.productImageLocalPath)
                    if (imageModel != null) {
                        AsyncImage(
                            model = imageModel,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).clickable { showFullImage = true },
                            onState = { state ->
                                when (state) {
                                    is AsyncImagePainter.State.Error ->
                                        Log.w(IMAGE_LOG_TAG, "package ${pkg.id}: Coil failed to load image: ${state.result.throwable}")
                                    is AsyncImagePainter.State.Success ->
                                        Log.d(IMAGE_LOG_TAG, "package ${pkg.id}: Coil loaded image successfully")
                                    else -> Unit
                                }
                            },
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(placeholderColorFor(pkg.storeId ?: pkg.trackingNumbers.firstOrNull()?.carrier?.name, LocalAppDarkTheme.current)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                        StatusPill(status = pkg.normalizedStatus, modifier = Modifier.padding(bottom = 6.dp))
                        ShipmentProgressBar(
                            step = pkg.normalizedStatus.progressStep(),
                            status = pkg.normalizedStatus,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        )
                        var editedName by remember(pkg.id) { mutableStateOf(pkg.productName ?: "") }
                        val hasUnsavedChanges = editedName != (pkg.productName ?: "")
                        // No label here (per product ask: don't show a "product name" title, just
                        // the editable name itself) - the save button only appears once the typed
                        // value actually differs from what's persisted.
                        TextField(
                            value = editedName,
                            onValueChange = { editedName = it },
                            placeholder = { Text(text = displayProductName(pkg), style = MaterialTheme.typography.titleSmall) },
                            textStyle = MaterialTheme.typography.titleSmall,
                            // Not singleLine: a long product name (e.g. a full AliExpress title)
                            // needs to wrap onto a couple of lines like the old plain Text did -
                            // singleLine scrolls the field's content horizontally instead, which
                            // only ever shows whatever currently sits near the cursor.
                            maxLines = 3,
                            colors = TextFieldDefaults.colors(
                                unfocusedContainerColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            trailingIcon = if (hasUnsavedChanges) {
                                {
                                    TextButton(onClick = { viewModel.updateProductName(editedName) }) {
                                        Text(text = stringResource(R.string.details_save))
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        pkg.storeOrCarrierDisplayName()?.let { storeName ->
                            Text(
                                text = storeName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        pkg.orderNumber?.let { orderNumber ->
                            Text(
                                text = stringResource(R.string.details_order_number, orderNumber),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
                uiState.pickupPoint?.let { point ->
                    PickupPointCard(pkg = pkg, point = point, load = uiState.pickupDetailsLoad, modifier = Modifier.padding(bottom = 16.dp))
                }
                // An order reference is not a real tracking number to display/copy (SPEC.md sections
                // 5.2.1/5.2.2) - the order number shown above already identifies the shipment, and
                // externalTrackingUrl below opens the store's own page for it instead.
                val realTrackingNumbers = pkg.trackingNumbers.filter { !it.carrier.isOrderReference }
                if (realTrackingNumbers.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.details_tracking_numbers_header),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    realTrackingNumbers.forEach { trackingNumber ->
                        TrackingNumberBox(trackingNumber = trackingNumber, onCopy = ::copyTracking)
                    }
                }
                pkg.externalTrackingUrl?.let { url ->
                    OutlinedButton(
                        onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
                        shape = PillShape,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(text = stringResource(if (pkg.storeId == KnownStores.AMAZON.id) R.string.details_open_amazon_tracking else R.string.details_open_store_order), modifier = Modifier.padding(start = 6.dp))
                    }
                }
                OutlinedButton(
                    onClick = { showAddTrackingNumber = true },
                    shape = PillShape,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(text = stringResource(R.string.details_add_tracking_number), modifier = Modifier.padding(start = 6.dp))
                }
                if (pkg.isStale) {
                    OutlinedButton(
                        onClick = viewModel::resumeTracking,
                        shape = PillShape,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) {
                        Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(text = stringResource(R.string.details_resume_tracking), modifier = Modifier.padding(start = 6.dp))
                    }
                }
                if (uiState.events.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.details_timeline_header),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
                    )
                    uiState.events.forEachIndexed { index, event ->
                        TimelineRow(event = event, sourceName = sourceName(event, pkg), isActive = index == 0, isLast = index == uiState.events.lastIndex)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Text(
                            text = stringResource(R.string.details_delete),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (pkg.isArchived) {
                            OutlinedButton(onClick = { viewModel.unarchive(); onBack() }, shape = PillShape) {
                                Text(text = stringResource(R.string.details_restore))
                            }
                        } else {
                            OutlinedButton(onClick = { viewModel.archive(); onBack() }, shape = PillShape) {
                                Text(text = stringResource(R.string.details_archive))
                            }
                        }
                        Button(onClick = onBack, shape = PillShape) {
                            Text(text = stringResource(R.string.details_close))
                        }
                    }
                }
            }

            Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp)) {
                com.tomer.ontheway.core.ui.pkg.OnTheWayToastHost(snackbarHostState)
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

    if (showAddTrackingNumber) {
        AddTrackingNumberDialog(
            onDismiss = { showAddTrackingNumber = false },
            onAdd = { trackingNumber ->
                showAddTrackingNumber = false
                coroutineScope.launch {
                    val message = when (viewModel.addTrackingNumber(trackingNumber)) {
                        AddTrackingNumberResult.Added -> trackingNumberAddedLabel
                        AddTrackingNumberResult.AlreadyExists -> trackingNumberExistsLabel
                        AddTrackingNumberResult.InvalidInput -> null
                    }
                    message?.let { snackbarHostState.showSnackbar(it) }
                }
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(text = stringResource(R.string.details_delete_confirm_title)) },
            text = { Text(text = stringResource(R.string.details_delete_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete()
                    showDeleteConfirm = false
                    onBack()
                }) {
                    Text(text = stringResource(R.string.details_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(text = stringResource(R.string.details_delete_cancel))
                }
            },
        )
    }
}

@Composable
private fun TrackingNumberBox(trackingNumber: TrackingNumberRecord, onCopy: (String) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = trackingNumber.value,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold),
                )
                Text(
                    text = trackingNumber.carrier.name.replace('_', ' '),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            IconButton(onClick = { onCopy(trackingNumber.value) }) {
                Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.details_copy), tint = BrandAccent)
            }
        }
    }
}

/** Which service an update came from. A tracking number's provider never changes once it is registered, so it also names the source of its events. */
@Composable
private fun sourceName(event: TrackingEvent, pkg: Package): String = when (event.source) {
    EventSource.EMAIL -> stringResource(R.string.details_event_gmail_label)
    EventSource.SMS -> stringResource(R.string.details_event_sms_label)
    EventSource.PROVIDER -> when (pkg.trackingNumbers.firstOrNull { it.id == event.trackingNumberId }?.providerId) {
        Ship24Provider.PROVIDER_ID -> stringResource(R.string.details_event_ship24_label)
        SeventeenTrackProvider.PROVIDER_ID -> stringResource(R.string.details_event_17track_label)
        else -> stringResource(R.string.details_event_provider_label)
    }
}

@Composable
private fun TimelineRow(event: TrackingEvent, sourceName: String, isActive: Boolean, isLast: Boolean) {
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(20.dp).fillMaxHeight()) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(if (isActive) 12.dp else 8.dp)
                    .clip(CircleShape)
                    .background(if (isActive) BrandAccent else MaterialTheme.colorScheme.outlineVariant),
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .width(2.dp)
                        .padding(top = 2.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
        Column(modifier = Modifier.weight(1f).padding(start = 10.dp, bottom = 18.dp)) {
            Text(
                text = event.description,
                style = if (isActive) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val dateText = if (event.hasTimeComponent) {
                DateFormat.getDateTimeInstance().format(Date(event.timestampEpochMillis))
            } else {
                // No real time-of-day was reported (e.g. Israel Post) - showing one would just be fabricated.
                DateFormat.getDateInstance().format(Date(event.timestampEpochMillis))
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Icon(
                    imageVector = when (event.source) {
                        EventSource.EMAIL -> Icons.Filled.Email
                        EventSource.SMS -> Icons.Filled.Sms
                        EventSource.PROVIDER -> Icons.Filled.Satellite
                    },
                    contentDescription = when (event.source) {
                        EventSource.EMAIL -> stringResource(R.string.details_event_source_email)
                        EventSource.SMS -> stringResource(R.string.details_event_source_sms)
                        EventSource.PROVIDER -> stringResource(R.string.details_event_source_provider)
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = dateText + (event.location?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // Lets a long location wrap instead of pushing the source label off the row.
                    modifier = Modifier.weight(1f, fill = false).padding(start = 4.dp),
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.extraSmall,
                    modifier = Modifier.padding(start = 6.dp),
                ) {
                    Text(
                        text = sourceName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                text = event.normalizedStatus.displayLabel(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun AddTrackingNumberDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var trackingNumber by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.details_add_tracking_number_title)) },
        text = {
            TextField(
                value = trackingNumber,
                onValueChange = { trackingNumber = it },
                label = { Text(text = stringResource(R.string.details_add_tracking_number_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onAdd(trackingNumber) }, enabled = trackingNumber.isNotBlank()) {
                Text(text = stringResource(R.string.details_add_tracking_number_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.details_delete_cancel))
            }
        },
    )
}
