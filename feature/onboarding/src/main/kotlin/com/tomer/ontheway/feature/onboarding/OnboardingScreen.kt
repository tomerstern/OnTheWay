package com.tomer.ontheway.feature.onboarding

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tomer.ontheway.core.data.locale.AppLanguage
import com.tomer.ontheway.core.data.tracking.ship24.Ship24Provider
import com.tomer.ontheway.core.ui.GmailDataNotice
import com.tomer.ontheway.core.ui.pkg.progressEmptyColor
import com.tomer.ontheway.core.ui.theme.LocalAppDarkTheme
import com.tomer.ontheway.core.ui.theme.PillShape
import com.tomer.ontheway.core.ui.R as CoreUiR

object OnboardingRoute {
    const val ROUTE = "onboarding"
}

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.onResumed()
        onPauseOrDispose { }
    }
    BackHandler(enabled = uiState.step != OnboardingStep.entries.first(), onBack = viewModel::back)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // The app's own Scaffold already left room for the system bars.
            .consumeWindowInsets(WindowInsets.systemBars)
            .imePadding(),
    ) {
        val language by viewModel.language.collectAsStateWithLifecycle()
        val activity = LocalActivity.current
        StepHeader(
            step = uiState.step,
            language = language,
            onLanguageChange = {
                viewModel.setLanguage(it)
                activity?.recreate()
            },
            onBack = viewModel::back,
        )
        AnimatedContent(
            targetState = uiState.step,
            transitionSpec = {
                val direction = if (targetState > initialState) SlideDirection.Start else SlideDirection.End
                (slideIntoContainer(direction) + fadeIn()) togetherWith (slideOutOfContainer(direction) + fadeOut())
            },
            modifier = Modifier.weight(1f),
            label = "onboarding-step",
        ) { step ->
            when (step) {
                OnboardingStep.SMS -> SmsStep(uiState, viewModel)
                OnboardingStep.GMAIL -> GmailStep(uiState, viewModel)
                OnboardingStep.BACKGROUND -> BackgroundStep(onContinue = viewModel::next)
                OnboardingStep.API_KEY -> ApiKeyStep(onFinish = { viewModel.finish(it, onFinished) })
            }
        }
    }
}

/** Logo, "step 2 of 4" and the same kind of segmented bar the package cards use. */
@Composable
private fun StepHeader(step: OnboardingStep, language: AppLanguage, onLanguageChange: (AppLanguage) -> Unit, onBack: () -> Unit) {
    val total = OnboardingStep.entries.size
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Box(modifier = Modifier.fillMaxWidth().height(56.dp)) {
            if (step.ordinal > 0) {
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.onboarding_back))
                }
            } else {
                LanguageMenu(language, onLanguageChange, modifier = Modifier.align(Alignment.CenterStart))
            }
            Image(
                painter = painterResource(CoreUiR.drawable.ic_on_the_way_logo_full),
                contentDescription = null,
                modifier = Modifier.height(56.dp).align(Alignment.Center),
            )
            Text(
                text = stringResource(R.string.onboarding_step, step.ordinal + 1, total),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
        Row(modifier = Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val emptyColor = progressEmptyColor(LocalAppDarkTheme.current)
            repeat(total) { index ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(PillShape)
                        .background(if (index <= step.ordinal) MaterialTheme.colorScheme.primary else emptyColor),
                )
            }
        }
    }
}

