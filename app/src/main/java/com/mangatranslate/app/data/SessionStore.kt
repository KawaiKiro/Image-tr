package com.mangatranslate.app.data

import com.mangatranslate.app.pipeline.BatchState
import com.mangatranslate.app.pipeline.Status
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** 번역 묶음의 기록을 묶음마다 JSON 파일 하나로 보관한다. */
class SessionStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun save(s: BatchState) {
        dir.mkdirs()
        val target = File(dir, "${s.id}.json")
        val tmp = File(dir, "${s.id}.json.tmp")
        tmp.writeText(json.encodeToString(s))
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText())
            tmp.delete()
        }
    }

    /** 최신순. 읽을 수 없는 파일은 건너뛴다. 처리 도중 끊긴 묶음은 멈춘 상태로 돌려준다. */
    fun list(): List<BatchState> =
        (dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: emptyArray())
            .mapNotNull { file -> runCatching { json.decodeFromString<BatchState>(file.readText()) }.getOrNull() }
            .map { s ->
                s.copy(
                    running = false,
                    pages = s.pages.map { if (it.status == Status.WORKING) it.copy(status = Status.WAITING) else it },
                )
            }
            .sortedByDescending { it.id }

    fun delete(id: String) {
        File(dir, "$id.json").delete()
    }
}
