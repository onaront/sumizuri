package com.sumizuri.app.data.model

import com.sumizuri.app.data.library.isExtras
import com.sumizuri.app.data.library.partNumber
import com.sumizuri.app.data.library.seasonNumber

// The season a chapter is in, for naming it next to its number. Only titles with seasons have one.
data class SeasonTag(val key: String?, val name: String?, val isFirst: Boolean = false)

// The season of a row that is shown away from its title, or null when there is none to tell.
fun seasonTagOf(key: String?, name: String?): SeasonTag? = key?.let { SeasonTag(it, name) }

// The seasons of a title in the order they are shown and watched, and whether the chapters with no season are its first season.
class SeasonOrder(val keys: List<String?>, val noneIsFirst: Boolean) {
    private val rank = keys.withIndex().associate { it.value to it.index }

    fun rankOf(season: String?): Int = rank[season] ?: keys.size
}

// Seasons with a number go by it, whether the source gives the number alone or a name such as Season 2, and parts of one season by the number of the part. Named ones follow, then the extras such as films and specials, which some sources list as season zero. Chapters with no season go last, or first as season one when every other season is numbered above one, since some sources leave the first season unnamed.
fun seasonOrder(seasons: Collection<String?>): SeasonOrder {
    val keyed = seasons.filterNotNull().distinct()
    val numberOf = keyed.associateWith { key -> key.toDoubleOrNull() ?: seasonNumber(null, key)?.toDouble() }
    val extras = keyed.filter { isExtras(it, null) }.sortedBy { it.lowercase() }
    val numbered = keyed
        .filter { it !in extras && numberOf[it] != null }
        .sortedWith(compareBy({ numberOf[it] }, { partNumber(it) ?: 0 }))
    val named = keyed.filter { it !in extras && numberOf[it] == null }
    val none = null in seasons
    val noneIsFirst =
        none && named.isEmpty() && numbered.isNotEmpty() && numbered.all { (numberOf[it] ?: 0.0) > 1 }
    val keys = buildList {
        if (noneIsFirst) add(null)
        addAll(numbered)
        addAll(named)
        addAll(extras)
        if (none && !noneIsFirst) add(null)
    }
    return SeasonOrder(keys, noneIsFirst)
}
