@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.sumizuri.app.data.translate.models

import kotlinx.cinterop.*
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.CoreML.*
import platform.Foundation.*
import platform.posix.memcpy

internal actual val mangaFolder: Path? by lazy {
    val major = NSProcessInfo.processInfo.operatingSystemVersion.useContents { majorVersion }
    val home = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String
    if (major >= 17 && home != null) home.toPath() / "manga-ocr-691285cc" else null
}

internal actual fun openManga(folder: Path): MangaRuntime = autoreleasepool {
    check(folder == mangaFolder)
    CoreManga(folder)
}

private fun load(folder: Path, name: String): MLModel {
    val fs = FileSystem.SYSTEM
    val target = folder / "$name.mlmodelc"
    // The variable-length decoder runs on CPU, as in Nemu's device configuration.
    val config = MLModelConfiguration()
    if (name == MangaDecoder) config.computeUnits = MLComputeUnitsCPUOnly
    fun read(url: NSURL): MLModel? {
        MLModel.modelWithContentsOfURL(url, configuration = config, error = null)?.let { return it }
        if (config.computeUnits == MLComputeUnitsCPUOnly) return null
        config.computeUnits = MLComputeUnitsCPUOnly
        return MLModel.modelWithContentsOfURL(url, configuration = config, error = null)
    }
    val url = NSURL.fileURLWithPath(target.toString(), isDirectory = true)
    if (fs.exists(target)) {
        read(url)?.let { return it }
        fs.deleteRecursively(target)
    }
    val source = NSURL.fileURLWithPath((folder / "$name.mlpackage").toString())
    val compiled = checkNotNull(MLModel.compileModelAtURL(source, error = null))
    try {
        fs.atomicMove(checkNotNull(compiled.path).toPath(), target)
    } catch (error: okio.IOException) {
        // A failed cache move should not prevent using the compiled model.
        return read(compiled) ?: read(url) ?: throw error
    }
    return checkNotNull(read(url))
}

// Core ML transfer(to:) needs iOS 18. Convert the model's half-precision
// inputs and outputs explicitly so this pack can also run on iOS 17.
private fun tensor(shape: List<NSNumber>, type: MLMultiArrayDataType): MLMultiArray =
    checkNotNull(MLMultiArray.create(shape = shape, dataType = type, error = null))

private fun floats(values: FloatArray, side: Int, half: Boolean): MLMultiArray {
    val shape = listOf(1, 3, side, side).map { NSNumber(int = it) }
    val array = tensor(shape, if (half) MLMultiArrayDataTypeFloat16 else MLMultiArrayDataTypeFloat32)
    require(values.size.toLong() == array.count)
    if (half) {
        val raw = ShortArray(values.size) { mangaHalf(values[it]) }
        raw.usePinned { memcpy(checkNotNull(array.dataPointer), it.addressOf(0), (raw.size * 2).toULong()) }
    } else {
        values.usePinned { memcpy(checkNotNull(array.dataPointer), it.addressOf(0), (values.size * 4).toULong()) }
    }
    return array
}

private fun ids(tokens: IntArray): MLMultiArray {
    val array = tensor(listOf(NSNumber(int = 1), NSNumber(int = tokens.size)), MLMultiArrayDataTypeInt32)
    tokens.usePinned { memcpy(checkNotNull(array.dataPointer), it.addressOf(0), (tokens.size * 4).toULong()) }
    return array
}

private fun MLMultiArray.readFloats(count: Int): FloatArray {
    check(this.count == count.toLong())
    val dims = shape.filterIsInstance<NSNumber>()
    val steps = strides.filterIsInstance<NSNumber>()
    var span = 1
    for (i in dims.indices.reversed()) {
        if (dims[i].intValue > 1 && steps[i].intValue != span) {
            return FloatArray(count) { objectAtIndexedSubscript(it.toLong()).floatValue }
        }
        span *= dims[i].intValue
    }
    if (span != count || dataType != MLMultiArrayDataTypeFloat16) {
        return FloatArray(count) { objectAtIndexedSubscript(it.toLong()).floatValue }
    }
    val raw = ShortArray(count)
    raw.usePinned { memcpy(it.addressOf(0), checkNotNull(dataPointer), (count * 2).toULong()) }
    return FloatArray(count) { mangaFloat(raw[it]) }
}

private fun MLModel.predict(vararg inputs: Pair<String, MLMultiArray>): MLFeatureProviderProtocol {
    val features = MLDictionaryFeatureProvider(dictionary = mapOf<Any?, Any>(*inputs), error = null)
    return checkNotNull(predictionFromFeatures(features, error = null))
}

private fun MLFeatureProviderProtocol.output(name: String) = checkNotNull(featureValueForName(name)?.multiArrayValue)

private class CoreManga(folder: Path) : MangaRuntime {
    private val vocabulary = FileSystem.SYSTEM
        .read(folder / "vocab.txt") { readUtf8() }
        .trimEnd()
        .lines()
    private val detector = load(folder, MangaDetector)
    private val encoder = load(folder, MangaEncoder)
    private val decoder = load(folder, MangaDecoder)

    override fun detect(rgb: FloatArray) = autoreleasepool {
        val output = detector.predict("images" to floats(rgb, 640, false))
        output.output("logits").readFloats(900) to output.output("boxes").readFloats(1200)
    }

    override fun recognize(gray: FloatArray, check: () -> Unit): String = autoreleasepool {
        val hidden = encoder.predict("pixel_values" to floats(gray, 224, true)).output("encoder_hidden_states")
        decodeManga(vocabulary) { tokens ->
            check()
            autoreleasepool {
                val prediction = decoder.predict("input_ids" to ids(tokens), "encoder_hidden_states" to hidden)
                val logits = prediction.output("logits").readFloats(vocabulary.size)
                logits.indices.maxBy { logits[it] }
            }
        }
    }
}
