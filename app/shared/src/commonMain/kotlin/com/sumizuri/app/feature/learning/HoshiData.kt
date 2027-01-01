package com.sumizuri.app.feature.learning

import com.sumizuri.app.data.learning.*
import com.sumizuri.app.shared.resources.Res
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okio.ByteString.Companion.toByteString
import kotlin.math.roundToInt

// Load only our bundled document. Dictionary data travels separately after the page is ready.
private val document = CoroutineScope(Dispatchers.Default).async(start = CoroutineStart.LAZY) {
    suspend fun asset(name: String) = Res.readBytes("files/hoshi/$name").decodeToString()
    asset("reader.html")
        .replace("/* HOSHI_CSS */", asset("vendor/popup.css"))
        .replace("/* HOSHI_SELECTION */", asset("vendor/selection.js"))
        .replace("/* HOSHI_JS */", asset("vendor/popup.js"))
}

internal suspend fun hoshiDocument() = document.await()

internal data class HoshiLabels(
    val copy: String,
    val save: String,
    val saved: String,
    val audio: String,
    val anki: String,
    val average: String = "",
    val renshuu: String = "",
)

internal suspend fun hoshiPayload(
    token: String,
    groups: List<List<Word>>,
    profile: LearningProfile,
    dark: Boolean,
    labels: HoshiLabels,
    image: suspend (Long, String) -> ByteArray?,
    scene: Boolean = false,
): String {
    val media = mutableMapOf<String, MutableMap<String, String>>()
    var remaining = 6 * 1024 * 1024
    val entries = groups.map { group ->
        val first = group.first()
        val glossaries = group.map { word ->
            val formatting = word.formatting.takeIf { it.isNotEmpty() }?.let { Json.decodeFromString<Formatting>(it) }
            for (path in formatting?.images.orEmpty()) {
                val files = media.getOrPut(word.source) { mutableMapOf() }
                if (path in files || remaining <= 0) continue
                val type = when (path.substringAfterLast('.').lowercase()) {
                    "jpeg", "jpg" -> "jpeg"
                    "webp", "gif", "png", "avif" -> path.substringAfterLast('.').lowercase()
                    else -> continue
                }
                val bytes = image(word.bookId, path) ?: continue
                if (bytes.size > remaining) continue
                remaining -= bytes.size
                files[path] = "data:image/$type;base64," + bytes.toByteString().base64()
            }
            buildJsonObject {
                put("dictionary", word.source)
                put("content", formatting?.content ?: JsonPrimitive(word.definition))
                put(
                    "definitionTags",
                    word.termTags
                        .split(' ')
                        .distinct()
                        .joinToString(" "),
                )
                put("termTags", "")
            }
        }
        buildJsonObject {
            put("expression", first.term)
            put("reading", first.reading.ifBlank { first.term })
            put("glossaries", JsonArray(glossaries))
            putJsonArray("rules") {}
            putJsonArray("frequencies") {
                val ranks = first.frequency.mapNotNull { it.substringAfterLast(" · ").toIntOrNull() }
                val frequencies = if (profile.averageFrequency && ranks.size > 1) {
                    first.frequency + (labels.average + " · " + ranks.average().roundToInt())
                } else {
                    first.frequency
                }
                for (label in frequencies) {
                    addJsonObject {
                        val rank = label.substringAfterLast(" · ")
                        put("dictionary", label.substringBeforeLast(" · "))
                        putJsonArray("frequencies") {
                            addJsonObject {
                                put("value", rank.toIntOrNull() ?: 0)
                                put("displayValue", rank)
                            }
                        }
                    }
                }
            }
            putJsonArray("pitches") {
                for (label in first.pitch) {
                    val position = label.substringAfterLast(" · ").toIntOrNull() ?: continue
                    addJsonObject {
                        put("dictionary", label.substringBeforeLast(" · "))
                        putJsonArray("pitches") { addJsonObject { put("position", position) } }
                        putJsonArray("transcriptions") {}
                    }
                }
            }
            putJsonObject("buttons") {
                if (audioAddress(profile.audio, first) != null) put("audio", labels.audio)
                if (labels.save.isNotEmpty()) {
                    if (profile.saved.any { it.term == first.term && it.reading == first.reading }) {
                        put("saved", labels.saved)
                    } else {
                        put("save", labels.save)
                    }
                }
                put("copy", labels.copy)
                if (profile.renshuu?.target != null) put("renshuu", labels.renshuu)
                if (scene || (hasAnkiMobile && profile.ankiDeck.isNotBlank())) put("anki", labels.anki)
            }
        }
    }
    val data = buildJsonObject {
        put("token", token)
        put("dark", dark)
        put("language", profile.language)
        put("font", profile.fontSize.coerceIn(12, 30))
        put("entries", JsonArray(entries))
        put("media", Json.encodeToJsonElement(media))
    }
    // JSON.parse avoids interpreting object property names as JavaScript syntax.
    return "window.sumizuriRender(JSON.parse(" + JsonPrimitive(data.toString()).toString() + "))"
}

internal fun ankiNote(deck: String, word: Word, sentence: String): String {
    fun field(text: String) = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\n", "<br>")
        .encodeURLParameter()
    val back = listOf(word.reading, word.definition, sentence).filter { it.isNotBlank() }.joinToString("\n")
    return "anki://x-callback-url/addnote?type=Basic&deck=" + deck.encodeURLParameter() +
        "&fldFront=" + field(word.term) + "&fldBack=" + field(back)
}
