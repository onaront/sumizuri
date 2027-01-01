package com.sumizuri.app.data.learning

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class RenshuuTarget(val id: Int, val name: String, val schedule: Boolean)

@Serializable
data class RenshuuAccount(
    val sealedToken: String,
    val target: RenshuuTarget? = null,
    val cache: String = "",
    val count: Int = 0,
    val threshold: Int = 70,
    val manga: Boolean = false,
    val anime: Boolean = false,
    val novels: Boolean = false,
)

internal fun kanaKey(text: String) = buildString(text.length) {
    for (c in text) append(if (c in 'ァ'..'ヶ') c - 96 else c)
}

internal data class MasterySpan(val start: Int, val end: Int, val known: Boolean)

// Match the longest studied surface form at each position without scanning the full vocabulary per page.
internal class RenshuuVocabulary(private val scores: Map<String, Int>, private val threshold: Int) {
    private val lengths = scores.keys.groupBy { it.first() }.mapValues { (_, words) ->
        words.map { it.length }.distinct().sortedDescending()
    }

    fun known(term: String): Boolean? = scores[kanaKey(term)]?.let { it >= threshold }

    fun spans(text: String): List<MasterySpan> = buildList {
        val key = kanaKey(text)
        var at = 0
        while (at < key.length) {
            var next = at + 1
            for (size in lengths[key[at]].orEmpty()) {
                if (at + size > key.length) continue
                val score = scores[key.substring(at, at + size)] ?: continue
                next = at + size
                add(MasterySpan(at, next, score >= threshold))
                break
            }
            at = next
        }
    }
}

internal suspend fun LearningStore.renshuuVocabulary(account: RenshuuAccount): RenshuuVocabulary? = access {
    prepare("SELECT body FROM renshuu_words WHERE cache=?").use {
        it.bindText(1, account.cache)
        if (it.step()) RenshuuVocabulary(Json.decodeFromString(it.getText(0)), account.threshold) else null
    }
}
