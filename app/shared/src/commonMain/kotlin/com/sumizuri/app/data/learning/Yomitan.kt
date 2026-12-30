package com.sumizuri.app.data.learning

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.openZip

private val bank = Regex("""(term|kanji|term_meta|kanji_meta)_bank_[0-9]+\.json""")
internal data class Entry(
    val term: String,
    val reading: String,
    val kind: String,
    val body: String,
    val formatting: String = "",
    val tags: String = "",
)

internal class Yomitan(path: Path) {
    private val zip = FileSystem.SYSTEM.openZip(path)
    private val root = "/".toPath()
    private val index = zip.read(root / "index.json") {
        require(!request(1024 * 1024))
        Json.parseToJsonElement(readUtf8()).jsonObject
    }
    val title = index["title"].value.trim()
    val attribution = index["attribution"].value.take(4096)
    val revision = index["revision"].value
    init {
        require(title.isNotEmpty() && title.length <= 256)
        require((index["format"] ?: index["version"]).value == "3")
    }

    suspend fun read(progress: (Int) -> Unit, image: (String, ByteArray) -> Unit, write: (Entry) -> Unit) {
        var remaining = 2_000_000_000L
        val context = currentCoroutineContext()
        val files = zip.list(root).filter { bank.matches(it.name) }
        val images = mutableSetOf<String>()
        for ((index, file) in files.withIndex()) {
            progress(index * 100 / files.size)
            val type = bank.matchEntire(file.name)?.groupValues?.get(1) ?: continue
            context.ensureActive()
            val bytes = zip.metadata(file).size ?: error("Missing bank size")
            require(bytes in 1..16_777_216L && bytes <= remaining)
            remaining -= bytes
            val rows = zip.read(file) {
                require(!request(bytes + 1))
                Json.parseToJsonElement(readUtf8()).jsonArray
            }
            for (row in rows) {
                context.ensureActive()
                val fields = row.jsonArray
                val term = fields[0].value
                require(term.isNotBlank())
                val reading = fields[1].value
                when (type) {
                    "term" -> {
                        val glossary = Glossary(fields[5].jsonArray)
                        if (glossary.body.isNotBlank()) {
                            val tags = listOf(
                                fields[2].value,
                                fields[3].value,
                            ).filter { it.isNotBlank() }.joinToString(" ")
                            write(Entry(term, reading, type, glossary.body, glossary.formatting, tags))
                            for (name in glossary.images) {
                                if (!images.add(name) || name.startsWith("/") || ".." in name.split('/')) continue
                                val local = root / name
                                val size = zip.metadataOrNull(local)?.size ?: continue
                                if (size !in 1..4_194_304L || size > remaining) continue
                                remaining -= size
                                image(
                                    name,
                                    zip.read(local) {
                                        require(!request(size + 1))
                                        readByteArray()
                                    },
                                )
                            }
                        }
                    }

                    "kanji" -> write(
                        Entry(
                            term,
                            "$reading ${fields[2].value}".trim(),
                            type,
                            fields[4]
                                .jsonArray
                                .joinToString(
                                    ", ",
                                ) {
                                    it.value
                                },
                        ),
                    )

                    else -> {
                        val data = fields[2]
                        val meta = data as? JsonObject
                        val kana = meta?.get("reading").value
                        when (reading) {
                            "freq" -> {
                                val freq = meta?.get("frequency") ?: data
                                val obj = freq as? JsonObject
                                val number = (obj?.get("displayValue") ?: obj?.get("value") ?: freq).value
                                if (number.isNotEmpty()) write(Entry(term, kana, reading, number))
                            }

                            "pitch" -> {
                                val pitches = meta?.get("pitches")?.jsonArray ?: continue
                                for (pitch in pitches) {
                                    write(
                                        Entry(term, kana, reading, pitch.jsonObject["position"].value),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