@Composable
private fun LanguageMenu(selected: AppLanguage, onSelect: (AppLanguage) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    var menuOnScreen by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<AppLanguage?>(null) }
    val currentOnSelect by rememberUpdatedState(onSelect)

    // Recreating the Activity holds the last frame on screen for a moment, so the menu has to be gone from it first.
    LaunchedEffect(chosen, menuOnScreen) {
        val language = chosen
        if (language != null && !menuOnScreen) {
            repeat(2) { withFrameNanos { } }
            chosen = null
            currentOnSelect(language)
        }
    }
    Box(modifier = modifier) {
        TextButton(onClick = { open = true }) {
            Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(18.dp))
            // The language on screen now, which is what "follow system" came out as.
            Text(text = stringResource(R.string.onboarding_current_language), modifier = Modifier.padding(start = 6.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DisposableEffect(Unit) {
                menuOnScreen = true
                onDispose { menuOnScreen = false }
            }
            listOf(
                AppLanguage.SYSTEM to R.string.onboarding_language_system,
                AppLanguage.HEBREW to R.string.onboarding_language_hebrew,
                AppLanguage.ENGLISH to R.string.onboarding_language_english,
            ).forEach { (language, label) ->
                DropdownMenuItem(
                    text = { Text(text = stringResource(label)) },
                    trailingIcon = if (language == selected) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        if (language != selected) chosen = language
                    },
                )
            }
        }
    }
}

@Composable
private fun SmsStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
        viewModel::onSmsPermissionResult,
    )
    StepPage(
        icon = Icons.Filled.Sms,
        title = stringResource(R.string.onboarding_sms_title),
        body = stringResource(R.string.onboarding_sms_body),
        actions = {
            if (state.smsEnabled) {
                PrimaryButton(stringResource(R.string.onboarding_continue), onClick = viewModel::next)
            } else {
                PrimaryButton(stringResource(R.string.onboarding_enable_sms)) { permissionLauncher.launch(Manifest.permission.READ_SMS) }
                SkipButton(stringResource(R.string.onboarding_skip_sms), onClick = viewModel::next)
            }
        },
    ) {
        PointRow(Icons.Filled.Sync, stringResource(R.string.onboarding_sms_point_updates))
        PointRow(Icons.Filled.Place, stringResource(R.string.onboarding_sms_point_pickup))
        PointRow(Icons.Filled.Lock, stringResource(R.string.onboarding_sms_point_private))
        if (state.smsEnabled) DoneRow(stringResource(R.string.onboarding_sms_enabled))
        if (state.smsRefused) {
            ErrorText(stringResource(R.string.onboarding_sms_refused))
            OutlinedButton(onClick = { openAppSettings(context) }, shape = PillShape) {
                Text(text = stringResource(R.string.onboarding_open_settings))
            }
        }
    }
}

@Composable
private fun GmailStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    val activity = LocalActivity.current
    val consentIntent by viewModel.consentIntent.collectAsStateWithLifecycle()
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        viewModel.onConsentResult(result.data)
    }
    LaunchedEffect(consentIntent) {
        consentIntent?.let {
            viewModel.onConsentLaunched()
            consentLauncher.launch(IntentSenderRequest.Builder(it.intentSender).build())
        }
    }
    StepPage(
        icon = Icons.Filled.Mail,
        title = stringResource(R.string.onboarding_gmail_title),
        body = stringResource(R.string.onboarding_gmail_body),
        actions = {
            if (state.gmailEmail != null) {
                PrimaryButton(stringResource(R.string.onboarding_continue), onClick = viewModel::next)
            } else {
                PrimaryButton(stringResource(R.string.onboarding_sign_in), loading = state.gmailConnecting) { activity?.let(viewModel::signIn) }
                SkipButton(stringResource(R.string.onboarding_skip_gmail), enabled = !state.gmailConnecting, onClick = viewModel::continueWithoutGmail)
            }
        },
    ) {
        PointRow(Icons.Filled.Inventory2, stringResource(R.string.onboarding_gmail_point_find))
        PointRow(Icons.Filled.Lock, stringResource(R.string.onboarding_gmail_point_read_only))
        PointRow(Icons.Filled.AddCircleOutline, stringResource(R.string.onboarding_gmail_point_optional))
        GmailDataNotice()
        state.gmailEmail?.let { DoneRow(stringResource(R.string.onboarding_signed_in_as, it)) }
        if (state.gmailFailed) ErrorText(stringResource(R.string.onboarding_gmail_failed))
    }
}

