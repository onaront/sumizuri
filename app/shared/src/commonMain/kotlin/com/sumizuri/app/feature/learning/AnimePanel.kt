package com.sumizuri.app.feature.learning

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.learning.network.*
import com.sumizuri.app.feature.player.PlayerSession
import com.sumizuri.app.feature.player.mediaOf
import com.sumizuri.app.playback.*
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.input.*
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.*

internal fun lineBlock(text: String) = Bubble(0f, 0f, 1f, 1f, text, false)

@Composable
internal fun AnimePanel(a: AnimeStudy, session: PlayerSession, player: PlayerState, tv: Boolean) {
    val video = a.state.current ?: return
    var second by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    var search by remember { mutableStateOf(a.state.titleName) }
    var options by remember { mutableStateOf<List<SubtitleChoice>>(emptyList()) }
    var entry by remember { mutableStateOf<Long?>(null) }
    var page by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf(false) }
    val token = a.options.jimaku
    val episode = a.state.episode?.number?.toInt()?.takeIf { it > 0 }
    fun load(action: suspend () -> Unit) {
        problem = false
        a.request {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                problem = true
            }
        }
    }
    fun install(name: String, read: suspend () -> String) {
        val target = second
        load {
            val track = withContext(Dispatchers.Default) { studyTrack(name, read()) }
            a.select(track, target)
            page = 0
        }
    }
    val pick = rememberFilePicker(FileKind.Subtitles) { path ->
        if (a.panel) install(path.name) { checkNotNull(fetchBytes("file://" + path.toString(), emptyMap())).decodeToString() }
    }
    val track = if (second) a.secondary else a.primary
    val cues = track?.cues ?: if (second) emptyList() else a.history
    val filtered = remember(cues, filter) { cues.filter { it.text.contains(filter, ignoreCase = true) } }
    val tracks = mediaOf(video, session.studyTracks, a.state.playingName).subtitles
    val lines = buildList {
        val main = a.primary?.at(player.positionMs) ?: player.caption
        if (main.isNotBlank()) add(RemoteLine(lineBlock(main), a.primary))
        val other = a.secondary?.at(player.positionMs).orEmpty()
        if (other.isNotBlank()) add(RemoteLine(lineBlock(other), a.secondary))
        a.frame?.let { image -> image.blocks.take(100).forEach { add(RemoteLine(it, null, image)) } }
    }
    Dialog(onDismissRequest = a::closePanel) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(12.dp).fillMaxWidth().heightIn(max = 570.dp)) {
                Row {
                    Text(
                        stringResource(Res.string.anime_study),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    TextButton(a::closePanel) { Text(stringResource(Res.string.close)) }
                }
                if (a.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (problem) Text(stringResource(Res.string.anime_load_failed), color = MaterialTheme.colorScheme.error)
                LazyColumn(Modifier.weight(1f, fill = false), state = rememberLazyListState()) {
                    item {
                        FlowRow {
                            for ((i, label) in listOf(
                                Res.string.anime_tracks,
                                Res.string.anime_transcript,
                                Res.string.anime_jimaku_title,
                            ).withIndex()) {
                                TextButton({
                                    page = i
                                    problem = false
                                }, enabled = page != i && !a.busy) { Text(stringResource(label)) }
                            }
                        }
                        Row {
                            FilterChip(!second, {
                                second = false
                            }, { Text(stringResource(Res.string.anime_primary)) }, enabled = !a.busy)
                            Spacer(Modifier.width(8.dp))
                            FilterChip(second, {
                                second = true
                            }, { Text(stringResource(Res.string.anime_secondary)) }, enabled = !a.busy)
                        }
                    }
                    when (page) {
                        0 -> {
                            if (tv) items(lines) { line -> RemoteWords(a, line) }
                            item {
                                Text(
                                    track?.name ?: stringResource(if (second) Res.string.anime_off else Res.string.anime_current),
                                )
                                CaptionControls(a, second)
                                if (track != null) {
                                    Row {
                                        TextButton({
                                            a.select(track.copy(shift = track.shift - 100), second)
                                        }) { Text("−100 ms") }
                                        TextButton({ a.select(track.copy(shift = 0), second) }) { Text("${track.shift} ms") }
                                        TextButton({
                                            a.select(track.copy(shift = track.shift + 100), second)
                                        }) { Text("+100 ms") }
                                    }
                                    TextButton({
                                        a.select(null, second)
                                    }) { Text(stringResource(if (second) Res.string.anime_off else Res.string.anime_current)) }
                                }
                                TextButton({ pick() }, enabled = !a.busy) { Text(stringResource(Res.string.anime_import)) }
                            }
                            items(tracks) { choice ->
                                TextButton({
                                    install(choice.label) {
                                        checkNotNull(fetchBytes(checkNotNull(choice.url), video.headers)).decodeToString()
                                    }
                                }, enabled = !a.busy) { Text(choice.label) }
                            }
                            item {
                                HorizontalDivider()
                                TextButton({
                                    a.showCaptions = !a.showCaptions
                                }) { Text(stringResource(if (a.showCaptions) Res.string.anime_hide else Res.string.anime_show)) }
                                if (a.frame != null || a.scanning ||
                                    a.live
                                ) {
                                    TextButton({ a.stopScan() }) { Text(stringResource(Res.string.anime_stop)) }
                                }
                                val config = effectiveOcr(a.study.profile.ocr, a.privateMode)
                                if (config.engine != OcrEngine.Mokuro) {
                                    if (config.uploadAllowed) Text(stringResource(Res.string.anime_upload))
                                    FlowRow {
                                        Button({ a.startScan(false) }) { Text(stringResource(Res.string.anime_scan)) }
                                        TextButton({ a.startScan(true) }) { Text(stringResource(Res.string.anime_live)) }
                                    }
                                }
                            }
                        }

                        1 -> {
                            item {
                                AppTextField(filter, {
                                    filter = it
                                }, singleLine = true, label = { Text(stringResource(Res.string.anime_filter)) })
                            }
                            if (track == null) item { Text(stringResource(Res.string.anime_recent)) }
                            items(filtered) { cue ->
                                val time = (cue.startMs + (track?.shift ?: 0)).coerceAtLeast(0)
                                TextButton({
                                    a.engine.seekTo(time)
                                    a.closePanel()
                                }) { Text(timeLabel(time) + "   " + cue.text) }
                            }
                        }

                        else -> {
                            item {
                                if (token.isBlank() || a.privateMode) {
                                    Text(stringResource(Res.string.anime_jimaku_help))
                                } else {
                                    AppTextField(search, { search = it }, singleLine = true, label = { Text("Jimaku") })
                                    FlowRow {
                                        Button({
                                            load {
                                                entry = null
                                                options = a.service.jimakuSearch(token, search)
                                                problem =
                                                    options.isEmpty()
                                            }
                                        }, enabled = !a.busy && search.isNotBlank()) {
                                            Text(stringResource(Res.string.anime_search))
                                        }
                                        entry?.let { id ->
                                            TextButton({
                                                load {
                                                    options = a.service.jimakuFiles(token, id, null)
                                                    problem =
                                                        options.isEmpty()
                                                }
                                            }, enabled = !a.busy) { Text(stringResource(Res.string.anime_all)) }
                                        }
                                    }
                                }
                            }
                            items(options) { option ->
                                TextButton({
                                    val id = option.id
                                    if (id != null) {
                                        load {
                                            entry = id
                                            options = a.service.jimakuFiles(token, id, episode)
                                            problem = options.isEmpty()
                                        }
                                    } else {
                                        install(option.title) { a.service.jimakuDownload(token, option) }
                                    }
                                }, enabled = !a.busy) { Text(option.title) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CaptionControls(a: AnimeStudy, second: Boolean) {
    val style = if (second) a.secondStyle else a.firstStyle
    fun update(value: CaptionStyle) {
        if (second) a.secondStyle = value else a.firstStyle = value
    }
    FlowRow {
        Checkbox(style.visible, { update(style.copy(visible = it)) })
        TextButton({ update(style.copy(color = (style.color + 1) % 3)) }) { Text(stringResource(Res.string.anime_tint)) }
        TextButton({ update(style.copy(size = (style.size - 2).coerceAtLeast(11))) }) { Text("A−") }
        TextButton({ update(style.copy(size = (style.size + 2).coerceAtMost(48))) }) { Text("A+") }
        TextButton({
            update(style.copy(inset = (style.inset + 8) % 88))
        }) { Text(stringResource(Res.string.anime_inset) + " " + style.inset) }
    }
}

private data class RemoteLine(val block: Bubble, val track: StudyTrack?, val frame: StudyFrame? = null)

@Composable
private fun RemoteWords(a: AnimeStudy, line: RemoteLine) {
    val text = line.block.text
    val tokens = rememberTokens(a, text)
    FlowRow {
        text.take(256).forEachIndexed { index, c ->
            val token = tokens.find { index in it.start until it.end }
            if (c.isLetter() && (token == null || index == token.start)) {
                OutlinedButton(
                    { a.lookup(line.block, index, null, line.track, line.frame, token) },
                    contentPadding = PaddingValues(6.dp),
                    modifier = Modifier.widthIn(min = 44.dp),
                ) { Text(if (token != null) text.substring(token.start, token.end) else c.toString()) }
            }
        }
    }
}
