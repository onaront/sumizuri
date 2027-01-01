@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.sumizuri.app.feature.learning

import kotlinx.cinterop.*
import platform.Foundation.NSData
import platform.Foundation.create

// Swift owns the device-only framework. Simulator builds leave the reader unset.
class RecognizedLine(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val width: Int,
    val height: Int,
)

interface JapaneseReader {
    fun recognize(image: NSData): List<RecognizedLine>?
}

object JapaneseOcr {
    var reader: JapaneseReader? = null
}

internal actual val mlKitOcr: NativeOcr?
    get() {
        val reader = JapaneseOcr.reader ?: return null
        return NativeOcr { bytes, _ ->
            autoreleasepool {
                val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
                checkNotNull(reader.recognize(data)).mapNotNull {
                    mlKitLine(it.text, it.left, it.top, it.right, it.bottom, it.width, it.height)
                }
            }
        }
    }
