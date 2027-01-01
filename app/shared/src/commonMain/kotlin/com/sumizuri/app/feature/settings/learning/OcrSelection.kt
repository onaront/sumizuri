package com.sumizuri.app.feature.settings.learning

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.learning.network.hayaiUrl
import com.sumizuri.app.data.learning.network.sealOcrKey
import com.sumizuri.app.data.translate.models.mangaFolder
import com.sumizuri.app.feature.learning.mlKitOcr
import com.sumizuri.app.feature.learning.nativeOcr
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.input.AppTextField
import com.sumizuri.app.ui.kit.setting.ChoiceSetting
import com.sumizuri.app.ui.language.stringResource

@Composable
private fun engineName(engine: OcrEngine): String = stringResource(
    when (engine) {
        OcrEngine.Local -> if (nativeOcr != null) Res.string.ocr_apple else Res.string.ocr_local
        OcrEngine.Automatic -> Res.string.ocr_automatic
        OcrEngine.Lens -> Res.string.ocr_lens
        OcrEngine.Hayai -> Res.string.ocr_hayai
        OcrEngine.Mokuro -> Res.string.ocr_mokuro
        OcrEngine.MlKit -> Res.string.ocr_mlkit
        OcrEngine.Manga -> Res.string.manga_ocr
    },
)

@Composable
internal fun OcrSelection(profile: LearningProfile, model: LearningViewModel) {
    val config = profile.ocr
    var pending by remember(profile.name, config) { mutableStateOf<OcrEngine?>(null) }
    val engines = OcrEngine.entries.filter {
        (it != OcrEngine.Manga || mangaFolder != null) && (it != OcrEngine.MlKit || mlKitOcr != null)
    }
    val selectedEngine = config.engine.takeIf { it in engines } ?: OcrEngine.Local
    ChoiceSetting(Res.string.ocr_engine, engines, selectedEngine, { engineName(it) }) { engine ->
        if (!model.busy) {
            when (engine) {
                OcrEngine.Local, OcrEngine.Mokuro, OcrEngine.Manga, OcrEngine.MlKit, OcrEngine.Automatic -> model.edit {
                    it.copy(
                        ocr = it.ocr.switchTo(OcrConfig(engine)),
                    )
                }

                else -> pending = engine
            }
        }
    }
    if (mlKitOcr != null && (selectedEngine == OcrEngine.MlKit || selectedEngine == OcrEngine.Automatic)) {
        Text(stringResource(Res.string.ocr_mlkit_hint))
    }
    if (selectedEngine == OcrEngine.Automatic) {
        if (config.lensEnabled) {
            TextButton({
                model.edit { it.copy(ocr = it.ocr.switchTo(OcrConfig(OcrEngine.Automatic))) }
            }, enabled = !model.busy) { Text(stringResource(Res.string.ocr_disable_lens)) }
        } else {
            Text(stringResource(Res.string.ocr_local_auto))
            TextButton({ pending = OcrEngine.Automatic }, enabled = !model.busy) {
                Text(stringResource(Res.string.ocr_enable_lens))
            }
        }
    }
    if (config.uploadAllowed) {
        Text(
            stringResource(
                if (config.engine ==
                    OcrEngine.Hayai
                ) {
                    Res.string.ocr_hayai_hint
                } else {
                    Res.string.ocr_google_hint
                },
            ),
        )
        TextButton(
            { pending = config.engine },
            enabled = !model.busy,
        ) { Text(stringResource(Res.string.ocr_configure)) }
    }
    if (config.engine == OcrEngine.Mokuro) Text(stringResource(Res.string.ocr_mokuro_hint))
    if (config.lensKey.isNotEmpty()) {
        TextButton({ model.edit { it.copy(ocr = it.ocr.forgetLens()) } }, enabled = !model.busy) {
            Text(stringResource(Res.string.ocr_forget_lens))
        }
    }
    pending?.let { selected ->
        UploadDialog(selected, config, { pending = null }) { accepted ->
            model.edit { it.copy(ocr = it.ocr.switchTo(accepted)) }
            pending = null
        }
    }
}

@Composable
private fun UploadDialog(engine: OcrEngine, current: OcrConfig, dismiss: () -> Unit, save: (OcrConfig) -> Unit) {
    val hayai = engine == OcrEngine.Hayai
    var endpoint by remember { mutableStateOf(if (hayai) current.endpoint else "") }
    var secret by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val url = if (hayai) hayaiUrl(endpoint) else ""
    val reuse = engine.usesLens && current.lensKey.isNotEmpty() && secret.isBlank()
    val ready = url != null && (hayai || reuse || secret.isNotBlank())
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(engineName(engine)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(if (hayai) Res.string.ocr_hayai_hint else Res.string.ocr_google_hint))
                if (engine == OcrEngine.Automatic) Text(stringResource(Res.string.ocr_fallback))
                Text(stringResource(Res.string.ocr_privacy))
                if (hayai) {
                    AppTextField(
                        endpoint,
                        {
                            endpoint = it
                            secret = ""
                        },
                        singleLine = true,
                        label = { Text(stringResource(Res.string.ocr_address)) },
                        isError =
                        endpoint.isNotEmpty() && url == null,
                    )
                }
                AppTextField(secret, { secret = it }, singleLine = true, secret = true, label = {
                    Text(stringResource(if (hayai) Res.string.ocr_token else Res.string.ocr_key))
                })
                if (reuse) Text(stringResource(Res.string.ocr_key_saved))
                if (failed) Text(stringResource(Res.string.ocr_key_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                val sealed = if (reuse) current.lensKey else runCatching { sealOcrKey(secret) }.getOrNull()
                if (sealed == null) failed = true else save(OcrConfig(engine, url.orEmpty(), sealed, true))
            }, enabled = ready) { Text(stringResource(Res.string.ocr_allow)) }
        },
        dismissButton = { TextButton(dismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
