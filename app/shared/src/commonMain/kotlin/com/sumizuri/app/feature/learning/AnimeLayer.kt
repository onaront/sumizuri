package com.sumizuri.app.feature.learning

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.learning.network.*
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.feature.player.*
import com.sumizuri.app.playback.*
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.*

@Composable
internal fun AnimeLayer(
    session: PlayerSession,
    state: SessionState,
    engine: PlayerEngine,
    player: PlayerState,
    aspect: AspectMode,
    controls: Boolean,
    hidden: Boolean,
    room: Dp,
    tvRequest: Int = 0,
    tv: Boolean = false,
) {
    val title = state.studyTitle ?: return
    if (state.phase != PlayerPhase.Ready) return
    val store = LocalAppContainer.current.learning
    key(session, state.episode?.id, state.current?.url) {
        val scope = rememberCoroutineScope()
        var anime by remember { mutableStateOf<AnimeStudy?>(null) }
        var loaded by remember { mutableStateOf(false) }
        var reload by remember { mutableIntStateOf(0) }
        LaunchedEffect(reload) {
            val kind = Kind.Anime.code
            val settings = runCatching { store.load().settings.forTitle(title, kind) }.getOrNull()
            loaded = true
            if (settings?.enabled != true) return@LaunchedEffect
            val profile = if (tv) settings.profile.copy(hoshi = false) else settings.profile
            val study = Study(store, scope, title, kind, state.playingName.orEmpty(), profile) {}
            study.focusDialog = tv
            study.rememberSearches = !state.privatePlayback
            val a = AnimeStudy(engine, state, scope, study)
            anime = a
            a.autoLoad()
            if (a.jiten) {
                study.online = { word ->
                    try {
                        a.service.jitenWords(a.options.jiten, word)
                    } catch (
                        e: CancellationException,
                    ) {
                        throw e
                    } catch (_: Exception) {
                        a.status = Res.string.anime_jiten_error
                        emptyList()
                    }
                }
            }
            profile.renshuu?.takeIf { it.anime && it.cache.isNotBlank() }?.let {
                study.mastery = runCatching { store.renshuuVocabulary(it) }.getOrNull()
            }
        }
        var request by remember { mutableIntStateOf(0) }
        var configure by remember { mutableStateOf(false) }
        LaunchedEffect(tvRequest, loaded) {
            if (loaded && request != tvRequest) {
                request = tvRequest
                val a = anime
                if (a != null) a.menu() else configure = true
            }
        }
        fun configured() {
            configure = false
            reload++
        }
        if (configure) {
            androidx.compose.ui.window.Dialog(onDismissRequest = ::configured) {
                Surface {
                    com.sumizuri.app.feature.settings.learning
                        .LanguageLearningRoute(::configured)
                }
            }
        }
        val a = anime ?: return@key
        DisposableEffect(a) {
            onDispose {
                if (session.state.value.current
                        ?.url == state.current?.url
                ) {
                    a.restore()
                }
                a.close()
            }
        }
        LaunchedEffect(hidden) {
            if (hidden) {
                a.study.clearLookup()
                a.closePanel()
                a.stopScan()
            }
        }
        LaunchedEffect(player.caption) { a.record(player.caption, player.positionMs) }
        LaunchedEffect(player.subtitle) {
            if (player.subtitle != null && a.primary != null) a.primary = null
        }
        val mark = a.study.mark
        LaunchedEffect(mark == null) { if (a.study.mark == null) a.release() }
        LaunchedEffect(a.status) {
            if (a.status != null) {
                delay(3500)
                a.status = null
            }
        }
        val replacesCaption = !hidden && a.primary == null && player.caption.isNotBlank()
        DisposableEffect(engine, replacesCaption) {
            if (replacesCaption) engine.studyCaptions(true)
            onDispose { if (replacesCaption) engine.studyCaptions(false) }
        }
        if (hidden) return@key
        Box(Modifier.fillMaxSize()) {
            if (a.scan != 0) VideoScan(a, aspect)
            if (a.showCaptions && (a.frame == null || a.live)) {
                val first = a.primary?.at(player.positionMs) ?: player.caption
                val second = a.secondary?.at(player.positionMs).orEmpty()
                val inset = if (controls) room else 0.dp
                Column(
                    Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = inset + 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (first.isNotBlank() && a.firstStyle.visible) AnimeLine(a, first, a.primary, a.firstStyle)
                    if (!a.options.secondaryTop && a.secondStyle.visible &&
                        second.isNotBlank()
                    ) {
                        AnimeLine(a, second, a.secondary, a.secondStyle)
                    }
                }
                if (a.options.secondaryTop && a.secondStyle.visible &&
                    second.isNotBlank()
                ) {
                    Box(
                        Modifier
                            .align(
                                Alignment.TopCenter,
                            ).safeDrawingPadding()
                            .padding(top = if (controls) 80.dp else 14.dp),
                    ) {
                        AnimeLine(a, second, a.secondary, a.secondStyle)
                    }
                }
            }
            if (!tv && (controls || a.scan != 0)) {
                Row(
                    Modifier
                        .align(
                            Alignment.CenterEnd,
                        ).safeDrawingPadding()
                        .padding(
                            end = 12.dp,
                        ).background(Color.Black.copy(alpha = .77f), RoundedCornerShape(18.dp)),
                ) {
                    if (a.scanning) CircularProgressIndicator(Modifier.size(24.dp))
                    if (a.scan != 0) {
                        TextButton(
                            a::stopScan,
                        ) { Text(stringResource(Res.string.anime_stop), color = Color.White) }
                    }
                    TextButton(a::menu) { Text(stringResource(Res.string.anime_button), color = Color.White) }
                }
            }
            if (a.panel) AnimePanel(a, session, player, tv)
            if (mark != null) {
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { a.study.dismissTop() } })
            }
            val card: (
                (
                    Word,
                    String,
                ) -> Unit
            )? = if (!a.privateMode && a.options.connect.isNotBlank()) a::card else null
            CompositionLocalProvider(LocalSceneCard provides card) { a.study.Dialogs() }
            a.status?.let {
                Text(
                    stringResource(it),
                    Modifier
                        .align(Alignment.TopCenter)
                        .safeDrawingPadding()
                        .background(Color.Black)
                        .padding(10.dp),
                    color = Color.White,
                )
            }
        }
        NavigationBackHandler(
            rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled =
            a.scan != 0 && mark == null && !a.panel,
        ) { a.stopScan() }
    }
}

