package com.sumizuri.app.data.translate.models

import okio.Path

internal expect val mangaFolder: Path?
internal expect fun openManga(folder: Path): MangaRuntime

internal interface MangaRuntime {
    fun detect(rgb: FloatArray): Pair<FloatArray, FloatArray>
    fun recognize(gray: FloatArray, check: () -> Unit): String
}

// The encoder sees three copies of a grayscale crop. Its decoder takes the
// previous tokens starting with CLS, and emits one vocabulary score per token.
internal fun decodeManga(vocabulary: List<String>, next: (IntArray) -> Int): String {
    val tokens = IntArray(300)
    tokens[0] = 2
    val text = StringBuilder()
    for (index in 1 until tokens.size) {
        val id = next(tokens.copyOf(index))
        if (id == 3) break
        require(id in vocabulary.indices)
        tokens[index] = id
        if (index >= 12 && (1..11).all { tokens[index - it] == id }) break
        // The decoder can emit another CLS before the first printable token.
        // Keep special tokens as context, but omit them from the transcription.
        if (id > 4 && !vocabulary[id].startsWith("<unused")) text.append(vocabulary[id])
    }
    return text.toString().filterNot { it.isWhitespace() }
}

// IEEE 754 binary16 for normalized input pixels in [-1, 1].
internal fun mangaHalf(pixel: Float): Short {
    val bits = pixel.toRawBits()
    val sign = (bits ushr 16) and 0x8000
    val magnitude = bits and Int.MAX_VALUE
    val half = if (magnitude < 0x38800000) {
        kotlin.math.round(kotlin.math.abs(pixel) * 16777216f).toInt()
    } else {
        (magnitude - 0x38000000 + 0xfff + ((magnitude ushr 13) and 1)) ushr 13
    }
    return (sign or half).toShort()
}

internal fun mangaFloat(half: Short): Float {
    val bits = half.toInt() and 0x7fff
    val value = when (bits ushr 10) {
        0 -> bits / 16777216f
        31 -> Float.fromBits(0x7f800000 or ((bits and 1023) shl 13))
        else -> Float.fromBits(0x38000000 + (bits shl 13))
    }
    return if (half < 0) -value else value
}
