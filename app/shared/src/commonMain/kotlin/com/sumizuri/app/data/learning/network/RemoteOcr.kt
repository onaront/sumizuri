package com.sumizuri.app.data.learning.network

import com.sumizuri.app.data.account.DeviceSecret
import com.sumizuri.app.data.learning.*
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.*
import io.ktor.utils.io.readAvailable
import kotlinx.serialization.json.*
import okio.Buffer
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString

internal const val LensUrl = "https://lensfrontend-pa.googleapis.com/v1/crupload"

internal fun hayaiUrl(input: String): String? = runCatching {
    val uri = Url(input.trim())
    require(uri.protocol == URLProtocol.HTTPS && input.trim().startsWith("https://"))
    require(uri.host.isNotEmpty() && uri.user == null && uri.password == null)
    require(uri.encodedQuery.isEmpty() && uri.fragment.isEmpty() && '?' !in input && '#' !in input)
    val base = uri.toString().trimEnd('/')
    if (base.endsWith("/v1/ocr")) base else "$base/v1/ocr"
}.getOrNull()

internal fun sealOcrKey(key: String): String? = if (key.isBlank()) {
    ""
} else {
    DeviceSecret.seal(key.trim().encodeToByteArray())?.toByteString()?.base64()
}

internal fun hayaiText(bytes: ByteArray): String {
    val fields = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
    val text = fields["text"] ?: fields["texts"]?.jsonArray?.firstOrNull() ?: error("Missing OCR text")
    return text.jsonPrimitive.contentOrNull
        .orEmpty()
        .trim()
}

internal class RemoteOcr(private val config: OcrConfig) : AutoCloseable {
    private val key by lazy {
        if (config.sealedKey.isEmpty()) {
            ""
        } else {
            checkNotNull(
                DeviceSecret.open(checkNotNull(config.sealedKey.decodeBase64()).toByteArray()),
            ).decodeToString()
        }
    }
    private val client = HttpClient {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 90_000L }
    }

    suspend fun lens(image: ByteArray, width: Int, height: Int, japanese: Boolean): List<Bubble> {
        check(config.uploadAllowed && config.engine in listOf(OcrEngine.Lens, OcrEngine.Automatic))
        check(key.isNotBlank())
        val reply = send(LensUrl) {
            header("X-Goog-Api-Key", key)
            contentType(ContentType.parse("application/x-protobuf"))
            setBody(lensRequest(image, width, height, japanese))
        }
        return lensResponse(reply)
    }

    suspend fun hayai(image: ByteArray): String {
        check(config.uploadAllowed && config.engine == OcrEngine.Hayai)
        val reply = send(checkNotNull(hayaiUrl(config.endpoint))) {
            if (key.isNotEmpty()) bearerAuth(key)
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append(
                            "image",
                            image,
                            Headers.build {
                                append(HttpHeaders.ContentType, "image/jpeg")
                                append(HttpHeaders.ContentDisposition, "filename=\"crop.jpg\"")
                            },
                        )
                    },
                ),
            )
        }
        return hayaiText(reply)
    }

    private suspend fun send(url: String, request: HttpRequestBuilder.() -> Unit): ByteArray =
        client.preparePost(url, request).execute { response ->
            check(response.status.isSuccess())
            val channel = response.bodyAsChannel()
            val buffer = Buffer()
            val chunk = ByteArray(16384)
            while (true) {
                val n = channel.readAvailable(chunk, 0, chunk.size)
                if (n == -1) break
                require(buffer.size + n <= 8_388_608L)
                buffer.write(chunk, 0, n)
            }
            buffer.readByteArray()
        }

    override fun close() = client.close()
}
