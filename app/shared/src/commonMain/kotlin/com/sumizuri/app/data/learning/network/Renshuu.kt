package com.sumizuri.app.data.learning.network

import com.sumizuri.app.data.account.DeviceSecret
import com.sumizuri.app.data.learning.*
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString

internal enum class RenshuuProblem { Token, Limit, Destination, Device, Service }
internal class RenshuuFailure(val problem: RenshuuProblem) : Exception()
internal data class RenshuuWord(val id: Int, val term: String, val reading: String, val definition: String)

internal fun protectRenshuuToken(raw: String): String {
    val token = raw.trim()
    if (token.isEmpty() || token.any { it.code !in 33..126 }) throw RenshuuFailure(RenshuuProblem.Token)
    return DeviceSecret.seal(token.encodeToByteArray())?.toByteString()?.base64()
        ?: throw RenshuuFailure(RenshuuProblem.Device)
}

internal suspend fun <T> withRenshuu(account: RenshuuAccount, run: suspend RenshuuApi.() -> T): T =
    withContext(Dispatchers.Default) {
        val key = account.sealedToken
            .decodeBase64()
            ?.let { DeviceSecret.open(it.toByteArray()) }
            ?.decodeToString()
            ?: throw RenshuuFailure(RenshuuProblem.Device)
        HttpClient {
            followRedirects = false
            install(HttpTimeout) { requestTimeoutMillis = 15000 }
        }.use { client ->
            RenshuuApi { path, query, write ->
                val response = client.request("https://api.renshuu.org/v1/$path") {
                    method = if (write) HttpMethod.Put else HttpMethod.Get
                    bearerAuth(key)
                    accept(ContentType.Application.Json)
                    if (query != null) parameter(query.first, query.second)
                }
                response.status.value to response.bodyAsText()
            }.run()
        }
    }

private fun JsonElement?.objects() = (this as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
private fun JsonObject.number(field: String) = this[field].value.toIntOrNull()

// Only the selected headword leaves the reader. Adding it uses numeric IDs from Renshuu.
internal class RenshuuApi(private val request: suspend (String, Pair<String, String>?, Boolean) -> Pair<Int, String>) {
    private suspend fun call(
        path: String,
        query: Pair<String, String>? = null,
        write: Boolean = false,
    ): Pair<Int, String> {
        val result = request(path, query, write)
        when (result.first) {
            401, 403 -> throw RenshuuFailure(RenshuuProblem.Token)
            429 -> throw RenshuuFailure(RenshuuProblem.Limit)
            404 -> if (write) throw RenshuuFailure(RenshuuProblem.Destination)
        }
        return result
    }

    private suspend fun get(path: String, query: Pair<String, String>? = null): JsonObject {
        val (status, body) = call(path, query)
        check(status == 200)
        return Json.parseToJsonElement(body).jsonObject
    }

    suspend fun verify() {
        check(get("profile")["id"].value.isNotEmpty())
    }

    suspend fun destinations(): List<RenshuuTarget> {
        val lists = get("lists")["termtype_groups"]
        val schedules = get("schedule")["schedules"]
        check(lists is JsonArray && schedules is JsonArray)
        return buildList {
            for (type in lists.objects()) {
                if (type["termtype"].value != "vocab") continue
                for (group in type["groups"].objects()) {
                    for (list in group["lists"].objects()) {
                        val id = list.number("list_id") ?: continue
                        if (id > 0) add(RenshuuTarget(id, list["title"].value, false))
                    }
                }
            }
            for (schedule in schedules.objects()) {
                if (schedule["booktype"].value != "vocab") continue
                val id = schedule.number("id") ?: continue
                if (id > 0) add(RenshuuTarget(id, schedule["name"].value, true))
            }
        }
    }

    suspend fun search(term: String, reading: String): List<RenshuuWord> {
        val data = get("word/search", "value" to term)
        check(data["words"] is JsonArray || data.number("result_count") == 0)
        val words = data["words"]
            .objects()
            .mapNotNull { entry ->
                val id = entry.number("id")?.takeIf { it > 0 } ?: return@mapNotNull null
                val kana = entry["hiragana_full"].value.trim()
                val spelling = entry["kanji_full"].value.trim().ifBlank { kana }
                if (spelling.isEmpty()) return@mapNotNull null
                val gloss = (entry["def"] as? JsonArray)?.take(2)?.joinToString(", ") { it.value }.orEmpty()
                RenshuuWord(id, spelling, kana, gloss)
            }.distinctBy { it.id }
        val exact = words.filter { it.matches(term, reading) }
        return exact.ifEmpty { words }
    }

    suspend fun add(id: Int, target: RenshuuTarget): Boolean {
        require(id > 0 && target.id > 0)
        val field = if (target.schedule) "sched_id" else "list_id"
        return when (call("word/$id", field to target.id.toString(), true).first) {
            200 -> true
            409 -> false
            else -> throw RenshuuFailure(RenshuuProblem.Service)
        }
    }

    suspend fun vocabulary(progress: (Int, Int) -> Unit): Map<String, Int> {
        val words = mutableMapOf<String, Int>()
        var page = 1
        while (true) {
            val result = get("list/all/vocab", "pg" to page.toString())
            val content = result.getValue("contents").jsonObject
            val total = checkNotNull(content.number("total_pg"))
            check(total >= 0 && content.number("pg") == page && content["terms"] is JsonArray)
            for (entry in content["terms"].objects()) {
                val mastery = (entry["user_data"] as? JsonObject)?.number("mastery_avg_perc") ?: continue
                if (mastery !in 0..100) continue
                val spelling = entry["kanji_full"].value.ifBlank { entry["hiragana_full"].value }
                val forms = entry["aforms"].objects().map { it["term"].value } + spelling
                for (form in forms) {
                    val key = kanaKey(form.trim())
                    if (key.isNotEmpty()) words[key] = maxOf(mastery, words[key] ?: 0)
                }
            }
            progress(page, total)
            if (page >= total) return words
            val usage = result["api_usage"] as? JsonObject
            val remaining = usage?.number("daily_allowance")
            if (remaining != null &&
                (usage.number("calls_today") ?: 0) >= remaining
            ) {
                throw RenshuuFailure(RenshuuProblem.Limit)
            }
            page++
        }
    }
}

internal fun RenshuuWord.matches(expression: String, kana: String) =
    kanaKey(term) == kanaKey(expression.trim()) && (kana.isBlank() || kanaKey(reading) == kanaKey(kana.trim()))
