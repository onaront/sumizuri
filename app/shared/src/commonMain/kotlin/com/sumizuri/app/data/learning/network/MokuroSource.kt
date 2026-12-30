package com.sumizuri.app.data.learning.network

import com.sumizuri.app.data.learning.TextVolume
import com.sumizuri.app.data.learning.volumeOf
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.*
import io.ktor.utils.io.readAvailable
import okio.Buffer
import okio.FileSystem
import okio.Path
import okio.use

private const val MaxFile = 16_777_216L
internal const val PublicMokuro = "https://mokuro.moe/mokuro-reader"

internal fun mokuroBase(value: String): String? = runCatching {
    val raw = value.trim()
    val url = Url(raw)
    require(raw.startsWith("https://") && url.protocol == URLProtocol.HTTPS && url.host.isNotBlank())
    require(url.user == null && url.password == null && '?' !in raw && '#' !in raw && '\\' !in raw)
    url.toString().trimEnd('/')
}.getOrNull()

internal data class VolumeRequest(val url: String, val name: String)

internal fun volumeRequest(server: String, source: String?, address: String): VolumeRequest? {
    if (!source?.trim().equals("mokuro", true)) return null
    val base = mokuroBase(server) ?: return null
    val parts = address.split('|', limit = 2)
    if (parts.size != 2 || parts.any { it.isBlank() || it in listOf(".", "..") || it.length > 512 }) return null
    val (series, volume) = parts
    return VolumeRequest("$base/${series.encodeURLPathPart()}/${volume.encodeURLPathPart()}.mokuro", "$volume.mokuro")
}

internal suspend fun VolumeRequest.download(): TextVolume? {
    val client = HttpClient {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 25_000 }
    }
    return try {
        client.prepareGet(url).execute { response ->
            if (response.status == HttpStatusCode.NotFound) return@execute null
            check(response.status.isSuccess())
            val channel = response.bodyAsChannel()
            val body = Buffer()
            val chunk = ByteArray(16384)
            while (true) {
                val n = channel.readAvailable(chunk, 0, chunk.size)
                if (n == -1) break
                require(body.size + n <= MaxFile)
                body.write(chunk, 0, n)
            }
            volumeOf(name, body.readUtf8())
        }
    } finally {
        client.close()
    }
}

internal fun FileSystem.readVolume(path: Path, name: String = path.name): TextVolume {
    val body = Buffer()
    source(path).use { file ->
        while (file.read(body, 16384L) != -1L) require(body.size <= MaxFile)
    }
    return volumeOf(name, body.readUtf8())
}

internal fun FileSystem.sidecar(archive: Path): TextVolume? {
    if (archive.name.substringAfterLast('.').lowercase() !in setOf("cbz", "zip")) return null
    val folder = archive.parent ?: return null
    val stem = archive.name.substringBeforeLast('.')
    val files = list(folder)
    for (name in listOf("$stem.mokuro", "${archive.name}.mokuro")) {
        val match = files.firstOrNull { it.name == name } ?: files.singleOrNull { it.name.equals(name, true) }
        if (match != null) return readVolume(match)
    }
    return null
}
