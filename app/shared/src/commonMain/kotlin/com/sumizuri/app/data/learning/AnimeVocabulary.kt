package com.sumizuri.app.data.learning

import com.sumizuri.app.data.learning.network.StudyToken
import com.sumizuri.app.feature.reader.lookup.WordPick
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// Parse without adding hundreds of automatic lookups to the user's dictionary history.
internal suspend fun LearningStore.captionWords(
    text: String,
    profile: LearningProfile,
    mastery: RenshuuVocabulary?,
): List<StudyToken> = access {
    val context = currentCoroutineContext()
    val result = mutableListOf<StudyToken>()
    prepare("SELECT book,term FROM entries WHERE term=?1 AND kind='term' LIMIT 32").use { statement ->
        var at = 0
        while (at < text.length) {
            context.ensureActive()
            if (!WordPick.isCjk(text[at])) {
                at++
                continue
            }
            val run = text.substring(at, minOf(at + 16, text.length)).takeWhile(WordPick::isCjk)
            var next = at + 1
            outer@ for (size in run.length downTo 1) {
                for (term in candidates(run.take(size), profile)) {
                    val known = mastery?.known(term)
                    statement.reset()
                    statement.bindText(1, term)
                    var found = known != null
                    while (!found && statement.step()) found = statement.getLong(0) !in profile.disabled
                    if (found) {
                        next = at + size
                        val states = when {
                            mastery == null -> emptySet()
                            known == true -> setOf(6)
                            known == false -> setOf(1)
                            else -> setOf(0)
                        }
                        result.add(StudyToken(at, next, states, term))
                        break@outer
                    }
                }
            }
            at = next
        }
    }
    result
}
