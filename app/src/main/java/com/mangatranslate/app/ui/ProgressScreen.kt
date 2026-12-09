package com.mangatranslate.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mangatranslate.app.R
import com.mangatranslate.app.pipeline.BatchState
import com.mangatranslate.app.pipeline.Status

@Composable
fun ProgressScreen(batch: BatchState, onCancel: () -> Unit, padding: PaddingValues) {
    // 번역은 앱이 켜져 있는 동안 진행되므로, 그동안 화면이 꺼지지 않게 한다.
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val total = batch.pages.size
    val finished = batch.pages.count { it.status != Status.WAITING && it.status != Status.WORKING }
    val current = (finished + 1).coerceAtMost(total)

    Column(
        modifier = Modifier.fillMaxSize().padding(padding).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.progress_title, current, total), style = MaterialTheme.typography.headlineSmall)
        LinearProgressIndicator(
            progress = { if (total == 0) 0f else finished.toFloat() / total },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(R.string.progress_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
    }
}
