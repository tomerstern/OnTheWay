package com.tomer.ontheway.feature.suggestions

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.tomer.ontheway.core.ui.OnTheWayPullToRefreshBox
import com.tomer.ontheway.core.ui.pkg.PackageCard
import com.tomer.ontheway.core.ui.pkg.suggestionSourceDisplayName
import com.tomer.ontheway.core.ui.relativeTimeText
import com.tomer.ontheway.core.ui.theme.BottomSheetShape
import com.tomer.ontheway.core.ui.theme.BrandAccent
import com.tomer.ontheway.core.ui.theme.BrandSky
import com.tomer.ontheway.core.ui.theme.LocalAppDarkTheme
import com.tomer.ontheway.core.ui.theme.PillShape
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.StoreCategory
import com.tomer.ontheway.domain.model.StoreOrderReference
import com.tomer.ontheway.domain.model.Suggestion

object SuggestionsRoute {
    const val HIGHLIGHT_ID_ARG = "highlightId"
    const val ROUTE = "suggestions?$HIGHLIGHT_ID_ARG={$HIGHLIGHT_ID_ARG}"
    val arguments = listOf(navArgument(HIGHLIGHT_ID_ARG) { type = NavType.LongType; defaultValue = -1L })

    /** Deep-links to a specific suggestion (from a notification tap) - omit [highlightId] to just open the plain list. */
    fun createRoute(highlightId: Long? = null): String = "suggestions?$HIGHLIGHT_ID_ARG=${highlightId ?: -1L}"
}

@Composable
fun SuggestionsScreen(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SuggestionsViewModel = hiltViewModel(),
) {
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val activePackages by viewModel.activePackages.collectAsStateWithLifecycle()
    val highlightId = viewModel.highlightId
    val listState = rememberLazyListState()
    var showApproveAllConfirm by rememberSaveable { mutableStateOf(false) }
    var linkingId by rememberSaveable { mutableStateOf<Long?>(null) }

    LaunchedEffect(highlightId, suggestions) {
        if (highlightId == null) return@LaunchedEffect
        val index = suggestions.indexOfFirst { it.id == highlightId }
        if (index >= 0) listState.animateScrollToItem(index)
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        OnTheWayPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(innerPadding),
        ) {
            if (suggestions.isEmpty()) {
                // A plain non-scrolling Column here would give pull-to-refresh nothing to attach its
                // nested-scroll connection to, so the gesture would silently do nothing on an empty
                // list - a single full-size LazyColumn item keeps it working.
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    item {
                        Column(
                            modifier = Modifier.fillParentMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = stringResource(R.string.suggestions_empty_title),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                            Text(
                                text = stringResource(R.string.suggestions_placeholder),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    SuggestionsBanner(count = suggestions.size, onApproveAllClick = { showApproveAllConfirm = true })
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    ) {
                        items(suggestions, key = { it.id }) { suggestion ->
                            SuggestionCard(
                                suggestion = suggestion,
                                highlighted = suggestion.id == highlightId,
                                onApprove = { viewModel.approve(suggestion) },
                                onReject = { viewModel.reject(suggestion) },
                                onLink = { linkingId = suggestion.id }.takeIf { activePackages.isNotEmpty() },
                            )
                        }
                    }
                }
            }
        }
    }

    suggestions.firstOrNull { it.id == linkingId }?.let { suggestion ->
        PackagePickerSheet(
            suggestion = suggestion,
            packages = activePackages,
            onPick = { pkg ->
                linkingId = null
                viewModel.link(suggestion, pkg)
            },
            onDismiss = { linkingId = null },
        )
    }

    if (showApproveAllConfirm) {
        AlertDialog(
            onDismissRequest = { showApproveAllConfirm = false },
            title = { Text(text = stringResource(R.string.suggestions_approve_all_confirm_title)) },
            text = { Text(text = stringResource(R.string.suggestions_approve_all_confirm_message, suggestions.size)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.approveAll()
                        showApproveAllConfirm = false
                    },
                ) {
                    Text(text = stringResource(R.string.suggestions_approve_all_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showApproveAllConfirm = false }) {
                    Text(text = stringResource(R.string.suggestions_approve_all_confirm_cancel))
                }
            },
        )
    }
}

