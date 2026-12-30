package com.sumizuri.app.playback.cast

import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.pair.homeAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

private const val Service = "_googlecast._tcp.local"

// Where devices of a home network answer when they are asked by what they can do.
private const val AskPort = 5353
private val AskAddress: InetAddress by lazy { InetAddress.getByName("224.0.0.251") }

private const val TickMs = 1_000
private const val AskEveryMs = 4_000L

// The kinds of records in an answer: an address, a name that points to another, words, and where a service is.
private const val AddressKind = 1
private const val PointerKind = 12
private const val WordsKind = 16
private const val PlaceKind = 33

// Asks from a port of its own, so the answers come straight back here and nothing else on this device is in the way.
actual fun findCastDevices(): Flow<List<CastDevice>> = flow {
    val found = LinkedHashMap<String, CastDevice>()
    emit(emptyList())
    DatagramSocket(null).use { socket ->
        val here = homeAddress()
        socket.bind(if (here == null) InetSocketAddress(0) else InetSocketAddress(here, 0))
        socket.soTimeout = TickMs
        val question = questionFor(Service)
        val buffer = ByteArray(9_000)
        var asked = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val now = System.nanoTime() / 1_000_000
            if (asked == 0L || now - asked > AskEveryMs) {
                asked = now
                // Without a network there is nobody to ask, and there may be one at the next try.
                quietly { socket.send(DatagramPacket(question, question.size, AskAddress, AskPort)) }
            }
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                socket.receive(packet)
            } catch (_: SocketTimeoutException) {
                continue
            }
            val devices = runCatching {
                devicesIn(buffer.copyOf(packet.length), packet.address?.hostAddress.orEmpty())
            }.getOrDefault(emptyList())
            if (devices.isEmpty()) continue
            devices.forEach { found[it.id] = it }
            emit(found.values.sortedBy { it.name.lowercase() })
        }
    }
}.flowOn(Dispatchers.IO)

private fun questionFor(name: String): ByteArray = ByteArrayOutputStream()
    .apply {
        // One question and nothing else.
        write(byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        for (part in name.split('.')) {
            write(part.length)
            write(part.encodeToByteArray())
        }
        // The end of the name, the kind that is asked for, and that the answer may come to this device alone.
        write(byteArrayOf(0, 0, PointerKind.toByte(), 0x80.toByte(), 1))
    }.toByteArray()

// The devices an answer names. One that gives no address of its own is where the answer came from.
internal fun devicesIn(answer: ByteArray, sender: String): List<CastDevice> {
    val reader = AnswerReader(answer)
    val services = mutableListOf<String>()
    val places = HashMap<String, Pair<String, Int>>()
    val words = HashMap<String, Map<String, String>>()
    val addresses = HashMap<String, String>()
    reader.records { name, kind, at, size ->
        when (kind) {
            PointerKind -> if (name.equals(Service, ignoreCase = true)) services += reader.nameAt(at)

            PlaceKind -> places[name] = reader.nameAt(at + 6) to reader.shortAt(at + 4)

            WordsKind -> words[name] = reader.wordsAt(at, size)

            AddressKind -> addresses[name] =
                InetAddress.getByAddress(answer.copyOfRange(at, at + 4)).hostAddress.orEmpty()
        }
    }
    return (
        services + places.keys.filter {
            it.endsWith(
                Service,
                ignoreCase = true,
            )
        }
        ).distinct().mapNotNull { service ->
        val (target, port) = places[service] ?: return@mapNotNull null
        val about = words[service].orEmpty()
        val host = addresses[target] ?: sender
        if (InetAddress.getByName(host) !is Inet4Address) return@mapNotNull null
        val name = about["fn"] ?: service.substringBefore('.')
        CastDevice(about["id"] ?: service, name, about["md"], host, port)
    }
}

// Reads the records of an answer, whose names are often a pointer to a place earlier in it.
private class AnswerReader(private val bytes: ByteArray) {
    private fun byteAt(at: Int) = bytes[at].toInt() and 0xFF

    fun shortAt(at: Int) = (byteAt(at) shl 8) or byteAt(at + 1)

    fun nameAt(start: Int): String = name(start).first

    // A name and where it ends.
    private fun name(start: Int): Pair<String, Int> {
        val parts = mutableListOf<String>()
        var at = start
        var end = -1
        var jumps = 0
        while (true) {
            val size = byteAt(at)
            when {
                size == 0 -> return parts.joinToString(".") to (if (end >= 0) end else at + 1)

                size >= 0xC0 -> {
                    if (end < 0) end = at + 2
                    require(++jumps < 20) { "a name that points in circles" }
                    at = ((size and 0x3F) shl 8) or byteAt(at + 1)
                }

                else -> {
                    parts += bytes.decodeToString(at + 1, at + 1 + size)
                    at += 1 + size
                }
            }
        }
    }

    fun wordsAt(start: Int, size: Int): Map<String, String> = buildMap {
        var at = start
        while (at < start + size) {
            val length = byteAt(at)
            val word = bytes.decodeToString(at + 1, at + 1 + length)
            if ('=' in word) put(word.substringBefore('='), word.substringAfter('='))
            at += 1 + length
        }
    }

    fun records(each: (name: String, kind: Int, at: Int, size: Int) -> Unit) {
        var at = 12
        repeat(shortAt(4)) { at = name(at).second + 4 }
        repeat(shortAt(6) + shortAt(8) + shortAt(10)) {
            val (name, next) = name(at)
            val size = shortAt(next + 8)
            each(name, shortAt(next), next + 10, size)
            at = next + 10 + size
        }
    }
}
