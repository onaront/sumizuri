package com.sumizuri.app.data.library

import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.data.anilist.AniListNames
import com.sumizuri.app.data.anilist.aniListNamesOf
import com.sumizuri.app.data.anilist.searchAniList
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.data.tracker.list
import com.sumizuri.app.data.tracker.long
import com.sumizuri.app.data.tracker.obj
import com.sumizuri.app.data.tracker.text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

private const val Tag = "covers"

// What was found is kept this long, so going back to a title does not ask again.
private const val KeepMs = 30 * 60 * 1000L

// How many seasons of a show are asked about in one question, and how many shows are looked at for each.
private const val SeasonsAsked = 5
private const val EachFinds = 3

// How alike a found show must be to its name, and how much of the name of a film must be found in what the source says of it.
private const val Alike = 0.75
private const val Told = 0.6

private const val Entry = "id type format episodes $AniListNames bannerImage coverImage { extraLarge large }"
private const val Fields = "$AniListNames relations { edges { relationType(version: 2) node { $Entry } } }"

// Words of a name that only say what kind of video it is, so they tell no film from another.
private val KindWords = setOf("movie", "film", "ova", "ona", "special", "tv", "episode")

// A film or another extra of a show: all its names, the one to show, what AniList files it under, how many episodes it has, and its pictures.
internal class ShowExtra(
    val names: List<String>,
    val name: String,
    val format: String,
    val episodes: Int,
    val poster: String?,
    val wide: String?,
)

// The films, OVAs and specials of a show as AniList relates them to its seasons. Sources often list them with nothing but a number, so this gives them their names and pictures.
class ShowExtras {
    private val lock = Mutex()
    private val recent = HashMap<String, Pair<Long, List<ShowExtra>>>()

    // The extras of the show, asked for by its name and the names of its seasons, as each season knows only the ones next to it.
    internal suspend fun of(show: String, seasons: Collection<String>): List<ShowExtra> {
        val asked = (listOf(show) + seasons)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(SeasonsAsked)
        val id = asked.joinToString("|").lowercase()
        // The page asks for the posters and for the episodes at the same time, so the second one waits for the answer of the first.
        return lock.withLock {
            val now = nowMillis()
            recent[id]?.takeIf { now - it.first < KeepMs }?.let { return it.second }
            val found = try {
                ask(asked, show)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLog.info(Tag, "The films of $show could not be looked up: ${error.message}")
                return emptyList()
            }
            recent[id] = now to found
            found
        }
    }

    private suspend fun ask(names: List<String>, show: String): List<ShowExtra> =
        searchAniList(names, EachFinds, Fields) { true }
            .flatMapIndexed { index, found -> relatedOf(names[index], found) }
            .distinctBy { it.long("id") }
            .map { extraOf(it, show) }

    // What is related to the found show most alike to the name. A show that only shares a character is another show.
    private fun relatedOf(name: String, found: List<JsonObject>): List<JsonObject> {
        val best = found
            .map { it to likeness(name, aniListNamesOf(it)) }
            .filter { it.second >= Alike }
            .maxByOrNull { it.second }
            ?.first ?: return emptyList()
        return best["relations"]
            .obj()
            ?.get("edges")
            .list()
            .mapNotNull { it.obj() }
            .filter { it.text("relationType") != "CHARACTER" }
            .mapNotNull { it["node"].obj() }
            .filter { it.text("type") == "ANIME" && it.text("format") in setOf("MOVIE", "OVA", "ONA", "SPECIAL") }
    }

    private fun extraOf(entry: JsonObject, show: String): ShowExtra {
        val title = entry["title"].obj()
        val names = aniListNamesOf(entry)
        val cover = entry["coverImage"].obj()
        return ShowExtra(
            names = names,
            name = withoutShow(title.text("english") ?: title.text("romaji") ?: names.firstOrNull().orEmpty(), show),
            format = entry.text("format").orEmpty(),
            episodes = entry.long("episodes")?.toInt() ?: 1,
            poster = cover.text("extraLarge") ?: cover.text("large"),
            wide = entry.text("bannerImage"),
        )
    }
}

// The name of a film without the show in front, as it stands on the page of the show.
internal fun withoutShow(name: String, show: String): String {
    // Only letters and digits are compared, as the two may differ in their spaces and marks.
    val lead = show.filter(Char::isLetterOrDigit)
    var at = 0
    var met = 0
    while (met < lead.length && at < name.length) {
        val char = name[at++]
        if (!char.isLetterOrDigit()) continue
        if (!char.equals(lead[met++], ignoreCase = true)) return name
    }
    val rest = name.drop(at)
    if (met < lead.length || rest.firstOrNull()?.isLetterOrDigit() == true) return name
    return rest.trimStart(' ', ':', '-', '–', '!', '~').ifBlank { name }
}

// What AniList may file the videos of a group under, the likeliest first, by the name of the group.
private fun formatsOf(group: String): List<String> {
    val words = nameWords(group)
    return when {
        words.any { it in setOf("movie", "film", "filme", "pelicula", "película") } -> listOf("MOVIE")
        "ova" in words -> listOf("OVA", "SPECIAL", "ONA")
        else -> listOf("SPECIAL", "OVA", "ONA")
    }
}

// The extras a group such as Movies may hold, the likeliest kind first.
internal fun extrasOfGroup(group: String, all: List<ShowExtra>): List<ShowExtra> {
    val formats = formatsOf(group)
    return all.filter { it.format in formats }.sortedBy { formats.indexOf(it.format) }
}

// A poster for each group, by its key. The groups AniList files something of the very same kind for choose first, and no two take the same picture.
internal fun extraPosters(groups: Map<String, String>, all: List<ShowExtra>): Map<String, String> {
    val taken = HashMap<String, String>()
    val exact = groups.entries.sortedByDescending { (_, group) ->
        val first = formatsOf(group).first()
        all.any { it.format == first }
    }
    for ((key, group) in exact) {
        val poster = extrasOfGroup(group, all).firstNotNullOfOrNull { extra ->
            extra.poster?.takeIf { it !in taken.values }
        }
        if (poster != null) taken[key] = poster
    }
    return taken
}

// The extra a video is, by the words of its address and its name, or null when that is not sure. The words of the show say nothing, as every video of it has them. A group with one video and one extra to pick from needs no words.
internal fun extraFor(told: String, show: String, group: List<ShowExtra>, videos: Int): ShowExtra? {
    val have = nameWords(told)
    val shown = nameWords(show)
    val scored = group
        .map { extra ->
            extra to extra.names.maxOfOrNull { name ->
                val own = nameWords(name) - shown - KindWords
                val hits = own.count(have::contains)
                if (own.isEmpty() || hits < own.size * Told) 0 else hits
            }
        }.filter { (it.second ?: 0) > 0 }
        .sortedByDescending { it.second }
    val best = scored.firstOrNull()
    if (best != null) return best.first.takeIf { scored.getOrNull(1)?.second != best.second }
    val likeliest = group.filter { it.format == group.first().format }
    return likeliest.singleOrNull()?.takeIf { videos <= maxOf(1, it.episodes) }
}

// The seasons that hold extras among the ones to look up, by their key, each with its name without the show in front.
internal fun extraGroups(show: String, names: Map<String, String>): Map<String, String> = names
    .mapValues { (_, name) -> withoutShow(name, show) }
    .filter { (key, group) -> isExtras(key, null) || (group != names[key] && isExtras(null, group)) }
