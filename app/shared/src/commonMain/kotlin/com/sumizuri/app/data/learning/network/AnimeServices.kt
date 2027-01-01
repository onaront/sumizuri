package com.sumizuri.app.data.learning.network

import com.sumizuri.app.data.account.DeviceSecret
import com.sumizuri.app.data.learning.Word
import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.readAvailable
import kotlinx.serialization.json.*
import okio.Buffer
import okio.ByteString.Companion.decodeBase64

internal fun studyClient() = HttpClient {
    followRedirects = false
    install(HttpTimeout) { requestTimeoutMillis = 20000 }
}

private fun secret(value: String) = checkNotNull(value.decodeBase64()?.let { DeviceSecret.open(it.toByteArray()) }).decodeToString()

internal suspend fun HttpResponse.studyText(): String {
    check(status.isSuccess())
    val input = bodyAsChannel()
    val bytes = Buffer()
    val part = ByteArray(16384)
    while (true) {
        val n = input.readAvailable(part)
        if (n < 0) break
        require(bytes.size + n <= 6 * 1024 * 1024)
        bytes.write(part, 0, n)
    }
    return bytes.readUtf8()
}

internal data class SubtitleChoice(val title: String, val id: Long? = null, val address: String = "")

private const val jimaku = "https://jimaku.cc"
private suspend fun HttpClient.jimakuText(token: String, url: String): String {
    require(url.startsWith("$jimaku/") && Url(url).host == "jimaku.cc")
    return get(url) { header(HttpHeaders.Authorization, secret(token)) }.studyText()
}

internal suspend fun HttpClient.jimakuSearch(token: String, query: String): List<SubtitleChoice> {
    val path = "$jimaku/api/entries/search?anime=true&query=" + query.trim().encodeURLParameter()
    return Json.parseToJsonElement(jimakuText(token, path)).jsonArray.map {
        val row = it.jsonObject
        SubtitleChoice(row.getValue("name").jsonPrimitive.content, row.getValue("id").jsonPrimitive.long)
    }
}

internal suspend fun HttpClient.jimakuFiles(token: String, id: Long, episode: Int?): List<SubtitleChoice> {
    val path = "$jimaku/api/entries/$id/files" + (episode?.let { "?episode=$it" } ?: "")
    return Json.parseToJsonElement(jimakuText(token, path)).jsonArray.mapNotNull {
        val name = it.jsonObject.getValue("name").jsonPrimitive.content
        if (name.substringAfterLast('.').lowercase() !in setOf("srt","vtt","ass","ssa")) return@mapNotNull null
        val url = it.jsonObject.getValue("url").jsonPrimitive.content
        SubtitleChoice(name, address = if (url.startsWith('/')) jimaku + url else url)
    }
}

internal suspend fun HttpClient.jimakuDownload(token: String, file: SubtitleChoice) = jimakuText(token, file.address)

internal data class StudyToken(val start: Int, val end: Int, val states: Set<Int>, val word: String)

private fun JsonObject.items(key: String) = (get(key) as? JsonArray).orEmpty()
private fun JsonObject.field(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

internal fun decodeTokens(text: String, result: JsonObject, index:Int=0): List<StudyToken> {
    fun JsonObject.id() = field("wordId") to field("readingIndex")
    val vocab = result.items("vocabulary").associate { it.jsonObject.id() to it.jsonObject }
    return result.items("tokens").getOrNull(index)?.jsonArray.orEmpty().mapNotNull {
        val entry = it.jsonObject
        val from = entry.field("start").toIntOrNull() ?: return@mapNotNull null
        val to = entry.field("end").toIntOrNull() ?: return@mapNotNull null
        if (from < 0 || from >= to || to > text.length) return@mapNotNull null
        val word = vocab[entry.id()] ?: return@mapNotNull null
        StudyToken(from, to, word.items("knownState").mapNotNull { it.jsonPrimitive.intOrNull }.toSet(), word.field("text"))
    }
}

private const val jiten = "https://api.jiten.moe/api"
internal suspend fun HttpClient.jitenTokens(token: String, texts: List<String>): Map<String,List<StudyToken>> {
    val reply = post("$jiten/reader/parse") {
        header(HttpHeaders.Authorization, "ApiKey " + secret(token))
        contentType(ContentType.Application.Json)
        setBody(buildJsonObject { putJsonArray("text") { texts.forEach { add(it) } } }.toString())
    }
    val result=Json.parseToJsonElement(reply.studyText()).jsonObject
    return texts.mapIndexed { i,text -> text to decodeTokens(text,result,i) }.toMap()
}

internal suspend fun HttpClient.jitenWords(token: String, text: String): List<Word> {
    val reply = get("$jiten/vocabulary/search") {
        parameter("query", text)
        parameter("limit", "10")
        header(HttpHeaders.Authorization, "ApiKey " + secret(token))
    }
    val data = Json.parseToJsonElement(reply.studyText()).jsonObject
    return (data.items("results") + data.items("dictionaryResults")).mapNotNull {
        val item = it.jsonObject
        val term = item.field("text").takeIf(String::isNotBlank) ?: return@mapNotNull null
        val gloss = item.items("senses").flatMap { it.jsonObject.items("meanings") }.ifEmpty { item.items("meanings") }
        if (gloss.isEmpty()) return@mapNotNull null
        Word(term, item.field("reading"), gloss.joinToString("; ") { it.jsonPrimitive.content }, "Jiten", emptyList(),emptyList())
    }.distinct().sortedByDescending { it.term == text }
}
