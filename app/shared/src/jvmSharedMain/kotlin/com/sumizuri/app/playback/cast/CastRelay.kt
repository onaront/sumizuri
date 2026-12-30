package com.sumizuri.app.playback.cast

import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.pair.homeAddress
import com.sumizuri.app.data.storage.places.PlaceFiles
import com.sumizuri.app.playback.fetchBytes
import com.sumizuri.app.playback.hls.HlsPlaylist
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.encoding.Base64

private const val QuietMs = 30_000

// How much of a part is looked at to find where the video in it starts.
private const val PeekBytes = 8_192

// The length of one packet of a stream, each of which starts with the same byte.
private const val PacketBytes = 188
private const val PacketMark = 0x47.toByte()

internal const val HlsType = "application/x-mpegURL"
internal const val DashType = "application/dash+xml"

// Gives the device that plays what this one can reach and it cannot: files on this device, and sites that want headers with each request. Its addresses hold a secret made for each time, so nobody else at home can use it.
internal class CastRelay : Closeable {
    private sealed interface Kept {
        class File(val path: Path) : Kept

        class Made(val type: String, val make: () -> ByteArray?) : Kept
    }

    private val server = ServerSocket(0)
    private val secret = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
    private val root = "http://" + (homeAddress() ?: "127.0.0.1") + ":" + server.localPort + "/" + secret
    private val headers = CopyOnWriteArrayList<Map<String, String>>()
    private val kept = CopyOnWriteArrayList<Kept>()
    private val web = OkHttpClient.Builder().readTimeout(QuietMs.toLong(), TimeUnit.MILLISECONDS).build()
    private val workers = Executors.newCachedThreadPool { work -> Thread(work, "cast").apply { isDaemon = true } }

