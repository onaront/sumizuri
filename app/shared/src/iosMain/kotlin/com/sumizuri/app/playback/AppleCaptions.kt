@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.sumizuri.app.playback

import kotlinx.cinterop.CValue
import platform.AVFoundation.*
import platform.CoreMedia.CMTime
import platform.Foundation.NSAttributedString
import platform.darwin.NSObject
import platform.darwin.dispatch_get_main_queue

internal class AppleCaptions(private val show: (String) -> Unit) :
    NSObject(),
    AVPlayerItemLegibleOutputPushDelegateProtocol {
    private var current: AVPlayerItemLegibleOutput? = null

    fun hideOriginal(hide: Boolean) {
        current?.setSuppressesPlayerRendering(hide)
    }

    fun attach(item: AVPlayerItem) {
        current = AVPlayerItemLegibleOutput().also {
            it.setDelegate(this, dispatch_get_main_queue())
            item.addOutput(it)
        }
    }

    override fun legibleOutput(
        output: AVPlayerItemLegibleOutput,
        didOutputAttributedStrings: List<*>,
        nativeSampleBuffers: List<*>,
        forItemTime: CValue<CMTime>,
    ) {
        if (output ==
            current
        ) {
            show(didOutputAttributedStrings.filterIsInstance<NSAttributedString>().joinToString("\n") { it.string })
        }
    }
}
