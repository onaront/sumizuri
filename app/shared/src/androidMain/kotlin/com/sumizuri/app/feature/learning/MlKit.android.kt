package com.sumizuri.app.feature.learning

import android.graphics.BitmapFactory
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions

// Both page and area scans run on a worker. Reuse one model across chapter pages.
private val recognizer by lazy { TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()) }

internal actual val mlKitOcr: NativeOcr? = NativeOcr { bytes, _ ->
    val bitmap = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
    try {
        val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
        text.textBlocks.flatMap { block ->
            block.lines.mapNotNull { line ->
                val box = line.boundingBox ?: return@mapNotNull null
                mlKitLine(
                    line.text,
                    box.left.toFloat(),
                    box.top.toFloat(),
                    box.right.toFloat(),
                    box.bottom.toFloat(),
                    bitmap.width,
                    bitmap.height,
                )
            }
        }
    } finally {
        bitmap.recycle()
    }
}
