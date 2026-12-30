package com.sumizuri.app.playback.cast

import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.core.quietly
import com.sumizuri.app.playback.PlayerMedia
import com.sumizuri.app.playback.PlayerProblem
import com.sumizuri.app.playback.PlayerState
import com.sumizuri.app.playback.PlayerTrack
import com.sumizuri.app.playback.dash.dashHeight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.Duration.Companion.seconds

private const val Tag = "cast"

// The player every such device has inside, so none has to be put up anywhere.
private const val PlayerApp = "CC1AD845"

private const val Me = "sender-0"
private const val Device = "receiver-0"

private const val Joining = "urn:x-cast:com.google.cast.tp.connection"
private const val Beating = "urn:x-cast:com.google.cast.tp.heartbeat"
private const val Receiving = "urn:x-cast:com.google.cast.receiver"
private const val Playing = "urn:x-cast:com.google.cast.media"

private val BeatEvery = 5.seconds
private val AskEvery = 1.seconds
private val StartWait = 20.seconds

actual val castInside: Boolean = true

actual suspend fun connectCast(device: CastDevice): CastLink = withContext(Dispatchers.IO) {
    val link = DeviceLink(device, CastWire(device.host, device.port))
    try {
        link.start()
    } catch (error: Throwable) {
        link.close()
        throw error
    }
    link
}

// Talks to one device: starts the player on it, gives it the video through the relay, and keeps the state it tells.
private class DeviceLink(override val device: CastDevice, private val wire: CastWire) : CastLink {
    private val mutable = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = mutable
    private val alive = MutableStateFlow(true)
    override val connected: StateFlow<Boolean> = alive

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val relay = CastRelay()

    // What to do on the device, one after the other and never on the thread of the screen.
    private val jobs = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    // Where the player of the device listens, once it runs, the running of it, and the video it plays.
    private val app = MutableStateFlow<String?>(null)
    private var running: String? = null
    private val playing = MutableStateFlow<Int?>(null)
    private var before: Int? = null
    private var next = 1
    private var wanted = 0
    private var subtitles: List<PlayerTrack> = emptyList()
    private var soundIds: List<Int> = emptyList()

    suspend fun start() {
        scope.launch { listen() }
        scope.launch { for (job in jobs) quietly { job() } }
        say(Device, Joining, "CONNECT")
        ask(Device, Receiving, "LAUNCH") { put("appId", PlayerApp) }
        val address = withTimeout(StartWait) { app.first { it != null } }!!
        say(address, Joining, "CONNECT")
        scope.launch {
            while (true) {
                delay(BeatEvery)
                attempt { say(Device, Beating, "PING") }
            }
        }
        scope.launch {
            while (true) {
                delay(AskEvery)
                if (playing.value != null) attempt { ask(address, Playing, "GET_STATUS") }
            }
        }
    }

    // A connection that ended is told by the listener, so a word that could not be sent is only left out.
    private fun attempt(send: () -> Unit) {
        runCatching(send).onFailure { gone() }
    }

    private fun gone() {
        alive.value = false
    }

    private fun say(to: String, topic: String, type: String, more: JsonObjectBuilder.() -> Unit = {}) {
        val words = buildJsonObject {
            put("type", type)
            more()
        }
        wire.write(CastMessage(Me, to, topic, words.toString()))
    }

    private fun ask(to: String, topic: String, type: String, more: JsonObjectBuilder.() -> Unit = {}): Int {
        val number = synchronized(this) { next++ }
        say(to, topic, type) {
            put("requestId", number)
            more()
        }
        return number
    }

    // Asks the player of the device something about the video it plays, once there is one.
    private fun tell(type: String, more: JsonObjectBuilder.() -> Unit = {}) {
        jobs.trySend {
            val address = app.value ?: return@trySend
            val id = withTimeoutOrNull(StartWait) { playing.first { it != null } } ?: return@trySend
            attempt {
                ask(address, Playing, type) {
                    put("mediaSessionId", id)
                    more()
                }
            }
        }
    }

    private fun listen() {
        try {
            while (alive.value) {
                val message = wire.read() ?: continue
                val words = runCatching { Json.parseToJsonElement(message.text).jsonObject }.getOrNull() ?: continue
                heard(message, words)
            }
        } catch (error: Exception) {
            if (alive.value) AppLog.info(Tag, "the device is gone: ${error.message}")
        }
        gone()
    }

