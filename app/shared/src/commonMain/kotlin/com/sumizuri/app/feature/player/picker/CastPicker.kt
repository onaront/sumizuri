package com.sumizuri.app.feature.player.picker

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.net.HomeAccess
import com.sumizuri.app.playback.cast.CastDevice
import com.sumizuri.app.playback.cast.CastingEngine
import com.sumizuri.app.playback.cast.SystemCastButton
import com.sumizuri.app.playback.cast.castInside
import com.sumizuri.app.playback.cast.findCastDevices
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.player_cast
import com.sumizuri.app.shared.resources.player_cast_failed
import com.sumizuri.app.shared.resources.player_cast_joining
import com.sumizuri.app.shared.resources.player_cast_looking
import com.sumizuri.app.shared.resources.player_cast_stop
import com.sumizuri.app.shared.resources.player_cast_system
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

// The TVs on the home network to play on, which come up as they answer. An iPhone shows the button of its system instead.
@Composable
internal fun CastPicker(calls: PickerCalls) {
    val engine = calls.session.playing as? CastingEngine
    if (!castInside || engine == null) {
        PickerPanel(stringResource(Res.string.player_cast), calls.onClose) {
            item {
                Note(stringResource(Res.string.player_cast_system))
                SystemCastButton(Modifier.padding(12.dp).size(48.dp))
            }
        }
        return
    }
    val link by engine.casting.collectAsStateWithLifecycle()
    var devices by remember { mutableStateOf(emptyList<CastDevice>()) }
    var joining by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        HomeAccess.ask()
        findCastDevices().collect { devices = it }
    }
    fun join(device: CastDevice) {
        if (joining != null) return
        joining = device.id
        failed = null
        scope.launch {
            try {
                engine.castTo(device)
                calls.onClose()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                failed = device.id
            }
            joining = null
        }
    }
    val lines = devices.map { device ->
        val here = device.id == link?.device?.id
        Line(
            if (here) Icons.Outlined.CastConnected else Icons.Outlined.Tv,
            device.name,
            { join(device) },
            subtitle = when (device.id) {
                joining -> stringResource(Res.string.player_cast_joining)
                failed -> stringResource(Res.string.player_cast_failed)
                else -> device.model
            },
            selected = here,
        )
    } + listOfNotNull(
        Line(Icons.Outlined.StopCircle, stringResource(Res.string.player_cast_stop), {
            engine.stopCasting()
            calls.onClose()
        }).takeIf { link != null },
    )
    PickerPanel(stringResource(Res.string.player_cast), calls.onClose) {
        lines(lines)
        if (devices.isEmpty()) item { Note(stringResource(Res.string.player_cast_looking)) }
    }
}

// A line of plain words in a panel.
@Composable
internal fun Note(text: String) = Text(
    text,
    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)
