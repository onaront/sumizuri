package com.sumizuri.app.playback.exo

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.asImageBitmap
import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.data.net.Network
import com.sumizuri.app.data.storage.places.pickedAddress
import com.sumizuri.app.playback.PlayerMedia
import com.sumizuri.app.playback.VideoThumbnail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okio.Path.Companion.toPath
import java.io.File

// How wide the small pictures are.
private const val ThumbWidth = 240

// A piece of a saved stream and when it starts.
private class Piece(val file: File, val startMs: Long)

// Reads small pictures of a video for the seek bar, away from the player. A video in one file is read directly, and a saved stream from the piece the time falls in. A stream on a site gets none, as each picture would ask its server for another piece.
internal class ExoThumbnails(private val context: Context, scope: CoroutineScope) {
    val picture = MutableStateFlow<VideoThumbnail?>(null)

    // Only the newest spot asked for is read, so a quick drag does not leave a line of old ones.
    private val asks = Channel<Pair<PlayerMedia, Long>>(Channel.CONFLATED)
    private var opened: MediaMetadataRetriever? = null
    private var openedFor: String? = null
    private var pieces = emptyList<Piece>()

    init {
        scope.launch(Dispatchers.IO) {
            try {
                for ((media, at) in asks) {
                    runCatching { read(media, at) }.onFailure { AppLog.info("player", "no small picture, $it") }
                }
            } finally {
                close()
            }
        }
    }

    fun ask(media: PlayerMedia?, positionMs: Long) {
        if (media != null) asks.trySend(media to positionMs)
    }

    fun forget() {
        picture.value = null
    }

    fun release() {
        asks.close()
    }

    private fun close() {
        opened?.release()
        opened = null
    }

    private fun read(media: PlayerMedia, at: Long) {
        val address = media.url.substringBefore('?')
        val local = media.url.startsWith("file:")
        val stream =
            media.type == "hls" || media.type == "dash" || address.endsWith(".m3u8") || address.endsWith(".mpd")
        // The part of the system that reads pictures does not know the connections of the app, so it asks no site while one is in use.
        if (!local && (stream || Network.routerPort != null)) return
        if (openedFor != media.url) {
            openedFor = media.url
            close()
            pieces = if (local && stream) piecesOf(File(Uri.parse(media.url).path.orEmpty())) else emptyList()
        }
        if (local && stream) {
            val piece = pieces.lastOrNull { it.startMs <= at } ?: return
            val reader = readerOf(piece.file)
            try {
                give(reader, at, at - piece.startMs)
            } finally {
                reader.release()
            }
        } else {
            val reader =
                opened ?: (if (local) readerOf(File(Uri.parse(media.url).path.orEmpty())) else siteReader(media))
                    .also { opened = it }
            give(reader, at, at)
        }
    }

    private fun readerOf(file: File) = MediaMetadataRetriever().apply {
        val picked = pickedAddress(file.path.toPath())
        if (picked == null) setDataSource(file.path) else setDataSource(context, picked)
    }

    private fun siteReader(media: PlayerMedia) =
        MediaMetadataRetriever().apply { setDataSource(media.url, media.headers) }

    // The picture nearest the time that can be read on its own.
    private fun give(reader: MediaMetadataRetriever, at: Long, insideMs: Long) {
        val option = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            reader.getScaledFrameAtTime(insideMs * 1000, option, ThumbWidth, ThumbWidth)
        } else {
            reader.getFrameAtTime(insideMs * 1000, option)
        }
        if (bitmap != null) picture.value = VideoThumbnail(at, bitmap.asImageBitmap())
    }

    // The pieces of a saved stream by when they start. One with a key or with its head in another file cannot be read piece by piece.
    private fun piecesOf(playlist: File): List<Piece> {
        val lines = if (playlist.canRead()) playlist.readLines() else return emptyList()
        if (lines.any { it.startsWith("#EXT-X-KEY") || it.startsWith("#EXT-X-MAP") }) return emptyList()
        val found = mutableListOf<Piece>()
        var start = 0.0
        var length = 0.0
        for (line in lines) {
            if (line.startsWith("#EXTINF:")) {
                length = line
                    .removePrefix("#EXTINF:")
                    .substringBefore(',')
                    .trim()
                    .toDoubleOrNull() ?: 0.0
            } else if (line.isNotBlank() && !line.startsWith("#")) {
                val file = if (line.startsWith(
                        "file:",
                    )
                ) {
                    File(Uri.parse(line).path.orEmpty())
                } else {
                    File(playlist.parentFile, line)
                }
                found += Piece(file, (start * 1000).toLong())
                start += length
            }
        }
        return found
    }
}
