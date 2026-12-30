package com.sumizuri.app.data.anilist

import com.sumizuri.app.data.model.ChapterPlace
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.feature.player.EpisodeKind
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration.Companion.seconds

private const val Api = "https://api.jikan.moe/v4/anime"

// The most pages of a hundred episodes that are read for one show.
private const val MostPages = 15

// An episode as the marks need it: its id, its number and the season the source puts it in.
class ShowEpisode(val id: Long, val number: Double, val season: String?)

// Looks up which episodes of an anime are fillers or recaps, as MyAnimeList marks them, through the open Jikan service.
class FillerMarks(private val shows: ShowNumbers) {
    private val http = HttpClient { install(HttpTimeout) { requestTimeoutMillis = 10_000 } }

    // The marks of each show by the number of its episodes, kept while the app runs.
    private val known = HashMap<Long, Map<Int, EpisodeKind>>()

    // The marked episodes among those of the season of the place, by their id.
    suspend fun of(place: ChapterPlace, episodes: List<ShowEpisode>): Map<Long, EpisodeKind> {
        if (place.kind != Kind.Anime) return emptyMap()
        val (show, number) = quietLookup("the show of an episode") { shows.of(place) } ?: return emptyMap()
        val marks = known[show] ?: quietLookup("the fillers") { ask(show) }?.also { known[show] = it }
        if (marks.isNullOrEmpty()) return emptyMap()
        val season = episodes.firstOrNull { it.id == place.id }?.season
        val before = place.number - number
        return episodes
            .filter { it.season == season }
            .mapNotNull { episode ->
                val at = (episode.number - before).takeIf { it % 1.0 == 0.0 }?.toInt()
                marks[at]?.let { episode.id to it }
            }.toMap()
    }

    private suspend fun ask(show: Long): Map<Int, EpisodeKind>? {
        val marks = HashMap<Int, EpisodeKind>()
        for (page in 1..MostPages) {
            // The service takes a few questions a second at most.
            if (page > 1) delay(1.seconds)
            val answer = http.get("$Api/$show/episodes?page=$page")
            if (!answer.status.isSuccess()) return marks.takeIf { page > 1 }
            val body = Json.parseToJsonElement(answer.bodyAsText()).jsonObject
            for (row in (body["data"] as? JsonArray).orEmpty()) {
                val episode = row as? JsonObject ?: continue
                val number = (episode["mal_id"] as? JsonPrimitive)?.intOrNull ?: continue
                if (episode.says("filler")) marks[number] = EpisodeKind.Filler
                if (episode.says("recap")) marks[number] = EpisodeKind.Recap
            }
            if ((body["pagination"] as? JsonObject)?.says("has_next_page") != true) break
        }
        return marks
    }

    private fun JsonObject.says(name: String) = (this[name] as? JsonPrimitive)?.booleanOrNull == true
}
