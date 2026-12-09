package com.mangatranslate.app.pipeline

import com.mangatranslate.app.model.FailReason
import com.mangatranslate.app.model.SourceLang
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** [PageResult] 에서 안드로이드 타입을 뺀 형태. */
sealed interface PageResultLite {
    data class Done(val output: String) : PageResultLite
    data class NoText(val output: String) : PageResultLite
    data class Failed(val reason: FailReason, val detail: String? = null) : PageResultLite
}

@Serializable
enum class Status { WAITING, WORKING, DONE, NO_TEXT, FAILED }

@Serializable
data class PageState(
    val source: String,
    val status: Status = Status.WAITING,
    val output: String? = null,
    val reason: FailReason? = null,
    /** 실패했을 때 원인을 짐작할 수 있는 짧은 기술적 설명. */
    val detail: String? = null,
)

@Serializable
data class BatchState(
    val id: String,
    val lang: SourceLang,
    val pages: List<PageState>,
    val running: Boolean = false,
    val stoppedBy: FailReason? = null,
)

/**
 * 고른 이미지들을 한 장씩 차례로 처리하고 진행 상태를 [state] 로 알린다.
 * 한도 소진이나 잘못된 키처럼 다음 장도 똑같이 실패할 이유면 거기서 멈춘다.
 */
class BatchRunner(
    private val runPage: suspend (source: String, lang: SourceLang, outDir: String, index: Int) -> PageResultLite,
) {
    private val _state = MutableStateFlow<BatchState?>(null)
    val state: StateFlow<BatchState?> = _state

    @Volatile private var job: Job? = null

    /** 저장해 둔 묶음을 다시 연다. 처리 중에는 무시한다. */
    fun load(saved: BatchState) {
        if (_state.value?.running == true) return
        _state.value = saved.copy(running = false)
    }

    /** 새 묶음을 처음부터 처리한다. 끝나거나 멈출 때까지 돌아오지 않는다. */
    suspend fun start(id: String, sources: List<String>, lang: SourceLang) {
        if (_state.value?.running == true) return
        _state.value = BatchState(id, lang, sources.map { PageState(it) })
        run(sources.indices.toList())
    }

    /** 한 장만 다시 처리한다. */
    suspend fun retry(index: Int) {
        val s = _state.value ?: return
        if (s.running || index !in s.pages.indices) return
        run(listOf(index))
    }

    /** 아직 끝나지 않은 장(대기·실패)을 이어서 처리한다. */
    suspend fun resume() {
        val s = _state.value ?: return
        if (s.running) return
        run(s.pages.indices.filter { s.pages[it].status != Status.DONE && s.pages[it].status != Status.NO_TEXT })
    }

    /** 처리 중인 장을 중단한다. 끝난 장은 그대로 둔다. */
    fun cancel() {
        job?.cancel()
    }

    private suspend fun run(indices: List<Int>) = coroutineScope {
        _state.update { it?.copy(running = true, stoppedBy = null) }
        val worker = launch {
            for (i in indices) {
                val s = _state.value ?: return@launch
                setPage(i) { it.copy(status = Status.WORKING, reason = null, detail = null) }
                when (val result = runPage(s.pages[i].source, s.lang, s.id, i)) {
                    is PageResultLite.Done -> setPage(i) { it.copy(status = Status.DONE, output = result.output) }
                    is PageResultLite.NoText -> setPage(i) { it.copy(status = Status.NO_TEXT, output = result.output) }
                    is PageResultLite.Failed -> {
                        setPage(i) {
                            it.copy(status = Status.FAILED, output = null, reason = result.reason, detail = result.detail)
                        }
                        if (result.reason in STOPPING) {
                            _state.update { it?.copy(stoppedBy = result.reason) }
                            return@launch
                        }
                    }
                }
            }
        }
        job = worker
        try {
            worker.join()
        } finally {
            job = null
            _state.update { s ->
                s?.copy(
                    running = false,
                    pages = s.pages.map { if (it.status == Status.WORKING) it.copy(status = Status.WAITING) else it },
                )
            }
        }
    }

    private fun setPage(index: Int, change: (PageState) -> PageState) {
        _state.update { s -> s?.copy(pages = s.pages.mapIndexed { i, p -> if (i == index) change(p) else p }) }
    }

    private companion object {
        val STOPPING = setOf(FailReason.QUOTA, FailReason.INVALID_KEY)
    }
}
