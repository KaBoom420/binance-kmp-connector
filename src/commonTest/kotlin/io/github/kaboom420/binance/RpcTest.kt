package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel as Queue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private fun String.asMessage(): JsonObject = json.parseToJsonElement(this).jsonObject

private fun String.requestId(): String = asMessage().getValue("id").jsonPrimitive.content

private fun rpcReply(id: String, result: String = "null"): String =
    """{"id":"$id","status":200,"result":$result,"rateLimits":[{"count":1}]}"""

private fun respondingSocket(): SocketTape = SocketTape().apply {
    setup = { onSend = { enqueue(rpcReply(it.requestId())) } }
}

internal class RpcTest {
    @Test
    fun everyRegisteredMethodUsesTheCorrectSocketAndPermission() = runTest {
        val records = BinanceCatalog.operations.filter { it.surface == ApiSurface.RPC }
        val endpoints = mapOf(
            BinanceProduct.SPOT to "wss://ws-api.binance.com/ws-api/v3",
            BinanceProduct.USD_FUTURES to "wss://ws-fapi.binance.com/ws-fapi/v1",
            BinanceProduct.COIN_FUTURES to "wss://ws-dapi.binance.com/ws-dapi/v1",
        )
        val tape = respondingSocket()
        val key = Credentials("test-only-ed-key", SigningAlgorithm.ED25519) { ByteArray(64) }
        val config = ApiConfig(credentials = key, productionAccess = allTestPermissions(), clock = fixedClock)
        val client = BinanceClient(config, tape)
        val reads = BinanceClient(localConfig(), tape)
        assertEquals(85, records.size)
        assertEquals(endpoints.keys, records.map { it.product }.toSet())
        for ((product, url) in endpoints) {
            val group = records.filter { it.product == product }
            reads.withRpc(product) { session ->
                for (op in group.filter { it.permission != null }) {
                    val error = assertFailsWith<BinanceException.AccessDenied> { session.request(op, op.testValues()) }
                    assertSame(op, error.operation)
                    assertEquals(ProductionPermission.TRADING, error.permission)
                }
                assertTrue(tape.connections.last().sent.isEmpty())
            }
            client.withRpc(product) { session ->
                assertEquals(product, session.product)
                assertEquals(url, tape.urls.last())
                assertNull(tape.headers.last())
                for ((i, op) in group.withIndex()) {
                    val result = session.request(op, op.testValues())
                    assertEquals((i + 1).toString(), result.id)
                    assertEquals(200, result.status)
                    assertEquals(JsonNull, result.result)
                    assertEquals(1, result.rateLimits.size)
                    val request = tape.connections.last().sent.last().asMessage()
                    assertEquals(JsonPrimitive(op.route), request["method"])
                    val params = request["params"]?.jsonObject.orEmpty()
                    for ((name, value) in op.testValues()) assertEquals(value, params[name], "$op.$name")
                    val keySent = op.security == ApiSecurity.API_KEY || op.security == ApiSecurity.SIGNED
                    assertEquals(keySent, "apiKey" in params, "$op")
                    assertEquals(op.security == ApiSecurity.SIGNED, "signature" in params, "$op")
                    assertEquals(op.security == ApiSecurity.SIGNED, "timestamp" in params, "$op")
                    assertEquals(op.timing.endsWith("W"), "recvWindow" in params, "$op")
                }
                assertEquals(group.size, tape.connections.last().sent.size)
            }
        }
        assertTrue(tape.connections.all { it.closed })
    }

    @Test
    fun signedRpcKeepsDecimalsAndSignsSortedUnescapedParameters() = runTest {
        val tape = respondingSocket()
        val client = BinanceClient(localConfig(ProductionAccess.allow(ProductionPermission.TRADING)), tape)
        client.spot.withWebSocket {
            orderPlace("BTCUSDT", "BUY", "LIMIT", "GTC", Decimal("92000.50"), Decimal("0.00100"),
                newClientOrderId = "test-only-A")
            val params = tape.connections.single().sent.single().asMessage().getValue("params").jsonObject
            assertEquals(JsonPrimitive("0.00100"), params["quantity"])
            assertEquals(JsonPrimitive(1_700_000_000_123L), params["timestamp"])
            val payload = "apiKey=test-only-api-key&newClientOrderId=test-only-A&price=92000.50" +
                "&quantity=0.00100&recvWindow=5000&side=BUY&symbol=BTCUSDT&timeInForce=GTC" +
                "&timestamp=1700000000123&type=LIMIT"
            assertEquals(JsonPrimitive(sign("test-only-signing-material", payload)), params["signature"])
            orderStatus("示例USDT", orderId = 7)
            val read = tape.connections.single().sent.last().asMessage().getValue("params").jsonObject
            val signed = "apiKey=test-only-api-key&orderId=7&recvWindow=5000&symbol=示例USDT&timestamp=1700000000123"
            assertEquals(JsonPrimitive(sign("test-only-signing-material", signed)), read["signature"])
            assertFalse("test-only-signing-material" in tape.connections.single().sent.joinToString())
        }
    }

