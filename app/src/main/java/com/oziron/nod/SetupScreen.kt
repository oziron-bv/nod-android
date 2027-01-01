package com.oziron.nod

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun SetupScreen(
    savedServer: String?,
    connecting: Boolean,
    onConnect: (String, String) -> Unit,
    onReconnect: () -> Unit
) {
    var origin by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    val originLabel = stringResource(R.string.server_address)
    val keyLabel = stringResource(R.string.access_key)
    val connectLabel = stringResource(R.string.connect)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.setup_intro),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        if (savedServer != null) {
            OutlinedButton(
                onClick = onReconnect,
                enabled = !connecting,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (connecting) {
                        stringResource(R.string.connecting)
                    } else {
                        stringResource(R.string.reconnect, savedServer.removePrefix("https://"))
                    }
                )
            }
            Spacer(Modifier.height(24.dp))
        }
        OutlinedTextField(
            value = origin,
            onValueChange = { origin = it },
            label = { Text(originLabel) },
            placeholder = { Text("https://my-server.example.ts.net:8443") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = originLabel }
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text(keyLabel) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = keyLabel }
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { onConnect(withScheme(origin), key.trim()) },
            enabled = !connecting,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = connectLabel }
        ) {
            Text(if (connecting) stringResource(R.string.connecting) else connectLabel)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.key_warning),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.unofficial),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center
        )
    }
}

/** People often leave out "https://"; an explicit "http://" is still refused. */
internal fun withScheme(input: String): String {
    val text = input.trim()
    return if (text.isEmpty() || text.contains("://")) text else "https://$text"
}
