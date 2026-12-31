package com.sumizuri.app.feature.learning

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal actual val hoshiAvailable = false
internal actual val hasAnkiMobile = false
internal actual fun openAnkiNote(url: String, failed: () -> Unit) = failed()

@Composable
internal actual fun HoshiView(
    html: String,
    script: String?,
    modifier: Modifier,
    foreground: Boolean,
    receive: (String) -> Unit,
) = Unit
