package com.sumizuri.app.data.learning

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

// Within the enclosing bubble, in reading order.
@Serializable
internal data class LineFrame(val left: Float, val top: Float, val right: Float, val bottom: Float)

// Fractions of the displayed image, independent of device scale and zoom.
@Serializable
internal data class Bubble(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val text: String,
    val vertical: Boolean,
    val lineLengths: List<Int> = emptyList(),
    val frames: List<LineFrame> = emptyList(),
) {
    init {
        require(left in 0f..1f && right in 0f..1f && left < right)
        require(top in 0f..1f && bottom in 0f..1f && top < bottom)
        require(text.isNotBlank())
    }
}

internal fun recognitionKey(title: Long, chapter: Long, page: String): String =
    "v1|$title|$chapter|$page".encodeUtf8().sha256().hex()

private fun SQLiteConnection.ensureCache() {
    execSQL("CREATE TABLE IF NOT EXISTS recognition (page TEXT UNIQUE, blocks TEXT NOT NULL)")
}

internal suspend fun LearningStore.cachedPage(key: String): List<Bubble>? = access {
    ensureCache()
    prepare("SELECT blocks FROM recognition WHERE page=?").use {
        it.bindText(1, key)
        if (it.step()) runCatching { Json.decodeFromString<List<Bubble>>(it.getText(0)) }.getOrNull() else null
    }
}

internal suspend fun LearningStore.cachePages(pages: Map<String, List<Bubble>>) = access {
    ensureCache()
    prepare("INSERT OR REPLACE INTO recognition(page,blocks) VALUES (?,?)").use {
        for ((key, blocks) in pages) {
            it.bindText(1, key)
            it.bindText(2, Json.encodeToString(blocks))
            it.step()
            it.reset()
        }
    }
    execSQL(
        "DELETE FROM recognition WHERE rowid <= (SELECT rowid FROM recognition ORDER BY rowid DESC LIMIT 1 OFFSET 1000)",
    )
}

internal suspend fun LearningStore.clearRecognition() = access {
    ensureCache()
    execSQL("DELETE FROM recognition")
}

@Serializable
private data class Mokuro(val pages: List<Scan>)

@Serializable
private data class Scan(val img_width: Int, val img_height: Int, val blocks: List<Block>)

@Serializable
private data class Block(val box: List<Int>, val lines: List<String>, val vertical: Boolean = false)

private val mokuroJson = Json { ignoreUnknownKeys = true }

internal fun parseMokuro(body: String): List<List<Bubble>> {
    val pages = mokuroJson.decodeFromString<Mokuro>(body.removePrefix("\uFEFF")).pages
    require(pages.size in 1..10000)
    return pages.map { page ->
        require(page.img_width > 0 && page.img_height > 0)
        page.blocks.mapNotNull { block ->
            val text = block.lines.joinToString(if (block.vertical) "" else " ").trim()
            if (text.isEmpty()) return@mapNotNull null
            require(block.box.size == 4)
            val (l, t, r, b) = block.box
            Bubble(
                l.toFloat() / page.img_width,
                t.toFloat() / page.img_height,
                r.toFloat() / page.img_width,
                b.toFloat() / page.img_height,
                text,
                block.vertical,
                block.lines.map { it.length },
            )
        }
    }
}
