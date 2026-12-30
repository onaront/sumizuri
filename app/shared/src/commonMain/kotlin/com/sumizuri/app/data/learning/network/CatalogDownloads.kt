package com.sumizuri.app.data.learning.network

import com.sumizuri.app.data.learning.Catalog
import com.sumizuri.app.data.learning.LearningState
import com.sumizuri.app.data.learning.LearningStore
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.Buffer
import okio.BufferedSink
import okio.FileSystem
import okio.buffer
import okio.use
import kotlin.random.Random

// Only use the catalog URLs. A locally imported archive cannot schedule a network request.
internal suspend fun LearningStore.download(
    source: Catalog,
    revision: String?,
    report: (Boolean, Int) -> Unit,
): LearningState? = withContext(Dispatchers.IO) {
    val fs = FileSystem.SYSTEM
    val temp = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-${Random.nextLong()}.zip"
    val client = HttpClient {
        install(HttpTimeout) {
            connectTimeoutMillis = 20000
            socketTimeoutMillis = 30000
            requestTimeoutMillis = 300000
        }
    }
    try {
        report(false, 0)
        if (revision != null) {
            val index = Buffer()
            client.fetch("${source.address}.json", index, 1024 * 1024L) {}
            val latest = Json
                .parseToJsonElement(index.readUtf8())
                .jsonObject
                .getValue("revision")
                .jsonPrimitive.content
            if (latest == revision) return@withContext null
        }
        fs.sink(temp, mustCreate = true).buffer().use { sink ->
            client.fetch("${source.address}.zip", sink, 128 * 1024 * 1024L) { report(false, it) }
        }
        importDictionary(temp, source) { report(true, it) }
    } finally {
        client.close()
        fs.delete(temp, mustExist = false)
    }
}

private suspend fun HttpClient.fetch(url: String, sink: BufferedSink, limit: Long, report: (Int) -> Unit) {
    prepareGet(url).execute { response ->
        check(response.status.isSuccess())
        val total = response.contentLength()
        require(total == null || total in 1..limit)
        val channel = response.bodyAsChannel()
        val buffer = ByteArray(64 * 1024)
        var done = 0L
        var last = 0
        while (true) {
            val count = channel.readAvailable(buffer, 0, buffer.size)
            if (count == -1) break
            done += count
            require(done <= limit)
            sink.write(buffer, 0, count)
            val percent = total?.let { (done * 100 / it).toInt() } ?: 0
            if (percent > last) {
                last = percent
                report(percent)
            }
        }
    }
}
