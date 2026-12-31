package com.sumizuri.app.feature.learning

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.learning.network.*
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource

internal fun renshuuError(error: Exception): StringResource = when ((error as? RenshuuFailure)?.problem) {
    RenshuuProblem.Token -> Res.string.renshuu_invalid
    RenshuuProblem.Device -> Res.string.renshuu_device
    RenshuuProblem.Limit -> Res.string.renshuu_limit
    RenshuuProblem.Destination -> Res.string.renshuu_missing
    else -> Res.string.renshuu_error
}

@Composable
internal fun targetName(target: RenshuuTarget) =
    stringResource(if (target.schedule) Res.string.renshuu_schedule else Res.string.renshuu_list, target.name)

// Both renderers use this native flow. The web view only identifies a displayed entry by index.
@Composable
internal fun rememberRenshuuExport(account: RenshuuAccount?, query: String): ((Word) -> Unit)? {
    val target = account?.target ?: return null
    var selected by remember(account, query) { mutableStateOf<Word?>(null) }
    val word = selected
    if (word != null) {
        var matches by remember { mutableStateOf<List<RenshuuWord>?>(null) }
        var chosen by remember { mutableStateOf<Int?>(null) }
        var message by remember { mutableStateOf<StringResource?>(null) }
        var done by remember { mutableStateOf(false) }
        LaunchedEffect(chosen) {
            try {
                val id = chosen
                if (id == null) {
                    val options = withRenshuu(account) { search(word.term, word.reading) }
                    val exact = options.singleOrNull()?.takeIf { it.matches(word.term, word.reading) }
                    when {
                        exact != null -> chosen = exact.id
                        options.isEmpty() -> message = Res.string.renshuu_not_found
                        else -> matches = options
                    }
                } else {
                    val added = withRenshuu(account) { add(id, target) }
                    message = if (added) Res.string.renshuu_added else Res.string.renshuu_duplicate
                    done = true
                    delay(1800)
                    selected = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = renshuuError(error)
            }
        }
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(targetName(target)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val result = message
                    when {
                        result != null -> Text(stringResource(result))

                        matches == null || chosen != null -> {
                            Text(word.term)
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }

                        else -> {
                            Text(stringResource(Res.string.renshuu_choose_word))
                            for (entry in matches.orEmpty()) {
                                TextButton({ chosen = entry.id }, Modifier.fillMaxWidth()) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(listOf(entry.term, entry.reading).distinct().joinToString("  "))
                                        Text(entry.definition, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({ selected = null }) {
                    Text(stringResource(if (done || message != null) Res.string.close else Res.string.cancel))
                }
            },
        )
    }
    return { if (selected == null) selected = it }
}
