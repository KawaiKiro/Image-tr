package com.mangatranslate.app.ui

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { App(vm) } }
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
private fun App(vm: MainViewModel) {
    val screen by vm.screen.collectAsStateWithLifecycle()
    val batch by vm.batch.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val lang by vm.lang.collectAsStateWithLifecycle()
    val sortByName by vm.sortByName.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val ocrNote by vm.ocrNote.collectAsStateWithLifecycle()
    val noticeRes by vm.notice.collectAsStateWithLifecycle()
    val notice = noticeRes?.let { stringResource(it) }

    BackHandler(enabled = screen != Screen.HOME) {
        vm.clearNotice()
        vm.go(Screen.HOME)
    }

    Scaffold { padding ->
        val current = batch
        when {
            screen == Screen.SETTINGS -> SettingsScreen(
                initialKey = remember { vm.savedKey() },
                usage = usage,
                ocrNote = ocrNote,
                notice = notice,
                onSave = { vm.clearNotice(); vm.saveKey(it) },
                onRefresh = vm::refreshUsage,
                onBack = { vm.clearNotice(); vm.go(Screen.HOME) },
                padding = padding,
            )
            screen == Screen.BATCH && current != null && current.running ->
                ProgressScreen(current, onCancel = vm::cancel, padding = padding)
            screen == Screen.BATCH && current != null -> ResultScreen(
                batch = current,
                onBack = { vm.go(Screen.HOME) },
                onRetry = vm::retry,
                onResume = vm::resume,
                onSettings = { vm.go(Screen.SETTINGS) },
                padding = padding,
            )
            else -> HomeScreen(
                lang = lang,
                sortByName = sortByName,
                sessions = sessions,
                notice = notice,
                onLang = vm::setLang,
                onSortByName = vm::setSortByName,
                onPicked = { vm.clearNotice(); vm.pick(it) },
                onOpen = { vm.clearNotice(); vm.open(it) },
                onDelete = vm::delete,
                onSettings = { vm.clearNotice(); vm.go(Screen.SETTINGS) },
                padding = padding,
            )
        }
    }
}
