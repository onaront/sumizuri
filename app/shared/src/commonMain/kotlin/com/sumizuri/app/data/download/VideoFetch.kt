package com.sumizuri.app.data.download

import com.sumizuri.app.data.storage.places.PlaceFiles
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.download_err_video_status
import com.sumizuri.app.source.host.net.QueuesBySite
import com.sumizuri.app.ui.language.getString
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.Path
import okio.buffer
import okio.use
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// How many times a part of a video that fails is asked for again.
private const val PartTries = 3

// How many times a plain file that is cut is taken up again from where it stopped.
private const val ResumeTries = 5

// The bytes saved so far and the address asked last, read by the watch on the speed while the saving writes them.
internal class Meter(var url: String) {
    var bytes = 0L

    // True while only small files such as subtitles are fetched, which say nothing of the speed.
    @Volatile
    var small = false
}

// The client videos are saved with. A whole file may take minutes, so only a stalled connection gives up.
private val http = lazy {
    HttpClient {
        install(QueuesBySite)
        install(HttpTimeout) { socketTimeoutMillis = 60_000 }
    }
}

// Fetches small files a few at once, each asked for again a few times, and writes them to the folder. Those that are there from before are counted and left.
internal suspend fun fetchAll(
    parts: List<StreamPart>,
    headers: Map<String, String>,
    kept: VideoKept,
    atOnce: Int,
    meter: Meter,
    done: suspend (count: Int, size: Int) -> Unit,
) {
    val gate = Semaphore(atOnce)
    // The parts finish on several threads, so the count is kept under a lock.
    val counting = Mutex()
    var count = 0
    coroutineScope {
        parts
            .map { part ->
                async {
                    gate.withPermit {
                        val there = kept.sizeOf(part.name)
                        val size = there ?: run {
                            meter.url = part.url
                            val bytes = bytes(part.url, headers)
                            withContext(Dispatchers.IO) { PlaceFiles.write(kept.folder / part.name) { write(bytes) } }
                            bytes.size.toLong()
                        }
                        counting.withLock {
                            if (there == null) {
                                meter.bytes += size
                                kept.add(part.name, size)
                            }
                            done(++count, size.toInt())
                        }
                    }
                }
            }.awaitAll()
    }
}

internal suspend fun textAt(url: String, headers: Map<String, String>): String = bytes(url, headers).decodeToString()

private suspend fun bytes(url: String, headers: Map<String, String>): ByteArray = tried(url) {
    val response = http.value.get(url) { headers.forEach { (name, value) -> header(name, value) } }
    if (!response.status.isSuccess()) error("$url answered ${response.status.value}")
    response.readRawBytes()
}

// Writes a big file as it arrives, never whole in memory, telling the bytes so far every megabyte. When the server cuts it, it is asked again from the byte it stopped at, and from the start when the server cannot do that. A file that is there from before goes on the same way, as long as the server still sends one of the same size.
internal suspend fun stream(
    url: String,
    headers: Map<String, String>,
    name: String,
    kept: VideoKept,
    meter: Meter,
    told: suspend (Long) -> Unit,
) {
    val fs = PlaceFiles
    val file = kept.folder / name
    var total = kept.totalOf(name)
    var done = if (total == null) 0L else fs.metadataOrNull(file)?.size ?: 0L
    if (total != null && done == total) return told(done)
    if (total != null && done > total) done = 0L
    var cuts = 0
    meter.url = url
    while (true) {
        try {
            http.value
                .prepareGet(url) {
                    headers.forEach { (name, value) -> header(name, value) }
                    if (done > 0) header("Range", "bytes=$done-")
                }.execute { response ->
                    if (!response.status.isSuccess()) {
                        throw DownloadProblem(getString(Res.string.download_err_video_status, response.status.value))
                    }
                    // A server that sends the whole file again instead of the rest has it written from the start.
                    val resumed = done > 0 && response.status == HttpStatusCode.PartialContent
                    if (!resumed) done = 0
                    // The size the server says it sends, to tell a file it closed early from one that is whole.
                    val expected = response.contentLength()?.let { it + done }
                    if (resumed && total != null && expected != null && expected != total) {
                        // Another file is behind the address now, so what is there is no part of it.
                        total = null
                        done = 0
                        error("another file is there now")
                    }
                    if (!resumed && expected != null) {
                        total = expected
                        kept.begin(name, expected)
                    }
                    val channel = response.bodyAsChannel()
                    val buffer = ByteArray(64 * 1024)
                    var shown = done
                    withContext(Dispatchers.IO) {
                        (if (resumed) fs.appendingSink(file) else fs.sink(file)).buffer().use { sink ->
                            while (true) {
                                val read = channel.readAvailable(buffer, 0, buffer.size)
                                if (read == -1) break
                                if (read == 0) continue
                                sink.write(buffer, 0, read)
                                done += read
                                meter.bytes += read
                                if (done - shown >= 1024 * 1024) {
                                    shown = done
                                    told(done)
                                }
                            }
                        }
                    }
                    // Some servers end a file early as if it were whole, so a short one is taken as cut.
                    if (expected != null &&
                        done < expected
                    ) {
                        error("the server sent ${done / 1024 / 1024} of ${expected / 1024 / 1024} MB")
                    }
                }
            told(done)
            return
        } catch (error: CancellationException) {
            throw error
        } catch (error: DownloadProblem) {
            throw error
        } catch (error: Throwable) {
            if (++cuts > ResumeTries) throw DownloadProblem(error.message ?: url)
            delay(cuts.seconds)
        }
    }
}

// A call asked for again a few times, as a site may drop one now and then.
private suspend fun <T> tried(url: String, block: suspend () -> T): T {
    var last: Throwable? = null
    repeat(PartTries) { attempt ->
        try {
            return block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            last = error
            delay((500L * (attempt + 1)).milliseconds)
        }
    }
    throw DownloadProblem(last?.message ?: url)
}

// The ending of the file in an address, when it is a short word, or the one given.
internal fun extensionIn(url: String, otherwise: String): String = url
    .substringBefore('?')
    .substringBefore('#')
    .substringAfterLast('/')
    .substringAfterLast('.', "")
    .lowercase()
    .takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) } ?: otherwise
