package com.sumizuri.app.data.translate.models

// Nemu's Core ML conversion of Manga OCR and the ogkalu comic text detector.
// Keep the package structure intact for on-device compilation.
private const val Origin = "https://huggingface.co/nemu-pm/nemu-ocr-coreml/resolve/691285cc539f4662f785540efcc9a62d51a1095c/"
internal const val MangaDetector = "ogkalu-ctbd-v4s-fp16"
internal const val MangaEncoder = "mangaocr-encoder-int8"
internal const val MangaDecoder = "mangaocr-decoder-int8"

private fun asset(name: String, size: Long, digest: String) = ModelFile(name, Origin + name, size, digest)

internal val mangaPack = ModelPack(listOf(
    asset("NOTICE", 14214L, "83be3dac678c26dd9cff083af4fddec2250a3024c1817d5634b913747224cce6"),
    asset("$MangaDecoder.mlpackage/Data/com.apple.CoreML/model.mlmodel", 83482L, "41d730617c622d30fa76b0718abf2eb69c6c0d22be7b8f2e073f886e7d2c3217"),
    asset("$MangaDecoder.mlpackage/Data/com.apple.CoreML/weights/weight.bin", 24728960L, "fe9c5a2a3737cf6939fbfb0ed1929df52f486dc2609dfc4541c4d4c9df826eb0"),
    asset("$MangaDecoder.mlpackage/Manifest.json", 617L, "56b97b180b9d0b1b0d34db0c97bdf2c322160540070bf7f18bee3e87a0f45e46"),
    asset("$MangaEncoder.mlpackage/Data/com.apple.CoreML/model.mlmodel", 150209L, "4760438fc8718b236395d2e1b71bc9c93e8d58c620e1666911415571c0593a4c"),
    asset("$MangaEncoder.mlpackage/Data/com.apple.CoreML/weights/weight.bin", 86110336L, "407a6a3ff79c42eab4b29f10cf90450c1790d8b0dff5a41904b21dce1c30889f"),
    asset("$MangaEncoder.mlpackage/Manifest.json", 617L, "7746f6eb8b766e8cdd270a70a3e4e7f953600f7662f650c9195aa67121f8ae6c"),
    asset("$MangaDetector.mlpackage/Data/com.apple.CoreML/model.mlmodel", 348572L, "8dff4f6396bdcb78fbcb7a4eca8a5727eeff0c5b724fb8eb2948afc19791d2bb"),
    asset("$MangaDetector.mlpackage/Data/com.apple.CoreML/weights/weight.bin", 20650688L, "d44f9bc16335f139df319b7ca109dc25404174833cd6441590e720c87136b537"),
    asset("$MangaDetector.mlpackage/Manifest.json", 617L, "ea71993f1816afe2eaa6e1afde984f3da6a84709172b67df561a388d1a990b65"),
    asset("vocab.txt", 24072L, "344fbb6b8bf18c57839e924e2c9365434697e0227fac00b88bb4899b78aa594d"),
))
