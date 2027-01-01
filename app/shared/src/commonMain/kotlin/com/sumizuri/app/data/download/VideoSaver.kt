package com.sumizuri.app.data.download

import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.data.net.hostOf
import com.sumizuri.app.data.storage.places.PlaceFiles
import com.sumizuri.app.playback.dash.dashToSave
import com.sumizuri.app.playback.dash.isDash
import com.sumizuri.app.playback.hls.HlsPlaylist
import com.sumizuri.app.playback.hls.hlsKeyBytes
import com.sumizuri.app.playback.hls.isHls
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.download_err_no_quality
import com.sumizuri.app.source.host.net.restedLately
import com.sumizuri.app.source.model.SourceTrack
import com.sumizuri.app.source.model.SourceVideo
import com.sumizuri.app.ui.language.getString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path
import kotlin.time.Duration.Companion.milliseconds

// A server that sends less than this over the window below, once the window has passed, is left for the next one: some hand a whole file over at a few kilobytes a second.
private const val SlowBytesPerSecond = 200L * 1024
private const val SlowWindowMs = 20_000L

// The words every HLS playlist starts with, to tell one by what it holds when its address does not end in .m3u8.
private const val HlsMark = "#EXTM3U"

// A server too slow to save from, so the next one is tried.
class TooSlow(message: String) : Exception(message)

// The address of a file on the device as the players take it, with the slashes of Windows turned around.
internal fun fileAddress(path: String): String = "file:///" + path.replace('\\', '/').removePrefix("/")

// One file of a stream to fetch and the name it is kept under next to its playlist.
internal class StreamPart(val url: String, val name: String)

// A media playlist of HLS made to play from the device: every segment, key and map in it points at a file beside it, named with the prefix given, and the list of what to fetch for that. Segments are named .ts, or .m4s when the stream has a map, whatever the site called them, as a player picks the reader of a local segment by its name.
internal fun localPlaylist(text: String, base: String, prefix: String): Pair<String, List<StreamPart>> {
    val parts = LinkedHashMap<String, StreamPart>()
    val segment = if (text.contains("#EXT-X-MAP")) "m4s" else "ts"
    fun local(reference: String, extension: String): String {
        val url = HlsPlaylist.resolve(base, reference)
        return parts
            .getOrPut(
                url,
            ) { StreamPart(url, "$prefix${parts.size.toString().padStart(5, '0')}.$extension") }
            .name
    }
    val address = Regex("URI=\"([^\"]*)\"")
    val lines = text.lines().map { it.trim() }.map { line ->
        when {
            line.isEmpty() -> line
            line.startsWith("#EXT-X-KEY") -> address.replace(line) { "URI=\"${local(it.groupValues[1], "key")}\"" }
            line.startsWith("#EXT-X-MAP") -> address.replace(line) { "URI=\"${local(it.groupValues[1], "mp4")}\"" }
            line.startsWith("#") -> line
            else -> local(line, segment)
        }
    }
    return lines.joinToString("\n") to parts.values.toList()
}

// Saves a video of an episode into the folder given: a plain file is written as it arrives, and an HLS stream as its parts with a playlist that points at them, its separate sound too. Subtitles are kept beside it. Progress counts the files done, with their bytes.
internal suspend fun saveVideo(
    video: SourceVideo,
    folder: Path,
    atOnce: Int,
    progress: suspend (done: Int, total: Int, bytes: Long) -> Unit,
): SavedVideo = coroutineScope {
    val meter = Meter(video.url)
    // Gives up on the server when it sends too little over a window, so the episode is asked of the next one.
    val watch = launch {
        var before = 0L
        while (true) {
            delay(SlowWindowMs.milliseconds)
            val sent = meter.bytes - before
            before = meter.bytes
            if (!meter.small && sent < SlowBytesPerSecond * SlowWindowMs / 1000 &&
                !restedLately(meter.url, SlowWindowMs)
            ) {
                throw TooSlow("${hostOf(video.url)} sent ${sent / 1024} KB in ${SlowWindowMs / 1000} s")
            }
        }
    }
    try {
        saveWatched(video, folder, atOnce, meter, progress)
    } finally {
        watch.cancel()
    }
}