    init {
        workers.execute {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                workers.execute { quietly { socket.use(::answer) } }
            }
        }
    }

    // The address the device asks in place of this one, with the headers the site wants.
    fun address(of: String, wanted: Map<String, String>): String {
        val set = headers.indexOf(wanted).takeIf { it >= 0 } ?: headers.run {
            add(wanted)
            lastIndex
        }
        return address(of, set)
    }

    // The parts of an address stay in their order, so an address in a manifest that builds on it still works.
    private fun address(of: String, set: Int): String = when {
        of.startsWith("http", ignoreCase = true) ->
            root + "/w/" + set + "/" + of.substringBefore("://") + "/" + of.substringAfter("://")

        of.startsWith("data:") -> keep(
            Kept.Made(of.substringAfter(':').substringBefore(';').substringBefore(',')) {
                val body = of.substringAfter(',')
                if (";base64" in of.substringBefore(',')) Base64.decode(body) else body.encodeToByteArray()
            },
            "",
        )

        else -> pathOf(of).let { path -> keep(Kept.File(path), path.name) }
    }

    // A small file that is made when the device asks for it.
    fun made(name: String, type: String, make: () -> ByteArray?): String = keep(Kept.Made(type, make), name)

    private fun keep(one: Kept, name: String): String = synchronized(kept) {
        kept += one
        // Only the ending of the name tells the device anything.
        "$root/f/${kept.lastIndex}/file." + name.substringAfterLast('.', "bin").filter { it.isLetterOrDigit() }
    }

    // Reads the start of what is at an address, to tell what it is.
    fun peek(url: String, wanted: Map<String, String>): Pair<String?, ByteArray>? = runCatching {
        if (!url.startsWith("http", ignoreCase = true)) {
            if (url.startsWith("data:")) return@runCatching null to ByteArray(0)
            return@runCatching null to PlaceFiles.source(pathOf(url)).buffer().use { it.startBytes(PeekBytes) }
        }
        web.newCall(request(url, wanted, "bytes=0-${PeekBytes - 1}")).execute().use { answer ->
            if (!answer.isSuccessful) return null
            answer.header("Content-Type") to answer.body.source().startBytes(PeekBytes)
        }
    }.getOrNull()

    fun bytes(url: String, wanted: Map<String, String>): ByteArray? = runBlocking { fetchBytes(url, wanted) }

    private fun answer(socket: Socket) {
        socket.soTimeout = QuietMs
        val input = socket.getInputStream().buffered()
        val first = input.line() ?: return
        val asked = HashMap<String, String>()
        while (true) {
            val line = input.line()?.takeIf { it.isNotEmpty() } ?: break
            asked[line.substringBefore(':').trim().lowercase()] = line.substringAfter(':').trim()
        }
        val method = first.substringBefore(' ')
        val target = first.substringAfter(' ').substringBefore(' ')
        val out = Reply(socket.getOutputStream().buffered(1 shl 16), body = method != "HEAD")
        val parts = target.removePrefix("/").split('/', limit = 4)
        when {
            method == "OPTIONS" -> out.head(204, null, 0)

            parts.size < 4 || parts[0] != secret -> out.head(404, null, 0)

            parts[1] == "f" -> kept.getOrNull(parts[2].toIntOrNull() ?: -1)?.let { serve(it, asked["range"], out) }
                ?: out.head(404, null, 0)

            parts[1] == "w" -> fromWeb(
                parts[2].toIntOrNull() ?: 0,
                parts[3].replaceFirst("/", "://"),
                asked["range"],
                out,
            )

            else -> out.head(404, null, 0)
        }
        out.done()
    }

    private fun request(url: String, wanted: Map<String, String>, range: String?): Request = Request
        .Builder()
        .url(url)
        .apply {
            for ((name, value) in wanted) if (!name.equals("Accept-Encoding", ignoreCase = true)) header(name, value)
            if (range != null) header("Range", range)
        }.build()

    private fun fromWeb(set: Int, url: String, range: String?, out: Reply) {
        val wanted = headers.getOrNull(set).orEmpty()
        web.newCall(request(url, wanted, range)).execute().use { answer ->
            val type = answer.header("Content-Type").orEmpty()
            val path = url.substringBefore('?').lowercase()
            // The address after a redirect is the one the parts build on.
            val from = answer.request.url.toString()
            when {
                !answer.isSuccessful -> out.head(answer.code, null, 0)

                "mpegurl" in type.lowercase() || path.endsWith(".m3u8") ->
                    out.whole(HlsType, redirectHls(answer.body.string(), from) { address(it, set) }.encodeToByteArray())

                "dash" in type.lowercase() || path.endsWith(".mpd") ->
                    out.whole(DashType, redirectDash(answer.body.string()) { address(it, set) }.encodeToByteArray())

                else -> stream(answer, type, out)
            }
        }
    }

    // Passes the bytes on as they come. Some sites hide each part of a stream behind the start of a picture, which the device would not see through.
    private fun stream(answer: Response, type: String, out: Reply) {
        val source = answer.body.source()
        val size = answer.body.contentLength()
        val hidden = type.startsWith("image/") || type.startsWith("text/")
        val skip = if (hidden && answer.code == 200) packetsFrom(source.peek().startBytes(PeekBytes)) else null
        if (skip != null) source.skip(skip.toLong())
        out.head(
            answer.code,
            if (skip != null) "video/mp2t" else type.ifEmpty { "application/octet-stream" },
            if (size >= 0) size - (skip ?: 0) else null,
            answer.header("Content-Range"),
        )
        out.pass(source.inputStream())
    }

    private fun serve(one: Kept, range: String?, out: Reply) {
        when (one) {
            is Kept.Made -> one.make()?.let { out.whole(one.type, it) } ?: out.head(404, null, 0)
            is Kept.File -> file(one.path, range, out)
        }
    }

    private fun file(path: Path, range: String?, out: Reply) {
        if (path.name.endsWith(".m3u8")) {
            val text = PlaceFiles.read(path) { readUtf8() }
            val whole = redirectHls(text, "") { part ->
                val own =
                    part.startsWith("http", ignoreCase = true) || part.startsWith("data:") || part.startsWith("file:")
                address(if (own) part else (path.parent!! / part.trimStart('/')).toString(), emptyMap())
            }
            return out.whole(HlsType, whole.encodeToByteArray())
        }
        PlaceFiles.openReadOnly(path).use { file ->
            val size = file.size()
            val (from, to) = rangeOf(range, size) ?: (0L to size - 1)
            out.head(
                if (range == null) 200 else 206,
                typeOf(path.name),
                to - from + 1,
                if (range == null) null else "bytes $from-$to/$size",
            )
            file.source(from).buffer().use { out.pass(it.inputStream(), to - from + 1) }
        }
    }

    override fun close() {
        quietly { server.close() }
        workers.shutdownNow()
    }
}

