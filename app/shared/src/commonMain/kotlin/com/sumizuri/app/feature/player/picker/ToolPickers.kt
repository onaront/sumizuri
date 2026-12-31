package com.sumizuri.app.feature.player.picker

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.BedtimeOff
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.feature.player.ToolState
import com.sumizuri.app.feature.player.formatTime
import com.sumizuri.app.playback.AspectMode
import com.sumizuri.app.playback.cast.CastingEngine
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.player_cast
import com.sumizuri.app.shared.resources.player_fit
import com.sumizuri.app.shared.resources.player_forget_show
import com.sumizuri.app.shared.resources.player_frame_back
import com.sumizuri.app.shared.resources.player_frame_on
import com.sumizuri.app.shared.resources.player_log_hide
import com.sumizuri.app.shared.resources.player_log_show
import com.sumizuri.app.shared.resources.player_repeat
import com.sumizuri.app.shared.resources.player_repeat_on
import com.sumizuri.app.shared.resources.player_repeat_pick_end
import com.sumizuri.app.shared.resources.player_settings_title
import com.sumizuri.app.shared.resources.player_sleep
import com.sumizuri.app.shared.resources.player_sleep_end
import com.sumizuri.app.shared.resources.player_sleep_left
import com.sumizuri.app.shared.resources.player_sleep_minutes
import com.sumizuri.app.shared.resources.player_sleep_off
import com.sumizuri.app.shared.resources.player_snapshot
import com.sumizuri.app.ui.language.stringResource

// How long the sleep timer can wait, in minutes.
internal val SleepMinutes = listOf(10, 20, 30, 45, 60, 90, 120)

// What the sleep timer is set to, in words, or null while it is off.
@Composable
internal fun sleepWord(tools: ToolState): String? = when {
    tools.sleepAtEnd -> stringResource(Res.string.player_sleep_end)
    tools.sleepAt != null -> stringResource(Res.string.player_sleep_left, minutesLeft(tools.sleepAt))
    else -> null
}

private fun minutesLeft(at: Long): Int = ((at - nowMillis() + 59_999) / 60_000).toInt().coerceAtLeast(1)

// What has no button of its own in the island, so nothing is offered twice.
@Composable
internal fun SettingsPicker(aspect: AspectMode, logShown: Boolean, calls: PickerCalls) {
    val tools by calls.session.tools.state
        .collectAsStateWithLifecycle()
    val engine = calls.session.playing
    val from = tools.repeatFrom
    val to = tools.repeatTo
    val device = (engine as? CastingEngine)
        ?.casting
        ?.collectAsStateWithLifecycle()
        ?.value
        ?.device
    val lines = listOfNotNull(
        Line(
            if (device == null) Icons.Outlined.Cast else Icons.Outlined.CastConnected,
            stringResource(Res.string.player_cast),
            { calls.onOpen(Picker.Cast) },
            value = device?.name,
            opens = true,
        ),
        Line(
            Icons.Outlined.AspectRatio,
            stringResource(Res.string.player_fit),
            calls.onFit,
            value = stringResource(aspect.label),
            opens = true,
        ),
        Line(
            Icons.Outlined.Bedtime,
            stringResource(Res.string.player_sleep),
            { calls.onOpen(Picker.Sleep) },
            value = sleepWord(tools),
            opens = true,
        ),
        Line(
            Icons.Outlined.Repeat,
            stringResource(Res.string.player_repeat),
            calls.session.tools::markRepeat,
            subtitle = when {
                from == null -> null
                to == null -> stringResource(Res.string.player_repeat_pick_end, formatTime(from))
                else -> stringResource(Res.string.player_repeat_on, formatTime(from), formatTime(to))
            },
            selected = to != null,
        ),
        Line(Icons.Outlined.SkipPrevious, stringResource(Res.string.player_frame_back), { engine.stepFrame(false) }),
        Line(Icons.Outlined.SkipNext, stringResource(Res.string.player_frame_on), { engine.stepFrame(true) }),
        Line(Icons.Outlined.CameraAlt, stringResource(Res.string.player_snapshot), calls.onSnapshot),
        Line(Icons.Outlined.RestartAlt, stringResource(Res.string.player_forget_show), calls.session.picks::forget)
            .takeIf { calls.session.picksKept },
        Line(
            Icons.Outlined.Terminal,
            stringResource(if (logShown) Res.string.player_log_hide else Res.string.player_log_show),
            calls.onToggleLog,
        ),
    )
    PickerPanel(stringResource(Res.string.player_settings_title), calls.onClose) { lines(lines) }
}

// When the video stops by itself.
@Composable
internal fun SleepPicker(calls: PickerCalls) {
    val tools by calls.session.tools.state
        .collectAsStateWithLifecycle()
    fun pick(set: () -> Unit) {
        set()
        calls.onClose()
    }
    val lines = listOf(
        Line(
            Icons.Outlined.BedtimeOff,
            stringResource(Res.string.player_sleep_off),
            { pick { calls.session.tools.sleepIn(null) } },
            selected = tools.sleepAt == null && !tools.sleepAtEnd,
        ),
        Line(
            Icons.Outlined.Bedtime,
            stringResource(Res.string.player_sleep_end),
            { pick(calls.session.tools::sleepAtEnd) },
            selected = tools.sleepAtEnd,
        ),
    ) + SleepMinutes.map { minutes ->
        Line(
            Icons.Outlined.Timelapse,
            stringResource(Res.string.player_sleep_minutes, minutes),
            { pick { calls.session.tools.sleepIn(minutes) } },
        )
    }
    PickerPanel(stringResource(Res.string.player_sleep), calls.onClose) { lines(lines) }
}
