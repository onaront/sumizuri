package com.sumizuri.app.data.library

import com.sumizuri.app.data.model.Kind

// How the seasons, parts and cuts of one show are found to be one show on Browse, as the person set it. Each switch turns one kind of cut on or off, and the lists add the person's own words.
data class ShowRules(
    val on: Boolean = true,
    val kinds: Set<Kind> = setOf(Kind.Anime),
    val notes: Boolean = true,
    val years: Boolean = true,
    val subtitles: Boolean = true,
    val shortest: Int = DefaultShortest,
    val seasons: Boolean = true,
    val parts: Boolean = true,
    val roman: Boolean = true,
    val numbers: Boolean = true,
    // More words that name a season, such as Staffel or Saison.
    val seasonWords: List<String> = emptyList(),
    // Words or patterns taken out of every name.
    val cuts: List<String> = emptyList(),
    // Names that are always a show of their own.
    val never: List<String> = emptyList(),
) {
    // Whether the titles of a kind are joined at all.
    fun joins(kind: Kind): Boolean = on && kind in kinds

    internal val seasonOnward: Regex = seasonPattern(seasonWords)
    internal val ownCuts: List<Regex> = cuts.mapNotNull { line ->
        line.trim().takeIf { it.isNotEmpty() }?.let(
            ::patternOf,
        )
    }

    // The rules for the words on a card, which only take off what surely names a season or a part, so a subtitle or a number that may belong to the name stays.
    internal val forCards: ShowRules by lazy {
        copy(notes = false, years = false, subtitles = false, roman = false, numbers = false, cuts = emptyList())
    }
    internal val neverKeys: Set<String> = never.map(::plainKey).filter { it.isNotEmpty() }.toSet()

    companion object {
        const val DefaultShortest = 5
        val ShortestRange = 1..20
    }
}

// The lines of a list that are not a pattern and are taken as plain words instead.
fun plainLines(lines: List<String>): List<String> = lines.map { it.trim() }.filter {
    it.isNotEmpty() &&
        runCatching { Regex(it) }.isFailure
}

// A line taken as a pattern when it is one, or as plain words when it is not.
private fun patternOf(line: String): Regex = runCatching {
    Regex(
        line,
        RegexOption.IGNORE_CASE,
    )
}.getOrElse { Regex(Regex.escape(line), RegexOption.IGNORE_CASE) }

// The words for a season in the languages sources are written in, and numbers written as words.
private val SeasonWords =
    listOf("season", "staffel", "saison", "temporada", "stagione", "seizoen", "sezon", "series")
private val CountWords = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
private val PlaceWords =
    listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth")

// A season after the name with all that follows it, such as Season 2, 2nd Season, Second Season, S2 or The Final Season, with the person's own season words too.
private fun seasonPattern(extra: List<String>): Regex {
    val words = (SeasonWords + extra.map { it.trim() }.filter { it.isNotEmpty() }.map(Regex::escape)).joinToString("|")
    val counts = CountWords.joinToString("|")
    val places = PlaceWords.joinToString("|")
    val after = "(?:$words)\\s*(?:\\d+|(?:$counts|[ivx]+)\\b)"
    val before = "(?:\\d+(?:st|nd|rd|th|nda|ra|ta|da|[aªº.])|$places)\\s*(?:$words)"
    return Regex("(?i)[\\s:-]+(?:$after|$before|s\\d{1,2}|(?:the\\s+)?final\\s+(?:$words))\\b.*$")
}

// The last part named without a number at the very end, such as The Final Part or Final Chapters.
private val TrailingFinal = Regex("(?i)[\\s:-]+(?:the\\s+)?final\\s+(?:part|chapters?)$")

// A season told by a Roman number at the very end, such as Overlord IV. A lone X is left alone, as a name may end in one.
private val TrailingRoman = Regex("\\s+(?:II|III|IV|V|VI|VII|VIII|IX)$")

// A season told by a bare number at the very end, such as Psycho-Pass 2.
private val TrailingNumber = Regex("\\s+([2-9])$")

// A sequel told by a sign at the very end, such as Tokyo Ghoul:re or Tokyo Ghoul √A.
private val TrailingSign = Regex("(?<=\\S)(?::re|\\s+√\\w)$", RegexOption.IGNORE_CASE)

private val Tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

