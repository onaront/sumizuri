package com.sumizuri.app.data.anilist

import com.sumizuri.app.data.library.LibraryRepository
import com.sumizuri.app.data.model.Title
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.settings.SettingsRepository
import com.sumizuri.app.data.text.nowMillis
import kotlinx.coroutines.flow.first

// How far ahead the system is asked to tell, and how many episodes at most, as an iPhone holds only so many.
private const val AheadMs = 14 * 24 * 3_600_000L
private const val MostNotices = 40

// An episode of the library that airs soon. The name is empty when it must not be told.
data class AirNotice(val titleId: Long, val name: String, val episode: Int, val at: Long) {
    // What a notice about it goes by, the same each time.
    val key: String get() = "$titleId-$episode-$at"
}

// Works out which episodes to tell about at the hour they air, for the anime the person wants notices of.
class AirNotices(
    private val dates: AirDates,
    private val library: LibraryRepository,
    private val settings: SettingsRepository,
    private val toTell: suspend (Map<Long, Int>) -> Map<Long, Int>,
) {
    suspend fun on(): Boolean = settings.flag(SettingKey.AirDates, true).first() &&
        settings.flag(SettingKey.AirNotify, false).first()

    // The episodes that air next, the soonest first, or none while it is off. With fresh the days are asked for again when they are old.
    suspend fun coming(hideNames: Boolean, fresh: Boolean): List<AirNotice> {
        if (!on()) return emptyList()
        val titles = library.library.first().associateBy(Title::id)
        val asked = if (fresh) {
            quietLookup(
                "the days episodes air",
            ) { dates.refreshed(titles.values.toList()) }
        } else {
            null
        }
        val days = (asked ?: dates.kept()).filterKeys(titles::containsKey)
        val told = toTell(days.mapValues { it.value.size })
        val until = nowMillis() + AheadMs
        return days
            .filterKeys(told::containsKey)
            .flatMap { (id, all) ->
                all
                    .filter { it.at <= until && it.episode > 0 }
                    .map { AirNotice(id, if (hideNames) "" else titles.getValue(id).name, it.episode, it.at) }
            }
            // The same show from two sources is told once.
            .distinctBy { if (hideNames) it.key else Triple(it.name.lowercase(), it.episode, it.at) }
            .sortedBy { it.at }
            .take(MostNotices)
    }
}
