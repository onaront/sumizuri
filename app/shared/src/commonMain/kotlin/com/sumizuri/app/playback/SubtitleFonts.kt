package com.sumizuri.app.playback

import androidx.compose.ui.text.font.FontFamily
import com.sumizuri.app.core.quietly
import okio.FileSystem
import okio.Path
import okio.SYSTEM

// The font files the person added for subtitles, kept in a folder beside the library.
object SubtitleFonts {
    @kotlin.concurrent.Volatile
    var folder: Path? = null

    private val Kinds = setOf("ttf", "otf", "ttc")

    fun names(): List<String> = folder
        ?.let { FileSystem.SYSTEM.listOrNull(it) }
        .orEmpty()
        .map { it.name }
        .filter { it.substringAfterLast('.').lowercase() in Kinds }
        .sorted()

    // The path of a font by its name, or null when it is gone.
    fun pathOf(name: String): String? = folder?.div(name)?.takeIf { FileSystem.SYSTEM.exists(it) }?.toString()

    // Copies a font file in and gives its name, or null when it is no font the system reads.
    fun add(file: Path): String? {
        val home = folder ?: return null
        if (file.name.substringAfterLast('.').lowercase() !in Kinds ||
            fontFamilyOf(file.toString()) == null
        ) {
            return null
        }
        FileSystem.SYSTEM.createDirectories(home)
        FileSystem.SYSTEM.copy(file, home / file.name)
        return file.name
    }

    fun remove(name: String) = quietly { folder?.let { FileSystem.SYSTEM.delete(it / name, mustExist = false) } }
}

// The letters of a font file, or null when the system cannot read it.
expect fun fontFamilyOf(path: String): FontFamily?
