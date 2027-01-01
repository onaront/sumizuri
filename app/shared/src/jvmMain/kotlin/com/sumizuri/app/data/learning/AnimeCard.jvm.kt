package com.sumizuri.app.data.learning

import java.io.File
import java.util.concurrent.TimeUnit

internal actual val canClip = true
internal actual fun sentenceAudio(url: String, start: Long, end: Long, track: Int): ByteArray? {
    val local = url.startsWith("file://") || File(url).isAbsolute
    require(local || url.startsWith("https://") || url.startsWith("http://"))
    val out = File.createTempFile("sentence-", ".m4a")
    try {
        val process = ProcessBuilder(
            "ffmpeg","-nostdin","-v","error","-y","-protocol_whitelist", if(local) "file" else "https,http,tls,tcp",
            "-ss",(start / 1000.0).toString(),"-i",url,"-t",((end - start) / 1000.0).toString(),
            "-map","0:a:$track","-vn","-c:a","aac","-b:a","96k",out.path
        ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        if (!process.waitFor(25,TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return null
        }
        return if (process.exitValue() == 0 && out.length() in 1..2000000) out.readBytes() else null
    } finally { out.delete() }
}
