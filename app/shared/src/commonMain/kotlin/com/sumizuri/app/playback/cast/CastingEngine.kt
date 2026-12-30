package com.sumizuri.app.playback.cast

import com.sumizuri.app.data.work.BusyHandle
import com.sumizuri.app.data.work.BusyKind
import com.sumizuri.app.data.work.BusyWork
import com.sumizuri.app.playback.NowPlaying
import com.sumizuri.app.playback.PlayerEngine
import com.sumizuri.app.playback.PlayerMedia
import com.sumizuri.app.playback.PlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

// The engine of this device with a second place to play: while a TV is connected everything the player asks goes to it, and it comes back here at the same place after.
class CastingEngine(val local: PlayerEngine, private val scope: CoroutineScope) : PlayerEngine by local {
    private val link = MutableStateFlow<CastLink?>(null)

    // The device that plays now, or null while it plays here.
    val casting: StateFlow<CastLink?> = link
    override val state: StateFlow<PlayerState> = PlaceState(link, local.state)

    private var media: PlayerMedia? = null
    private var speed = 1f
    private var nowPlaying: NowPlaying? = null
    private var watch: Job? = null
    private var busy: BusyHandle? = null

    // Goes on playing on a device from where the video is here. It fails when the device does not answer.
    suspend fun castTo(device: CastDevice) {
        if (link.value?.device?.id == device.id) return
        val next = connectCast(device)
        val before = state.value
        link.value?.let { leave(it) }
        local.pause()
        media?.let { next.open(it, before.positionMs, before.playing) }
        if (speed != 1f) next.setSpeed(speed)
        link.value = next
        local.setNowPlaying(null)
        busy = BusyWork.begin(BusyKind.Casting, onStop = ::stopCasting, detail = { device.name })
        watch = scope.launch {
            next.connected.first { !it }
            if (link.value === next) comeBack(next)
        }
    }

    // Plays here again, paused at the place the device got to.
    fun stopCasting() {
        link.value?.let(::comeBack)
    }

    private fun comeBack(from: CastLink) {
        val at = from.state.value.positionMs
        link.value = null
        leave(from)
        media?.let { local.open(it, at, play = false) }
        local.setNowPlaying(nowPlaying)
    }

    private fun leave(from: CastLink) {
        watch?.cancel()
        busy?.end()
        busy = null
        from.close()
    }

    override fun open(media: PlayerMedia, startMs: Long, play: Boolean) {
        this.media = media
        link.value?.open(media, startMs, play) ?: local.open(media, startMs, play)
    }

    override fun play() = link.value?.play() ?: local.play()

    override fun pause() = link.value?.pause() ?: local.pause()

    override fun seekTo(positionMs: Long) = link.value?.seekTo(positionMs) ?: local.seekTo(positionMs)

    override fun setSpeed(speed: Float) {
        this.speed = speed
        link.value?.setSpeed(speed)
        local.setSpeed(speed)
    }

    override fun setVolume(percent: Int) = link.value?.setVolume(percent) ?: local.setVolume(percent)

    override fun selectSubtitle(id: String?) = link.value?.selectSubtitle(id) ?: local.selectSubtitle(id)

    override fun selectAudio(id: String) = link.value?.selectAudio(id) ?: local.selectAudio(id)

    override fun stepFrame(forward: Boolean) {
        if (link.value == null) local.stepFrame(forward)
    }

    override suspend fun snapshot(): ByteArray? = if (link.value == null) local.snapshot() else null

    override fun setNowPlaying(playing: NowPlaying?) {
        nowPlaying = playing
        if (link.value == null) local.setNowPlaying(playing)
    }

    // Lets go of the device when the player is left. The engine of this device is let go by whoever made it.
    fun leaveDevice() {
        val from = link.value ?: return
        link.value = null
        leave(from)
    }

    override fun release() {
        leaveDevice()
        local.release()
    }
}

// The state of whichever place plays now, read straight from it so an answer is never an old one of the other.
@OptIn(ExperimentalForInheritanceCoroutinesApi::class, ExperimentalCoroutinesApi::class)
private class PlaceState(private val link: StateFlow<CastLink?>, private val here: StateFlow<PlayerState>) :
    StateFlow<PlayerState> {
    override val value: PlayerState get() = link.value?.state?.value ?: here.value
    override val replayCache: List<PlayerState> get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<PlayerState>): Nothing {
        link.flatMapLatest { it?.state ?: here }.distinctUntilChanged().collect(collector)
        error("a state never ends")
    }
}
