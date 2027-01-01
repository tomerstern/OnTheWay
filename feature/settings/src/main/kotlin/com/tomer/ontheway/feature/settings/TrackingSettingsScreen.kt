package com.tomer.ontheway.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tomer.ontheway.core.data.tracking.seventeentrack.SeventeenTrackProvider
import com.tomer.ontheway.core.data.tracking.ship24.Ship24Provider
import com.tomer.ontheway.domain.model.QuotaRenewalPolicy
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TrackingSettingsRoute {
    const val ROUTE = "settings/tracking"
}

private fun apiKeyPageUrl(providerId: String): String =
    if (providerId == Ship24Provider.PROVIDER_ID) Ship24Provider.API_KEY_PAGE_URL else SeventeenTrackProvider.API_KEY_PAGE_URL

@Composable
fun TrackingSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val storedApiKey by viewModel.storedApiKey.collectAsStateWithLifecycle()
    val selectedTrackingProviderId by viewModel.selectedTrackingProviderId.collectAsStateWithLifecycle()
    val emailCoverageThresholdDays by viewModel.emailCoverageThresholdDays.collectAsStateWithLifecycle()
    val quotaState by viewModel.quotaState.collectAsStateWithLifecycle()
    var apiKeyInput by remember { mutableStateOf("") }
    var apiKeyVisible by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val isoDateFormat = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    // Shows the already-saved key (masked by PasswordVisualTransformation unless apiKeyVisible) until
    // the user starts typing a replacement, at which point that takes over.
    val apiKeyFieldValue = apiKeyInput.ifEmpty { storedApiKey.orEmpty() }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            }
            Text(
                text = stringResource(R.string.settings_tracking_provider_header),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SettingsSectionCard(title = stringResource(R.string.settings_tracking_provider_header)) {
                    SegmentedControl(
                        options = listOf(Ship24Provider.PROVIDER_ID, SeventeenTrackProvider.PROVIDER_ID),
                        selected = selectedTrackingProviderId,
                        labelFor = { if (it == Ship24Provider.PROVIDER_ID) "Ship24" else "17TRACK" },
                        onSelect = {
                            apiKeyInput = ""
                            apiKeyVisible = false
                            viewModel.setSelectedTrackingProviderId(it)
                        },
                    )
                    OutlinedTextField(
                        value = apiKeyFieldValue,
                        onValueChange = { apiKeyInput = it },
                        label = { Text(text = if (hasApiKey) stringResource(R.string.settings_api_key_set) else stringResource(R.string.settings_api_key_label)) },
                        singleLine = true,
                        visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                                Icon(
                                    if (apiKeyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (apiKeyVisible) {
                                        stringResource(R.string.settings_api_key_hide_cd)
                                    } else {
                                        stringResource(R.string.settings_api_key_show_cd)
                                    },
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                    TextButton(
                        onClick = { viewModel.setApiKey(apiKeyInput); apiKeyInput = ""; apiKeyVisible = false },
                        enabled = apiKeyInput.isNotBlank(),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(text = stringResource(R.string.settings_api_key_save))
                    }
                    TextButton(onClick = { uriHandler.openUri(apiKeyPageUrl(selectedTrackingProviderId)) }) {
                        Text(
                            text = stringResource(R.string.settings_api_key_get),
                            textDecoration = TextDecoration.Underline,
                        )
                    }
                }
            }

            item {
                SettingsSectionCard(title = stringResource(R.string.settings_quota_header)) {
                    if (quotaState.renewalPolicy == QuotaRenewalPolicy.ONE_TIME) {
                        Text(
                            text = stringResource(
                                R.string.settings_quota_usage_onetime,
                                quotaState.limit?.let { (it - quotaState.used).coerceAtLeast(0) }?.toString() ?: "∞",
                                quotaState.limit?.toString() ?: "∞",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.settings_quota_usage_monthly, quotaState.used, quotaState.limit?.toString() ?: "∞"),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        val renewalText = quotaState.nextRenewalEpochMillis?.let { DateFormat.getDateInstance().format(Date(it)) }
                        Text(
                            text = renewalText?.let { stringResource(R.string.settings_quota_renews, it) } ?: stringResource(R.string.settings_quota_renewal_not_set),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        var renewalDateInput by remember(selectedTrackingProviderId, quotaState.nextRenewalEpochMillis) {
                            mutableStateOf(quotaState.nextRenewalEpochMillis?.let { isoDateFormat.format(Date(it)) }.orEmpty())
                        }
                        OutlinedTextField(
                            value = renewalDateInput,
                            onValueChange = { renewalDateInput = it },
                            label = { Text(text = stringResource(R.string.settings_quota_renewal_date_label)) },
                            placeholder = { Text(text = "2027-01-14") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        )
                        TextButton(
                            onClick = {
                                val parsed = runCatching { isoDateFormat.parse(renewalDateInput) }.getOrNull()
                                if (parsed != null) viewModel.setQuotaNextRenewalDate(parsed.time)
                            },
                            modifier = Modifier.padding(top = 2.dp),
                        ) {
                            Text(text = stringResource(R.string.settings_quota_renewal_date_save))
                        }
                    }
                    var quotaUsedInput by remember(selectedTrackingProviderId, quotaState.used) { mutableStateOf(quotaState.used.toString()) }
                    var quotaLimitInput by remember(selectedTrackingProviderId, quotaState.limit) { mutableStateOf(quotaState.limit?.toString().orEmpty()) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                        OutlinedTextField(
                            value = quotaUsedInput,
                            onValueChange = { quotaUsedInput = it.filter(Char::isDigit) },
                            label = { Text(text = stringResource(R.string.settings_quota_used_label)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = quotaLimitInput,
                            onValueChange = { quotaLimitInput = it.filter(Char::isDigit) },
                            label = { Text(text = stringResource(R.string.settings_quota_limit_label)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TextButton(
                        onClick = {
                            quotaUsedInput.toIntOrNull()?.let { viewModel.setQuotaUsed(it) }
                            viewModel.setQuotaLimit(quotaLimitInput.toIntOrNull())
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(text = stringResource(R.string.settings_quota_limit_save))
                    }
                    Text(
                        text = stringResource(R.string.settings_email_coverage_threshold_header),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_email_coverage_threshold_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    SegmentedControl(
                        options = listOf(3, 5, 7, 14),
                        selected = emailCoverageThresholdDays,
                        labelFor = { stringResource(R.string.settings_email_coverage_threshold_days, it) },
                        onSelect = viewModel::setEmailCoverageThresholdDays,
                    )
                }
            }
        }
    }
}
