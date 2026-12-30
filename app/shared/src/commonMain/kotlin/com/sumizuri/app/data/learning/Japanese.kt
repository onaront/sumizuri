package com.sumizuri.app.data.learning

// Work backwards from the outermost ending. Keep the original spelling first and cap
// expansion so ambiguous short endings never cause an unbounded number of SQL queries.
internal fun candidates(query: String, profile: LearningProfile): Set<String> {
    val forms = linkedSetOf(query)
    if (profile.language != "ja") return forms
    val kana = query.map { if (it in 'ァ'..'ヶ') it - 96 else it }.joinToString("")
    forms.add(kana)
    if (!profile.deinflect) return forms
    var round = forms.toList()
    repeat(5) {
        val next = mutableListOf<String>()
        for (form in round) {
            endings[form.lastOrNull()].orEmpty().forEach { (tail, replacements) ->
                if (form.endsWith(tail)) {
                    val stem = form.dropLast(tail.length)
                    for (replacement in replacements) {
                        if (stem.isEmpty() && replacement.length < 2) continue
                        val base = stem + replacement
                        if (forms.add(base)) next.add(base)
                        if (forms.size >= 64) return forms
                    }
                }
            }
        }
        if (next.isEmpty()) return forms
        round = next
    }
    return forms
}

private val endings = buildList {
    fun rule(tail: String, vararg base: String) {
        add(tail to base.toList())
    }
    fun verbs(ending: String, row: String, ichidan: Boolean = true) {
        val plain = "うくぐすつぬぶむる"
        for ((index, ch) in row.withIndex()) rule("$ch$ending", plain[index].toString())
        if (ichidan) rule(ending, "る")
    }
    for (tail in listOf("ます", "ました", "ません", "ませんでした", "ましょう", "たい", "ながら", "そう", "なさい", "すぎる", "やすい", "にくい")) {
        verbs(tail, "いきぎしちにびみり")
        rule("し$tail", "する")
        rule("き$tail", "くる")
        rule("来$tail", "来る")
    }
    for (tail in listOf("ない", "なければ", "ず", "ぬ", "せる", "せられる", "れる", "ないで", "なくて", "なくちゃ", "なきゃ")) {
        verbs(tail, "わかがさたなばまら", tail !in listOf("せる", "せられる", "れる"))
        rule("し$tail", "する")
        rule("こ$tail", "くる")
        rule("来$tail", "来る")
    }
    for (tail in listOf("られる", "させる", "させられる", "よう", "ろ", "れば")) {
        rule(tail, "る")
        rule("こ$tail", "くる")
        rule("来$tail", "来る")
    }
    verbs("る", "えけげせてねべめれ", false)
    verbs("ば", "えけげせてねべめれ", false)
    verbs("う", "おこごそとのぼもろ", false)
    verbs("", "えけげせてねべめれ", false)
    for (tail in listOf("て", "た", "たら", "たり")) {
        val voiced = (if (tail == "て") "で" else "だ") + tail.drop(1)
        rule("っ$tail", "う", "つ", "る")
        rule("い$tail", "く")
        rule("し$tail", "す", "する")
        rule("ん$voiced", "む", "ぶ", "ぬ")
        rule("い$voiced", "ぐ")
        rule("き$tail", "くる")
        rule("来$tail", "来る")
        rule("行っ$tail", "行く")
        rule("いっ$tail", "いく")
        rule(tail, "る")
    }
    for (tail in listOf("いる", "いた", "る", "しまう", "おく", "みる", "ある", "ほしい", "ください", "くれる", "もらう", "いく", "くる")) {
        rule("て$tail", "て")
        rule("で$tail", "で")
    }
    rule("ちゃう", "て")
    rule("じゃう", "で")
    rule("する", "")
    rule("される", "する")
    rule("させる", "する")
    rule("しよう", "する")
    rule("しろ", "する")
    rule("すれば", "する")
    rule("できる", "する")
    for (tail in listOf("かった", "かったら", "かったり", "くない", "くて", "ければ", "く", "さ", "すぎる", "そう")) {
        rule(tail, "い")
        rule("よ$tail", "いい")
    }
    for (tail in listOf("です", "でした", "だった", "じゃない", "ではない", "ではありません", "じゃありません", "だ")) rule(tail, "")
    rule("ない", "ある")
}.sortedByDescending { it.first.length }.groupBy { it.first.last() }

internal fun morae(text: String): List<String> = buildList {
    for (ch in text) {
        if (isNotEmpty() && ch in "ぁぃぅぇぉゃゅょゎァィゥェォャュョヮ") {
            this[lastIndex] = last() + ch
        } else {
            add(ch.toString())
        }
    }
}

internal fun highPitch(index: Int, accent: Int): Boolean =
    if (index == 0) accent == 1 else accent == 0 || index < accent
