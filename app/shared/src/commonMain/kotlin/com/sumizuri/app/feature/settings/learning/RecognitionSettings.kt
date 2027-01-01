package com.sumizuri.app.feature.settings.learning

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.learning.LearningSettings
import com.sumizuri.app.data.learning.OcrEngine
import com.sumizuri.app.data.learning.network.*
import com.sumizuri.app.data.translate.models.CanRunModels
import com.sumizuri.app.data.translate.models.ModelState
import com.sumizuri.app.feature.learning.nativeOcr
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.input.AppTextField
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.text.byteSizeText

@Composable
internal fun RecognitionSettings(settings: LearningSettings, model: LearningViewModel) {
    Text(stringResource(Res.string.learn_ocr), style = MaterialTheme.typography.titleMedium)
    OcrSelection(settings.profile, model)
    SwitchSetting(Res.string.ocr_outlines, settings.profile.showOutlines, { on ->
        model.edit { it.copy(showOutlines = on) }
    }, enabled = !model.busy)
    val engine = settings.profile.ocr.engine
    val manga = LocalAppContainer.current.mangaModels
    if (manga != null) {
        val state by manga.state.collectAsState()
        if (engine == OcrEngine.Manga) Text(stringResource(Res.string.manga_ocr_hint))
        when (val current = state) {
            ModelState.Ready -> TextButton(manga::remove) {
                Text(stringResource(Res.string.manga_ocr_remove))
            }

            is ModelState.Fetching -> TextButton(manga::stop) {
                Text(
                    stringResource(Res.string.cancel) + " · " + byteSizeText(current.done) + " / " +
                        byteSizeText(manga.pack.size),
                )
            }

            else -> if (engine == OcrEngine.Manga) {
                if (current == ModelState.Failed) Text(stringResource(Res.string.manga_ocr_failed))
                TextButton(manga::fetch) {
                    Text(stringResource(Res.string.manga_ocr_download) + " · " + byteSizeText(manga.left))
                }
            }
        }
    }
    MokuroServer(settings, model)
    if (CanRunModels && engine != OcrEngine.Mokuro && engine != OcrEngine.Lens && engine != OcrEngine.MlKit) {
        val models = LocalAppContainer.current.pageModels
        val state by models.state.collectAsState()
        when (val current = state) {
            ModelState.Ready -> Text(stringResource(Res.string.learn_ocr_ready))

            is ModelState.Fetching -> TextButton({ models.stop() }) {
                Text(stringResource(Res.string.cancel) + " · " + byteSizeText(current.done))
            }

            else -> TextButton({ models.fetch() }) {
                Text(
                    stringResource(
                        if (current ==
                            ModelState.Failed
                        ) {
                            Res.string.learn_retry_ocr
                        } else {
                            Res.string.learn_get_ocr
                        },
                    ) +
                        " · " +
                        byteSizeText(models.left),
                )
            }
        }
    }
    if (nativeOcr != null && engine == OcrEngine.Local) Text(stringResource(Res.string.learn_vision))
    if (engine != OcrEngine.Mokuro) {
        SwitchSetting(Res.string.ocr_manual, settings.profile.manualScan, { on ->
            model.edit { it.copy(manualScan = on) }
        }, Res.string.ocr_manual_hint, enabled = !model.busy)
        if (!settings.profile.manualScan) {
            SwitchSetting(Res.string.learn_scan_all, settings.profile.scanChapter, { on ->
                model.edit { it.copy(scanChapter = on) }
            }, Res.string.learn_scan_hint, enabled = !model.busy)
        }
    }
    TextButton(model::clearRecognition, enabled = !model.busy) { Text(stringResource(Res.string.learn_clear_ocr)) }
}

@Composable
private fun MokuroServer(settings: LearningSettings, model: LearningViewModel) {
    val server = settings.profile.mokuroServer
    var address by remember(settings.profile.name, server) { mutableStateOf(server) }
    Text(stringResource(Res.string.mokuro_hint))
    AppTextField(address, { address = it }, singleLine = true, label = {
        Text(stringResource(Res.string.mokuro_server))
    })
    TextButton({ address = PublicMokuro }) { Text(stringResource(Res.string.mokuro_public)) }
    val base = mokuroBase(address)
    TextButton({
        model.edit { it.copy(mokuroServer = base.orEmpty()) }
    }, enabled = !model.busy && base != null && base != server) {
        Text(stringResource(Res.string.mokuro_enable))
    }
    if (server.isNotEmpty()) {
        Text(stringResource(Res.string.mokuro_enabled, server))
        TextButton({ model.edit { it.copy(mokuroServer = "") } }, enabled = !model.busy) {
            Text(stringResource(Res.string.mokuro_disable))
        }
    }
}
