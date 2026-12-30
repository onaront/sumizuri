package com.sumizuri.app.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.download.onUnmeteredNetwork
import com.sumizuri.app.data.model.player.DataSaver
import com.sumizuri.app.data.model.player.PlayerPrefs
import com.sumizuri.app.feature.player.overlay.subtitleStyle
import com.sumizuri.app.playback.AspectMode
import com.sumizuri.app.playback.PlayerEngine
import com.sumizuri.app.playback.PlayerSurface
import com.sumizuri.app.playback.PlayerTuning
import com.sumizuri.app.playback.cast.CastingEngine
import com.sumizuri.app.playback.touchPlayer
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.player_cast_on
import org.jetbrains.compose.resources.stringResource

// The picture of the video with the light around it, which only shows where bars are left around the picture.
@Composable
internal fun PlayerPicture(engine: PlayerEngine, prefs: PlayerPrefs, aspect: AspectMode) {
    if (engine is CastingEngine) {
        val link by engine.casting.collectAsState()
        PlayerPicture(engine.local, prefs, aspect)
        link?.let { PlaysElsewhere(it.device.name) }
        return
    }
    val ambient by engine.ambient.collectAsState()
    val lit = prefs.ambient && aspect == AspectMode.Fit
    LaunchedEffect(lit) { engine.setAmbient(lit) }
    if (lit) AmbientGlow(ambient, Modifier.fillMaxSize())
    PlayerSurface(engine, aspect, Modifier.fillMaxSize())
}

// What stands in place of the picture while a TV shows it.
@Composable
private fun PlaysElsewhere(device: String) = Column(
    Modifier.fillMaxSize().background(Color.Black),
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(Icons.Outlined.CastConnected, null, Modifier.size(56.dp), tint = Color.White.copy(alpha = 0.8f))
    Text(
        stringResource(Res.string.player_cast_on, device),
        color = Color.White.copy(alpha = 0.8f),
        style = MaterialTheme.typography.titleMedium,
    )
}

// Whether videos are asked for in a lighter quality now.
internal fun PlayerPrefs.savesData(): Boolean = when (dataSaver) {
    DataSaver.Off -> false
    DataSaver.Metered -> !onUnmeteredNetwork()
    DataSaver.Always -> true
}

// Tells the engine how the person set it, at the start and whenever that changes.
@Composable
internal fun TunesPlayer(engine: PlayerEngine, prefs: PlayerPrefs) {
    val tuning = PlayerTuning(
        prefs.bufferSeconds,
        prefs.savesData(),
        prefs.evenSound,
        prefs.sharpness,
        prefs.widestPicture,
    )
    LaunchedEffect(engine, tuning) { engine.setTuning(tuning) }
    val style = prefs.subtitleStyle()
    LaunchedEffect(engine, style) { engine.setSubtitleStyle(style) }
}

// The mouse over the player: its wheel sets the volume, and a move brings the controls back.
internal fun Modifier.playerMouse(onWheel: (up: Boolean) -> Unit, onMove: () -> Unit): Modifier =
    pointerInput(touchPlayer) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (touchPlayer) continue
                val wheel = event.changes
                    .first()
                    .scrollDelta.y
                if (event.type == PointerEventType.Scroll) onWheel(wheel < 0)
                if (event.type == PointerEventType.Move) onMove()
            }
        }
    }
