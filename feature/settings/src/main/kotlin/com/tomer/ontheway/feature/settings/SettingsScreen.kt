package com.tomer.ontheway.feature.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tomer.ontheway.core.data.R as DataR
import com.tomer.ontheway.core.data.datastore.ThemeMode
import com.tomer.ontheway.core.data.locale.AppLanguage
import com.tomer.ontheway.core.data.notification.NotificationType
import com.tomer.ontheway.core.ui.GmailDataNotice
import com.tomer.ontheway.core.ui.theme.PillShape
import java.text.DateFormat
import java.util.Date

object SettingsRoute {
    const val ROUTE = "settings"
}

@Composable
fun SettingsScreen(
    onNavigateToNotificationSettings: () -> Unit,
    onNavigateToTrackingSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val signedInEmail by viewModel.signedInEmail.collectAsStateWithLifecycle()
    val refreshInterval by viewModel.refreshIntervalMinutes.collectAsStateWithLifecycle()
    val lastSyncAt by viewModel.lastSyncAtEpochMillis.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val autoArchiveAfterDeliveryDays by viewModel.autoArchiveAfterDeliveryDays.collectAsStateWithLifecycle()
    val isBackfillingEmailStatus by viewModel.isBackfillingEmailStatus.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SettingsSectionCard(title = stringResource(R.string.settings_appearance_header)) {
                    SegmentedControl(
                        options = listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM),
                        selected = themeMode,
                        labelFor = {
                            when (it) {
                                ThemeMode.LIGHT -> stringResource(R.string.settings_theme_light)
                                ThemeMode.DARK -> stringResource(R.string.settings_theme_dark)
                                ThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
                            }
                        },
                        onSelect = viewModel::setThemeMode,
                    )
                }
            }

            item {
                SettingsSectionCard(title = stringResource(R.string.settings_language_header)) {
                    SegmentedControl(
                        options = listOf(AppLanguage.HEBREW, AppLanguage.ENGLISH, AppLanguage.SYSTEM),
                        selected = language,
                        labelFor = {
                            when (it) {
                                AppLanguage.HEBREW -> stringResource(R.string.settings_language_hebrew)
                                AppLanguage.ENGLISH -> stringResource(R.string.settings_language_english)
                                AppLanguage.SYSTEM -> stringResource(R.string.settings_language_system)
                            }
                        },
                        onSelect = {
                            if (it != language) {
                                viewModel.setLanguage(it)
                                activity?.recreate()
                            }
                        },
                    )
                }
            }

            item {
                SettingsNavigationRow(
                    title = stringResource(R.string.settings_notifications_header),
                    onClick = onNavigateToNotificationSettings,
                )
            }

            item {
                SettingsSectionCard(title = stringResource(R.string.settings_refresh_interval_header)) {
                    SegmentedControl(
                        options = listOf(15, 30, 60),
                        selected = refreshInterval,
                        labelFor = { stringResource(R.string.settings_refresh_interval_minutes, it) },
                        onSelect = viewModel::setRefreshIntervalMinutes,
                    )
                    val lastSyncText = lastSyncAt?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: stringResource(R.string.settings_last_sync_never)
                    Text(
                        text = stringResource(R.string.settings_last_sync, lastSyncText),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    OutlinedButton(onClick = viewModel::scanNow, shape = PillShape, modifier = Modifier.padding(top = 8.dp)) {
                        Text(text = stringResource(R.string.settings_scan_now))
                    }
                }
            }

            item {
                SettingsSectionCard(title = stringResource(R.string.settings_auto_archive_header)) {
                    SegmentedControl(
                        options = listOf<Int?>(null, 0, 3, 7, 14, 30),
                        selected = autoArchiveAfterDeliveryDays,
                        labelFor = { days ->
                            when (days) {
                                null -> stringResource(R.string.settings_auto_archive_never)
                                0 -> stringResource(R.string.settings_auto_archive_immediately)
                                else -> stringResource(R.string.settings_auto_archive_days, days)
                            }
                        },
                        onSelect = viewModel::setAutoArchiveAfterDeliveryDays,
                    )
                }
            }

            item {
                SettingsNavigationRow(
                    title = stringResource(R.string.settings_tracking_provider_header),
                    onClick = onNavigateToTrackingSettings,
                )
            }

            item {
                SettingsSectionCard(title = stringResource(R.string.settings_account_header)) {
                    Text(text = signedInEmail ?: stringResource(R.string.settings_not_signed_in))
                    if (signedInEmail == null) {
                        GmailDataNotice(modifier = Modifier.padding(top = 10.dp))
                        ConnectGmailButton(viewModel)
                    } else {
                        OutlinedButton(onClick = viewModel::signOut, shape = PillShape, modifier = Modifier.padding(top = 10.dp)) {
                            Text(text = stringResource(R.string.settings_sign_out))
                        }
                    }
                }
            }

            if (signedInEmail != null) item {
                SettingsSectionCard(title = stringResource(R.string.settings_email_history_header)) {
                    Text(
                        text = stringResource(R.string.settings_email_history_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = viewModel::refreshHistoryFromEmails,
                        enabled = !isBackfillingEmailStatus,
                        shape = PillShape,
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Text(
                            text = if (isBackfillingEmailStatus) {
                                stringResource(R.string.settings_email_history_running)
                            } else {
                                stringResource(R.string.settings_email_history_refresh)
                            },
                        )
                    }
                }
            }

            item {
                val smsScanEnabled by viewModel.smsScanEnabled.collectAsStateWithLifecycle()
                SmsScanCard(
                    enabled = smsScanEnabled,
                    hasPermission = viewModel::hasSmsPermission,
                    onEnabledChange = viewModel::setSmsScanEnabled,
                )
            }
        }
    }
}

