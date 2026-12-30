package com.sumizuri.app.playback

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Typeface
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Typeface as SkiaTypeface

private fun read(path: String): SkiaTypeface? = runCatching { FontMgr.default.makeFromFile(path) }.getOrNull()

actual fun fontFamilyOf(path: String): FontFamily? = read(path)?.let { FontFamily(Typeface(it)) }

// The name a font file gives its letters, which mpv asks for them by.
internal fun fontNameOf(path: String): String? = read(path)?.familyName
