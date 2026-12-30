package com.sumizuri.app.playback

// Tells whether two marks stand for the same language, as videos write them in many ways: ja, jpn, ja-JP, jp or Japanese.
object LanguageCodes {
    // The other codes of the languages videos often have.
    private val others = mapOf(
        "ja" to listOf("jpn", "jp"), "en" to listOf("eng"), "es" to listOf("spa"), "pt" to listOf("por"),
        "fr" to listOf("fra", "fre"), "de" to listOf("deu", "ger"), "it" to listOf("ita"), "ru" to listOf("rus"),
        "ar" to listOf("ara"), "id" to listOf("ind"), "vi" to listOf("vie"), "th" to listOf("tha"),
        "tr" to listOf("tur"), "zh" to listOf("zho", "chi", "cmn", "yue"), "ko" to listOf("kor"),
        "pl" to listOf("pol"), "hi" to listOf("hin"), "ms" to listOf("msa", "may"), "nl" to listOf("nld", "dut"),
        "tl" to listOf("tgl", "fil"), "uk" to listOf("ukr"), "ta" to listOf("tam"), "te" to listOf("tel"),
    )

    // The languages offered in the settings.
    val offered: List<String> = others.keys.toList()

    // The two letter code of a mark, or the mark itself when it is none of the known ones.
    fun plain(mark: String): String {
        val start = mark
            .trim()
            .lowercase()
            .substringBefore('-')
            .substringBefore('_')
        return others.entries.firstOrNull { (code, more) -> start == code || start in more }?.key ?: start
    }

    // Whether a track is in a language, by its mark or, when it has none, by its name.
    fun speaks(track: PlayerTrack, wanted: String): Boolean {
        val code = plain(wanted)
        val mark = track.language?.takeIf { it.isNotBlank() && it != "und" && it != "unk" }
        if (mark != null) return plain(mark) == code
        val label = track.label.lowercase()
        if (label.isBlank()) return false
        val names = listOfNotNull(languageDisplayName(code)?.lowercase(), EnglishNames[code])
        return names.any { it in label } || label.split(Breaks).any { plain(it) == code }
    }

    private val Breaks = Regex("[^a-z]+")

    // Files are mostly named in English, whatever language the app is in.
    private val EnglishNames = mapOf(
        "ja" to "japanese", "en" to "english", "es" to "spanish", "pt" to "portuguese", "fr" to "french",
        "de" to "german", "it" to "italian", "ru" to "russian", "ar" to "arabic", "id" to "indonesian",
        "vi" to "vietnamese", "th" to "thai", "tr" to "turkish", "zh" to "chinese", "ko" to "korean",
        "pl" to "polish", "hi" to "hindi", "ms" to "malay", "nl" to "dutch", "tl" to "filipino",
        "uk" to "ukrainian", "ta" to "tamil", "te" to "telugu",
    )
}
