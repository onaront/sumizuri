package com.sumizuri.app.data.learning

import kotlinx.serialization.Serializable

enum class Trigger { Tap, Hold, Hover, ShiftClick, Off }

@Serializable
data class LearningProfile(
    val name: String = "Default",
    val language: String = "ja",
    val order: List<Long> = emptyList(),
    val disabled: Set<Long> = emptySet(),
    val history: List<String> = emptyList(),
    val remember: Boolean = false,
    val deinflect: Boolean = true,
    val frequency: Boolean = true,
    val pitch: Boolean = true,
    val limit: Int = 10,
    val trigger: Trigger = Trigger.Tap,
    val fontSize: Int = 16,
)

@Serializable
data class LearningSettings(
    val enabled: Boolean = false,
    val active: String = "Default",
    val overrides: Map<Long, String> = emptyMap(),
    val media: Set<Int> = emptySet(),
    val profiles: List<LearningProfile> = listOf(LearningProfile()),
) {
    val profile get() = profiles.first { it.name == active }

    fun forTitle(id: Long?, kind: Int?): LearningSettings {
        if (id == null) return this
        return copy(active = overrides[id] ?: active, enabled = enabled && kind in media)
    }

    fun edit(change: (LearningProfile) -> LearningProfile) = copy(
        profiles = profiles.map { if (it.name == active) change(it) else it },
    )

    fun create(name: String): LearningSettings {
        require(name.isNotBlank() && profiles.none { it.name.equals(name, true) })
        return copy(active = name, profiles = profiles + profile.copy(name = name, history = emptyList()))
    }

    fun removeActive(): LearningSettings {
        val rest = profiles.filterNot { it.name == active }
        return copy(active = rest.first().name, profiles = rest, overrides = overrides.filterValues { it != active })
    }
}

data class Dictionary(val id: Long, val title: String, val revision: String, val count: Long)

data class LearningState(val settings: LearningSettings, val books: List<Dictionary>)

data class Word(
    val term: String,
    val reading: String,
    val definition: String,
    val source: String,
    val frequency: List<String>,
    val pitch: List<String>,
)

// Try the literal spelling first. Only show a proposed base form if a dictionary contains it.
internal fun candidates(query: String, profile: LearningProfile): Set<String> = buildSet {
    add(query)
    if (profile.language != "ja" || !profile.deinflect) return@buildSet
    fun replace(suffix: String, vararg endings: String) {
        if (query.endsWith(suffix) && query.length > suffix.length) {
            for (end in endings) add(query.dropLast(suffix.length) + end)
        }
    }
    for (ending in listOf("ます", "ました", "ません", "ませんでした", "ましょう", "たい", "たくない")) {
        replace(ending, "る")
        for ((i, kana) in "いきぎしちにびみり".withIndex()) {
            replace("$kana$ending", "うくぐすつぬぶむる"[i].toString())
        }
    }
    for (ending in listOf("ない", "なかった")) {
        replace(ending, "る")
        for ((i, kana) in "わかがさたなばまら".withIndex()) {
            replace("$kana$ending", "うくぐすつぬぶむる"[i].toString())
        }
    }
    for (ending in listOf("た", "て", "ている", "ていた")) {
        replace(ending, "る")
        replace("っ$ending", "う", "つ", "る")
        replace("い$ending", "く")
        replace("し$ending", "す")
        val voiced = (if (ending.first() == 'た') "だ" else "で") + ending.drop(1)
        replace("ん$voiced", "む", "ぶ", "ぬ")
        replace("い$voiced", "ぐ")
    }
    for (ending in listOf("かった", "くない", "くなかった", "くて")) replace(ending, "い")
    for (ending in listOf("した", "して", "します", "しました", "しない", "しなかった")) {
        if (query.endsWith(ending)) add(query.dropLast(ending.length) + "する")
    }
}
