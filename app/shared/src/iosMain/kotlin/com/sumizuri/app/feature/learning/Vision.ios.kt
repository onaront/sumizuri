@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.sumizuri.app.feature.learning

import com.sumizuri.app.data.learning.Bubble
import kotlinx.cinterop.*
import platform.Foundation.NSData
import platform.Foundation.create
import platform.Vision.*

internal actual val nativeOcr: NativeOcr? = NativeOcr { bytes, japanese ->
    autoreleasepool {
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        val request = VNRecognizeTextRequest()
        val supported = request.supportedRecognitionLanguagesAndReturnError(null).orEmpty().filterIsInstance<String>()
        val languages = if (japanese) listOf("ja", "en") else listOf("en", "ja")
        val selected = languages.mapNotNull { code -> supported.firstOrNull { it.substringBefore('-') == code } }
        if (selected.isNotEmpty()) request.recognitionLanguages = selected
        request.usesLanguageCorrection = false
        val handler = VNImageRequestHandler(data = data, options = emptyMap<Any?, Any>())
        check(handler.performRequests(listOf(request), error = null))
        request.results.orEmpty().filterIsInstance<VNRecognizedTextObservation>().mapNotNull { result ->
            val candidate = result.topCandidates(1uL).firstOrNull() as? VNRecognizedText ?: return@mapNotNull null
            result.boundingBox.useContents {
                visionBox(origin.x, origin.y, size.width, size.height, candidate.string)
            }
        }
    }
}
