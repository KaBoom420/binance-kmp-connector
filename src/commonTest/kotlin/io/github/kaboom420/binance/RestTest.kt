package io.github.kaboom420.binance

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest

class RestTest {
    @Test
    fun exactEncodedBytesReachKtorAndTheMacMatchesAnIndependentVector() = runTest {
        val engine = MockEngine { request ->
            assertEquals("test-only-api-key", request.headers["X-MBX-APIKEY"])
            assertEquals("GET", request.method.value)
            val payload = "symbol=BTCUSDT&newClientOrderId=alpha%2Fbeta%3A1&note=A%20B%2B%26%3D%25%C4%8D" +
                "&recvWindow=5000&timestamp=1700000000123"
            // HMAC-SHA-256 of the UTF-8 bytes above, generated independently of the library.
            val expected = "f2250623167cf850e67c20fc2064c1b540555bcd6aa9d2a98b0b463b5fd4f540"
            assertEquals("https://demo-fapi.binance.com/fapi/v1/openOrders?$payload&signature=$expected", request.url.toString())
            respond("[]", headers = headersOf("X-MBX-USED-WEIGHT-1M", "13"))
        }
        val http = HttpClient(engine) { connectorDefaults() }
        BinanceFutures(demo(), KtorTransport(http)).use { api ->
            val reply = api.request(
                Endpoint.OPEN_ORDERS,
                linkedMapOf("symbol" to "BTCUSDT", "newClientOrderId" to "alpha/beta:1", "note" to "A B+&=%č"),
            )
            assertEquals(13L, reply.usage.weight["1m"])
        }
        engine.close()
    }

    @Test
    fun redirectsAreNeverFollowedWithCredentials() = runTest {
        var requests = 0
        val engine = MockEngine {
            requests++
            respond("", HttpStatusCode.Found, headersOf("Location", "https://example.invalid"))
        }
        BinanceFutures(demo(), KtorTransport(HttpClient(engine) { connectorDefaults() })).use { client ->
            val error = assertFailsWith<BinanceException.Api> { client.account.balances() }
            assertEquals(302, error.status)
            assertEquals(1, requests)
        }
        engine.close()
    }

    @Test
    fun credentialsAreScopedAndNeverLogged() = runTest {
        val c = Credentials("only-key")
        val tape = Tape()
        BinanceFutures(BinanceConfig(credentials = c), tape).use { client ->
            client.market.ping()
            assertEquals("https://fapi.binance.com/fapi/v1/ping", tape.requests.last().url)
            assertNull(tape.requests.last().key)
            client.request(Endpoint.HISTORICAL_TRADES, mapOf("symbol" to "BTCUSDT"))
            assertEquals("only-key", tape.requests.last().key)
            assertFalse("only-key" in tape.requests.last().toString())
            assertFalse("only-key" in c.toString())
            assertFailsWith<IllegalArgumentException> { client.account.information() }
            for (name in listOf("TIMESTAMP", "signature", "recvWindow", "a&b", "apiKey", "secret", "")) {
                assertFailsWith<IllegalArgumentException> { client.request(Endpoint.PING, mapOf(name to "1")) }
            }
            assertEquals(2, tape.requests.size)
        }
        assertFailsWith<IllegalArgumentException> { Credentials("key\n") }
        assertFailsWith<IllegalArgumentException> { Credentials("x", " ") }
        assertFailsWith<IllegalArgumentException> { BinanceConfig(receiveWindow = Duration.ZERO) }
        assertFailsWith<IllegalArgumentException> { BinanceConfig(receiveWindow = 60_001.milliseconds) }
    }

    @Test
    fun rateLimitsAndRemoteFailuresAreSafeAndNotRetried() = runTest {
        val tape = Tape()
        BinanceFutures(demo(), tape).use { client ->
            val headers = mapOf(
                "Retry-After" to "7", "X-MBX-USED-WEIGHT-1M" to "2300",
                "x-mbx-order-count-10s" to "11", "X-MBX-USED-WEIGHT-1s" to "unknown",
            )
            tape.reply = { Reply(429, """{"code":-1003,"msg":"test-only-api-key"}""", headers) }
            val limit = assertFailsWith<BinanceException.Api> { client.account.cancelDemoOrder(btc, 44) }
            assertEquals(429, limit.status)
            assertEquals(-1003, limit.code)
            assertEquals(Endpoint.CANCEL_ORDER, limit.endpoint)
            assertEquals(Usage(mapOf("1m" to 2300L), mapOf("10s" to 11L), 7.seconds), limit.usage)
            assertFalse("test-only" in limit.toString())
            assertNull(limit.cause)
            assertEquals(1, tape.requests.size)
            tape.reply = { Reply(503, "<html>Uncertain execution</html>", emptyMap()) }
            assertEquals(503, assertFailsWith<BinanceException.Api> { client.account.balances() }.status)
            tape.reply = { Reply(200, """{"code":-1021}""", emptyMap()) }
            assertEquals(-1021, assertFailsWith<BinanceException.Api> { client.market.ping() }.code)
            tape.reply = { Reply(200, "broken", emptyMap()) }
            assertFailsWith<BinanceException.Protocol> { client.account.information() }
            tape.reply = { throw IllegalStateException(it.url) }
            val problem = assertFailsWith<BinanceException.Transport> { client.account.information() }
            assertFalse("signature=" in problem.toString())
            assertNull(problem.cause)
            tape.reply = { throw CancellationException("end") }
            assertFailsWith<CancellationException> { client.account.information() }
            assertEquals(6, tape.requests.size)
        }
    }

    @Test
    fun protocolErrorsAndCancellationRetainTheirMeaning() = runTest {
        val tape = Tape()
        val problem = BinanceException.Protocol(-1130)
        tape.reply = { throw problem }
        BinanceFutures(BinanceConfig(), tape).use { client ->
            val failure = assertFailsWith<BinanceException.Protocol> { client.market.ping() }
            assertEquals(problem.code, failure.code)
            assertEquals(1, tape.requests.size)
        }
        assertFailsWith<CancellationException> { decode<Unit> { throw CancellationException("expected") } }
    }

    @Test
    fun clientClosesExactlyOnceIncludingOnFailure() = runTest {
        val tape = Tape()
        val client = BinanceFutures(demo(), tape)
        assertFailsWith<IllegalArgumentException> { client.use { require(false) } }
        client.close()
        assertEquals(1, tape.closed)
        assertFailsWith<IllegalStateException> { client.market.ping() }
        assertTrue(tape.requests.isEmpty())
    }
}
