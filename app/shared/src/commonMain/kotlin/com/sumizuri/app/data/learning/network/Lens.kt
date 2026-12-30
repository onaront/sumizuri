package com.sumizuri.app.data.learning.network

import com.sumizuri.app.data.learning.Bubble
import okio.Buffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// Only the fields used by the Lens overlay image request and text layout response.
private class Writer {
    val data = Buffer()

    private fun number(value: Long) {
        var rest = value
        while (rest >= 128) {
            data.writeByte(rest.toInt() or 128)
            rest = rest ushr 7
        }
        data.writeByte(rest.toInt())
    }

    fun int(field: Int, value: Long) {
        number(field * 8L)
        number(value)
    }

    fun bytes(field: Int, value: ByteArray) {
        number(field * 8L + 2)
        number(value.size.toLong())
        data.write(value)
    }

    fun message(field: Int, body: Writer.() -> Unit) = bytes(field, Writer().apply(body).data.readByteArray())
}

internal fun lensRequest(image: ByteArray, width: Int, height: Int, japanese: Boolean): ByteArray = Writer()
    .apply {
        message(1) {
            message(1) {
                message(3) {
                    int(1, Random.nextLong(1, Long.MAX_VALUE))
                    int(2, 1)
                    int(3, 1)
                }
                message(4) {
                    int(1, 3)
                    int(2, 4)
                    message(4) {
                        bytes(1, (if (japanese) "ja" else "en").encodeToByteArray())
                        bytes(2, "US".encodeToByteArray())
                        bytes(3, "UTC".encodeToByteArray())
                    }
                }
            }
            message(3) {
                message(1) { bytes(1, image) }
                message(3) {
                    int(1, width.toLong())
                    int(2, height.toLong())
                }
            }
        }
    }.data
    .readByteArray()

private fun Buffer.number(): Long {
    var result = 0L
    for (shift in 0..63 step 7) {
        val byte = readByte().toInt() and 255
        result = result or ((byte and 127).toLong() shl shift)
        if (byte < 128) return result
    }
    error("Invalid Lens integer")
}

private class Fields(bytes: ByteArray) {
    val values = mutableMapOf<Int, MutableList<ByteArray>>()
    val floats = mutableMapOf<Int, Float>()

    init {
        val input = Buffer().write(bytes)
        var count = 0
        while (!input.exhausted()) {
            require(++count <= 20000)
            val tag = input.number().toInt()
            val field = tag ushr 3
            when (tag and 7) {
                0 -> input.number()

                1 -> input.skip(8)

                2 -> {
                    val size = input.number()
                    require(size in 0..input.size)
                    values.getOrPut(field) { mutableListOf() }.add(input.readByteArray(size))
                }

                5 -> floats[field] = Float.fromBits(input.readIntLe())

                else -> error("Invalid Lens field")
            }
        }
    }

    fun child(field: Int) = values[field]?.firstOrNull()?.let(::Fields)
    fun children(field: Int) = values[field].orEmpty().asSequence().map(::Fields)
    fun text(field: Int) = values[field]?.firstOrNull()?.decodeToString().orEmpty()
}

internal fun lensResponse(bytes: ByteArray): List<Bubble> {
    val objects = requireNotNull(Fields(bytes).child(2))
    val layout = objects.child(3)?.child(1) ?: return emptyList()
    return layout
        .children(1)
        .flatMap { it.children(2) }
        .mapNotNull { line ->
            val text = line.children(1).joinToString("") { it.text(2) + it.text(3) }.trim()
            if (text.isEmpty()) return@mapNotNull null
            val box = line.child(2)?.child(1)?.floats ?: return@mapNotNull null
            val x = box[1] ?: 0f
            val y = box[2] ?: 0f
            val w = box[3] ?: return@mapNotNull null
            val h = box[4] ?: return@mapNotNull null
            val angle = box[5] ?: 0f
            val dx = (w * abs(cos(angle)) + h * abs(sin(angle))) / 2f
            val dy = (h * abs(cos(angle)) + w * abs(sin(angle))) / 2f
            val left = (x - dx).coerceIn(0f, 1f)
            val right = (x + dx).coerceIn(0f, 1f)
            val top = (y - dy).coerceIn(0f, 1f)
            val bottom = (y + dy).coerceIn(0f, 1f)
            if (left < right && top < bottom) Bubble(left, top, right, bottom, text, dy > dx) else null
        }.toList()
}
