package com.sumizuri.app.data.download

import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.storage.places.PlaceFiles
import com.sumizuri.app.data.text.nowMillis
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.Path

// How often the list of what is whole is written while a video is saved, so little is asked for again after the app was closed.
private const val WriteEveryMs = 3_000L

private val Format = Json { ignoreUnknownKeys = true }

// What is there of a video that is not whole yet: which video it is, the files that are whole with their size, and the full size of those that arrive in one piece.
@Serializable
private data class KeptVideo(
    val mark: String,
    val files: Map<String, Long> = emptyMap(),
    val totals: Map<String, Long> = emptyMap(),
)

// Remembers what is saved of a video in its folder, so one that was paused or cut goes on from there. The addresses of a video run out, but its parts stay the same, so they are told by their names.
internal class VideoKept(val folder: Path) {
    private val fs = PlaceFiles
    private var mark = ""
    private val files = HashMap<String, Long>()
    private val totals = HashMap<String, Long>()
    private var written = 0L

    private fun before(): KeptVideo? = runCatching {
        Format.decodeFromString(KeptVideo.serializer(), fs.read(folder / DownloadFiles.Kept) { readUtf8() })
    }.getOrNull()

    // Whether what is there from before is marked with these words at the start.
    fun wasOf(start: String): Boolean = before()?.mark?.startsWith(start) == true

    // Takes up what is there when it is of the same video, and clears the folder when it is not.
    fun start(video: String) {
        val before = before()
        mark = video
        files.clear()
        totals.clear()
        if (before?.mark == video) {
            files += before.files.filter { (name, size) -> fs.metadataOrNull(folder / name)?.size == size }
            totals += before.totals
        } else {
            for (file in fs.listOrNull(folder).orEmpty()) fs.deleteRecursively(file)
        }
        write()
    }

    fun sizeOf(name: String): Long? = files[name]

    fun totalOf(name: String): Long? = totals[name]

    fun add(name: String, size: Long) {
        files[name] = size
        if (nowMillis() - written > WriteEveryMs) write()
    }

    fun begin(name: String, total: Long) {
        totals[name] = total
        write()
    }

    fun write() {
        if (mark.isEmpty()) return
        written = nowMillis()
        quietly {
            val now = KeptVideo(mark, files.toMap(), totals.toMap())
            fs.write(folder / DownloadFiles.Kept) { writeUtf8(Format.encodeToString(KeptVideo.serializer(), now)) }
        }
    }
}
