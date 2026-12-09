package com.mangatranslate.app.pipeline

import com.mangatranslate.app.model.FailReason
import com.mangatranslate.app.model.SourceLang
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BatchRunnerTest {
    private data class Call(val source: String, val lang: SourceLang, val outDir: String, val index: Int)

    private val calls = mutableListOf<Call>()
    private val sources = listOf("a", "b", "c")

    private fun runner(answer: suspend (Call) -> PageResultLite) = BatchRunner { source, lang, outDir, index ->
        val call = Call(source, lang, outDir, index)
        calls += call
        answer(call)
    }

    private fun statuses(r: BatchRunner) = r.state.value!!.pages.map { it.status }

    @Test fun `all pages are processed in order into the batch folder`() = runTest {
        val r = runner { PageResultLite.Done("out-${it.index}") }

        r.start("20261209_230000", sources, SourceLang.JA)

        assertEquals(listOf(Status.DONE, Status.DONE, Status.DONE), statuses(r))
        assertEquals(listOf("out-0", "out-1", "out-2"), r.state.value!!.pages.map { it.output })
        assertEquals(
            sources.mapIndexed { i, s -> Call(s, SourceLang.JA, "20261209_230000", i) },
            calls,
        )
        assertFalse(r.state.value!!.running)
        assertNull(r.state.value!!.stoppedBy)
    }

    @Test fun `a page without text is marked and keeps its copied output`() = runTest {
        val r = runner { if (it.index == 1) PageResultLite.NoText("copy") else PageResultLite.Done("out") }
        r.start("id", sources, SourceLang.EN)
        assertEquals(listOf(Status.DONE, Status.NO_TEXT, Status.DONE), statuses(r))
        assertEquals("copy", r.state.value!!.pages[1].output)
    }

    @Test fun `a page that fails on its own does not stop the others`() = runTest {
        for (reason in listOf(FailReason.NETWORK, FailReason.UNREADABLE, FailReason.BAD_RESPONSE)) {
            val r = runner { if (it.index == 1) PageResultLite.Failed(reason) else PageResultLite.Done("out") }
            r.start("id", sources, SourceLang.EN)
            assertEquals(listOf(Status.DONE, Status.FAILED, Status.DONE), statuses(r))
            assertEquals(reason, r.state.value!!.pages[1].reason)
            assertNull(r.state.value!!.stoppedBy)
        }
    }

    @Test fun `running out of quota or a bad key stops the batch and keeps finished pages`() = runTest {
        for (reason in listOf(FailReason.QUOTA, FailReason.INVALID_KEY)) {
            calls.clear()
            val r = runner { if (it.index == 1) PageResultLite.Failed(reason) else PageResultLite.Done("out") }
            r.start("id", sources, SourceLang.EN)
            assertEquals(listOf(Status.DONE, Status.FAILED, Status.WAITING), statuses(r))
            assertEquals(reason, r.state.value!!.stoppedBy)
            assertEquals(listOf(0, 1), calls.map { it.index })
            assertFalse(r.state.value!!.running)
        }
    }

    @Test fun `the page in flight shows as working and cancel returns it to waiting`() = runTest {
        val r = runner { if (it.index == 1) awaitCancellation() else PageResultLite.Done("out") }
        val job = launch { r.start("id", sources, SourceLang.EN) }
        advanceUntilIdle()
        assertEquals(listOf(Status.DONE, Status.WORKING, Status.WAITING), statuses(r))
        assertTrue(r.state.value!!.running)

        r.cancel()
        job.join()

        assertEquals(listOf(Status.DONE, Status.WAITING, Status.WAITING), statuses(r))
        assertEquals("out", r.state.value!!.pages[0].output)
        assertFalse(r.state.value!!.running)
    }

    @Test fun `retry runs only that page again`() = runTest {
        var failing = true
        val r = runner { if (it.index == 1 && failing) PageResultLite.Failed(FailReason.NETWORK) else PageResultLite.Done("out-${it.index}") }
        r.start("id", sources, SourceLang.EN)
        calls.clear()
        failing = false

        r.retry(1)

        assertEquals(listOf(1), calls.map { it.index })
        assertEquals(listOf(Status.DONE, Status.DONE, Status.DONE), statuses(r))
        assertNull(r.state.value!!.pages[1].reason)
        assertEquals("out-1", r.state.value!!.pages[1].output)
        assertFalse(r.state.value!!.running)
    }

    @Test fun `a failed page keeps the technical detail and loses it once it succeeds`() = runTest {
        var failing = true
        val r = runner {
            if (it.index == 1 && failing) PageResultLite.Failed(FailReason.SAVE, "IOException: disk full")
            else PageResultLite.Done("out")
        }
        r.start("id", sources, SourceLang.EN)
        assertEquals("IOException: disk full", r.state.value!!.pages[1].detail)

        failing = false
        r.retry(1)

        assertNull(r.state.value!!.pages[1].detail)
        assertEquals(Status.DONE, r.state.value!!.pages[1].status)
    }

    @Test fun `resume continues with the page that stopped the batch and the ones after it`() = runTest {
        var quotaLeft = false
        val r = runner { if (it.index >= 1 && !quotaLeft) PageResultLite.Failed(FailReason.QUOTA) else PageResultLite.Done("out") }
        r.start("id", sources, SourceLang.EN)
        calls.clear()
        quotaLeft = true

        r.resume()

        assertEquals(listOf(1, 2), calls.map { it.index })
        assertEquals(listOf(Status.DONE, Status.DONE, Status.DONE), statuses(r))
        assertNull(r.state.value!!.stoppedBy)
    }

    @Test fun `a saved batch can be loaded and retried`() = runTest {
        val r = runner { PageResultLite.Done("again") }
        r.load(
            BatchState(
                "old", SourceLang.JA,
                listOf(PageState("a", Status.DONE, "x"), PageState("b", Status.FAILED, reason = FailReason.NETWORK)),
            ),
        )
        r.retry(1)
        assertEquals(listOf(Call("b", SourceLang.JA, "old", 1)), calls)
        assertEquals(listOf(Status.DONE, Status.DONE), statuses(r))
    }
}