/** The active packages, as the same cards as on the Packages screen. Tapping one links the suggestion to it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PackagePickerSheet(suggestion: Suggestion, packages: List<Package>, onPick: (Package) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, shape = BottomSheetShape) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(text = stringResource(R.string.suggestions_link_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(R.string.suggestions_link_message, suggestion.displayNumber()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(packages, key = { it.id }) { pkg -> PackageCard(pkg = pkg, onClick = { onPick(pkg) }) }
        }
    }
}

private fun Suggestion.displayNumber(): String = StoreOrderReference.orderNumberOf(trackingNumberValue) ?: trackingNumberValue

@Composable
private fun SuggestionsBanner(count: Int, onApproveAllClick: () -> Unit) {
    val iconTint = if (LocalAppDarkTheme.current) BrandSky else BrandAccent
    Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth().padding(16.dp), shape = MaterialTheme.shapes.medium) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.MarkEmailUnread, contentDescription = null, tint = iconTint)
                Text(
                    text = pluralStringResource(R.plurals.suggestions_banner_title, count, count),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Button(onClick = onApproveAllClick, colors = ButtonDefaults.buttonColors(containerColor = BrandAccent)) {
                Text(text = stringResource(R.string.suggestions_approve_all))
            }
        }
    }
}

@Composable
private fun SuggestionCard(
    suggestion: Suggestion,
    highlighted: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    /** Null when there is no active package to link to. */
    onLink: (() -> Unit)?,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        border = if (highlighted) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else
            androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = if (highlighted) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        } else {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        },
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestion.sourceName()?.let { sourceName ->
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.extraSmall) {
                        Text(
                            text = sourceName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
                com.tomer.ontheway.core.ui.pkg.TrackingNumberLabel(
                    trackingNumber = suggestion.displayNumber(),
                )
            }

            suggestion.orderEmailSubject()?.let { subject ->
                Text(
                    text = subject,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            SuggestionMetadataBox(suggestion = suggestion, modifier = Modifier.padding(top = 10.dp))

            // Wraps when the three buttons don't fit, e.g. in English or with large text.
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                OutlinedButton(onClick = onReject, shape = PillShape) {
                    Text(text = stringResource(R.string.suggestions_reject))
                }
                if (onLink != null) {
                    OutlinedButton(onClick = onLink, shape = PillShape) {
                        Text(text = stringResource(R.string.suggestions_link))
                    }
                }
                Button(onClick = onApprove, shape = PillShape) {
                    Text(text = stringResource(R.string.suggestions_approve))
                }
            }
        }
    }
}

/** The mockup's inset gray panel (source / type / detected), one step off the card color in either theme. */
@Composable
private fun SuggestionMetadataBox(suggestion: Suggestion, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetadataColumn(
                label = stringResource(R.string.suggestions_meta_source),
                value = suggestion.sourceName()
                    ?: stringResource(R.string.suggestions_meta_source_unknown),
                modifier = Modifier.weight(1f),
            )
            MetadataColumn(
                label = stringResource(R.string.suggestions_meta_type),
                value = stringResource(suggestion.typeLabelRes()),
                modifier = Modifier.weight(1f),
            )
            MetadataColumn(
                label = stringResource(R.string.suggestions_meta_detected),
                value = relativeTimeText(suggestion.createdAtEpochMillis),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Derived from who the suggestion is attributed to - the email's own kind isn't stored on a [Suggestion]. */
@StringRes
private fun Suggestion.typeLabelRes(): Int = when {
    carrier == Carrier.STORE_ORDER -> R.string.suggestions_type_order
    KnownStores.findById(storeId)?.category == StoreCategory.STORE -> R.string.suggestions_type_store
    storeId != null || carrier != Carrier.UNKNOWN -> R.string.suggestions_type_shipping
    else -> R.string.suggestions_type_email
}

/** An order from an unrecognized store has no store/carrier to name, so its snippet carries "<sender name>\n<email subject>" instead. */
@Composable
private fun Suggestion.sourceName(): String? =
    suggestionSourceDisplayName(storeId, carrier) ?: snippet.substringBefore('\n').takeIf { carrier == Carrier.STORE_ORDER && it.isNotBlank() }

private fun Suggestion.orderEmailSubject(): String? =
    snippet.substringAfter('\n', "").takeIf { carrier == Carrier.STORE_ORDER && it.isNotBlank() }

@Composable
private fun MetadataColumn(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
