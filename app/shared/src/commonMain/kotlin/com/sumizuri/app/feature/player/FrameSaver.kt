package com.sumizuri.app.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.sumizuri.app.playback.PlayerEngine
import com.sumizuri.app.ui.kit.input.rememberFileSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.SYSTEM

// Marks a system may not take in the name of a file.
private val Unsafe = Regex("[\\\\/:*?\"<>|]")

// Gives a way to save the picture that shows now where the person picks, named by the show, the episode and the time.
@Composable
internal fun rememberFrameSaver(session: PlayerSession, engine: PlayerEngine): () -> Unit {
    val scope = rememberCoroutineScope()
    val save = rememberFileSaver { }
    return remember(session, engine, save) {
        {
            scope.launch {
                val at = formatTime(engine.state.value.positionMs).replace(':', '.')
                val picture = engine.snapshot()
                if (picture == null) {
                    session.log.add("The picture could not be read", problem = true)
                    return@launch
                }
                val name = "${session.state.value.playingName ?: "Sumizuri"} $at.png".replace(Unsafe, " ")
                val file = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "sumizuri_frame.png"
                withContext(Dispatchers.IO) { FileSystem.SYSTEM.write(file) { write(picture) } }
                save(name, file)
            }
        }
    }
}
