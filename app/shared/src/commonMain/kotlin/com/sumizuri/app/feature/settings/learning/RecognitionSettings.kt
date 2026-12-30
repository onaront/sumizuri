package com.sumizuri.app.feature.settings.learning

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.learning.LearningSettings
import com.sumizuri.app.data.learning.OcrEngine
import com.sumizuri.app.data.translate.models.CanRunModels
import com.sumizuri.app.data.translate.models.ModelState
import com.sumizuri.app.feature.learning.nativeOcr
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.text.byteSizeText

@Composable
internal fun RecognitionSettings(settings: LearningSettings, model: LearningViewModel) {
    Text(stringResource(Res.string.learn_ocr), style = MaterialTheme.typography.titleMedium)
    OcrSelection(settings.profile, model)
    val engine = settings.profile.ocr.engine
    if (CanRunModels && engine != OcrEngine.Mokuro && engine != OcrEngine.Lens) {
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
        SwitchSetting(Res.string.learn_scan_all, settings.profile.scanChapter, { on ->
            model.edit { it.copy(scanChapter = on) }
        }, Res.string.learn_scan_hint, enabled = !model.busy)
    }
    TextButton(model::clearRecognition, enabled = !model.busy) { Text(stringResource(Res.string.learn_clear_ocr)) }
}
