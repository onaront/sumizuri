package com.sumizuri.app.playback

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily

actual fun fontFamilyOf(path: String): FontFamily? =
    runCatching { FontFamily(Typeface.createFromFile(path)) }.getOrNull()