// A name that is a number and the same number in words, such as 86 Eighty-Six.
private val SaidTwice = Regex("^([2-9]\\d)[:\\s]+(.+)$")

private fun saidOnce(name: String): String {
    val (number, words) = SaidTwice.find(name)?.destructured ?: return name
    val said = Tens[number[0] - '2'] + (CountWords.getOrNull(number[1] - '1') ?: "")
    return if (words.lowercase().filter { it.isLetter() } == said) number else name
}

// Words whose number is part of the name, such as Kaiju No. 8.
private val NumberedName = Regex("(?i)(?:^|\\s)(?:no|nr|number|vol|volume|season|part|cour|episode|#)\\.?$")

// The rules nobody changed, whose patterns are made once.
private val Usual = ShowRules()

private val RomanSeasons = listOf("II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")

// The name without a bare season number at its end, or the name as it is when the number belongs to it.
private fun withoutNumber(name: String): String {
    val head = name.replace(TrailingNumber, "")
    return if (head == name || NumberedName.containsMatchIn(head)) name else head
}

// The season a name tells in any of the ways sites write it, for putting the entries of one show in order. The final one comes after all others, and a name that tells none is the first.
internal fun seasonPlace(name: String): Int {
    seasonNumber(null, name)?.let { return it }
    val words = name.lowercase().split(' ', ':', '-').filter { it.isNotEmpty() }
    val at = words.indexOfFirst { it in SeasonWords }
    if (at >= 0) {
        if (words.getOrNull(at - 1) == "final") return Int.MAX_VALUE
        PlaceWords.indexOf(words.getOrNull(at - 1)).takeIf { it >= 0 }?.let { return it + 1 }
        CountWords.indexOf(words.getOrNull(at + 1)).takeIf { it >= 0 }?.let { return it + 1 }
    }
    val last = name.trim().substringAfterLast(' ')
    RomanSeasons.indexOf(last).takeIf { it >= 0 }?.let { return it + 2 }
    return if (withoutNumber(name.trim()) != name.trim()) last.toInt() else 1
}

// The name of a show whose source lists all of its seasons under one title, without the season that title was named after. A number or a Roman number at the end is only taken off when the show has such a season, so Kaiju No. 8 stays whole. Notes on the sound stay, as a dub is a title of its own.
internal fun wholeShowName(name: String, seasons: Collection<Int?>): String {
    val notes = Bracketed.findAll(name).filter { isNote(it.groupValues[1]) }.joinToString("") { " " + it.value }
    var show = Bracketed.replace(name) { if (isNote(it.groupValues[1])) "" else it.value }.tidy()
    while (true) {
        var cut = show
            .replace(Usual.seasonOnward, "")
            .replace(TrailingPart, "")
            .replace(TrailingFinal, "")
            .tidy()
        val last = cut.substringAfterLast(' ')
        val number = RomanSeasons.indexOf(last).takeIf { it >= 0 }?.plus(2)
            ?: last.toIntOrNull()?.takeIf { withoutNumber(cut) != cut }
        if (number != null && number in seasons) cut = cut.substringBeforeLast(' ').tidy()
        if (cut == show || cut.isEmpty()) break
        show = cut
    }
    return if (show.isEmpty()) name else show + notes
}

// The year in brackets that tells two shows of one name apart, such as Hunter x Hunter (2011).
private val BracketYear = Regex("[(\\[]\\s*(?:19|20)\\d\\d\\s*[)\\]]")

// Where a subtitle starts after the name of a show, such as Bleach: Thousand-Year Blood War or Demon Slayer - Swordsmith Village Arc.
private val SubtitleMark = Regex(":\\s+|\\s+[-–]\\s+")

// The same after an exclamation mark, such as Haikyu!! To the Top. A short word with one is a call and no name, so the name before it has to be longer.
private val CallMark = Regex("!+\\s+(?=\\S)")
private const val ShortestCall = 6

// Names that many shows of their own carry in front, so what follows is the show and no part of one.
private val Families = setOf(
    "mobilesuitgundam", "gundam", "macross", "digimon", "pokemon", "yugioh", "precure", "prettycure",
    "lovelive", "bangdream", "theidolmaster", "idolmaster", "kamenrider", "ultraman", "supersentai", "transformers",
    "startrek", "starwars", "marvel", "powerrangers", "csi", "ncis", "laworder", "lawandorder", "monogatari",
)

