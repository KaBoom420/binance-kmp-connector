package io.github.kaboom420.binance

import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.MessageDigest
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Exercise the real network engine over loopback, without API keys or a remote server. */
class SocketTransportTest {
    @Test
    fun pingBetweenFragmentsGetsPongAndFirstCancelsTheSocket() = loopback(
        server = {
            frame(0x01, "hel".encodeToByteArray())
            frame(0x89, byteArrayOf(19, 20, 21))
            val (opcode, payload) = readClientFrame()
            assertEquals(0xA, opcode)
            assertContentEquals(byteArrayOf(19, 20, 21), payload)
            frame(0x80, "lo".encodeToByteArray())
            // The collector stops after the first frame. The transport must close without a second event.
            try {
                assertTrue(getInputStream().read() in listOf(-1, 0x88))
            } catch (_: SocketException) {
                // A reset is also a released session.
            }
        },
        client = { wire, url -> assertEquals("hello", wire.socket(url).first()) },
    )

    @Test
    fun closeFromPeerEndsSubscriptionAsTransportFailure() = loopback(
        server = {
            frame(0x88, byteArrayOf(3, -24)) // normal WebSocket close, code 1000
            assertEquals(0x8, readClientFrame().first)
        },
        client = { wire, url -> assertFailsWith<BinanceException.Transport> { wire.socket(url).collect() } },
    )

    @Test
    fun binaryDataDoesNotBecomeAJsonEvent() = loopback(
        server = { frame(0x82, "{}".encodeToByteArray()) },
        client = { wire, url -> assertFailsWith<BinanceException.Protocol> { wire.socket(url).first() } },
    )

    private fun loopback(
        server: Socket.() -> Unit,
        client: suspend (KtorTransport, String) -> Unit,
    ) = runBlocking {
        withTimeout(15.seconds) {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { listener ->
                listener.soTimeout = 8_000
                val exchange = async(Dispatchers.IO) {
                    listener.accept().use { socket ->
                        socket.soTimeout = 8_000
                        socket.upgrade()
                        socket.server()
                    }
                }
                KtorTransport().use { client(it, "ws://127.0.0.1:${listener.localPort}/ws/test") }
                exchange.await()
            }
        }
    }

    private fun Socket.upgrade() {
        val input = getInputStream().bufferedReader(Charsets.US_ASCII)
        assertEquals("GET /ws/test HTTP/1.1", input.readLine())
        val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }
            .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val value = headers.getValue("sec-websocket-key") + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(value.encodeToByteArray()))
        val response = "HTTP/1.1 101 Switching Protocols\r\nConnection: Upgrade\r\n" +
            "Upgrade: websocket\r\nSec-WebSocket-Accept: $accept\r\n\r\n"
        getOutputStream().write(response.encodeToByteArray())
    }

    private fun Socket.frame(opcode: Int, bytes: ByteArray) {
        require(bytes.size <= 125)
        getOutputStream().write(byteArrayOf(opcode.toByte(), bytes.size.toByte()) + bytes)
    }

    private fun Socket.readClientFrame(): Pair<Int, ByteArray> {
        val stream = DataInputStream(getInputStream())
        val opcode = stream.readUnsignedByte() and 15
        val size = stream.readUnsignedByte()
        require(size and 128 != 0 && size and 127 <= 125)
        val mask = ByteArray(4).also(stream::readFully)
        val payload = ByteArray(size and 127) { (stream.readUnsignedByte() xor mask[it % 4].toInt()).toByte() }
        return opcode to payload
    }
}
