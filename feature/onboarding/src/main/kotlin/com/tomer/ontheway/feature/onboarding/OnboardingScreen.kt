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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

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

    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        viewModel.onConsentResult(result.data)
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.onNotificationPermissionAsked()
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
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (val state = uiState) {
                is OnboardingUiState.NeedsApiKey -> {
                    var apiKeyInput by remember { mutableStateOf("") }
                    Text(text = stringResource(R.string.onboarding_signed_in_as, state.email))
                    Text(text = stringResource(R.string.onboarding_api_key_title), modifier = Modifier.padding(top = 16.dp))
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text(text = stringResource(R.string.onboarding_api_key_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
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
                }
                else -> {
                    Text(text = stringResource(R.string.onboarding_welcome))
                    Button(onClick = { viewModel.signIn(context) }, modifier = Modifier.padding(top = 16.dp)) {
                        Text(text = stringResource(R.string.onboarding_sign_in))
                    }
                }
            }
        }
    }
}
