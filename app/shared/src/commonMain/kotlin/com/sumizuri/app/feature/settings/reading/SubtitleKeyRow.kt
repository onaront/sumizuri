package com.sumizuri.app.feature.settings.reading

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layoutId
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.player_set_subtitle_key
import com.sumizuri.app.shared.resources.player_set_subtitle_key_hint
import com.sumizuri.app.shared.resources.player_set_subtitle_key_on
import com.sumizuri.app.shared.resources.save
import com.sumizuri.app.ui.kit.art.InkButton
import com.sumizuri.app.ui.kit.dialog.AppDialog
import com.sumizuri.app.ui.kit.dialog.CancelButton
import com.sumizuri.app.ui.kit.input.AppTextField
import com.sumizuri.app.ui.kit.setting.FillsRow
import com.sumizuri.app.ui.kit.setting.SettingIcon
import com.sumizuri.app.ui.kit.setting.SettingRow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

// The key for the online search of subtitles. What is saved is never shown again, only that there is one.
@Composable
internal fun SubtitleKeyRow() {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val there by container.onlineSubtitles.ready.collectAsStateWithLifecycle(false)
    var asking by remember { mutableStateOf(false) }
    SettingRow(
        stringResource(Res.string.player_set_subtitle_key),
        Modifier.layoutId(FillsRow),
        subtitle = stringResource(
            if (there) Res.string.player_set_subtitle_key_on else Res.string.player_set_subtitle_key_hint,
        ),
        subtitleLines = 3,
        leading = { SettingIcon(Icons.Outlined.Key) },
        onClick = { asking = true },
    )
    if (!asking) return
    var typed by remember { mutableStateOf("") }
    AppDialog(
        onDismissRequest = { asking = false },
        title = { Text(stringResource(Res.string.player_set_subtitle_key)) },
        text = { AppTextField(typed, { typed = it }, Modifier.fillMaxWidth(), singleLine = true, secret = true) },
        confirmButton = {
            InkButton({
                asking = false
                scope.launch { container.settings.setText(SettingKey.SubtitlesKey, typed.trim()) }
            }) { Text(stringResource(Res.string.save)) }
        },
        dismissButton = { CancelButton({ asking = false }) },
    )
}
