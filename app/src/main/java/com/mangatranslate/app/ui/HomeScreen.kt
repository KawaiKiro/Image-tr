package com.mangatranslate.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mangatranslate.app.R
import com.mangatranslate.app.model.SourceLang
import com.mangatranslate.app.pipeline.BatchState
import com.mangatranslate.app.pipeline.Status

@Composable
fun HomeScreen(
    lang: SourceLang,
    sortByName: Boolean,
    sessions: List<BatchState>,
    notice: String?,
    onLang: (SourceLang) -> Unit,
    onSortByName: (Boolean) -> Unit,
    onPicked: (List<Uri>) -> Unit,
    onOpen: (BatchState) -> Unit,
    onDelete: (BatchState) -> Unit,
    onSettings: () -> Unit,
    padding: PaddingValues,
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { onPicked(it) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onSettings) { Text(stringResource(R.string.action_settings)) }
            }
        }
        item {
            Text(stringResource(R.string.home_lang_label), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceLang.entries.forEach { option ->
                    FilterChip(
                        selected = lang == option,
                        onClick = { onLang(option) },
                        label = { Text(stringResource(option.label())) },
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().clickable { onSortByName(!sortByName) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = sortByName, onCheckedChange = onSortByName)
                Text(stringResource(R.string.home_sort_by_name))
            }
        }
        item {
            Button(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(stringResource(R.string.home_pick), style = MaterialTheme.typography.titleMedium) }
            if (notice != null) {
                Text(notice, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.home_recent), style = MaterialTheme.typography.titleMedium)
            if (sessions.isEmpty()) {
                Text(
                    stringResource(R.string.home_recent_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        items(sessions, key = { it.id }) { session ->
            Card(Modifier.fillMaxWidth().clickable { onOpen(session) }) {
                Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(sessionTitle(session.id), style = MaterialTheme.typography.titleSmall)
                        val done = session.pages.count { it.status == Status.DONE || it.status == Status.NO_TEXT }
                        Text(
                            stringResource(R.string.session_summary, stringResource(session.lang.label()), session.pages.size, done),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (session.running) {
                            Text(stringResource(R.string.session_running), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (!session.running) {
                        TextButton(onClick = { onDelete(session) }) { Text(stringResource(R.string.action_delete)) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
