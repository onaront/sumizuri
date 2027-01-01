package com.sumizuri.app.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.UIKitView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.sumizuri.app.HidesBars
import com.sumizuri.app.ScreenTurn
import com.sumizuri.app.data.model.player.SubtitleBackground
import com.sumizuri.app.playback.ass.AssLayer
import platform.AVFoundation.*
import platform.UIKit.*

actual val touchPlayer: Boolean = true

actual val loudPlayer: Boolean = false

actual val dashInside: Boolean = false

actual val landscapeLockable: Boolean = true

// The name the player holds the screen under.
private const val Holder = "player"

actual fun holdLandscape(on: Boolean) =
    if (on) ScreenTurn.hold(Holder, UIInterfaceOrientationMaskLandscape) else ScreenTurn.release(Holder)

// The bars of the iPhone are hidden while the player is open.
@Composable
actual fun PlayerWindow() = HidesBars()

// The screen stays on while a video plays.
@Composable
actual fun PlayerSystemUi(keepOn: Boolean) {
    DisposableEffect(keepOn) {
        UIApplication.sharedApplication.idleTimerDisabled = keepOn
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = false }
    }
}

@Composable
actual fun rememberPlayerEngine(style: SubtitleStyle): PlayerEngine {
    val engine = remember { AvEngine() }
    LaunchedEffect(engine, style) { engine.setSubtitleStyle(style) }
    DisposableEffect(engine) { onDispose { engine.release() } }
    return engine
}

// The picture, in a view that shows nothing else, as the screen of the app draws the controls, and the lines of a subtitle file over it.
@Composable
actual fun PlayerSurface(engine: PlayerEngine, aspect: AspectMode, modifier: Modifier) {
    val av = engine as? AvEngine ?: return
    val view = remember(av) { VideoView(av.player) }
    // The small window takes the picture from this view, and goes when the view does.
    DisposableEffect(view) {
        SmallWindow.take(view.picture)
        onDispose { SmallWindow.leave() }
    }
    // The app was opened again while the video was small because the app was left, so the video goes back into its page.
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        SmallWindow.comeBack()
        av.wake()
    }
    val studying by av.studying.collectAsState()
    val cue by av.cue.collectAsState()
    val style by av.style.collectAsState()
    val lifted by av.lift.collectAsState()
    val styled by av.styled.collectAsState()
    val state by av.state.collectAsState()
    val letters = remember(style.font) { style.font?.let { fontFamilyOf(it) } }
    BoxWithConstraints(modifier) {
        UIKitView(
            factory = { view },
            modifier = Modifier.fillMaxSize(),
            update = {
                it.picture.videoGravity = when (aspect) {
                    AspectMode.Fit -> AVLayerVideoGravityResizeAspect
                    AspectMode.Fill -> AVLayerVideoGravityResizeAspectFill
                    AspectMode.Stretch -> AVLayerVideoGravityResize
                }
            },
        )
        AssLayer(
            if (studying) null else styled,
            Size(state.videoWidth.toFloat(), state.videoHeight.toFloat()),
            aspect,
            lifted,
            { av.positionNow() - state.subtitleDelayMs },
            Modifier.fillMaxSize(),
        )
        cue?.takeUnless { studying }?.let { text ->
            val room = style.raise.dp + maxHeight * lifted
            val box = style.background == SubtitleBackground.Box
            BasicText(
                text = text,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp)
                    .padding(bottom = room)
                    .then(
                        if (box) {
                            Modifier
                                .background(
                                    Color(0xB3000000),
                                    RoundedCornerShape(4.dp),
                                ).padding(6.dp, 2.dp)
                        } else {
                            Modifier
                        },
                    ),
                style = TextStyle(
                    color = Color(style.color),
                    fontSize = style.sizeSp.sp,
                    fontFamily = letters,
                    fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    shadow = if (style.background ==
                        SubtitleBackground.Outline
                    ) {
                        Shadow(Color.Black, Offset.Zero, 8f)
                    } else {
                        null
                    },
                ),
            )
        }
    }
}
