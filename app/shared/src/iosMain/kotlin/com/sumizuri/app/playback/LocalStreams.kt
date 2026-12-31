package com.sumizuri.app.playback

import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.storage.places.PlaceFiles
import com.sumizuri.app.playback.hls.HlsPlaylist
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.InetSocketAddress
import io.ktor.network.sockets.ServerSocket
import io.ktor.network.sockets.Socket
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readLine
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val Home = "127.0.0.1"
private const val PlaylistType = "application/vnd.apple.mpegurl"

// How much of a file goes out at a time.
private const val PieceBytes = 1 shl 16

// The most lines a question has, as the player asks with far fewer.
private const val MostLines = 100

// A key written into a playlist, which the player of the iPhone only takes from an address.
private val WrittenKey = Regex("""URI="data:[^",]*;base64,([^"]+)"""")

// Whether an address gives a playlist and not a file.
internal fun isPlaylist(url: String, type: String? = null): Boolean = type == "hls" ||
    url.substringBefore('#').substringBefore('?').endsWith(".m3u8", ignoreCase = true)

// Gives the player of the iPhone the playlists kept on the device, which it only takes from an address of the web: saved episodes, streams with a key written in, and a picture with its sound put together. Only this device can ask, and only with a secret made for each time.
@OptIn(ExperimentalUuidApi::class, ExperimentalEncodingApi::class)
internal class LocalStreams {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val secret = Uuid.random().toHexString()
    private val selector = SelectorManager(Dispatchers.IO)
    private val folders = mutableListOf<Path>()
    private val made = mutableListOf<String>()
    private var server: ServerSocket? = null
    private var port = 0

    // The address the player opens for a video that is a stream, or null when it can open the own one or nothing can be made of it.
    suspend fun addressOf(media: PlayerMedia): String? {
        if (!isPlaylist(media.url, media.type)) return null
        val picture = reachable(media.url)
        val sounds = soundsOf(media)
        if (sounds.isEmpty()) return picture.takeIf { it != media.url && start() }?.let(::whole)
        if (!start()) return null
        val lines = soundLines(sounds, whole = media.pairedAudio == null)
        made += "#EXTM3U\n#EXT-X-VERSION:6\n$lines\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=2000000,AUDIO=\"sound\"\n${whole(picture)}\n"
        return whole("/m/${made.lastIndex}/all.m3u8")
    }

    // The sounds that can stand beside the picture. A list of qualities can not be put in a list again, so it keeps the sounds it has.
    private suspend fun soundsOf(media: PlayerMedia): List<PlayerTrack> {
        val sounds = (listOfNotNull(media.pairedAudio) + media.audios).filter { it.url != null && isPlaylist(it.url) }
        if (sounds.isEmpty() || media.pairedAudio != null || media.url.startsWith("file:")) return sounds
        val text = fetchPlaylist(media.url, media.headers) ?: return emptyList()
        return if (HlsPlaylist.isMaster(text)) emptyList() else sounds
    }

    // The sound of the picture itself comes first when it has one, and has no address.
    private fun soundLines(sounds: List<PlayerTrack>, whole: Boolean): String {
        fun line(name: String, language: String?, first: Boolean, address: String?) = listOfNotNull(
            "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"sound\"",
            "NAME=\"$name\"",
            language?.filter { it.isLetterOrDigit() || it == '-' }?.ifEmpty { null }?.let { "LANGUAGE=\"$it\"" },
            if (first) "DEFAULT=YES" else "DEFAULT=NO",
            "AUTOSELECT=YES",
            address?.let { "URI=\"$it\"" },
        ).joinToString(",")
        val own = if (whole) listOf(line("1", null, true, null)) else emptyList()
        // Two sounds with one name are not allowed, so each name carries its place when it comes again.
        val used = HashSet<String>()
        return (
            own + sounds.mapIndexed { index, sound ->
                val name = sound.label
                    .ifBlank { sound.language.orEmpty() }
                    .filter { it != '"' && it >= ' ' }
                    .ifBlank { "${index + 1 + own.size}" }
                val told = if (used.add(name)) name else "$name ${index + 1}"
                line(told, sound.language, first = !whole && index == 0, whole(reachable(sound.url.orEmpty())))
            }
            ).joinToString("\n")
    }

    // The way to a file of the device through here, and any other address as it is.
    private fun reachable(url: String): String {
        if (!url.startsWith("file:")) return url
        val path = "/${url.removePrefix("file:").trimStart('/')}".toPath()
        val folder = path.parent ?: return url
        val at = folders.indexOf(folder).takeIf { it >= 0 } ?: folders.run {
            add(folder)
            lastIndex
        }
        return "/f/$at/${path.name}"
    }

    private fun whole(way: String): String = if (way.startsWith("/")) "http://$Home:$port/$secret$way" else way

    // Opens the door for the player. The system takes it away while the app sleeps, so it is tried first and opened again when nobody answers.
    private suspend fun start(): Boolean {
        if (server != null && answers()) return true
        quietly { server?.close() }
        val opened = runCatching { bind(port) }
            .recoverCatching { bind(0) }
            .onFailure { AppLog.warn("player", "the streams of the device can not be given, ${it.message}") }
            .getOrNull() ?: return false
        server = opened
        port = (opened.localAddress as InetSocketAddress).port
        scope.launch {
            while (true) {
                val socket = runCatching { opened.accept() }.getOrNull() ?: break
                launch {
                    quietly { answer(socket) }
                    quietly { socket.close() }
                }
            }
        }
        return true
    }

    private suspend fun bind(at: Int): ServerSocket = aSocket(selector).tcp().bind(Home, at) { reuseAddress = true }

    // Opens the door again after the app slept, at the same address, so a video that was open plays on.
    suspend fun wake() {
        if (server != null) start()
    }

    private suspend fun answers(): Boolean = withTimeoutOrNull(1.seconds) {
        runCatching { aSocket(selector).tcp().connect(Home, port).close() }.isSuccess
    } == true

    private suspend fun answer(socket: Socket) {
        val input = socket.openReadChannel()
        val out = socket.openWriteChannel()
        val first = input.readLine() ?: return
        var range: String? = null
        for (asked in 1..MostLines) {
            val line = input.readLine()
            if (line.isNullOrEmpty()) break
            if (line.startsWith("range:", ignoreCase = true)) range = line.substringAfter(':').trim()
        }
        reply(out, first, range)
    }

    private suspend fun reply(out: ByteWriteChannel, first: String, range: String?) {
        val (method, target) = first.split(' ').let { it[0] to it.getOrElse(1) { "" } }
        val parts = target.substringBefore('?').removePrefix("/").split('/')
        val body = method != "HEAD"
        val at = parts.getOrNull(2)?.toIntOrNull() ?: -1
        val name = parts.getOrNull(3).orEmpty()
        when {
            parts.firstOrNull() != secret -> head(out, 404, null, 0)

            parts.getOrNull(1) == "m" -> text(out, made.getOrNull(at), body)

            parts.getOrNull(1) == "k" -> {
                val key = runCatching { Base64.UrlSafe.decode(parts[2]) }.getOrNull() ?: ByteArray(0)
                head(out, 200, "application/octet-stream", key.size.toLong())
                if (body) out.writeFully(key)
            }

            parts.getOrNull(1) == "f" && name.isNotEmpty() && name != ".." ->
                folders.getOrNull(at)?.let { file(out, it / name, range, body) } ?: head(out, 404, null, 0)

            else -> head(out, 404, null, 0)
        }
        out.flushAndClose()
    }

    private suspend fun text(out: ByteWriteChannel, words: String?, body: Boolean) {
        val bytes = words?.encodeToByteArray() ?: return head(out, 404, null, 0)
        head(out, 200, PlaylistType, bytes.size.toLong())
        if (body) out.writeFully(bytes)
    }

    private suspend fun file(out: ByteWriteChannel, path: Path, range: String?, body: Boolean) {
        if (!PlaceFiles.exists(path)) return head(out, 404, null, 0)
        if (isPlaylist(path.name)) {
            val words = PlaceFiles.read(path) { readUtf8() }
            return text(out, WrittenKey.replace(words) { "URI=\"/$secret/k/${addressKey(it.groupValues[1])}\"" }, body)
        }
        PlaceFiles.openReadOnly(path).use { file ->
            val size = file.size()
            val asked = range?.substringAfter("bytes=", "")?.substringBefore(',')?.takeIf { '-' in it }
            val last = asked?.substringAfter('-')?.toLongOrNull()
            // Without a start it asks for that many bytes of the end.
            val start = asked?.substringBefore('-')?.toLongOrNull() ?: last?.let { (size - it).coerceAtLeast(0) } ?: 0L
            val end = if (asked.orEmpty().startsWith("-")) size - 1 else (last ?: (size - 1)).coerceAtMost(size - 1)
            val long = (end - start + 1).coerceAtLeast(0)
            head(
                out,
                if (asked ==
                    null
                ) {
                    200
                } else {
                    206
                },
                typeOf(path.name),
                long,
                "bytes $start-$end/$size".takeIf { asked != null },
            )
            if (!body) return
            file.source(start).buffer().use { source ->
                val piece = ByteArray(PieceBytes)
                var left = long
                while (left > 0) {
                    val read = source.read(piece, 0, minOf(left, PieceBytes.toLong()).toInt())
                    if (read < 0) break
                    out.writeFully(piece, 0, read)
                    left -= read
                }
            }
        }
    }

    private fun addressKey(key: String): String = Base64.UrlSafe.encode(Base64.decode(key))

    private suspend fun head(out: ByteWriteChannel, code: Int, type: String?, size: Long, range: String? = null) {
        val lines = listOfNotNull(
            "HTTP/1.1 $code ${if (code < 400) "OK" else "Not Found"}",
            type?.let { "Content-Type: $it" },
            "Content-Length: $size",
            range?.let { "Content-Range: $it" },
            "Accept-Ranges: bytes",
            "Connection: close",
        )
        out.writeFully((lines.joinToString("\r\n") + "\r\n\r\n").encodeToByteArray())
    }

    fun close() {
        quietly { server?.close() }
        quietly { selector.close() }
        scope.cancel()
    }
}

private fun typeOf(name: String): String = when (name.substringAfterLast('.').lowercase()) {
    "ts" -> "video/mp2t"
    "m4s", "mp4" -> "video/mp4"
    "m4a", "aac" -> "audio/mp4"
    else -> "application/octet-stream"
}