internal fun StudyToken.tint(jiten: Boolean) = when {
    !jiten && 6 in states -> Color(0x8036BA77)
    !jiten && 1 in states -> Color(0x99E4784E)
    0 in states && 6 !in states -> Color(0x99CA5739)
    4 in states -> Color(0x997B55C4)
    1 in states -> Color(0x996C91D8)
    else -> Color.Transparent
}

@Composable
internal fun rememberTokens(a: AnimeStudy, text: String): List<StudyToken> {
    var tokens by remember(text) { mutableStateOf(emptyList<StudyToken>()) }
    LaunchedEffect(text, a.study.mastery) { tokens = a.tokens(listOf(text))[text].orEmpty() }
    return tokens
}

@Composable
private fun AnimeLine(a: AnimeStudy, text: String, track: StudyTrack?, style: CaptionStyle) {
    val size = style.size
    val tokens = rememberTokens(a, text)
    val block = remember(text) { lineBlock(text) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val mark = a.study.mark
    val local = a.study.marked(text)
    val styled = buildAnnotatedString {
        if (tokens.isNotEmpty()) {
            append(text)
            if (a.jiten && a.options.iPlusOne && tokens.count { 0 in it.states && 6 !in it.states } == 1) {
                addStyle(SpanStyle(background = Color(0x60458965)), 0, text.length)
            }
            for (token in tokens) addStyle(SpanStyle(background = token.tint(a.jiten)), token.start, token.end)
        } else {
            append(local)
        }
        if (mark?.block ==
            block
        ) {
            addStyle(SpanStyle(background = Color(0xBB198A92)), mark.start, mark.end.coerceAtMost(text.length))
        }
    }
    fun lookup(point: Offset) {
        val line = layout ?: return
        val index = line.letterAt(point) ?: return
        val rect = line.getBoundingBox(index).translate(origin)
        a.lookup(block, index, LookupAnchor(rect, false), track, token = tokens.find { index in it.start until it.end })
    }
    val latest by rememberUpdatedState(::lookup)
    Text(
        styled,
        Modifier
            .padding(
                vertical = style.inset.dp,
            ).background(Color(0xC0000000), RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .onGloballyPositioned { origin = it.positionInWindow() }
            .pointerInput(text) { detectTapGestures(onTap = { latest(it) }) }
            .pointerInput(text, a.study.profile.trigger) {
                if (a.study.profile.trigger == Trigger.Hover) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Move && a.study.mark == null) {
                                latest(
                                    event.changes.first().position,
                                )
                            }
                        }
                    }
                }
            },
        color = listOf(Color.White, Color.Yellow, Color.Cyan)[style.color],
        fontSize = size.sp,
        lineHeight = (size + 5).sp,
        textAlign = TextAlign.Center,
        onTextLayout = {
            layout =
                it
        },
    )
}
