package com.mangatranslate.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mangatranslate.app.R
import com.mangatranslate.app.data.KeyVault
import com.mangatranslate.app.data.SessionStore
import com.mangatranslate.app.data.SettingsStore
import com.mangatranslate.app.image.ImageLoader
import com.mangatranslate.app.image.ImageSaver
import com.mangatranslate.app.model.FailReason
import com.mangatranslate.app.model.SourceLang
import com.mangatranslate.app.ocr.MlKitOcrEngine
import com.mangatranslate.app.ocr.RoutingOcrEngine
import com.mangatranslate.app.ocr.paddle.PaddleOcrEngine
import com.mangatranslate.app.pipeline.BatchRunner
import com.mangatranslate.app.pipeline.BatchState
import com.mangatranslate.app.pipeline.PagePipeline
import com.mangatranslate.app.pipeline.PageResult
import com.mangatranslate.app.pipeline.PageResultLite
import com.mangatranslate.app.render.PageRenderer
import com.mangatranslate.app.text.NaturalOrder
import com.mangatranslate.app.translate.DeepLTranslator
import com.mangatranslate.app.translate.TranslateException
import com.mangatranslate.app.translate.Usage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class Screen { HOME, BATCH, SETTINGS }

sealed interface UsageState {
    data object None : UsageState
    data object Loading : UsageState
    data class Known(val usage: Usage) : UsageState
    data class Error(val reason: FailReason) : UsageState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val keyVault = KeyVault(app)
    private val settings = SettingsStore(app)
    private val sessionStore = SessionStore(File(app.filesDir, "sessions"))
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val loader = ImageLoader(app)
    private val saver = ImageSaver(app)
    private val mlKit = MlKitOcrEngine()
    // 영어와 중국어는 PP-OCR 로 읽는다. 영어는 그 인식기를 불러오지 못하면 ML Kit 으로 대신 읽는다. 일본어는 ML Kit.
    private val paddle = PaddleOcrEngine.fromAssets(app)
    private val ocr = RoutingOcrEngine(english = paddle, japanese = mlKit, chinese = paddle, englishFallback = mlKit)
    private val renderer = PageRenderer(
        ResourcesCompat.getFont(app, R.font.comic_ko) ?: android.graphics.Typeface.DEFAULT_BOLD,
    )

    private val runner = BatchRunner { source, lang, outDir, index ->
        val key = keyVault.load() ?: return@BatchRunner PageResultLite.Failed(FailReason.INVALID_KEY)
        val pipeline = PagePipeline(loader, ocr, DeepLTranslator(key, http), renderer, saver)
        when (val r = pipeline.run(Uri.parse(source), lang, outDir, index)) {
            is PageResult.Done -> PageResultLite.Done(r.output.toString())
            is PageResult.NoText -> PageResultLite.NoText(r.output.toString())
            is PageResult.Failed -> PageResultLite.Failed(r.reason, r.detail)
        }
    }

    val batch: StateFlow<BatchState?> = runner.state

    private val _screen = MutableStateFlow(Screen.HOME)
    val screen: StateFlow<Screen> = _screen

    private val _sessions = MutableStateFlow<List<BatchState>>(emptyList())
    val sessions: StateFlow<List<BatchState>> = _sessions

    private val _lang = MutableStateFlow(settings.lang)
    val lang: StateFlow<SourceLang> = _lang

    private val _sortByName = MutableStateFlow(settings.sortByName)
    val sortByName: StateFlow<Boolean> = _sortByName

    private val _hasKey = MutableStateFlow(false)
    val hasKey: StateFlow<Boolean> = _hasKey

    private val _usage = MutableStateFlow<UsageState>(UsageState.None)
    val usage: StateFlow<UsageState> = _usage

    /** 영어 인식기를 못 불러와 대체 인식기를 쓰는 중이면 그 원인. */
    private val _ocrNote = MutableStateFlow<String?>(null)
    val ocrNote: StateFlow<String?> = _ocrNote

    /** 홈 화면에 한 번 띄울 안내. */
    private val _notice = MutableStateFlow<Int?>(null)
    val notice: StateFlow<Int?> = _notice

