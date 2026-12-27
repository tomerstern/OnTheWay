package com.tomer.ontheway.feature.packages

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.ViewTreeObserver
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.tomer.ontheway.core.ui.OnTheWayPullToRefreshBox
import com.tomer.ontheway.core.ui.pkg.matchesSearch
import com.tomer.ontheway.core.ui.pkg.ShipmentProgressBar
import com.tomer.ontheway.core.ui.pkg.StatusPill
import com.tomer.ontheway.core.ui.pkg.TrackingNumberLabel
import com.tomer.ontheway.core.ui.pkg.displayProductName
import com.tomer.ontheway.core.ui.pkg.placeholderColorFor
import com.tomer.ontheway.core.ui.pkg.productImageModel
import com.tomer.ontheway.core.ui.pkg.progressStep
import com.tomer.ontheway.core.ui.pkg.storeOrCarrierDisplayName
import com.tomer.ontheway.core.ui.theme.PillShape
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import java.io.File
import java.net.URI

object PackagesRoute {
    const val ROUTE = "packages"
}

private enum class PackagesFilter { ALL, IN_TRANSIT, DELIVERED }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PackagesScreen(
    onPackageClick: (Long) -> Unit,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PackagesViewModel = hiltViewModel(),
) {
    val packages by viewModel.packages.collectAsStateWithLifecycle()
    val clipboardSuggestion by viewModel.clipboardSuggestion.collectAsStateWithLifecycle()
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var notificationsDenied by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(PackagesFilter.ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    // Swipe-to-archive never archives directly on the swipe gesture itself - it only opens this
    // confirmation, since a swipe is too easy to trigger by accident while scrolling a long list.
    var packagePendingArchive by remember { mutableStateOf<Package?>(null) }

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    // Android 10+ only allows reading the clipboard while the window actually has focus, not just
    // while the Activity is RESUMED (a resumed-but-unfocused window, e.g. behind a system dialog,
    // still can't read it) - this fires on cold start once focus is first granted, and again every
    // time the app regains focus after being backgrounded (SPEC.md section 6). The notification
    // permission can only change from outside the app (system Settings), so it's re-checked on the
    // same signal rather than only once on first composition.
    val view = LocalView.current
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            Log.d("ClipboardCheck", "window focus changed: hasFocus=$hasFocus")
            if (hasFocus) {
                val clipText = clipboardManager.getText()?.text
                Log.d("ClipboardCheck", "clipboard read on focus gain: textPresent=${clipText != null} length=${clipText?.length ?: 0}")
                clipText?.let { viewModel.onClipboardTextAvailable(it) }

                notificationsDenied = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            }
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose { view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        // Nested inside OnTheWayApp's own Scaffold, which already owns system-bar insets for its
        // topBar/bottomBar - reserving safeDrawing insets again here on top of that would double-pad.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }, shape = MaterialTheme.shapes.medium) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.packages_add_fab))
            }
        },
        floatingActionButtonPosition = androidx.compose.material3.FabPosition.End,
    ) { innerPadding ->
        OnTheWayPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(innerPadding),
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (notificationsDenied) {
                    FixItBanner(
                        message = stringResource(R.string.packages_notifications_disabled_banner),
                        actionLabel = stringResource(R.string.packages_notifications_fix),
                        onAction = {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                val inTransitCount = packages.count { it.normalizedStatus != NormalizedStatus.DELIVERED }
                val deliveredCount = packages.count { it.normalizedStatus == NormalizedStatus.DELIVERED }

                FilterChipsRow(
                    filter = filter,
                    onFilterChange = { filter = it },
                    allCount = packages.size,
                    inTransitCount = inTransitCount,
                    deliveredCount = deliveredCount,
                )

                Spacer(modifier = Modifier.height(10.dp))

                SearchField(value = searchQuery, onValueChange = { searchQuery = it })

                Spacer(modifier = Modifier.height(10.dp))

                val filtered = remember(packages, filter, searchQuery) {
                    val query = searchQuery.trim().lowercase()
                    packages.filter { pkg ->
                        val matchesFilter = when (filter) {
                            PackagesFilter.ALL -> true
                            PackagesFilter.IN_TRANSIT -> pkg.normalizedStatus != NormalizedStatus.DELIVERED
                            PackagesFilter.DELIVERED -> pkg.normalizedStatus == NormalizedStatus.DELIVERED
                        }
                        matchesFilter && pkg.matchesSearch(query)
                    }
                }

                if (filtered.isEmpty()) {
                    // A plain non-scrolling Column here would give pull-to-refresh nothing to attach
                    // its nested-scroll connection to, so the gesture would silently do nothing on an
                    // empty/filtered-to-empty list - a single full-size LazyColumn item keeps it working.
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item { EmptyPackagesState(hasAnyPackages = packages.isNotEmpty(), modifier = Modifier.fillParentMaxSize()) }
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(filtered, key = { it.id }) { pkg ->
                            val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    if (value != SwipeToDismissBoxValue.Settled) {
                                        packagePendingArchive = pkg
                                    }
                                    // Always snap back - the swipe itself only opens the confirmation
                                    // dialog above; the real archive call happens from there.
                                    false
                                },
                            )
                            SwipeToDismissBox(
                                state = dismissState,
                                backgroundContent = { ArchiveSwipeBackground(direction = dismissState.dismissDirection) },
                            ) {
                                com.tomer.ontheway.core.ui.pkg.PackageCard(
                                    pkg = pkg,
                                    onClick = { onPackageClick(pkg.id) },
                                )
                            }
                        }
                    }
                }
            }

            clipboardSuggestion?.let { value ->
                Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.BottomCenter) {
                    Snackbar(
                        action = {
                            TextButton(onClick = viewModel::addClipboardSuggestion) {
                                Text(text = stringResource(R.string.packages_clipboard_add))
                            }
                        },
                        dismissAction = {
                            TextButton(onClick = viewModel::dismissClipboardSuggestion) {
                                Text(text = stringResource(R.string.packages_clipboard_dismiss))
                            }
                        },
                    ) {
                        Text(text = stringResource(R.string.packages_clipboard_found, value))
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddPackageBottomSheet(
            onDismiss = { showAddDialog = false },
            onAdd = { trackingNumber, productName ->
                viewModel.addPackageFromDialog(trackingNumber, productName)
                showAddDialog = false
            },
        )
    }

    packagePendingArchive?.let { pkg ->
        AlertDialog(
            onDismissRequest = { packagePendingArchive = null },
            title = { Text(text = stringResource(R.string.packages_archive_confirm_title)) },
            text = { Text(text = stringResource(R.string.packages_archive_confirm_message, displayProductName(pkg))) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.archive(pkg.id)
                    packagePendingArchive = null
                }) {
                    Text(text = stringResource(R.string.packages_archive_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { packagePendingArchive = null }) {
                    Text(text = stringResource(R.string.packages_add_cancel))
                }
            },
        )
    }
}