@Composable
private fun ConnectGmailButton(viewModel: SettingsViewModel) {
    val activity = LocalActivity.current
    val consentIntent by viewModel.gmailConsentIntent.collectAsStateWithLifecycle()
    val failed by viewModel.gmailConnectFailed.collectAsStateWithLifecycle()
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        viewModel.onGmailConsentResult(result.data)
    }
    LaunchedEffect(consentIntent) {
        consentIntent?.let {
            viewModel.onGmailConsentLaunched()
            consentLauncher.launch(IntentSenderRequest.Builder(it.intentSender).build())
        }
    }
    OutlinedButton(
        onClick = { activity?.let(viewModel::connectGmail) },
        shape = PillShape,
        modifier = Modifier.padding(top = 10.dp),
    ) {
        Text(text = stringResource(R.string.settings_connect_gmail))
    }
    if (failed) {
        Text(
            text = stringResource(R.string.settings_connect_gmail_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** Android's own permission question comes up when the switch is turned on, never before. */
@Composable
private fun SmsScanCard(enabled: Boolean, hasPermission: () -> Boolean, onEnabledChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var permitted by remember { mutableStateOf(hasPermission()) }
    var refused by remember { mutableStateOf(false) }
    // The permission can also be changed in Android's settings while the app is in the background.
    LifecycleResumeEffect(Unit) {
        permitted = hasPermission()
        onPauseOrDispose { }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permitted = granted
        refused = !granted
        if (granted) onEnabledChange(true)
    }
    val isOn = enabled && permitted
    SettingsSectionCard(
        title = stringResource(R.string.settings_sms_header),
        headerAction = {
            Switch(
                checked = isOn,
                onCheckedChange = { turnOn ->
                    when {
                        !turnOn -> onEnabledChange(false)
                        permitted -> onEnabledChange(true)
                        else -> permissionLauncher.launch(Manifest.permission.READ_SMS)
                    }
                },
            )
        },
    ) {
        Text(
            text = stringResource(R.string.settings_sms_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!permitted && (refused || enabled)) {
            Text(
                text = stringResource(R.string.settings_sms_permission_missing),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp),
            )
            TextButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }) {
                Text(text = stringResource(R.string.settings_sms_open_settings))
            }
        }
    }
}

@Composable
internal fun SettingsSectionCard(
    title: String,
    headerAction: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                headerAction?.invoke()
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingsNavigationRow(title: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun <T> SegmentedControl(options: List<T>, selected: T, labelFor: @Composable (T) -> String, onSelect: (T) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = PillShape) {
        // Scrollable: the auto-archive setting has six options with longer labels ("אחרי 14
        // ימים") that don't all fit on one screen width the way the other (3-4 short-label)
        // uses of this control do.
        Row(modifier = Modifier.padding(3.dp).horizontalScroll(rememberScrollState())) {
            options.forEach { option ->
                val isSelected = option == selected
                Surface(
                    // Theme-aware instead of a hardcoded BrandDark fill (same dark-on-dark
                    // contrast bug as the top bar's scan pill - BrandDark is nearly the same
                    // shade as this screen's own dark-theme surface).
                    color = if (isSelected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
                    contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    shape = PillShape,
                    onClick = { onSelect(option) },
                ) {
                    Text(
                        text = labelFor(option),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

internal fun NotificationType.labelRes(): Int = when (this) {
    NotificationType.NEW_PACKAGE -> DataR.string.channel_new_package_name
    NotificationType.NEW_SUGGESTION -> DataR.string.channel_new_suggestion_name
    NotificationType.IN_TRANSIT -> DataR.string.channel_in_transit_name
    NotificationType.ARRIVED_OR_CUSTOMS -> DataR.string.channel_arrived_or_customs_name
    NotificationType.OUT_FOR_DELIVERY -> DataR.string.channel_out_for_delivery_name
    NotificationType.READY_FOR_PICKUP -> DataR.string.channel_ready_for_pickup_name
    NotificationType.DELIVERED -> DataR.string.channel_delivered_name
    NotificationType.PROBLEM -> DataR.string.channel_problem_name
}
