package com.sumizuri.app.data.library

import com.sumizuri.app.data.anilist.AirDay
import com.sumizuri.app.data.model.Title

// How many of the newest chapters of a title the schedule is worked out from.
const val SmartSample = 12

private const val Day = 24L * 60 * 60 * 1000

// A title needs this many different release days before its rhythm is trusted.
private const val FewestDays = 3

// The shortest and the longest gap the rhythm of a title can have.
private const val ShortestGap = Day
private const val LongestGap = 90 * Day

// A title is asked a day before it is due unless the person chose otherwise, since sources are not exact about when a chapter came out.
const val UsualEarlyDays = 1

// A title with nothing new for this many months is taken as resting, and is asked once a week.
const val UsualRestMonths = 6
private const val Resting = 180 * Day

// The day of the last chapter of a title and the usual gap between its chapters, which is the middle of the gaps between the days its newest chapters came out.
private class Rhythm(val last: Long, val gap: Long)

// The rhythm of a title, or null when it has too few dated chapters to have one.
private fun rhythmOf(times: List<Long>): Rhythm? {
    val days = times.map { it / Day }.distinct().sortedDescending()
    if (days.size < FewestDays) return null
    val gaps = days.zipWithNext { newer, older -> (newer - older) * Day }.sorted()
    return Rhythm(days.first() * Day, gaps[gaps.size / 2].coerceIn(ShortestGap, LongestGap))
}

// Works out which titles are not due for a check yet. The next chapter of a title is expected one gap after the last one. A title with too few dated chapters to have a rhythm is always asked, and so is a title whose next chapter is already late. A resting title is asked on one day of the week, which depends on the title, so the resting ones are not all asked together.
fun titlesNotDue(
    releases: Map<Long, List<Long>>,
    now: Long,
    // With 0 months no title counts as resting.
    restMonths: Int = UsualRestMonths,
    earlyDays: Int = UsualEarlyDays,
): Set<Long> = buildSet {
    for ((id, times) in releases) {
        val rhythm = rhythmOf(times) ?: continue
        if (restMonths > 0 && now - rhythm.last > restMonths * 30 * Day) {
            if ((now / Day) % 7 != id % 7) add(id)
            continue
        }
        if (rhythm.last + rhythm.gap - earlyDays * Day > now) add(id)
    }
}

// When the next chapter of each title is expected, as epoch milliseconds. Titles with no rhythm and resting titles have no expected day.
fun nextReleases(releases: Map<Long, List<Long>>, now: Long): Map<Long, Long> = buildMap {
    for ((id, times) in releases) {
        val rhythm = rhythmOf(times) ?: continue
        if (now - rhythm.last > Resting) continue
        put(id, rhythm.last + rhythm.gap)
    }
}

// A title of the library and the day its next chapter is expected.
// With an episode the day is the one it airs on, and a guess otherwise.
data class UpcomingTitle(val title: Title, val at: Long, val episode: Int? = null)

// What the calendar of releases shows for a title: the days its newest chapters came out, and when its next ones are expected, which is the day of its last chapter and the usual gap after it. A title with no rhythm, or one resting, has no expected days.
// The episodes that air are known by their day, and then nothing is guessed.
class ReleasePlan(
    val title: Title,
    val past: List<Long>,
    val last: Long?,
    val gap: Long?,
    val airs: List<AirDay> = emptyList(),
)

// The plans with the days episodes air in place of the guesses, for the titles they are known of.
fun List<ReleasePlan>.withAirDays(titles: List<Title>, airs: Map<Long, List<AirDay>>): List<ReleasePlan> {
    val planned = associateBy { it.title.id }
    val aired = titles.mapNotNull { title ->
        airs[title.id]?.let { ReleasePlan(title, planned[title.id]?.past.orEmpty(), null, null, it) }
    }
    return filter { it.title.id !in airs } + aired
}

// The same for the list of what comes next.
fun List<UpcomingTitle>.withNextEpisodes(titles: List<Title>, airs: Map<Long, List<AirDay>>): List<UpcomingTitle> {
    val aired = titles.mapNotNull { title -> airs[title.id]?.first()?.let { UpcomingTitle(title, it.at, it.episode) } }
    return (filter { it.title.id !in airs } + aired).sortedBy { it.at }
}

fun releasePlans(titles: List<Title>, releases: Map<Long, List<Long>>, now: Long): List<ReleasePlan> =
    titles.mapNotNull { title ->
        val times = releases[title.id].orEmpty()
        if (times.isEmpty()) return@mapNotNull null
        val rhythm = rhythmOf(times)?.takeIf { now - it.last <= Resting }
        ReleasePlan(title, times, rhythm?.last, rhythm?.gap)
    }