// A name in small letters and digits only, as names are compared.
private fun plainKey(name: String): String = foldName(name)

// Letters that one site writes with a mark and another without.
private const val Marked = "āáàâäãéèêëēíìîïīóòôöõōúùûüūñç×"
private const val Bare = "aaaaaaeeeeeiiiiioooooouuuuuncx"

// A name with only its letters and digits in small letters, with the marks on letters left out and a long vowel written once, so Haikyuu and Haikyu are the same.
internal fun foldName(name: String): String = buildString {
    for (raw in name) {
        if (raw != '×' && !raw.isLetterOrDigit()) continue
        val small = raw.lowercaseChar()
        val at = Marked.indexOf(small)
        val char = if (at >= 0) Bare[at] else small
        if (char == 'u' && (lastOrNull() == 'u' || lastOrNull() == 'o')) continue
        append(char)
    }
}

// The name before its subtitle, or the whole name when what is before is too short to be a show or belongs to many.
private fun withoutSubtitle(name: String, mark: Regex, shortest: Int): String {
    val at = mark.find(name) ?: return name
    val head = name.substring(0, at.range.first).tidy()
    val kept = head.count { it.isLetterOrDigit() } < shortest || plainKey(head) in Families
    return if (kept) name else head
}

// The name of the show alone, so every season, part, arc and cut of one show has the same one. Each cut runs only when its switch is on, and a name on the never list stays whole.
fun showName(name: String, rules: ShowRules = ShowRules()): String {
    val plain = name.trim()
    if (plainKey(plain) in rules.neverKeys) return plain
    var show = plain
    if (rules.notes) {
        show = Bracketed
            .replace(show) { match -> if (isNote(match.groupValues[1])) "" else match.value }
            .replace(TrailingNote, "")
    }
    if (rules.years) show = show.replace(BracketYear, "")
    for (cut in rules.ownCuts) show = show.replace(cut, "")
    show = show.tidy()
    if (rules.subtitles) {
        show = withoutSubtitle(show, SubtitleMark, rules.shortest)
        show = withoutSubtitle(show, CallMark, maxOf(rules.shortest, ShortestCall))
    }
    while (true) {
        var cut = show
        if (rules.seasons) cut = cut.replace(rules.seasonOnward, "")
        if (rules.parts) cut = cut.replace(TrailingPart, "").replace(TrailingFinal, "")
        if (rules.roman) cut = cut.replace(TrailingRoman, "")
        if (rules.subtitles) cut = saidOnce(cut.replace(TrailingSign, ""))
        cut = cut.tidy()
        if (rules.numbers) cut = withoutNumber(cut)
        if (cut == show || cut.isEmpty()) break
        show = cut
    }
    return show.ifEmpty { plain }
}

// What the card of a joined show says: its name without the season, and the season or part the card opens when that is not the first.
internal class CardName(val name: String, val season: String? = null)

internal fun cardName(title: String, rules: ShowRules): CardName {
    val whole = title.tidy()
    val name = showName(whole, rules.forCards)
    if (name == whole || !whole.startsWith(name)) return CardName(title)
    val season = whole.removePrefix(name).trimStart(' ', ':', '-', ',')
    val isFirst = seasonPlace(whole) == 1 && partNumber(whole) == null
    return CardName(name, season.takeUnless { isFirst || it.isEmpty() })
}

// One title for each show, in the place the show first came, and the earliest season of it that came, by its shortest name, as the show alone has no subtitle.
internal fun <T> oneEachShow(titles: List<T>, show: (T) -> String, name: (T) -> String): List<T> = titles
    .groupBy(show)
    .values
    .map { same -> same.minWith(compareBy({ seasonPlace(name(it)) }, { name(it).length })) }

// The show by the other names a source gives a title, as they are compared, so My Hero Academia and Boku no Hero Academia are one. A short name or one that many shows carry says too little.
internal fun otherShows(title: String, names: List<String>, rules: ShowRules): List<String> {
    if (plainKey(title) in rules.neverKeys) return emptyList()
    return names
        .map { foldName(showName(it, rules)) }
        .filter { it.length >= maxOf(rules.shortest, 2) && it !in Families && it !in rules.neverKeys }
        .distinct()
}
