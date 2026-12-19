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
            val payload = "symbol=BTCUSDT&origClientOrderId=alpha%2Fbeta%3A1%20A%20B%2B%26%3D%25%C4%8D" +
                "&recvWindow=5000&timestamp=1700000000123"
            // HMAC-SHA-256 of the UTF-8 bytes above, generated independently of the library.
            val expected = "95d64d9675a5a29999d697f95e45d82ffaacadbe2b4c5affec818cf78b09e6f0"
            assertEquals("https://demo-fapi.binance.com/fapi/v1/order?$payload&signature=$expected", request.url.toString())
            respond("[]", headers = headersOf("X-MBX-USED-WEIGHT-1M", "13"))
        }
        val http = HttpClient(engine) { connectorDefaults() }
        BinanceClient(demo(), KtorTransport(http)).use { exchange ->
            val api = exchange.usdFutures
            val reply = api.queryOrder("BTCUSDT", origClientOrderId = "alpha/beta:1 A B+&=%č")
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
        BinanceClient(demo(), KtorTransport(HttpClient(engine) { connectorDefaults() })).use { exchange ->
            val client = exchange.usdFutures
            val error = assertFailsWith<BinanceException.Rejected> { client.account.balances() }
            assertEquals(302, error.status)
            assertEquals(1, requests)
        }
        engine.close()
    }

    @Test
    fun credentialsAreScopedAndNeverLogged() = runTest {
        val c = Credentials("only-key")
        val tape = Tape()
        BinanceClient(ApiConfig(credentials = c), tape).use { exchange ->
            val client = exchange.usdFutures
            client.market.ping()
            assertEquals("https://fapi.binance.com/fapi/v1/ping", tape.requests.last().url)
            assertNull(tape.requests.last().key)
            client.oldTradesLookup("BTCUSDT")
            assertEquals("only-key", tape.requests.last().key)
            assertFalse("only-key" in tape.requests.last().toString())
            assertFalse("only-key" in c.toString())
            assertFailsWith<IllegalArgumentException> { client.account.information() }
            for (name in listOf("TIMESTAMP", "signature", "recvWindow", "a&b", "apiKey", "secret", "")) {
                assertFailsWith<IllegalArgumentException> { exchange.request(usdRest("testConnectivity"), arguments(name to "1")) }
            }
            assertEquals(2, tape.requests.size)
        }
        assertFailsWith<IllegalArgumentException> { Credentials("key\n") }
        assertFailsWith<IllegalArgumentException> { Credentials("x", " ") }
        assertFailsWith<IllegalArgumentException> { ApiConfig(receiveWindow = Duration.ZERO) }
        assertFailsWith<IllegalArgumentException> { ApiConfig(receiveWindow = 60_001.milliseconds) }
    }

    @Test
    fun rateLimitsAndRemoteFailuresAreSafeAndNotRetried() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val headers = mapOf(
                "Retry-After" to "7", "X-MBX-USED-WEIGHT-1M" to "2300",
                "x-mbx-order-count-10s" to "11", "X-MBX-USED-WEIGHT-1s" to "unknown",
            )
            tape.reply = { Reply(429, """{"code":-1003,"msg":"test-only-api-key"}""", headers) }
            val limit = assertFailsWith<BinanceException.Rejected> { client.account.cancelDemoOrder(btc, 44) }
            assertEquals(429, limit.status)
            assertEquals(-1003, limit.code)
            assertEquals(usdRest("cancelOrder"), limit.operation)
            assertEquals(Usage(mapOf("1m" to 2300L), mapOf("10s" to 11L), 7.seconds), limit.usage)
            assertFalse("test-only" in limit.toString())
            assertNull(limit.cause)
            assertEquals(1, tape.requests.size)
            tape.reply = { Reply(503, "<html>Uncertain execution</html>", emptyMap()) }
            assertEquals(503, assertFailsWith<BinanceException.Rejected> { client.account.balances() }.status)
            tape.reply = { Reply(200, """{"code":-1021}""", emptyMap()) }
            assertEquals(-1021, assertFailsWith<BinanceException.Rejected> { client.market.ping() }.code)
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
        BinanceClient(ApiConfig(), tape).use { exchange ->
            val client = exchange.usdFutures
            val failure = assertFailsWith<BinanceException.Protocol> { client.market.ping() }
            assertEquals(problem.code, failure.code)
            assertEquals(1, tape.requests.size)
        }
        assertFailsWith<CancellationException> { decode<Unit> { throw CancellationException("expected") } }
    }

    @Test
    fun clientClosesExactlyOnceIncludingOnFailure() = runTest {
        val tape = Tape()
        val client = BinanceClient(demo(), tape)
        assertFailsWith<IllegalArgumentException> { client.use { require(false) } }
        client.close()
        assertEquals(1, tape.closed)
        assertFailsWith<IllegalStateException> { client.usdFutures.market.ping() }
        assertTrue(tape.requests.isEmpty())
    }
}
