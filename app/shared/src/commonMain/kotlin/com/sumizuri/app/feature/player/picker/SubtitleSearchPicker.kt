package com.sumizuri.app.feature.player.picker

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.subtitles.FoundSubtitle
import com.sumizuri.app.data.subtitles.SubtitlesRefused
import com.sumizuri.app.data.text.deviceLanguage
import com.sumizuri.app.feature.player.SessionState
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.player_subtitle_failed
import com.sumizuri.app.shared.resources.player_subtitle_limit
import com.sumizuri.app.shared.resources.player_subtitle_need_key
import com.sumizuri.app.shared.resources.player_subtitle_none
import com.sumizuri.app.shared.resources.player_subtitle_online
import com.sumizuri.app.shared.resources.player_subtitle_refused
import com.sumizuri.app.shared.resources.player_subtitle_searching
import com.sumizuri.app.shared.resources.shortcut_search
import com.sumizuri.app.ui.kit.input.AppTextField
import com.sumizuri.app.ui.text.languageName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// Subtitles from the internet: a field with the name of the show and the number of the episode, and the files found for it. A tap gets one and turns it on.
@Composable
internal fun SubtitleSearchPicker(state: SessionState, calls: PickerCalls) {
    val service = LocalAppContainer.current.onlineSubtitles
    val ready by service.ready.collectAsStateWithLifecycle(null)
    val episode = state.episode
        ?.number
        ?.toString()
        ?.removeSuffix(".0")
    var typed by remember { mutableStateOf(listOfNotNull(state.titleName, episode).joinToString(" ")) }
    var asked by remember { mutableIntStateOf(0) }
    var found by remember { mutableStateOf(emptyList<FoundSubtitle>()) }
    var word by remember { mutableStateOf<StringResource?>(null) }
    var taking by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    val languages = listOf(state.prefs.subtitleLanguage.ifEmpty { deviceLanguage() }, "en")
    LaunchedEffect(asked, ready) {
        if (ready != true || typed.isBlank()) return@LaunchedEffect
        found = emptyList()
        word = Res.string.player_subtitle_searching
        word = trying {
            found = service.search(typed, languages)
            if (found.isEmpty()) Res.string.player_subtitle_none else null
        }
    }
    fun take(one: FoundSubtitle) {
        if (taking != null) return
        taking = one.id
        scope.launch {
            word = trying {
                val file = service.take(one)
                calls.onClose()
                calls.session.loadSubtitle(file.toString(), one.name)
                null
            }
            taking = null
        }
    }
    val lines = found.map { one ->
        Line(
            Icons.Outlined.Subtitles,
            one.name,
            { take(one) },
            subtitle = languageName(one.language),
            value = one.taken.takeIf { it > 0 }?.toString(),
        )
    }
    val field: (@Composable () -> Unit)? = if (ready != true) {
        null
    } else {
        {
            AppTextField(
                typed,
                { typed = it },
                Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { asked++ }),
                trailingIcon = {
                    IconButton({ asked++ }) { Icon(Icons.Outlined.Search, stringResource(Res.string.shortcut_search)) }
                },
            )
        }
    }
    PickerPanel(stringResource(Res.string.player_subtitle_online), calls.onClose, top = field) {
        val note = if (ready == false) Res.string.player_subtitle_need_key else word
        if (note != null) item { Note(stringResource(note)) }
        lines(lines)
    }
}

// Asks the service, and gives the words for what went wrong, or what the asking itself has to say.
internal suspend fun trying(ask: suspend () -> StringResource?): StringResource? = try {
    ask()
} catch (error: CancellationException) {
    throw error
} catch (error: SubtitlesRefused) {
    if (error.overLimit) Res.string.player_subtitle_limit else Res.string.player_subtitle_refused
} catch (_: Exception) {
    Res.string.player_subtitle_failed
}
