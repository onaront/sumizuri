package com.sumizuri.app.playback.cast

import com.sumizuri.app.core.quietly
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

private const val ConnectMs = 6_000

// The largest message such a device sends.
private const val LargestMessage = 1 shl 20

// One message between this device and the one that plays: who sends it, who it is for, what it is about, and its words.
internal class CastMessage(val from: String, val to: String, val topic: String, val text: String)

// The connection to a device that plays: messages in a small binary form, each after its length in four bytes.
internal class CastWire(host: String, port: Int) : Closeable {
    private val socket: SSLSocket = connected(host, port)
    private val input = DataInputStream(socket.inputStream.buffered())
    private val output = socket.outputStream

    // The next message, or null for one that carries no words. It waits until there is one, and fails once the connection ends.
    fun read(): CastMessage? {
        val size = input.readInt()
        require(size in 0..LargestMessage) { "a message of $size bytes" }
        return decode(ByteArray(size).also(input::readFully))
    }

    @Synchronized
    fun write(message: CastMessage) {
        val bytes = encode(message)
        val size = bytes.size
        output.write(
            byteArrayOf((size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte()),
        )
        output.write(bytes)
        output.flush()
    }

    override fun close() = quietly { socket.close() }
}

private fun connected(host: String, port: Int): SSLSocket {
    val plain = Socket()
    try {
        plain.connect(InetSocketAddress(host, port), ConnectMs)
        val secure = AnyDevice.socketFactory.createSocket(plain, host, port, true) as SSLSocket
        secure.startHandshake()
        secure.tcpNoDelay = true
        return secure
    } catch (error: Throwable) {
        quietly { plain.close() }
        throw error
    }
}

// Each such device signs its own certificate, so there is none to check it against. Only the address of the relay goes to it.
private val AnyDevice: SSLContext by lazy {
    val trust = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, kind: String?) = Unit

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, kind: String?) = Unit

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), SecureRandom()) }
}

// The fields of a message: the version, the sender, the receiver, the topic, the kind of what it carries, and the words.
private fun encode(message: CastMessage): ByteArray = ByteArrayOutputStream()
    .apply {
        number(1, 0)
        words(2, message.from)
        words(3, message.to)
        words(4, message.topic)
        number(5, 0)
        words(6, message.text)
    }.toByteArray()

private fun ByteArrayOutputStream.varint(value: Int) {
    var left = value
    while (left >= 0x80) {
        write((left and 0x7F) or 0x80)
        left = left ushr 7
    }
    write(left)
}

private fun ByteArrayOutputStream.number(field: Int, value: Int) {
    varint(field shl 3)
    varint(value)
}

private fun ByteArrayOutputStream.words(field: Int, value: String) {
    val bytes = value.encodeToByteArray()
    varint((field shl 3) or 2)
    varint(bytes.size)
    write(bytes)
}

private fun decode(bytes: ByteArray): CastMessage? {
    var at = 0
    fun varint(): Int {
        var value = 0
        var shift = 0
        while (true) {
            val byte = bytes[at++].toInt()
            value = value or ((byte and 0x7F) shl shift)
            if (byte and 0x80 == 0) return value
            shift += 7
        }
    }
    val words = HashMap<Int, String>()
    while (at < bytes.size) {
        val key = varint()
        if (key and 7 == 0) {
            varint()
            continue
        }
        if (key and 7 != 2) return null
        val size = varint()
        if (size < 0 || at + size > bytes.size) return null
        words[key ushr 3] = bytes.decodeToString(at, at + size)
        at += size
    }
    return CastMessage(words[2].orEmpty(), words[3].orEmpty(), words[4].orEmpty(), words[6] ?: return null)
}
