package com.sumizuri.app.feature.settings.learning

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.learning.network.*
import com.sumizuri.app.feature.learning.renshuuError
import com.sumizuri.app.feature.learning.targetName
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.input.AppTextField
import com.sumizuri.app.ui.kit.setting.ChoiceSetting
import com.sumizuri.app.ui.kit.setting.SettingsSection
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.StringResource

@Composable
internal fun RenshuuSettings(profile: LearningProfile, model: LearningViewModel) = key(profile.name) {
    val account = profile.renshuu
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var error by remember { mutableStateOf<StringResource?>(null) }
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var editing by remember { mutableStateOf(false) }
    var targets by remember { mutableStateOf<List<RenshuuTarget>?>(null) }
    val enabled = !model.busy && job == null
    fun request(action: suspend () -> Unit) {
        if (model.busy || job != null) return
        error = null
        job = scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = renshuuError(failure)
            } finally {
                progress = null
                job = null
            }
        }
    }
    fun save(next: RenshuuAccount?) {
        error = null
        model.edit { if (it.name == profile.name) it.copy(renshuu = next) else it }
    }
    SettingsSection(Res.string.renshuu) {
        padded {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.renshuu_hint), style = MaterialTheme.typography.bodySmall)
                TextButton({
                    editing = true
                    error = null
                }, enabled = enabled) {
                    Text(
                        stringResource(
                            if (account ==
                                null
                            ) {
                                Res.string.renshuu_connect
                            } else {
                                Res.string.renshuu_replace
                            },
                        ),
                    )
                }
                if (account != null) {
                    account.target?.let { Text(targetName(it)) }
                    TextButton({
                        request { targets = withRenshuu(account) { destinations() } }
                    }, enabled = enabled) { Text(stringResource(Res.string.renshuu_destination)) }
                    HorizontalDivider()
                    Text(stringResource(Res.string.renshuu_mastery), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(Res.string.renshuu_mastery_hint), style = MaterialTheme.typography.bodySmall)
                    if (account.cache.isNotEmpty()) Text(stringResource(Res.string.renshuu_count, account.count))
                    TextButton({
                        request {
                            val words = withRenshuu(account) {
                                vocabulary { page, total -> progress = page to total }
                            }
                            model.saveRenshuu(account, words)
                        }
                    }, enabled = enabled) { Text(stringResource(Res.string.renshuu_refresh)) }
                    if (account.cache.isNotEmpty()) {
                        SwitchSetting(
                            Res.string.renshuu_manga,
                            account.manga,
                            { save(account.copy(manga = it)) },
                            enabled = enabled,
                        )
                        SwitchSetting(
                            Res.string.renshuu_novels,
                            account.novels,
                            { save(account.copy(novels = it)) },
                            enabled = enabled,
                        )
                        SwitchSetting(Res.string.anime_mastery, account.anime, {
                            save(account.copy(anime = it))
                        }, enabled = enabled)
                        ChoiceSetting(
                            Res.string.renshuu_threshold,
                            listOf(50, 60, 70, 80, 90, 100),
                            account.threshold,
                            { "$it%" },
                        ) {
                            save(account.copy(threshold = it))
                        }
                    }
                    TextButton(
                        { save(null) },
                        enabled = enabled,
                    ) { Text(stringResource(Res.string.renshuu_disconnect)) }
                }
                if (!editing) {
                    error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    if (job != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        progress?.let { Text(stringResource(Res.string.renshuu_page, it.first, it.second)) }
                        TextButton({ job?.cancel() }) { Text(stringResource(Res.string.cancel)) }
                    }
                }
            }
        }
    }
    if (editing) {
        var token by remember { mutableStateOf("") }
        fun cancel() {
            job?.cancel()
            editing = false
            error = null
        }
        AlertDialog(
            onDismissRequest = ::cancel,
            title = { Text(stringResource(Res.string.renshuu_connect)) },
            text = {
                Column {
                    Text(stringResource(Res.string.renshuu_token_hint))
                    AppTextField(token, {
                        token = it
                    }, singleLine = true, secret = true, label = { Text(stringResource(Res.string.renshuu_token)) })
                    if (job != null) LinearProgressIndicator()
                    error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton({
                    request {
                        val next = RenshuuAccount(protectRenshuuToken(token))
                        withRenshuu(next) { verify() }
                        save(next)
                        editing = false
                    }
                }, enabled = enabled && token.isNotBlank()) { Text(stringResource(Res.string.renshuu_connect)) }
            },
            dismissButton = { TextButton(::cancel) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    targets?.let { options ->
        AlertDialog(
            onDismissRequest = { targets = null },
            title = { Text(stringResource(Res.string.renshuu_destination)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (options.isEmpty()) Text(stringResource(Res.string.renshuu_empty))
                    for (target in options) {
                        TextButton({
                            save(account?.copy(target = target))
                            targets = null
                        }, enabled = enabled) { Text(targetName(target)) }
                    }
                }
            },
            confirmButton = { TextButton({ targets = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}
