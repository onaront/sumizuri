package com.sumizuri.app.data.learning

import kotlinx.serialization.Serializable

enum class OcrEngine { Local, Automatic, Lens, Hayai, Mokuro, Manga, MlKit }

@Serializable
data class OcrConfig(
    val engine: OcrEngine = OcrEngine.Local,
    val endpoint: String = "",
    val sealedKey: String = "",
    val uploadAllowed: Boolean = false,
    val inactiveLensKey: String = "",
) {
    val lensKey get() = if (engine.usesLens && sealedKey.isNotEmpty()) sealedKey else inactiveLensKey
    val lensEnabled get() = engine.usesLens && uploadAllowed && sealedKey.isNotEmpty()

    fun switchTo(next: OcrConfig) = if (next.lensEnabled) next else next.copy(inactiveLensKey = lensKey)

    fun forgetLens() = when (engine) {
        OcrEngine.Lens -> OcrConfig()
        OcrEngine.Automatic -> OcrConfig(OcrEngine.Automatic)
        else -> copy(inactiveLensKey = "")
    }
}

internal val OcrEngine.usesLens get() = this == OcrEngine.Lens || this == OcrEngine.Automatic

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
    val audio: String = "",
    val appearance: Appearance = Appearance.System,
    val placement: Placement = Placement.Center,
    val width: Int = 430,
    val popupHeight: Int = 360,
    val popupOpacity: Int = 100,
    val hoshi: Boolean = true,
    val renshuu: RenshuuAccount? = null,
    val anime: AnimeOptions = AnimeOptions(),
    val ankiDeck: String = "",
    val averageFrequency: Boolean = false,
    val fontSize: Int = 16,
    val saved: List<SavedWord> = emptyList(),
    val highlight: Boolean = true,
    val showOutlines: Boolean = false,
    val manualScan: Boolean = false,
    val scanChapter: Boolean = false,
    val ocr: OcrConfig = OcrConfig(),
    val mokuroServer: String = "",
)

@Serializable
data class LearningSettings(
    val enabled: Boolean = false,
    val active: String = "Default",
    val autoUpdate: Boolean = false,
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
        return copy(
            active = name,
            profiles =
            profiles +
                profile.copy(
                    name = name,
                    history = emptyList(),
                    saved = emptyList(),
                    renshuu = null,
                    anime = AnimeOptions(),
                    ocr = OcrConfig(),
                    mokuroServer = "",
                ),
        )
    }

    fun rename(name: String): LearningSettings {
        require(name.isNotBlank() && profiles.none { it.name != active && it.name.equals(name, true) })
        return copy(
            active = name,
            profiles = profiles.map { if (it.name == active) it.copy(name = name) else it },
            overrides = overrides.mapValues { if (it.value == active) name else it.value },
        )
    }

    fun removeActive(): LearningSettings {
        val rest = profiles.filterNot { it.name == active }
        return copy(active = rest.first().name, profiles = rest, overrides = overrides.filterValues { it != active })
    }
}

data class Dictionary(
    val id: Long,
    val title: String,
    val revision: String,
    val count: Long,
    val source: String = "",
    val categories: String = "",
    val attribution: String = "",
)

data class LearningState(
    val settings: LearningSettings,
    val books: List<Dictionary>,
    val bytes: Long,
    val reusable: Long,
)

data class Word(
    val term: String,
    val reading: String,
    val definition: String,
    val source: String,
    val frequency: List<String>,
    val pitch: List<String>,
    val formatting: String = "",
    val bookId: Long = 0,
    val termTags: String = "",
)

enum class Appearance { System, Light, Dark, Ink }

enum class Placement { Top, Center, Bottom }

enum class Catalog(val label: String, val file: String) {
    Terms("JMdict", "JMdict_english"),
    Examples("JMdict + examples", "JMdict_english_with_examples"),
    Kanji("KANJIDIC", "KANJIDIC_english"),
    ;

    val address get() = "https://github.com/yomidevs/jmdict-yomitan/releases/latest/download/$file"
}

@Serializable
data class SavedWord(
    val term: String,
    val reading: String,
    val sentence: String,
    val title: String,
    val definition: String,
)
