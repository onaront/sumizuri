package com.sumizuri.app.playback

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM

actual fun fontFamilyOf(path: String): FontFamily? = runCatching {
    FontFamily(Font(path, FileSystem.SYSTEM.read(path.toPath()) { readByteArray() }))
}.getOrNull()