    @Test
    fun concurrentRepliesCanBeReversedAndEventsAreKeptSeparate() = runTest {
        val tape = SocketTape()
        val client = BinanceClient(ApiConfig(), tape)
        client.spot.withWebSocket {
            val socket = tape.connections.single()
            val sent = Queue<String>(2)
            socket.onSend = { sent.send(it.requestId()) }
            val first = async { time() }
            val second = async { ping() }
            val a = sent.receive()
            val b = sent.receive()
            socket.enqueue("""{"subscriptionId":1,"event":{"e":"executionReport"}}""")
            socket.enqueue(rpcReply(b, """["test-only-private"]"""))
            val response = second.await()
            assertEquals(b, response.id)
            assertFalse("test-only" in response.toString())
            assertEquals(JsonArray(listOf(JsonPrimitive("test-only-private"))), response.result)
            assertFalse(first.isCompleted)
            val event = session.events.first()
            assertEquals(JsonPrimitive(1), event["subscriptionId"])
            socket.enqueue(rpcReply(a, """{"serverTime":1}"""))
            assertEquals(a, first.await().id)
        }
        assertTrue(tape.connections.single().closed)
    }

    @Test
    fun cancelledAndLateRepliesNeverSatisfyAnotherCall() = runTest {
        val tape = SocketTape()
        val client = BinanceClient(ApiConfig(socketTimeout = 1.seconds), tape)
        val expired = client.spot.withWebSocket {
            val socket = tape.connections.single()
            val abandoned = async(start = CoroutineStart.UNDISPATCHED) { time() }
            abandoned.cancelAndJoin()
            assertFailsWith<BinanceException.Transport> { ping() }
            socket.enqueue(rpcReply("1", "1"))
            socket.enqueue(rpcReply("2", "2"))
            socket.onSend = { socket.enqueue(rpcReply(it.requestId(), "3")) }
            assertEquals(JsonPrimitive(3), time().result)
            assertEquals(3, socket.sent.size)
            this
        }
        assertFailsWith<BinanceException.Transport> { expired.ping() }
        assertEquals(1, tape.connections.size)
    }

    @Test
    fun sessionOrderRestrictionsApplyBeforeSending() = runTest {
        val tape = respondingSocket()
        val public = BinanceClient(ApiConfig(), tape)
        public.spot.withWebSocket {
            assertFailsWith<IllegalArgumentException> { orderStatus("BTCUSDT") }
            assertFailsWith<BinanceException.AccessDenied> { orderPlace("BTCUSDT", "SELL", "MARKET") }
            assertFailsWith<IllegalArgumentException> {
                session.request(BinanceCatalog.require(BinanceProduct.USD_FUTURES, ApiSurface.RPC, "orderBook"))
            }
            assertFailsWith<IllegalArgumentException> {
                session.request(BinanceCatalog.require(BinanceProduct.SPOT, ApiSurface.REST, "time"))
            }
            assertFailsWith<IllegalArgumentException> {
                session.request(BinanceCatalog.require(BinanceProduct.SPOT, ApiSurface.RPC, "time"),
                    arguments("apiKey" to "test-only"))
            }
            assertTrue(tape.connections.last().sent.isEmpty())
        }
        BinanceClient(localConfig(), tape).spot.withWebSocket {
            assertFailsWith<IllegalArgumentException> { sessionLogon() }
            assertTrue(tape.connections.last().sent.isEmpty())
        }
        val demo = BinanceClient(ApiConfig(Environment.DEMO, demo().credentials, clock = fixedClock), tape)
        demo.spot.withWebSocket { orderPlace("BTCUSDT", "SELL", "MARKET", quantity = Decimal("1.0")) }
        assertEquals("wss://demo-ws-api.binance.com/ws-api/v3", tape.urls.last())
        assertFailsWith<IllegalArgumentException> { demo.usdFutures.withWebSocket { } }
        assertFailsWith<IllegalArgumentException> { demo.coinFutures.withWebSocket { } }
        assertFailsWith<IllegalArgumentException> { public.withRpc(BinanceProduct.WALLET) { } }
        assertEquals(3, tape.connections.size)
    }