@Composable
private fun ArchiveSwipeBackground(direction: SwipeToDismissBoxValue, modifier: Modifier = Modifier) {
    val alignment = when (direction) {
        SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
        SwipeToDismissBoxValue.EndToStart -> Alignment.CenterEnd
        SwipeToDismissBoxValue.Settled -> Alignment.Center
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 20.dp),
        contentAlignment = alignment,
    ) {
        Icon(Icons.Filled.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun FilterChipsRow(
    filter: PackagesFilter,
    onFilterChange: (PackagesFilter) -> Unit,
    allCount: Int,
    inTransitCount: Int,
    deliveredCount: Int,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            label = stringResource(R.string.packages_filter_all),
            count = allCount,
            selected = filter == PackagesFilter.ALL,
            onClick = { onFilterChange(PackagesFilter.ALL) },
        )
        FilterChip(
            label = stringResource(R.string.packages_filter_in_transit),
            count = inTransitCount,
            selected = filter == PackagesFilter.IN_TRANSIT,
            onClick = { onFilterChange(PackagesFilter.IN_TRANSIT) },
        )
        FilterChip(
            label = stringResource(R.string.packages_filter_delivered),
            count = deliveredCount,
            selected = filter == PackagesFilter.DELIVERED,
            onClick = { onFilterChange(PackagesFilter.DELIVERED) },
        )
    }
}

@Composable
private fun FilterChip(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val containerColor = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface
    val contentColor = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
        onClick = onClick,
    ) {
        Text(
            text = "$label ($count)",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.packages_search_placeholder), style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedIndicatorColor = MaterialTheme.colorScheme.primary,
            unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
        ),
    )
}

@Composable
private fun EmptyPackagesState(hasAnyPackages: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = if (hasAnyPackages) stringResource(R.string.packages_empty_filtered_title) else stringResource(R.string.packages_placeholder),
            style = MaterialTheme.typography.titleSmall,
        )
        if (hasAnyPackages) {
            Text(
                text = stringResource(R.string.packages_empty_filtered_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun FixItBanner(message: String, actionLabel: String, onAction: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = message, modifier = Modifier.weight(1f))
            TextButton(onClick = onAction) {
                Text(text = actionLabel)
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AddPackageBottomSheet(onDismiss: () -> Unit, onAdd: (trackingNumber: String, productName: String?) -> Unit) {
    var trackingNumber by rememberSaveable { mutableStateOf("") }
    var productName by rememberSaveable { mutableStateOf("") }
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)

    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = com.tomer.ontheway.core.ui.theme.BottomSheetShape,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).padding(bottom = 24.dp)) {
            Text(text = stringResource(R.string.packages_add_dialog_title), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = trackingNumber,
                onValueChange = { trackingNumber = it },
                label = { Text(text = stringResource(R.string.packages_add_tracking_number)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
            OutlinedTextField(
                value = productName,
                onValueChange = { productName = it },
                label = { Text(text = stringResource(R.string.packages_add_product_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.packages_add_cancel))
                }
                androidx.compose.material3.Button(
                    onClick = { onAdd(trackingNumber, productName.ifBlank { null }) },
                    enabled = trackingNumber.isNotBlank(),
                    shape = com.tomer.ontheway.core.ui.theme.PillShape,
                ) {
                    Text(text = stringResource(R.string.packages_add_confirm))
                }
            }
        }
    }
}

