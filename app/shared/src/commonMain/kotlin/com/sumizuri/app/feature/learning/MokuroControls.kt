package com.sumizuri.app.feature.learning

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.sumizuri.app.data.learning.VolumeInfo
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.input.AppTextField
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.*

@Composable
internal fun MokuroControls(queue: RecognitionQueue) = key(queue) {
    var selected by remember { mutableStateOf<VolumeInfo?>(null) }
    var deleting by remember { mutableStateOf(false) }
    queue.mapped?.let {
        Text(stringResource(Res.string.mokuro_range, it.name, it.first, it.first + queue.total - 1))
    }
    for (volume in queue.volumes) {
        Row {
            TextButton({
                selected = volume
                deleting = false
            }, Modifier.weight(1f), enabled = volume.count >= queue.total && !queue.loading) {
                Text(stringResource(Res.string.mokuro_volume, volume.name, volume.count))
            }
            TextButton({
                selected = volume
                deleting = true
            }, enabled = !queue.loading) { Text(stringResource(Res.string.remove)) }
        }
    }
    selected?.let { volume ->
        VolumeDialog(queue, volume, deleting) { selected = null }
    }
}

@Composable
internal fun VolumeDialog(
    queue: RecognitionQueue,
    volume: VolumeInfo,
    deleting: Boolean,
    close: () -> Unit,
) = key(queue, volume) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var start by remember(volume) { mutableStateOf("1") }
    val first = start.toIntOrNull() ?: 0
    val valid = first in 1..(volume.count - queue.total + 1)
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(stringResource(Res.string.mokuro_volume, volume.name, volume.count)) },
        text = {
            Column {
                if (deleting) {
                    Text(stringResource(Res.string.mokuro_delete))
                } else {
                    AppTextField(start, { start = it }, singleLine = true, label = {
                        Text(stringResource(Res.string.mokuro_start))
                    })
                    if (valid) {
                        Text(
                            stringResource(Res.string.mokuro_range, volume.name, first, first + queue.total - 1),
                        )
                    }
                }
                if (failed) Text(stringResource(Res.string.learn_mokuro_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                busy = true
                scope.launch {
                    try {
                        if (deleting) queue.remove(volume) else queue.choose(volume, first)
                        close()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        busy = false
                    }
                }
            }, enabled = !busy && (deleting || valid)) {
                Text(stringResource(if (deleting) Res.string.remove else Res.string.save))
            }
        },
        dismissButton = { TextButton({ close() }, enabled = !busy) { Text(stringResource(Res.string.cancel)) } },
    )
}
