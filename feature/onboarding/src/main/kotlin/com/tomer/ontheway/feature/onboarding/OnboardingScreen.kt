package com.tomer.ontheway.feature.onboarding

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tomer.ontheway.core.data.tracking.ship24.Ship24Provider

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
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        viewModel.onConsentResult(result.data)
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.onNotificationPermissionAsked()
    }

    val smsPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.onSmsPermissionResult(granted)
    }

    LaunchedEffect(uiState) {
        val state = uiState
        if (state is OnboardingUiState.NeedsConsent) {
            consentLauncher.launch(IntentSenderRequest.Builder(state.pendingIntent.intentSender).build())
        }
        if (state is OnboardingUiState.NeedsNotificationPermission) {
            // "Asked" just means the system dialog was triggered once - on pre-33 there's no runtime
            // permission to request at all, so that step is a no-op and we advance immediately.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } else {
                viewModel.onNotificationPermissionAsked()
            }
        }
    }

    Scaffold(modifier = modifier) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (val state = uiState) {
                is OnboardingUiState.NeedsApiKey -> {
                    var apiKeyInput by remember { mutableStateOf("") }
                    if (state.email != null) {
                        Text(text = stringResource(R.string.onboarding_signed_in_as, state.email))
                        Text(text = stringResource(R.string.onboarding_with_gmail), modifier = Modifier.padding(top = 16.dp))
                    } else {
                        val smsScanEnabled by viewModel.smsScanEnabled.collectAsStateWithLifecycle()
                        Text(text = stringResource(R.string.onboarding_without_gmail))
                        OutlinedButton(
                            onClick = { smsPermissionLauncher.launch(android.Manifest.permission.READ_SMS) },
                            enabled = !smsScanEnabled,
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            Text(text = stringResource(if (smsScanEnabled) R.string.onboarding_sms_enabled else R.string.onboarding_enable_sms))
                        }
                    }
                    Text(text = stringResource(R.string.onboarding_api_key_title), modifier = Modifier.padding(top = 16.dp))
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text(text = stringResource(R.string.onboarding_api_key_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    TextButton(onClick = { uriHandler.openUri(Ship24Provider.API_KEY_PAGE_URL) }) {
                        Text(text = stringResource(R.string.onboarding_api_key_get), textDecoration = TextDecoration.Underline)
                    }
                    val powerManager = context.getSystemService(PowerManager::class.java)
                    if (powerManager?.isIgnoringBatteryOptimizations(context.packageName) == false) {
                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                                )
                            },
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            Text(text = stringResource(R.string.onboarding_request_battery))
                        }
                    }
                    Button(
                        onClick = { viewModel.saveApiKeyAndFinish(apiKeyInput, onFinished) },
                        enabled = apiKeyInput.isNotBlank(),
                        modifier = Modifier.padding(top = 16.dp),
                    ) {
                        Text(text = stringResource(R.string.onboarding_api_key_save))
                    }
                    TextButton(
                        onClick = { viewModel.saveApiKeyAndFinish("", onFinished) },
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(text = stringResource(R.string.onboarding_api_key_skip))
                    }
                }
                is OnboardingUiState.InProgress, is OnboardingUiState.NeedsNotificationPermission -> {
                    CircularProgressIndicator()
                }
                is OnboardingUiState.Error -> {
                    Text(text = state.message)
                    Button(onClick = { viewModel.signIn(context) }, modifier = Modifier.padding(top = 16.dp)) {
                        Text(text = stringResource(R.string.onboarding_sign_in))
                    }
                    TextButton(onClick = viewModel::continueWithoutGmail, modifier = Modifier.padding(top = 4.dp)) {
                        Text(text = stringResource(R.string.onboarding_skip_gmail))
                    }
                }
                else -> {
                    Text(text = stringResource(R.string.onboarding_welcome))
                    Text(text = stringResource(R.string.onboarding_gmail_explanation), modifier = Modifier.padding(top = 16.dp))
                    Button(onClick = { viewModel.signIn(context) }, modifier = Modifier.padding(top = 16.dp)) {
                        Text(text = stringResource(R.string.onboarding_sign_in))
                    }
                    TextButton(onClick = viewModel::continueWithoutGmail, modifier = Modifier.padding(top = 4.dp)) {
                        Text(text = stringResource(R.string.onboarding_skip_gmail))
                    }
                }
            }
        }
    }
}
