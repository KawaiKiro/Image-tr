package com.mangatranslate.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mangatranslate.app.R
import java.text.NumberFormat

@Composable
fun SettingsScreen(
    initialKey: String,
    usage: UsageState,
    ocrNote: String?,
    notice: String?,
    onSave: (String) -> Unit,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    padding: PaddingValues,
) {
    var key by rememberSaveable { mutableStateOf(initialKey) }
    var visible by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge)
        }
        if (notice != null) Text(notice, color = MaterialTheme.colorScheme.error)

        OutlinedTextField(
            value = key,
            onValueChange = { key = it; saved = false },
            label = { Text(stringResource(R.string.settings_key_label)) },
            singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onSave(key); saved = true }) { Text(stringResource(R.string.action_save)) }
            TextButton(onClick = { visible = !visible }) {
                Text(stringResource(if (visible) R.string.settings_key_hide else R.string.settings_key_show))
            }
            if (saved) Text(stringResource(R.string.settings_saved), color = MaterialTheme.colorScheme.primary)
        }
        Text(stringResource(R.string.settings_key_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Row(verticalAlignment = Alignment.CenterVertically) {
            val text = when (usage) {
                UsageState.None -> stringResource(R.string.settings_usage_none)
                UsageState.Loading -> stringResource(R.string.settings_usage_loading)
                is UsageState.Known -> {
                    val fmt = NumberFormat.getIntegerInstance()
                    stringResource(R.string.settings_usage, fmt.format(usage.usage.used), fmt.format(usage.usage.limit))
                }
                is UsageState.Error -> stringResource(usage.reason.message())
            }
            Text(text, modifier = Modifier.weight(1f))
            TextButton(onClick = onRefresh) { Text(stringResource(R.string.action_refresh)) }
        }

        if (ocrNote != null) {
            Text(
                stringResource(R.string.settings_ocr_fallback, ocrNote),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Text(stringResource(R.string.settings_limits_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        Text(stringResource(R.string.settings_limits), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
