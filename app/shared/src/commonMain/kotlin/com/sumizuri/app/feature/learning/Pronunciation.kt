package com.sumizuri.app.feature.learning

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.sumizuri.app.data.learning.Word
import com.sumizuri.app.playback.PlayerMedia
import com.sumizuri.app.playback.SubtitleStyle
import com.sumizuri.app.playback.rememberPlayerEngine
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.language.stringResource
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter

internal const val Pod = "JapanesePod101"

internal fun validAudioSource(template: String): Boolean {
    if (!template.startsWith("https://") || template.any { it.isWhitespace() }) return false
    val authority = template.removePrefix("https://").substringBefore('/').substringBefore('?')
    if (authority.isBlank() || authority.any { it in "{}@" }) return false
    if ("{term}" !in template && "{reading}" !in template) return false
    return runCatching { Url(template).host.isNotBlank() }.getOrDefault(false)
}

internal fun audioAddress(source: String, word: Word): String? {
    if (source.isBlank()) return null
    val term = word.term.encodeURLParameter()
    val reading = word.reading.ifBlank { word.term }.encodeURLParameter()
    if (source == Pod) {
        val kanji = if (term == reading) "" else "kanji=$term&"
        return "https://assets.languagepod101.com/dictionary/japanese/audiomp3.php?${kanji}kana=$reading"
    }
    if (!validAudioSource(source)) return null
    return source.replace("{term}", term).replace("{reading}", reading)
}

// Instantiate a single player only after Listen. Disposing the popup releases the player.
@Composable
internal fun AudioControl(url: String, selected: Boolean, select: (Boolean) -> Unit) {
    if (!selected) {
        TextButton({ select(true) }) { Text(stringResource(Res.string.learn_pronounce)) }
        return
    }
    val player = rememberPlayerEngine(SubtitleStyle())
    val state by player.state.collectAsState()
    LaunchedEffect(url) { player.open(PlayerMedia(url), 0) }
    LaunchedEffect(state.ended) { if (state.ended) select(false) }
    if (state.problem != null) Text(stringResource(Res.string.learn_audio_error))
    TextButton({ select(false) }) { Text(stringResource(Res.string.learn_audio_stop)) }
}
