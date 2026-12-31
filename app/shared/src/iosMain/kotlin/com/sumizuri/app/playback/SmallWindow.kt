@file:OptIn(ExperimentalForeignApi::class)

package com.sumizuri.app.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sumizuri.app.core.log.AppLog
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerLayer
import platform.AVKit.AVPictureInPictureController
import platform.AVKit.AVPictureInPictureControllerDelegateProtocol
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSError
import platform.QuartzCore.CATransaction
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.darwin.NSObject

// Shows the picture of a player as large as the view is.
internal class VideoView(player: AVPlayer) : UIView(frame = CGRectZero.readValue()) {
    val picture = AVPlayerLayer().also { it.player = player }

    init {
        backgroundColor = UIColor.blackColor
        layer.addSublayer(picture)
    }

    // The picture follows the view at once, as it would glide to its new size otherwise.
    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        picture.setFrame(bounds)
        CATransaction.commit()
    }
}

// The small window of the system that keeps a video in sight over other apps. It opens with its button, and by itself when the app is left while a video plays.
internal object SmallWindow {
    private var shown by mutableStateOf(false)
    private var window: AVPictureInPictureController? = null

    // Whether the button opened it, and whether it closes because the video goes back into its page.
    private var byButton = false
    private var goingBack = false

    private val watcher = object : NSObject(), AVPictureInPictureControllerDelegateProtocol {
        override fun pictureInPictureControllerWillStartPictureInPicture(
            pictureInPictureController: AVPictureInPictureController,
        ) {
            goingBack = false
            shown = true
        }

        override fun pictureInPictureController(
            pictureInPictureController: AVPictureInPictureController,
            failedToStartPictureInPictureWithError: NSError,
        ) {
            AppLog.warn("player", "no small window, ${failedToStartPictureInPictureWithError.localizedDescription}")
            shown = false
            byButton = false
        }

        override fun pictureInPictureController(
            pictureInPictureController: AVPictureInPictureController,
            restoreUserInterfaceForPictureInPictureStopWithCompletionHandler: (Boolean) -> Unit,
        ) {
            goingBack = true
            restoreUserInterfaceForPictureInPictureStopWithCompletionHandler(true)
        }

        // Closed by its own button the video stops, as nothing shows it any more.
        override fun pictureInPictureControllerDidStopPictureInPicture(
            pictureInPictureController: AVPictureInPictureController,
        ) {
            if (!goingBack) PlayingNow.onMiniClosed?.invoke()
            shown = false
            byButton = false
        }
    }

    // The small window as the player asks for it, or null on a device that has none.
    @Composable
    fun control(): MiniPlayerControl? {
        if (!remember { AVPictureInPictureController.isPictureInPictureSupported() }) return null
        val active = shown
        return remember(active) { MiniPlayerControl(active, enter = { open() }, exit = ::close, pageStays = true) }
    }

    fun take(picture: AVPlayerLayer) {
        if (!AVPictureInPictureController.isPictureInPictureSupported()) return
        window = AVPictureInPictureController(playerLayer = picture).also {
            it.delegate = watcher
            it.canStartPictureInPictureAutomaticallyFromInline = true
        }
    }

    fun leave() {
        window?.delegate = null
        close()
        window = null
        shown = false
        byButton = false
    }

    fun comeBack() {
        if (shown && !byButton) close()
    }

    private fun open() {
        byButton = true
        window?.startPictureInPicture()
    }

    private fun close() {
        goingBack = true
        window?.stopPictureInPicture()
    }
}
