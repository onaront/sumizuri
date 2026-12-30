package com.sumizuri.app.data.subtitles

import com.sumizuri.app.BuildInfo
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.settings.SettingsRepository
import com.sumizuri.app.data.tracker.list
import com.sumizuri.app.data.tracker.long
import com.sumizuri.app.data.tracker.obj
import com.sumizuri.app.data.tracker.text
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMessageBuilder
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okio.FileSystem
import okio.Path

private const val Api = "https://api.opensubtitles.com/api/v1"

// The folder the files are kept in while the app runs.
private val Folder = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "sumizuri_subtitles"

// The number of the episode at the end of what was typed.
private val LastNumber = Regex("""\s+(\d{1,4})$""")

// A subtitle file the service has: its number there, its name, its language and how often people took it.
class FoundSubtitle(val id: Long, val name: String, val language: String, val taken: Long)

// The service refused the key, or it gives no more files today.
class SubtitlesRefused(val overLimit: Boolean) : Exception()

// Searches OpenSubtitles for subtitles, with the key the person made there. Nothing is asked without a key.
class OnlineSubtitles(private val settings: SettingsRepository) {
    private val http by lazy { HttpClient { install(HttpTimeout) { requestTimeoutMillis = 15_000 } } }

    val ready: Flow<Boolean> = settings.text(SettingKey.SubtitlesKey).map { !it.isNullOrBlank() }

    // The files for what was typed, those most people took first. A number at the end is the episode.
    suspend fun search(typed: String, languages: List<String>): List<FoundSubtitle> {
        val episode = LastNumber.find(typed.trim())
        val name = if (episode == null) typed.trim() else typed.trim().removeRange(episode.range)
        // The service sends requests on whose parts are not in order and small letters.
        val answer = http.get("$Api/subtitles") {
            key()
            episode?.let { parameter("episode_number", it.groupValues[1].toInt()) }
            parameter(
                "languages",
                languages
                    .map { it.lowercase() }
                    .distinct()
                    .sorted()
                    .joinToString(","),
            )
            parameter("order_by", "download_count")
            parameter("query", name.lowercase())
        }
        return read(answer)["data"].list().mapNotNull { one ->
            val about = one.obj()?.get("attributes").obj() ?: return@mapNotNull null
            val file = about["files"].list().firstOrNull().obj() ?: return@mapNotNull null
            FoundSubtitle(
                file.long("file_id") ?: return@mapNotNull null,
                about.text("release")?.takeIf { it.isNotBlank() } ?: file.text("file_name") ?: name,
                about.text("language").orEmpty(),
                about.long("download_count") ?: 0,
            )
        }
    }

    // Gets the file onto the device and tells where it is.
    suspend fun take(subtitle: FoundSubtitle): Path {
        val asked = http.post("$Api/download") {
            key()
            contentType(ContentType.Application.Json)
            setBody("""{"file_id":${subtitle.id},"sub_format":"srt"}""")
        }
        val link = read(asked).text("link") ?: throw SubtitlesRefused(overLimit = true)
        val file = http.get(link)
        if (!file.status.isSuccess()) error("the file answered ${file.status.value}")
        val path = Folder / "${subtitle.id}.srt"
        val words = file.bodyAsText()
        FileSystem.SYSTEM.createDirectories(Folder)
        FileSystem.SYSTEM.write(path) { writeUtf8(words) }
        return path
    }

    private suspend fun HttpMessageBuilder.key() {
        header("Api-Key", settings.textNow(SettingKey.SubtitlesKey).orEmpty())
        header("User-Agent", "Sumizuri v${BuildInfo.Version}")
    }

    private suspend fun read(answer: HttpResponse): JsonObject {
        when (answer.status.value) {
            401, 403 -> throw SubtitlesRefused(overLimit = false)
            406, 429 -> throw SubtitlesRefused(overLimit = true)
        }
        if (!answer.status.isSuccess()) error("the service answered ${answer.status.value}")
        return Json.parseToJsonElement(answer.bodyAsText()).obj() ?: JsonObject(emptyMap())
    }
}