private suspend fun saveWatched(
    video: SourceVideo,
    folder: Path,
    atOnce: Int,
    meter: Meter,
    progress: suspend (done: Int, total: Int, bytes: Long) -> Unit,
): SavedVideo {
    val kept = VideoKept(folder)
    try {
        return SavingVideo(video, kept, atOnce, meter, progress).save()
    } catch (error: Throwable) {
        // What is whole is written down, so the next try goes on from it.
        withContext(NonCancellable + Dispatchers.IO) { kept.write() }
        throw error
    }
}

// The saving of one video: which files it is made of, and the fetching of each.
private class SavingVideo(
    private val video: SourceVideo,
    private val kept: VideoKept,
    private val atOnce: Int,
    private val meter: Meter,
    private val progress: suspend (done: Int, total: Int, bytes: Long) -> Unit,
) {
    private val fs = PlaceFiles
    private val folder = kept.folder
    private val headers = video.headers
    private val subtitles = video.subtitles.mapIndexed { index, track ->
        val extension = extensionIn(track.url, track.format ?: "vtt")
        StreamPart(track.url, "sub$index.$extension") to SavedTrack("sub$index.$extension", track.label, track.language)
    }

    // What tells the video from another quality or another server of the same episode, so the files of one never end up in the other.
    private fun mark(kind: String, count: Any = "") = listOf(kind, video.server, video.quality, count).joinToString("|")

    suspend fun save(): SavedVideo {
        val dash = if (video.isDash) {
            dashToSave(video) ?: throw DownloadProblem(getString(Res.string.download_err_no_quality))
        } else {
            null
        }
        // A manifest may point at one whole file for the picture and one for the sound.
        dash?.video?.file?.let { picture ->
            if (dash.sound != null &&
                dash.sound.file == null
            ) {
                throw DownloadProblem(getString(Res.string.download_err_no_quality))
            }
            return saveWhole(picture, "mp4", dash.sound?.file?.let { SourceTrack(it, "") })
        }
        // An address that does not end in .m3u8 may still give a playlist, which is then saved as HLS from what came.
        var given: String? = null
        if (dash == null && !video.isHls && !kept.wasOf(mark("parts"))) {
            val whole = saveWhole(video.url, if (video.type == "mkv") "mkv" else "mp4", video.pairedAudio)
            given = playlistIn(whole.file) ?: return whole
        }
        var mediaUrl = video.url
        var soundUrl = video.pairedAudio?.url
        var text = dash?.video?.playlist ?: given ?: textAt(mediaUrl, headers)
        if (HlsPlaylist.isMaster(text)) {
            // The quality was not picked from the master, so the one with the most bits is kept.
            val master = HlsPlaylist.parseMaster(text, mediaUrl)
            val best =
                master.variants.maxByOrNull { it.bandwidth ?: 0 }
                    ?: throw DownloadProblem(getString(Res.string.download_err_no_quality))
            mediaUrl = best.uri
            soundUrl = soundUrl ?: HlsPlaylist.audioFor(master, best)?.uri
            text = textAt(mediaUrl, headers)
        }
        val (playlist, parts) = localPlaylist(text, mediaUrl, "v")
        val sound = dash?.sound?.playlist?.let { localPlaylist(it, video.url, "a") }
            ?: soundUrl?.let { url -> localPlaylist(textAt(url, headers), url, "a") }
        val all = parts + sound?.second.orEmpty()
        withContext(Dispatchers.IO) { kept.start(mark("parts", all.size + subtitles.size)) }
        var bytes = 0L
        fetchAll(all, headers, kept, atOnce, meter) { done, size ->
            bytes += size
            progress(done, all.size, bytes)
        }
        withContext(Dispatchers.IO) {
            // A key the source gave takes the place of the wrapped one the site serves.
            video.hlsKey?.let(::hlsKeyBytes)?.let { key ->
                all.filter { it.name.endsWith(".key") }.forEach { fs.write(folder / it.name) { write(key) } }
            }
            fs.write(folder / "index.m3u8") { writeUtf8(playlist) }
            sound?.let { fs.write(folder / "audio.m3u8") { writeUtf8(it.first) } }
        }
        return SavedVideo("index.m3u8", saveSubtitles(), sound?.let { "audio.m3u8" }, moreSounds())
    }

    // A video that is one file, with its sound when that is kept apart from the picture, and its subtitles.
    private suspend fun saveWhole(picture: String, ending: String, sound: SourceTrack?): SavedVideo {
        withContext(Dispatchers.IO) { kept.start(mark("whole")) }
        val name = "video." + extensionIn(picture, ending)
        val parts = if (sound == null) 1 else 2
        var before = 0L
        stream(picture, headers, name, kept, meter) { bytes ->
            before = bytes
            progress(0, parts, bytes)
        }
        // What came may be a playlist, and then its sound is found with it.
        if (playlistIn(name) != null) return SavedVideo(name)
        val beside = sound?.let { saveSound(it, "a") { bytes -> progress(1, parts, before + bytes) } }
        val lines = saveSubtitles()
        val more = moreSounds()
        progress(parts, parts, maxOf(meter.bytes, before))
        return SavedVideo(name, lines, beside, more)
    }

    // The subtitles that could be saved. One that cannot is left out, as the episode plays without it.
    private suspend fun saveSubtitles(): List<SavedTrack> {
        meter.small = true
        try {
            return subtitles.mapNotNull { (part, track) ->
                try {
                    fetchAll(listOf(part), headers, kept, 1, meter) { _, _ -> }
                    track
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    AppLog.warn("downloads", "left out the subtitles ${track.label}, ${error.message}")
                    null
                }
            }
        } finally {
            meter.small = false
        }
    }

    // The words of a file when it is a playlist, or null when it is a video.
    private suspend fun playlistIn(name: String): String? = withContext(Dispatchers.IO) {
        val size = fs.metadataOrNull(folder / name)?.size ?: 0L
        val start = fs.read(folder / name) { readByteString(minOf(HlsMark.length.toLong(), size)) }
        if (start.utf8() == HlsMark) fs.read(folder / name) { readUtf8() } else null
    }

    // Saves a sound that is kept apart from the picture, as one file or as the parts of a playlist, and gives the name to open.
    private suspend fun saveSound(sound: SourceTrack, prefix: String, told: suspend (Long) -> Unit): String {
        if (!sound.url.substringBefore('?').endsWith(".m3u8")) {
            val name = "sound-$prefix." + extensionIn(sound.url, "m4a")
            stream(sound.url, headers, name, kept, meter, told)
            if (playlistIn(name) == null) return name
        }
        val (playlist, parts) = localPlaylist(textAt(sound.url, headers), sound.url, prefix)
        var bytes = 0L
        fetchAll(parts, headers, kept, atOnce, meter) { _, size ->
            bytes += size
            told(bytes)
        }
        val name = "sound-$prefix.m3u8"
        withContext(Dispatchers.IO) { fs.write(folder / name) { writeUtf8(playlist) } }
        return name
    }

    // The other sounds the source gives as files of their own, such as a dub. One that cannot be saved is left out, as the episode plays without it.
    private suspend fun moreSounds(): List<SavedTrack> = video.audioTracks.mapIndexedNotNull { index, track ->
        try {
            SavedTrack(saveSound(track, "b$index") {}, track.label, track.language)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            AppLog.warn("downloads", "left out the sound ${track.label}, ${error.message}")
            null
        }
    }
}
