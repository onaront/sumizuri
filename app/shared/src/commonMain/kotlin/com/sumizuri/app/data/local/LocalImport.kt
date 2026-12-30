package com.sumizuri.app.data.local

import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.storage.places.PlaceFiles
import com.sumizuri.app.data.text.safeFileName
import okio.FileSystem
import okio.Path

// A file to bring into a local source: its name, where it is now, and whether it is a copy the app made of it, which is moved in rather than copied again.
class LocalImport(val name: String, val path: Path, val temporary: Boolean)

// Brings picked files into the folder of a local source, keeping their names and adding a number when a name is taken. Files the source cannot read are left out, and copies the app made of them are deleted.
fun importLocalFiles(sourceId: String, files: List<LocalImport>, fs: FileSystem = PlaceFiles) {
    val folder = LocalSources.folderOf(sourceId)
    fs.createDirectories(folder)
    val readable = LocalSources.readableFiles(novels = sourceId == LocalSources.NovelId)
    val archiveNames = mutableMapOf<String, String>()
    val manga = sourceId == LocalSources.MangaId
    val sidecars = files
        .filter { it.name.endsWith(".mokuro", true) }
        .map { it.name.substringBeforeLast('.').lowercase() }
        .toSet()
    // Copy the archive first so a duplicate name gets the same suffix on its sidecar.
    for (file in files.sortedBy { it.name.endsWith(".mokuro", true) }) {
        val ext = file.name.substringAfterLast('.', "").lowercase()
        val sidecar = manga && ext == "mokuro"
        val stem = file.name.substringBeforeLast('.')
        if (!sidecar && ext !in readable) {
            if (file.temporary) quietly { fs.delete(file.path) }
            continue
        }
        val paired = if (sidecar) archiveNames[stem.lowercase()] else null
        val taken = fs.list(folder).map { it.name }
        val archive = manga && ext in listOf("cbz", "zip")
        val occupied = if (archive && (stem.lowercase() in sidecars || file.name.lowercase() in sidecars)) {
            taken + taken.filter { it.endsWith(".mokuro", true) }.map { it.substringBeforeLast('.') + ".$ext" }
        } else {
            taken
        }
        val target =
            folder /
                safeFileName(
                    paired ?: stem,
                    ".$ext",
                    occupied,
                    fallback = "file",
                )
        if (file.temporary) {
            runCatching { fs.atomicMove(file.path, target) }.getOrElse {
                fs.copy(file.path, target)
                fs.delete(file.path)
            }
        } else {
            fs.copy(file.path, target)
        }
        if (archive) {
            val finalName = target.name.substringBeforeLast('.')
            archiveNames[stem.lowercase()] = finalName
            archiveNames[file.name.lowercase()] = finalName
        }
    }
}