    @Test
    fun rejectionsAndInvalidRepliesDoNotExposeTokensOrCauseRetries() = runTest {
        val tape = SocketTape()
        val client = BinanceClient(ApiConfig(), tape)
        client.spot.withWebSocket {
            val socket = tape.connections.single()
            socket.onSend = {
                socket.enqueue("""{"id":"1","status":409,"error":{"code":-2010,"msg":"test-only-private"}}""")
            }
            val error = assertFailsWith<BinanceException.Rejected> { ping() }
            assertEquals(409, error.status)
            assertEquals(-2010, error.code)
            assertFalse("test-only" in error.toString())
            socket.onSend = { socket.enqueue("""{"id":"2","status":200,"result":[],"rateLimits":false}""") }
            assertFailsWith<BinanceException.Protocol> { time() }
            socket.onSend = { socket.enqueue("""{"id":"3","status":200}""") }
            assertFailsWith<BinanceException.Protocol> { time() }
            socket.onSend = { throw IllegalStateException("test-only-socket-address") }
            val failure = assertFailsWith<BinanceException.Transport> { ping() }
            // Coroutine stack-trace recovery may retain a sanitized copy of the exception.
            for (cause in generateSequence<Throwable>(failure) { it.cause }) {
                assertTrue(cause is BinanceException.Transport)
                assertFalse("test-only" in cause.toString())
            }
            assertEquals(4, socket.sent.size)
        }
        assertTrue(tape.connections.single().closed)
    }

    @Test
    fun aLostConnectionFailsAllPendingRequestsWithoutReplayingThem() = runTest {
        val tape = SocketTape()
        val client = BinanceClient(ApiConfig(), tape)
        client.usdFutures.withWebSocket {
            val socket = tape.connections.single()
            val a = async(start = CoroutineStart.UNDISPATCHED) {
                assertFailsWith<BinanceException.Transport> { orderBook("BTCUSDT") }
            }
            val b = async(start = CoroutineStart.UNDISPATCHED) {
                assertFailsWith<BinanceException.Transport> { orderBook("ETHUSDT") }
            }
            socket.incoming.close(CancellationException("test-only-url"))
            a.await()
            b.await()
            assertFailsWith<BinanceException.Transport> { orderBook("BNBUSDT") }
            assertEquals(2, socket.sent.size)
            assertFailsWith<BinanceException.Transport> { session.events.first() }
        }
        assertEquals(1, tape.connections.size)
        assertTrue(tape.connections.single().closed)
    }

    @Test
    fun invalidResponsesAndFullEventQueuesCloseTheSocket() = runTest {
        val tape = SocketTape()
        val client = BinanceClient(ApiConfig(), tape)
        val malformed = listOf(
            "bad", """{"id":"400","result":{},"status":200}""", """{"id":[],"status":200}""",
            """{"id":null,"error":{"code":-1}}""", """{"id":"not-a-number","status":200}""",
        )
        for (frame in malformed) {
            client.spot.withWebSocket {
                val socket = tape.connections.last()
                socket.onSend = { socket.enqueue(frame) }
                assertFailsWith<BinanceException.Protocol> { ping() }
                assertTrue(socket.closed)
            }
        }
        client.spot.withWebSocket {
            val socket = tape.connections.last()
            // Without a collector the newest events are kept and requests keep working.
            repeat(300) { socket.enqueue("""{"event":{"n":$it}}""") }
            yield()
            assertFalse(socket.closed)
            assertEquals(JsonPrimitive(44), session.events.first()["event"]!!.jsonObject["n"])
            // After a collector has started, an overflow closes the connection.
            repeat(257) { socket.enqueue("""{"event":{"n":$it}}""") }
            yield()
            assertTrue(socket.closed)
            val accepted = mutableListOf<JsonObject>()
            assertFailsWith<BinanceException.Protocol> { session.events.toList(accepted) }
            assertEquals(256, accepted.size)
        }
    }
}
