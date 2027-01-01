package com.sumizuri.app.data.learning

import com.sumizuri.app.data.learning.network.studyClient
import com.sumizuri.app.data.learning.network.studyText
import com.sumizuri.app.ui.kit.image.pictureEnding
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.serialization.json.*
import okio.ByteString.Companion.toByteString
import kotlin.random.Random

internal expect val canClip: Boolean
internal expect fun sentenceAudio(url: String, start: Long, end: Long, track: Int): ByteArray?

internal fun validAnkiAddress(address: String) = runCatching {
    val url = Url(address)
    (
        address.startsWith("https://") ||
            (address.startsWith("http://") && url.host in listOf("localhost", "127.0.0.1", "::1"))
        ) &&
        url.user == null && url.password == null && url.host.isNotEmpty() && url.encodedQuery.isEmpty() &&
        url.fragment.isEmpty()
}.getOrDefault(false)

private fun String.html() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>")

internal suspend fun sendAnimeCard(
    options: AnimeOptions,
    word: Word,
    sentence: String,
    source: String,
    frame: ByteArray?,
    clip: ByteArray?,
) {
    require(validAnkiAddress(options.connect))
    val id = Random.nextLong().toULong().toString()
    fun JsonObjectBuilder.attach(field: String, bytes: ByteArray, ext: String) {
        putJsonArray(field) {
            addJsonObject {
                put("filename", "sumizuri-$id.$ext")
                put("data", bytes.toByteString().base64())
                putJsonArray("fields") { add("Back") }
            }
        }
    }
    val data = buildJsonObject {
        put("action", "addNote")
        put("version", 6)
        putJsonObject("params") {
            putJsonObject("note") {
                put("deckName", options.deck)
                put("modelName", "Basic")
                putJsonObject("fields") {
                    put("Front", word.term.html())
                    put(
                        "Back",
                        listOf(
                            word.reading,
                            word.definition,
                            sentence,
                            source,
                        ).filter(String::isNotBlank).joinToString("<br>") {
                            it.html()
                        },
                    )
                }
                if (frame != null) attach("picture", frame, frame.pictureEnding())
                if (clip != null) attach("audio", clip, "m4a")
            }
        }
    }
    val client = studyClient()
    try {
        val result = client
            .post(options.connect) {
                contentType(ContentType.Application.Json)
                setBody(data.toString())
            }.studyText()
        check(
            Json
                .parseToJsonElement(result)
                .jsonObject["result"]
                ?.jsonPrimitive
                ?.longOrNull != null,
        )
    } finally {
        client.close()
    }
}
