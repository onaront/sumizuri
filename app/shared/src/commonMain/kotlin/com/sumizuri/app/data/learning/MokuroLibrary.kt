package com.sumizuri.app.data.learning

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

internal data class VolumeInfo(val id: String, val name: String, val count: Int)

internal data class TextVolume(val info: VolumeInfo, val pages: List<List<Bubble>>) {
    fun range(first: Int, count: Int): List<List<Bubble>> {
        require(count > 0 && first in 1..(pages.size - count + 1))
        return pages.subList(first - 1, first - 1 + count)
    }
}

internal fun volumeOf(name: String, body: String): TextVolume {
    val pages = parseMokuro(body)
    return TextVolume(VolumeInfo(body.encodeUtf8().sha256().hex(), name.take(240), pages.size), pages)
}

// The volume owns the text. A chapter only refers to a range of its pages.
// Unlike generated recognition, mappings survive changes to signed image URLs.
private fun SQLiteConnection.libraryTables() {
    execSQL(
        "CREATE TABLE IF NOT EXISTS mokuro_volumes (title INTEGER, digest TEXT, name TEXT, total INTEGER, PRIMARY KEY(title,digest))",
    )
    execSQL(
        "CREATE TABLE IF NOT EXISTS mokuro_pages (digest TEXT, page INTEGER, blocks TEXT, PRIMARY KEY(digest,page))",
    )
    execSQL(
        "CREATE TABLE IF NOT EXISTS mokuro_ranges (title INTEGER, chapter INTEGER, digest TEXT, first INTEGER, total INTEGER, PRIMARY KEY(title,chapter))",
    )
}

internal suspend fun LearningStore.volumes(title: Long) = access {
    libraryTables()
    prepare("SELECT digest,name,total FROM mokuro_volumes WHERE title=? ORDER BY rowid DESC").use {
        it.bindLong(1, title)
        buildList {
            while (it.step()) add(VolumeInfo(it.getText(0), it.getText(1), it.getLong(2).toInt()))
        }
    }
}

internal suspend fun LearningStore.mapVolume(
    title: Long,
    chapter: Long,
    volume: VolumeInfo,
    first: Int,
    count: Int,
    source: TextVolume? = null,
) = access {
    libraryTables()
    require(count > 0 && first in 1..(volume.count - count + 1))
    if (source != null) {
        require(source.info == volume && source.pages.size == volume.count)
        prepare("INSERT OR IGNORE INTO mokuro_volumes VALUES(?,?,?,?)").use {
            it.bindLong(1, title)
            it.bindText(2, volume.id)
            it.bindText(3, volume.name)
            it.bindLong(4, volume.count.toLong())
            it.step()
        }
        prepare("INSERT OR IGNORE INTO mokuro_pages VALUES(?,?,?)").use {
            source.pages.forEachIndexed { index, page ->
                it.bindText(1, volume.id)
                it.bindLong(2, index + 1L)
                it.bindText(3, Json.encodeToString(page))
                it.step()
                it.reset()
            }
        }
    }
    prepare("SELECT total FROM mokuro_volumes WHERE title=? AND digest=?").use {
        it.bindLong(1, title)
        it.bindText(2, volume.id)
        require(it.step() && it.getLong(0) == volume.count.toLong())
    }
    prepare("INSERT OR REPLACE INTO mokuro_ranges VALUES(?,?,?,?,?)").use {
        it.bindLong(1, title)
        it.bindLong(2, chapter)
        it.bindText(3, volume.id)
        it.bindLong(4, first.toLong())
        it.bindLong(5, count.toLong())
        it.step()
    }
    Unit
}

internal data class MappedText(val name: String, val first: Int, val pages: List<List<Bubble>>)

internal suspend fun LearningStore.mappedText(title: Long, chapter: Long, count: Int): MappedText? = access {
    libraryTables()
    prepare(
        """SELECT v.name,r.first,p.blocks FROM mokuro_ranges r
           JOIN mokuro_volumes v ON v.title=r.title AND v.digest=r.digest
           JOIN mokuro_pages p ON p.digest=r.digest AND p.page>=r.first AND p.page<r.first+r.total
           WHERE r.title=? AND r.chapter=? AND r.total=? ORDER BY p.page""",
    ).use {
        it.bindLong(1, title)
        it.bindLong(2, chapter)
        it.bindLong(3, count.toLong())
        if (!it.step()) return@access null
        val name = it.getText(0)
        val first = it.getLong(1).toInt()
        val pages = mutableListOf<List<Bubble>>()
        do {
            pages.add(Json.decodeFromString<List<Bubble>>(it.getText(2)))
        } while (it.step())
        require(pages.size == count)
        MappedText(name, first, pages)
    }
}

internal suspend fun LearningStore.removeVolume(title: Long, volume: VolumeInfo) = access {
    libraryTables()
    for (table in listOf("mokuro_ranges", "mokuro_volumes")) {
        prepare("DELETE FROM $table WHERE title=? AND digest=?").use {
            it.bindLong(1, title)
            it.bindText(2, volume.id)
            it.step()
        }
    }
    execSQL("DELETE FROM mokuro_pages WHERE digest NOT IN (SELECT digest FROM mokuro_volumes)")
}
