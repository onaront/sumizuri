package com.sumizuri.app.data.anilist

import com.sumizuri.app.data.tracker.long
import com.sumizuri.app.data.tracker.list
import com.sumizuri.app.data.tracker.obj
import com.sumizuri.app.data.db.AppDatabase
import com.sumizuri.app.data.db.setting.SettingEntity
import com.sumizuri.app.data.library.likeness
import com.sumizuri.app.data.library.realSeasons
import com.sumizuri.app.data.library.seasonQueries
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.data.model.Status
import com.sumizuri.app.data.model.Title
import com.sumizuri.app.data.model.seasonOrder
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.data.tracker.TrackerId
import com.sumizuri.app.feature.title.chapter.seasonLookupNames
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.putJsonArray

private const val Key = "memo.airing"
private const val HourMs = 3_600_000L

// The days are asked for again after this long, and a name that found nothing is tried again after a week.
private const val FreshMs = 12 * HourMs
private const val TryAgainMs = 7 * 24 * HourMs

// How many shows one question asks about, by their number and by their name, and how many names are looked up at most each time.
private const val NumbersAtOnce = 50
private const val NamesAtOnce = 8
private const val MostNames = 64

private const val Alike = 0.75
private const val Days = "id airingSchedule(notYetAired: true, perPage: 25) { nodes { airingAt episode } }"

private val Format = Json { ignoreUnknownKeys = true }

// When an episode airs, and which one it is.
@Serializable
class AirDay(val at: Long, val episode: Int)

// What is known of one title: its shows on AniList, none when no name fits, when that was looked up, and the days to come.
@Serializable
private class Known(val shows: List<Long>, val at: Long, val days: List<AirDay>)

// The days the next episodes of the anime in the library air, as AniList lists them, kept so the calendar opens at once.
class AirDates(private val db: AppDatabase) {
    private val lock = Mutex()

    // The days that are known now, without asking anyone.
    suspend fun kept(): Map<Long, List<AirDay>> = read().daysToCome()

    // The same after asking for what is new or old. The shows of a tracker are used where there are some, and the names of the title otherwise.
    suspend fun refreshed(titles: List<Title>): Map<Long, List<AirDay>> = lock.withLock {
        val now = nowMillis()
        val known = read().toMutableMap()
        val wanted = titles.filter { it.kind == Kind.Anime && it.status != Status.Completed && it.status != Status.Cancelled }
        known.keys.retainAll(wanted.map { it.id }.toSet())
        val stale = wanted.filter { title ->
            val before = known[title.id] ?: return@filter true
            now - before.at > if (before.shows.isEmpty()) TryAgainMs else FreshMs
        }
        if (stale.isEmpty()) return known.daysToCome()
        val linked = linkedShows(stale)
        val shows = stale.mapNotNull { title ->
            (linked[title.id] ?: known[title.id]?.shows)?.takeIf { it.isNotEmpty() }?.let { title.id to it }
        }.toMap()
        val days = shows.values.flatten().distinct().chunked(NumbersAtOnce).flatMap { byNumber(it) }.toMap()
        for ((title, ids) in shows) known[title] = Known(ids, now, ids.flatMap { days[it].orEmpty() }.sortedBy { it.at })
        for (some in stale.filter { it.id !in shows }.take(MostNames).chunked(NamesAtOnce)) {
            val found = byName(some)
            for ((title, show) in some.zip(found)) {
                known[title.id] = Known(listOfNotNull(show?.first), now, show?.second.orEmpty())
            }
        }
        db.settings().put(SettingEntity(Key, Format.encodeToString<Map<Long, Known>>(known)))
        known.daysToCome()
    }

    private fun Map<Long, Known>.daysToCome(): Map<Long, List<AirDay>> {
        val now = nowMillis()
        return mapValues { (_, known) -> known.days.filter { it.at >= now } }.filterValues { it.isNotEmpty() }
    }

    private suspend fun read(): Map<Long, Known> {
        val text = db.settings().get(Key) ?: return emptyMap()
        return runCatching { Format.decodeFromString<Map<Long, Known>>(text) }.getOrDefault(emptyMap())
    }

    // The shows the person follows the titles with. A show of MyAnimeList is found on AniList by its number there.
    private suspend fun linkedShows(titles: List<Title>): Map<Long, List<Long>> {
        val links = titles.map { it.id }.chunked(500).flatMap { db.trackerLinks().ofTitles(it) }
        val own = links.filter { it.tracker == TrackerId.AniList.id }.groupBy({ it.titleId }, { it.remoteId })
        val mal = links.filter { it.tracker == TrackerId.Mal.id && it.titleId !in own }
        val turned = mal.map { it.remoteId }.distinct().chunked(NumbersAtOnce).flatMap { some ->
            ask("idMal_in", some, "id idMal").mapNotNull { show ->
                show.long("idMal")?.let { from -> show.long("id")?.let { from to it } }
            }
        }.toMap()
        return own + mal.groupBy({ it.titleId }, { it.remoteId }).mapValues { (_, ids) -> ids.mapNotNull { turned[it] } }
            .filterValues { it.isNotEmpty() }
    }

    private suspend fun byNumber(ids: List<Long>): List<Pair<Long, List<AirDay>>> =
        ask("id_in", ids, Days).mapNotNull { show -> show.long("id")?.let { it to daysOf(show) } }

    private suspend fun ask(by: String, ids: List<Long>, fields: String): List<JsonObject> {
        val query = "query(\$ids: [Int]) { Page(perPage: $NumbersAtOnce) { media($by: \$ids, type: ANIME) { $fields } } }"
        val data = askAniList(query) { putJsonArray("ids") { ids.forEach { add(JsonPrimitive(it)) } } }
        return data["Page"].obj()?.get("media").list().mapNotNull { it.obj() }
    }

    // The show that airs now under each name. One that has ended is passed over, as a long series keeps its name for each season.
    private suspend fun byName(titles: List<Title>): List<Pair<Long, List<AirDay>>?> {
        val names = titles.map { namesOf(it) }
        val asked = names.flatten().distinct()
        val answers = asked.zip(searchAniList(asked, 10, "$Days $AniListNames") { true }).toMap()
        return names.map { own -> own.firstNotNullOfOrNull { name -> airing(name, answers[name].orEmpty()) } }
    }

    // The names a title is looked up by. A show whose source lists its seasons together airs in its latest one, so that is asked for first.
    private suspend fun namesOf(title: Title): List<String> {
        val seasons = db.trackerLinks().seasonsOf(title.id).map { it.season to it.name }
        val latest = seasonOrder(realSeasons(seasons).keys).keys.lastOrNull()
        val season = latest?.let { seasonLookupNames(title.savedName, seasons)[it] }
        return listOfNotNull(season, title.savedName).map { seasonQueries(it).firstOrNull() ?: it }.distinct()
    }

    // The show found under a name that has days to come, the one most alike to the name.
    private fun airing(name: String, found: List<JsonObject>): Pair<Long, List<AirDay>>? = found
        .map { show -> show to likeness(name, aniListNamesOf(show)) }
        .filter { (show, alike) -> alike >= Alike && daysOf(show).isNotEmpty() }
        .maxByOrNull { it.second }
        ?.first
        ?.let { show -> show.long("id")?.let { it to daysOf(show) } }

    private fun daysOf(show: JsonObject): List<AirDay> = show["airingSchedule"].obj()?.get("nodes").list().mapNotNull {
        val day = it.obj() ?: return@mapNotNull null
        AirDay((day.long("airingAt") ?: return@mapNotNull null) * 1000, day.long("episode")?.toInt() ?: 0)
    }
}
