package com.sumizuri.app.playback.hls

import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.download.fileAddress
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.playback.fetchPlaylist
import com.sumizuri.app.source.model.SourceVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

// The folder the playlists with a key written in are kept in while the app runs.
private val KeyedFolder = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "sumizuri_streams"

private val UriValue = Regex("""URI="([^"]*)"""")

private val WebAddress = Regex("^https?://", RegexOption.IGNORE_CASE)

// A stream whose source gave its key gets its playlist kept on the device with the key written in, so the player never asks the address of the key, which the site serves wrapped. A playlist that cannot be read is left as it was.
internal suspend fun withStreamKeys(videos: List<SourceVideo>): List<SourceVideo> {
    if (videos.none { it.hlsKey != null }) return videos
    return videos.map { video ->
        val key = video.hlsKey?.let(::hlsKeyBytes) ?: return@map video
        val audio = video.pairedAudio?.let { track ->
            keyed(
                track.url,
                video.headers,
                key,
            )?.let { track.copy(url = it) }
        }
        keyed(video.url, video.headers, key)?.let { video.copy(url = it, pairedAudio = audio ?: video.pairedAudio) }
            ?: video
    }
}

// The 16 bytes of a key given as 32 hex characters, or null for anything else.
internal fun hlsKeyBytes(hex: String): ByteArray? {
    val clean = hex.trim()
    if (clean.length != 32 || clean.any { it.digitToIntOrNull(16) == null }) return null
    return ByteArray(16) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

// Reads the playlist of one quality, the best one of a playlist of qualities, and keeps it with every address made whole and the key in place of its address.
@OptIn(ExperimentalEncodingApi::class)
private suspend fun keyed(url: String, headers: Map<String, String>, key: ByteArray): String? {
    var address = url
    var text = fetchPlaylist(address, headers) ?: return null
    if (HlsPlaylist.isMaster(text)) {
        address = HlsPlaylist
            .parseMaster(text, address)
            .variants
            .maxByOrNull { it.bandwidth ?: 0 }
            ?.uri ?: return null
        text = fetchPlaylist(address, headers) ?: return null
    }
    val data = "data:application/octet-stream;base64," + Base64.encode(key)
    // The player is let read this file with fewer checks, so a playlist that points anywhere but the web is not kept.
    var safe = true
    fun web(reference: String) = HlsPlaylist.resolve(address, reference).also {
        if (!WebAddress.containsMatchIn(it)) {
            safe =
                false
        }
    }
    val lines = text.lines().map { line ->
        val trimmed = line.trim()
        when {
            trimmed.isEmpty() -> line

            trimmed.startsWith(
                "#EXT-X-KEY",
            ) && "METHOD=AES-128" in trimmed -> UriValue.replace(trimmed) { "URI=\"$data\"" }

            trimmed.startsWith("#") -> UriValue.replace(trimmed) { "URI=\"${web(it.groupValues[1])}\"" }

            else -> web(trimmed)
        }
    }
    if (!safe) return null
    return keptForPlayer(KeyedFolder, address, "m3u8", lines.joinToString("\n"))
}

// How long a file made for the player is kept, longer than anybody watches one episode.
private const val KeptMs = 24 * 60 * 60 * 1000L

// Writes a small file made for the player, named after what it came from, clears the ones of earlier days, and gives its address.
internal suspend fun keptForPlayer(folder: Path, from: String, ending: String, text: String): String {
    val system = FileSystem.SYSTEM
    val file = folder / "${from.encodeUtf8().sha256().hex()}.$ending"
    withContext(Dispatchers.Default) {
        system.createDirectories(folder)
        for (old in system.list(folder)) {
            val written = system.metadataOrNull(old)?.lastModifiedAtMillis ?: continue
            if (nowMillis() - written > KeptMs) quietly { system.delete(old) }
        }
        system.write(file) { writeUtf8(text) }
    }
    return fileAddress(file.toString())
}
