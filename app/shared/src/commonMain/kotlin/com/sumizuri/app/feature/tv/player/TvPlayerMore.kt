package com.sumizuri.app.feature.tv.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.subtitles.FoundSubtitle
import com.sumizuri.app.data.text.deviceLanguage
import com.sumizuri.app.feature.player.SessionState
import com.sumizuri.app.feature.player.overlay.speedText
import com.sumizuri.app.feature.player.picker.Picker
import com.sumizuri.app.feature.player.picker.SleepMinutes
import com.sumizuri.app.feature.player.picker.delayText
import com.sumizuri.app.feature.player.picker.sleepWord
import com.sumizuri.app.feature.player.picker.trying
import com.sumizuri.app.playback.AspectMode
import com.sumizuri.app.playback.PlayerState
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.anime_study
import com.sumizuri.app.shared.resources.player_forget_show
import com.sumizuri.app.shared.resources.player_group_picture
import com.sumizuri.app.shared.resources.player_sleep
import com.sumizuri.app.shared.resources.player_sleep_end
import com.sumizuri.app.shared.resources.player_sleep_minutes
import com.sumizuri.app.shared.resources.player_sleep_off
import com.sumizuri.app.shared.resources.player_speed
import com.sumizuri.app.shared.resources.player_subtitle_need_key
import com.sumizuri.app.shared.resources.player_subtitle_none
import com.sumizuri.app.shared.resources.player_subtitle_online
import com.sumizuri.app.shared.resources.player_subtitle_searching
import com.sumizuri.app.shared.resources.player_subtitles
import com.sumizuri.app.shared.resources.player_timing_less
import com.sumizuri.app.shared.resources.player_timing_more
import com.sumizuri.app.shared.resources.player_timing_reset
import com.sumizuri.app.shared.resources.player_timing_value
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.text.languageName
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Duration.Companion.milliseconds

// How far one press moves the subtitles or the sound.
private const val TimingStepMs = 100L

// What has no button of its own on a TV: how the picture fits, the speed, the sleep timer, and going back to the usual picks.
@Composable
internal fun moreCards(state: SessionState, player: PlayerState, calls: StripCalls): List<StripCard> {
    val session = calls.session
    val tools by session.tools.state.collectAsStateWithLifecycle()
    val aspect = state.prefs.aspect
    val modes = AspectMode.entries
    return listOfNotNull(
        StripCard("study", stringResource(Res.string.anime_study), null, false) { calls.study() },
        StripCard("fit", stringResource(Res.string.player_group_picture), stringResource(aspect.label), false) {
            session.picks.fit(modes[(aspect.ordinal + 1) % modes.size])
        },
        StripCard("speed", stringResource(Res.string.player_speed), speedText(player.speed) + "×", false) {
            calls.onOpen(Picker.Speed)
        },
        StripCard(
            "sleep",
            stringResource(Res.string.player_sleep),
            sleepWord(tools) ?: stringResource(Res.string.player_sleep_off),
            false,
        ) { calls.onOpen(Picker.Sleep) },
        StripCard("forget", stringResource(Res.string.player_forget_show), null, false) {
            session.picks.forget()
            calls.onClose()
        }.takeIf { session.picksKept },
    )
}

// When the video stops by itself.
@Composable
internal fun sleepCards(calls: StripCalls): List<StripCard> {
    val tools by calls.session.tools.state
        .collectAsStateWithLifecycle()
    val off = stringResource(Res.string.player_sleep_off)
    val end = stringResource(Res.string.player_sleep_end)
    fun card(key: String, name: String, chosen: Boolean, set: () -> Unit) = StripCard(key, name, null, chosen) {
        set()
        calls.onClose()
    }
    return listOf(
        card("off", off, tools.sleepAt == null && !tools.sleepAtEnd) { calls.session.tools.sleepIn(null) },
        card("end", end, tools.sleepAtEnd) { calls.session.tools.sleepAtEnd() },
    ) + SleepMinutes.map { minutes ->
        card("$minutes", stringResource(Res.string.player_sleep_minutes, minutes), false) {
            calls.session.tools.sleepIn(minutes)
        }
    }
}

// Moves the subtitles or the sound a tenth of a second at a press. The row stays open, so the change can be seen at once.
@Composable
internal fun timingCards(title: String, ms: Long, onSet: (Long) -> Unit): List<StripCard> {
    val now = stringResource(Res.string.player_timing_value, delayText(ms))
    return listOf(
        StripCard("earlier", stringResource(Res.string.player_timing_less), title, false) { onSet(ms - TimingStepMs) },
        StripCard("later", stringResource(Res.string.player_timing_more), title, false) { onSet(ms + TimingStepMs) },
        StripCard("zero", now, stringResource(Res.string.player_timing_reset), false) { onSet(0) },
    )
}

// Subtitles from the internet, looked for by the name of the show and the number of the episode as the row opens. OK gets one and turns it on.
@Composable
internal fun TvSubtitleSearch(state: SessionState, first: FocusRequester, calls: StripCalls) {
    val service = LocalAppContainer.current.onlineSubtitles
    val ready by service.ready.collectAsStateWithLifecycle(null)
    val number = state.episode
        ?.number
        ?.toString()
        ?.removeSuffix(".0")
    val asked = listOfNotNull(state.titleName, number).joinToString(" ")
    var found by remember { mutableStateOf(emptyList<FoundSubtitle>()) }
    var word by remember { mutableStateOf<StringResource?>(null) }
    var taking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val languages = listOf(state.prefs.subtitleLanguage.ifEmpty { deviceLanguage() }, "en")
    LaunchedEffect(asked, ready) {
        when (ready) {
            null -> return@LaunchedEffect

            false -> word = Res.string.player_subtitle_need_key

            true -> {
                word = Res.string.player_subtitle_searching
                word = trying {
                    found = service.search(asked, languages)
                    Res.string.player_subtitle_none.takeIf { found.isEmpty() }
                }
            }
        }
    }
    // The first file takes the focus once they are there, as nothing held it while they were looked for.
    LaunchedEffect(found) {
        if (found.isEmpty()) return@LaunchedEffect
        delay(80.milliseconds)
        quietly { first.requestFocus() }
    }
    fun take(one: FoundSubtitle) {
        if (taking) return
        taking = true
        scope.launch {
            word = trying {
                val file = service.take(one)
                calls.onClose()
                calls.session.loadSubtitle(file.toString(), one.name)
                null
            }
            taking = false
        }
    }
    // With nothing to pick yet one card says why, and OK on it goes back to the subtitles.
    val cards = found.map { one -> StripCard("${one.id}", one.name, languageName(one.language), false) { take(one) } }
    val back = StripCard("back", stringResource(Res.string.player_subtitles), null, false) {
        calls.onOpen(Picker.Subtitles)
    }
    Column(Modifier.padding(top = 14.dp)) {
        StripTitle(
            listOfNotNull(stringResource(Res.string.player_subtitle_online), word?.let { stringResource(it) })
                .joinToString("  ·  "),
        )
        CardRow(cards.ifEmpty { listOf(back) }, first)
    }
}
