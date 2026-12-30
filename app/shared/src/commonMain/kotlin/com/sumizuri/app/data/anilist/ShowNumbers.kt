package com.sumizuri.app.data.anilist

import com.sumizuri.app.data.db.AppDatabase
import com.sumizuri.app.data.model.ChapterPlace
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.data.tracker.ShowSeasons
import com.sumizuri.app.feature.title.chapter.seasonLookupNames

// Finds which show an episode belongs to on MyAnimeList and its number there, for the services that mark episodes by it.
class ShowNumbers(private val db: AppDatabase, private val aniList: AniListLookup) {
    // The show of the episode on MyAnimeList and its number there. Each season is a show of its own there, and counts from one.
    suspend fun of(place: ChapterPlace): Pair<Long, Int>? {
        val links = db.trackerLinks().ofTitles(listOf(place.titleId))
        val names = listOfNotNull(place.titleName, db.titles().nameOf(place.titleId))
        val rows = db.chapters().allOf(place.titleId)
        val seasons = ShowSeasons.of(db.trackerLinks().seasonsOf(place.titleId))
        val mine = rows.firstOrNull { it.id == place.id }?.season
        val season = seasons?.list?.firstOrNull { it.mark.season == mine }
        val number = (season?.within(place.number) ?: place.number).takeIf { it >= 1 && it % 1.0 == 0.0 }?.toInt()
        if (number == null) return null
        val entry = if (seasons == null) {
            aniList.linked(links) ?: aniList.find(names.distinct(), Kind.Anime)
        } else {
            // An episode in no season, such as a film among the extras, is no episode of the show.
            season ?: return null
            val own = links.filter { seasons.keyOf(it) == season.key }
            val called = seasonLookupNames(place.titleName, rows.map { it.season to it.seasonName })[mine]
            aniList.linked(own) ?: aniList.find(listOf(called ?: place.titleName), Kind.Anime)
        }
        return entry?.malId?.let { it to number }
    }
}
