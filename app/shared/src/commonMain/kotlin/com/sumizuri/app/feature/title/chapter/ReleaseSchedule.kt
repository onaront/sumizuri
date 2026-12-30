package com.sumizuri.app.feature.title.chapter

import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.data.text.weekdayOf
// A pattern needs this many dates, and the top weekday needs this share of them.
private const val FewestDates = 4
private const val ClearShare = 0.4
private const val DayMs = 24L * 60 * 60 * 1000

// Only the latest dates count, as an earlier season may have come on another day, and a title with nothing new for this long has no usual day now.
private const val LatestDates = 26
private const val QuietMs = 60 * DayMs

// The weekday of a time, with Monday as 0. The day is counted in UTC.
private fun weekdayAt(time: Long): Int = weekdayOf(time.floorDiv(DayMs)) - 1

// The weekday a title most likely comes out on, with Monday as 0, guessed from the dates of its chapters. It is null when there is no clear pattern.
fun guessReleaseDay(times: List<Long>, now: Long = nowMillis()): Int? {
    val dates = times.filter { it > 0 }.sortedDescending().take(LatestDates)
    if (dates.size < FewestDates || now - dates.first() > QuietMs) return null
    val top = dates.groupingBy(::weekdayAt).eachCount().maxByOrNull { it.value } ?: return null
    return if (top.value < dates.size * ClearShare) null else top.key
}
