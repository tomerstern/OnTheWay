package com.tomer.ontheway.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

/** The same address is registered for the app in Google Cloud - changing it here means changing it there too. */
const val PRIVACY_POLICY_URL = "https://tomerstern.github.io/ontheway/privacy.html"

/** What is read from Gmail and what leaves the phone. Google requires it next to every button that asks for Gmail access. */
@Composable
fun GmailDataNotice(modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.gmail_data_notice),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.privacy_policy),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable(role = Role.Button) { uriHandler.openUri(PRIVACY_POLICY_URL) }.padding(vertical = 8.dp),
        )
    }
}