    init {
        viewModelScope.launch {
            _hasKey.value = withContext(Dispatchers.IO) { keyVault.load() != null }
            _sessions.value = withContext(Dispatchers.IO) { sessionStore.list() }
        }
        // 진행 상태가 바뀔 때마다 기록해 두어, 앱이 꺼져도 끝난 장을 잃지 않는다.
        viewModelScope.launch {
            runner.state.collect { state ->
                _ocrNote.value = ocr.englishFailure
                if (state != null) {
                    withContext(Dispatchers.IO) { sessionStore.save(state) }
                    _sessions.value = listOf(state) + _sessions.value.filter { it.id != state.id }
                }
            }
        }
    }

    fun go(screen: Screen) {
        _screen.value = screen
        if (screen == Screen.SETTINGS) refreshUsage()
    }

    fun clearNotice() { _notice.value = null }

    fun setLang(lang: SourceLang) {
        settings.lang = lang
        _lang.value = lang
    }

    fun setSortByName(on: Boolean) {
        settings.sortByName = on
        _sortByName.value = on
    }

    fun pick(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (batch.value?.running == true) {
            _notice.value = R.string.home_busy
            return
        }
        val app = getApplication<Application>()
        viewModelScope.launch {
            // 저장된 키를 직접 확인한다(앱을 막 켠 직후에는 _hasKey 가 아직 채워지지 않았을 수 있다).
            if (withContext(Dispatchers.IO) { keyVault.load() } == null) {
                _notice.value = R.string.home_no_key
                go(Screen.SETTINGS)
                return@launch
            }
            val ordered = withContext(Dispatchers.IO) {
                // 앱을 다시 켠 뒤에도 원본을 보여 주고 다시 번역할 수 있도록 읽기 권한을 유지한다.
                uris.forEach { uri ->
                    runCatching {
                        app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
                if (_sortByName.value) sortByName(uris) else uris
            }
            val id = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            _screen.value = Screen.BATCH
            runner.start(id, ordered.map { it.toString() }, _lang.value)
        }
    }

    /** 이름을 모두 알아낼 수 있을 때만 이름순으로 바꾼다. 하나라도 모르면 고른 순서를 지킨다. */
    private fun sortByName(uris: List<Uri>): List<Uri> {
        val resolver = getApplication<Application>().contentResolver
        val named = uris.map { uri ->
            val name = runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: return uris
            name to uri
        }
        return named.sortedWith { a, b -> NaturalOrder.compare(a.first, b.first) }.map { it.second }
    }

    fun open(session: BatchState) {
        if (batch.value?.running == true && batch.value?.id != session.id) {
            _notice.value = R.string.home_busy
            return
        }
        if (batch.value?.id != session.id) runner.load(session)
        _screen.value = Screen.BATCH
    }

    fun delete(session: BatchState) {
        if (batch.value?.id == session.id && batch.value?.running == true) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { sessionStore.delete(session.id) }
            _sessions.value = _sessions.value.filter { it.id != session.id }
        }
    }

    fun cancel() = runner.cancel()

    fun retry(index: Int) {
        viewModelScope.launch { runner.retry(index) }
    }

    fun resume() {
        viewModelScope.launch { runner.resume() }
    }

    fun savedKey(): String = keyVault.load().orEmpty()

    fun saveKey(key: String) {
        viewModelScope.launch {
            _hasKey.value = withContext(Dispatchers.IO) {
                keyVault.save(key)
                keyVault.load() != null
            }
            refreshUsage()
        }
    }

    fun refreshUsage() {
        viewModelScope.launch {
            val key = withContext(Dispatchers.IO) { keyVault.load() }
            if (key == null) {
                _usage.value = UsageState.None
                return@launch
            }
            _usage.value = UsageState.Loading
            _usage.value = try {
                UsageState.Known(DeepLTranslator(key, http).usage())
            } catch (e: TranslateException) {
                UsageState.Error(
                    when (e) {
                        is TranslateException.InvalidKey -> FailReason.INVALID_KEY
                        is TranslateException.QuotaExceeded -> FailReason.QUOTA
                        is TranslateException.Network -> FailReason.NETWORK
                        is TranslateException.BadResponse -> FailReason.BAD_RESPONSE
                    },
                )
            }
        }
    }
}