// The answer to one request. Each closes its connection, which every such device is fine with.
private class Reply(private val out: OutputStream, private val body: Boolean) {
    fun head(code: Int, type: String?, size: Long?, range: String? = null) {
        val lines = listOfNotNull(
            "HTTP/1.1 $code " + if (code < 400) "OK" else "Error",
            type?.let { "Content-Type: $it" },
            size?.let { "Content-Length: $it" },
            range?.let { "Content-Range: $it" },
            "Accept-Ranges: bytes",
            "Access-Control-Allow-Origin: *",
            "Access-Control-Allow-Headers: *",
            "Access-Control-Expose-Headers: *",
            "Connection: close",
        )
        out.write((lines.joinToString("\r\n") + "\r\n\r\n").encodeToByteArray())
    }

    fun whole(type: String, bytes: ByteArray) {
        head(200, type, bytes.size.toLong())
        if (body) out.write(bytes)
    }

    fun pass(from: InputStream, most: Long = Long.MAX_VALUE) {
        if (!body) return
        val buffer = ByteArray(1 shl 16)
        var left = most
        while (left > 0) {
            val read = from.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (read < 0) break
            out.write(buffer, 0, read)
            left -= read
        }
    }

    fun done() = out.flush()
}

private fun InputStream.line(): String? {
    val text = StringBuilder()
    while (true) {
        val byte = read()
        if (byte < 0) return if (text.isEmpty()) null else text.toString()
        if (byte == '\n'.code) return text.toString().trimEnd('\r')
        require(text.length < 65_536) { "a line that never ends" }
        text.append(byte.toChar())
    }
}

private fun okio.BufferedSource.startBytes(most: Int): ByteArray {
    request(most.toLong())
    return readByteArray(minOf(most.toLong(), buffer.size))
}

// Where the packets of a stream start in the bytes, or null when they start at once or there are none.
private fun packetsFrom(bytes: ByteArray): Int? {
    val last = bytes.size - PacketBytes * 2
    return (0 until last).firstOrNull { at ->
        bytes[at] == PacketMark && bytes[at + PacketBytes] == PacketMark && bytes[at + PacketBytes * 2] == PacketMark
    }
}

private fun rangeOf(range: String?, size: Long): Pair<Long, Long>? {
    val words = range?.substringAfter("bytes=", "")?.takeIf { it.isNotEmpty() } ?: return null
    val from = words.substringBefore('-').toLongOrNull()
    val to = words.substringAfter('-').substringBefore(',').toLongOrNull()
    // Without a start it asks for that many bytes of the end.
    if (from == null) return (size - (to ?: return null)).coerceAtLeast(0) to size - 1
    return from.coerceIn(0, size - 1) to (to ?: (size - 1)).coerceAtMost(size - 1)
}

internal fun pathOf(address: String): Path {
    if (!address.startsWith("file:")) return address.toPath()
    val path = "/" + address.removePrefix("file:").trimStart('/')
    return (if (Regex("^/[A-Za-z]:").containsMatchIn(path)) path.drop(1) else path).toPath()
}

internal fun typeOf(name: String): String = when (name.substringBefore('?').substringAfterLast('.').lowercase()) {
    "m3u8" -> HlsType
    "mpd" -> DashType
    "webm" -> "video/webm"
    "mkv" -> "video/x-matroska"
    "ts" -> "video/mp2t"
    "m4a", "aac" -> "audio/mp4"
    "vtt" -> "text/vtt"
    else -> "video/mp4"
}