@SuppressLint("BatteryLife") // Scans every 15 minutes are the app's core function (SPEC.md section 10).
@Composable
private fun BackgroundStep(onContinue: () -> Unit) {
    val context = LocalContext.current
    var notificationsAllowed by remember { mutableStateOf(notificationsAllowed(context)) }
    var notificationsRefused by remember { mutableStateOf(false) }
    var batteryAllowed by remember { mutableStateOf(batteryAllowed(context)) }
    // Both answers are given outside the app.
    LifecycleResumeEffect(Unit) {
        notificationsAllowed = notificationsAllowed(context)
        batteryAllowed = batteryAllowed(context)
        onPauseOrDispose { }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsAllowed = granted
        notificationsRefused = !granted
    }
    StepPage(
        icon = Icons.Filled.BatteryChargingFull,
        title = stringResource(R.string.onboarding_background_title),
        body = stringResource(R.string.onboarding_background_body),
        actions = { PrimaryButton(stringResource(R.string.onboarding_continue), onClick = onContinue) },
    ) {
        PermissionRow(
            icon = Icons.Filled.BatteryChargingFull,
            title = stringResource(R.string.onboarding_battery_title),
            description = stringResource(R.string.onboarding_battery_description),
            allowed = batteryAllowed,
            onAllow = {
                context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", context.packageName, null)))
            },
        )
        PermissionRow(
            icon = Icons.Filled.Notifications,
            title = stringResource(R.string.onboarding_notifications_title),
            description = stringResource(R.string.onboarding_notifications_description),
            allowed = notificationsAllowed,
            onAllow = {
                // Android stops showing its question after a refusal, and has none before Android 13.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsRefused) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                }
            },
        )
    }
}

@Composable
private fun ApiKeyStep(onFinish: (apiKey: String) -> Unit) {
    val uriHandler = LocalUriHandler.current
    // Not rememberSaveable: the key must not end up in the saved instance state.
    var apiKey by remember { mutableStateOf("") }
    StepPage(
        icon = Icons.Filled.Key,
        title = stringResource(R.string.onboarding_api_key_title),
        body = stringResource(R.string.onboarding_api_key_body),
        actions = {
            PrimaryButton(stringResource(R.string.onboarding_api_key_save), enabled = apiKey.isNotBlank()) { onFinish(apiKey) }
            SkipButton(stringResource(R.string.onboarding_api_key_skip)) { onFinish("") }
        },
    ) {
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text(text = stringResource(R.string.onboarding_api_key_label)) },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { uriHandler.openUri(Ship24Provider.API_KEY_PAGE_URL) }) {
            Text(text = stringResource(R.string.onboarding_api_key_get), textDecoration = TextDecoration.Underline)
        }
    }
}

/** One page: what it's about in a card that scrolls when it has to, and its buttons always in view below. */
@Composable
private fun StepPage(
    icon: ImageVector,
    title: String,
    body: String,
    actions: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        IconBox(icon, large = true)
                        Text(text = title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        content()
                    }
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = actions,
        )
    }
}

@Composable
private fun IconBox(icon: ImageVector, large: Boolean = false) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.primary,
        shape = if (large) MaterialTheme.shapes.large else MaterialTheme.shapes.small,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(if (large) 18.dp else 9.dp).size(if (large) 36.dp else 20.dp))
    }
}

@Composable
private fun PointRow(icon: ImageVector, text: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconBox(icon)
        Text(text = text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(start = 12.dp))
    }
}

@Composable
private fun PermissionRow(icon: ImageVector, title: String, description: String, allowed: Boolean, onAllow: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconBox(icon)
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(text = description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (allowed) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = stringResource(R.string.onboarding_allowed),
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(12.dp).size(24.dp),
            )
        } else {
            OutlinedButton(onClick = onAllow, shape = PillShape) { Text(text = stringResource(R.string.onboarding_allow)) }
        }
    }
}

@Composable
private fun DoneRow(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(text = text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun ErrorText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean = true, loading: Boolean = false, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled && !loading, shape = PillShape, modifier = Modifier.fillMaxWidth().height(50.dp)) {
        if (loading) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        } else {
            Text(text = text, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun SkipButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) { Text(text = text) }
}

private fun notificationsAllowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun batteryAllowed(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) != false

private fun openAppSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
}