    private fun heard(message: CastMessage, words: JsonObject) {
        when (words.word("type")) {
            "PING" -> say(message.from, Beating, "PONG")

            "CLOSE" -> if (message.from == app.value) gone()

            "RECEIVER_STATUS" -> receiver(words["status"] as? JsonObject ?: return)

            "LAUNCH_ERROR" -> gone()

            "MEDIA_STATUS" -> for (status in (words["status"] as? JsonArray).orEmpty()) {
                media(status as? JsonObject ?: continue)
            }

            "LOAD_FAILED", "LOAD_CANCELLED", "INVALID_REQUEST" ->
                if (words.number("requestId")?.toInt() == wanted) failed(words.word("reason") ?: words.word("type"))
        }
    }

    private fun receiver(status: JsonObject) {
        (status["volume"] as? JsonObject)?.number("level")?.let { level ->
            mutable.update { it.copy(volume = (level * 100).roundToInt()) }
        }
        val apps = (status["applications"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val ours = apps.firstOrNull { it.word("appId") == PlayerApp }
        when {
            app.value == null -> if (ours != null) {
                running = ours.word("sessionId")
                app.value = ours.word("transportId")
            }

            // Something else was started on the device, or its player was closed there.
            ours == null || ours.word("sessionId") != running -> gone()
        }
    }

    private fun media(status: JsonObject) {
        val id = status.number("mediaSessionId")?.toInt() ?: return
        // While a video is on its way, words about the one before are old.
        if (id == before) return
        if (playing.value == null && status.word("playerState") == "IDLE") {
            if (status.word("idleReason") == "ERROR") failed("the device could not play it")
            return
        }
        playing.value = id
        val about = status["media"] as? JsonObject
        val tracks = (about?.get("tracks") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val active = (status["activeTrackIds"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.intOrNull }
        val sounds = tracks.filter { it.word("type") == "AUDIO" }.mapIndexedNotNull { at, one ->
            val number = one.number("trackId")?.toInt() ?: return@mapIndexedNotNull null
            PlayerTrack("cast$number", one.word("name").orEmpty(), one.word("language"), ordinal = at + 1)
        }
        if (about != null) soundIds = sounds.map { it.id.removePrefix("cast").toInt() }
        val how = status.word("playerState")
        val idle = status.word("idleReason")
        mutable.update { now ->
            now.copy(
                ready = true,
                playing = how == "PLAYING" || (how == "BUFFERING" && now.playing),
                buffering = how == "BUFFERING" || how == "LOADING",
                ended = how == "IDLE" && idle == "FINISHED",
                positionMs = when {
                    how == "IDLE" && idle == "FINISHED" -> now.durationMs
                    how == "IDLE" -> now.positionMs
                    else -> status.number("currentTime")?.let { (it * 1000).roundToLong() } ?: now.positionMs
                },
                durationMs = about?.number("duration")?.let { (it * 1000).roundToLong() } ?: now.durationMs,
                speed = status.number("playbackRate")?.toFloat()?.takeIf { it > 0f } ?: now.speed,
                audios = if (about != null) sounds else now.audios,
                audio = active.firstOrNull { it in soundIds }?.let { "cast$it" } ?: now.audio,
                problem = if (how == "IDLE" && idle == "ERROR") PlayerProblem.Failed else null,
            )
        }
    }

    private fun failed(why: String?) = mutable.update {
        it.copy(problem = PlayerProblem.Failed, message = why, buffering = false, playing = false)
    }

    override fun open(media: PlayerMedia, startMs: Long, play: Boolean) {
        before = playing.value ?: before
        playing.value = null
        subtitles = media.subtitles.filter { it.url != null }
        mutable.update {
            PlayerState(
                volume = it.volume,
                speed = it.speed,
                subtitles = subtitles,
                positionMs = startMs,
            )
        }
        jobs.trySend {
            val load = loadOf(media)
            if (load ==
                null
            ) {
                return@trySend failed("the sound of this video is kept apart, which the device cannot play")
            }
            attempt {
                wanted = ask(app.value ?: return@attempt, Playing, "LOAD") {
                    put("media", load)
                    put("autoplay", play)
                    put("currentTime", startMs / 1000.0)
                    putJsonArray("activeTrackIds") {}
                }
            }
        }
    }

    // What the device is asked to play, or null for a video it cannot put together.
    private fun loadOf(media: PlayerMedia): JsonObject? {
        val url = media.url.substringBefore("#height=").takeIf { dashHeight(media.url) != null } ?: media.url
        val kind = relay.kindOf(url, media)
        val sound =
            media.pairedAudio?.url ?: media.audios
                .firstOrNull()
                ?.url
                ?.takeIf { kind.type == HlsType && kind.silent }
        val address = when {
            sound == null -> relay.address(url, media.headers)

            kind.type != HlsType || relay.kindOf(sound, media).type != HlsType -> return null

            else -> {
                val joined = joinedPlaylist(relay.address(url, media.headers), relay.address(sound, media.headers))
                relay.made("joined.m3u8", HlsType) { joined.encodeToByteArray() }
            }
        }
        return buildJsonObject {
            put("contentId", address)
            put("streamType", "BUFFERED")
            put("contentType", kind.type)
            if (kind.pieces) {
                put("hlsSegmentFormat", "fmp4")
                put("hlsVideoSegmentFormat", "fmp4")
            }
            putJsonObject("metadata") {
                put("metadataType", 0)
                media.title?.let { put("title", it) }
            }
            put("tracks", tracksOf(media.headers))
        }
    }

    // The subtitle files, each turned into the kind the device reads when it asks for it.
    private fun tracksOf(headers: Map<String, String>) = buildJsonArray {
        subtitles.forEachIndexed { at, track ->
            val address = track.url ?: return@forEachIndexed
            add(
                buildJsonObject {
                    put("trackId", at + 1)
                    put("type", "TEXT")
                    put("subtype", "SUBTITLES")
                    put("trackContentType", "text/vtt")
                    put("name", track.label)
                    put("language", track.language ?: "und")
                    put(
                        "trackContentId",
                        relay.made("subtitle.vtt", "text/vtt") {
                            relay.bytes(address, headers)?.let { webVttOf(it.decodeToString()).encodeToByteArray() }
                        },
                    )
                },
            )
        }
    }

    override fun play() = tell("PLAY")

    override fun pause() = tell("PAUSE")

    override fun seekTo(positionMs: Long) {
        mutable.update { it.copy(positionMs = positionMs, ended = false) }
        tell("SEEK") { put("currentTime", positionMs / 1000.0) }
    }

    override fun setSpeed(speed: Float) {
        // The player of the device takes nothing outside of this.
        val rate = speed.coerceIn(0.5f, 2f)
        mutable.update { it.copy(speed = rate) }
        tell("SET_PLAYBACK_RATE") { put("playbackRate", rate) }
    }

    override fun setVolume(percent: Int) {
        val level = percent.coerceIn(0, 100)
        mutable.update { it.copy(volume = level) }
        jobs.trySend {
            attempt { ask(Device, Receiving, "SET_VOLUME") { putJsonObject("volume") { put("level", level / 100.0) } } }
        }
    }

    override fun selectSubtitle(id: String?) {
        mutable.update { it.copy(subtitle = id) }
        chooseTracks()
    }

    override fun selectAudio(id: String) {
        mutable.update { it.copy(audio = id) }
        chooseTracks()
    }

    private fun chooseTracks() {
        val now = mutable.value
        val sound = now.audio?.removePrefix("cast")?.toIntOrNull()
        val words = subtitles.indexOfFirst { it.id == now.subtitle }.takeIf { it >= 0 }?.plus(1)
        tell("EDIT_TRACKS_INFO") { putJsonArray("activeTrackIds") { listOfNotNull(sound, words).forEach { add(it) } } }
    }

    override fun close() {
        alive.value = false
        scope.cancel()
        // The last words still go out on a thread of their own, as the caller may be the screen.
        CoroutineScope(Dispatchers.IO).launch {
            quietly { ask(Device, Receiving, "STOP") { running?.let { put("sessionId", it) } } }
            wire.close()
            relay.close()
        }
    }
}

private fun JsonObject.word(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.number(name: String): Double? = (this[name] as? JsonPrimitive)?.doubleOrNull
