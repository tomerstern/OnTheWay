package com.tomer.ontheway.feature.archive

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tomer.ontheway.core.ui.pkg.matchesSearch
import com.tomer.ontheway.core.ui.pkg.PackageCard
import com.tomer.ontheway.core.ui.theme.PillShape
import com.tomer.ontheway.domain.model.Package

object ArchiveRoute {
    const val ROUTE = "archive"
}

@Composable
fun ArchiveScreen(
    onPackageClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ArchiveViewModel = hiltViewModel(),
) {
    val archivedPackages by viewModel.archivedPackages.collectAsStateWithLifecycle()
    var packageToDelete by remember { mutableStateOf<Package?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    // Plain remember, not rememberSaveable/rememberLazyListState - NavHost's restoreState would
    // otherwise bring back whatever scroll position was left from the previous visit, hiding a
    // newly-archived package (sorted to the top by lastUpdateAtEpochMillis) below the fold. Starting
    // fresh at the top every time this tab is opened is exactly what's wanted here.
    val listState = remember { LazyListState() }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = stringResource(R.string.archive_title), style = MaterialTheme.typography.titleMedium)
                Surface(shape = PillShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(
                        text = archivedPackages.size.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (archivedPackages.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.archive_search_placeholder), style = MaterialTheme.typography.bodyMedium) },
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
                Spacer(modifier = Modifier.height(10.dp))
            }

            val filtered = remember(archivedPackages, searchQuery) {
                val query = searchQuery.trim().lowercase()
                archivedPackages.filter { it.matchesSearch(query) }
            }

            if (archivedPackages.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(text = stringResource(R.string.archive_placeholder), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(text = stringResource(R.string.archive_empty_filtered_title), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(filtered, key = { it.id }) { pkg ->
                        PackageCard(
                            pkg = pkg,
                            onClick = { onPackageClick(pkg.id) },
                            actions = {
                                TextButton(onClick = { packageToDelete = pkg }) {
                                    Text(text = stringResource(R.string.archive_delete), color = MaterialTheme.colorScheme.error)
                                }
                                OutlinedButton(onClick = { viewModel.restore(pkg.id) }, shape = PillShape) {
                                    Text(text = stringResource(R.string.archive_restore))
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    packageToDelete?.let { pkg ->
        AlertDialog(
            onDismissRequest = { packageToDelete = null },
            title = { Text(text = stringResource(R.string.archive_delete_confirm_title)) },
            text = { Text(text = stringResource(R.string.archive_delete_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deletePermanently(pkg.id)
                    packageToDelete = null
                }) {
                    Text(text = stringResource(R.string.archive_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { packageToDelete = null }) {
                    Text(text = stringResource(R.string.archive_delete_cancel))
                }
            },
        )
    }
}
