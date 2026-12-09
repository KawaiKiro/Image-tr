package com.mangatranslate.app.data

import com.mangatranslate.app.model.FailReason
import com.mangatranslate.app.model.SourceLang
import com.mangatranslate.app.pipeline.BatchState
import com.mangatranslate.app.pipeline.PageState
import com.mangatranslate.app.pipeline.Status
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SessionStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun batch(id: String) = BatchState(
        id, SourceLang.EN,
        listOf(
            PageState("content://a", Status.DONE, "content://out/a"),
            PageState("content://b", Status.FAILED, reason = FailReason.NETWORK),
        ),
        stoppedBy = null,
    )

    @Test fun `a saved batch comes back unchanged`() {
        val store = SessionStore(tmp.root)
        store.save(batch("20261209_230000"))
        assertEquals(listOf(batch("20261209_230000")), SessionStore(tmp.root).list())
    }

    @Test fun `batches are listed newest first`() {
        val store = SessionStore(tmp.root)
        store.save(batch("20261208_090000"))
        store.save(batch("20261209_230000"))
        store.save(batch("20261209_080000"))
        assertEquals(listOf("20261209_230000", "20261209_080000", "20261208_090000"), store.list().map { it.id })
    }

    @Test fun `saving again replaces the earlier copy`() {
        val store = SessionStore(tmp.root)
        store.save(batch("x"))
        store.save(batch("x").copy(stoppedBy = FailReason.QUOTA))
        assertEquals(listOf(FailReason.QUOTA), store.list().map { it.stoppedBy })
    }

    @Test fun `a broken file is skipped`() {
        val store = SessionStore(tmp.root)
        store.save(batch("good"))
        File(tmp.root, "bad.json").writeText("{not json")
        assertEquals(listOf("good"), store.list().map { it.id })
    }

    @Test fun `a batch interrupted mid-run is listed as stopped with the page waiting`() {
        val store = SessionStore(tmp.root)
        store.save(BatchState("x", SourceLang.EN, listOf(PageState("a", Status.WORKING)), running = true))
        val listed = store.list().single()
        assertEquals(false, listed.running)
        assertEquals(Status.WAITING, listed.pages.single().status)
    }

    @Test fun `delete removes the batch`() {
        val store = SessionStore(tmp.root)
        store.save(batch("x"))
        store.delete("x")
        assertEquals(emptyList<BatchState>(), store.list())
    }

    @Test fun `a missing folder lists nothing and is created on save`() {
        val dir = File(tmp.root, "nested/sessions")
        val store = SessionStore(dir)
        assertEquals(emptyList<BatchState>(), store.list())
        store.save(batch("x"))
        assertEquals(1, store.list().size)
    }
}
