package io.github.kaboom420.binance

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking

/** Check the bytes received by a real HTTP peer. All credentials here are fixed test fixtures. */
class BatchTransportTest {
    private val first = BatchOrder.Limit(btc, Side.BUY, "item/1:x", Decimal("0.001"), Decimal("40000.30"))
    private val second = BatchOrder.Market(btc, Side.SELL, "item-2", Decimal("0.001"), reduceOnly = true)
    private val changes = listOf(Amendment(btc, OrderRef.Exchange(42), Side.BUY, Decimal("0.002"), Decimal("40000.40")))
    private val ok = """{"symbol":"BTCUSDT","orderId":42,"clientOrderId":"item/1:x","status":"NEW"}"""

    @Test
    fun eachVerbSignsTheExactBytesReceivedByTheServer() = runBlocking {
        withServer(200) { client, calls ->
            val batch = client.batches
            val placed = batch.place(listOf(first, second)).data
            assertFalse(placed.allAcknowledged)
            assertTrue(batch.modify(changes).data.allAcknowledged)
            assertTrue(batch.cancel(btc, listOf(OrderRef.Client(first.clientOrderId))).data.allAcknowledged)
            assertEquals(listOf("POST", "PUT", "DELETE"), calls.map { it.verb })
            for (call in calls) {
                assertEquals("/fapi/v1/batchOrders", call.path)
                assertEquals("test-only-api-key", call.key)
                if (call.verb == "DELETE") {
                    assertTrue(call.form.isEmpty())
                } else {
                    assertTrue(call.query.isEmpty())
                    assertEquals("application/x-www-form-urlencoded", call.contentType?.substringBefore(';'))
                }
                val bytes = call.query + call.form
                val payload = bytes.substringBeforeLast("&signature=")
                val signature = bytes.substringAfterLast("&signature=")
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(SecretKeySpec("test-only-signing-material".encodeToByteArray(), "HmacSHA256"))
                assertEquals(mac.doFinal(payload.encodeToByteArray()).toHexString(), signature)
                assertTrue(payload.endsWith("&recvWindow=5000&timestamp=1700000000123"))
            }
            assertTrue("item%2F1%3Ax" in calls.first().form)
            assertTrue("item%2F1%3Ax" in calls.last().query)
        }
    }

    @Test
    fun redirectsAndServerRetryHintsCannotReplayOrders() = runBlocking {
        for (status in listOf(307, 408, 429, 503)) {
            withServer(status) { client, calls ->
                val api = assertFailsWith<BinanceException.Rejected> { client.batches.place(listOf(first, second)) }
                assertEquals(status, api.status)
                assertFailsWith<BinanceException.Rejected> { client.batches.modify(changes) }
                assertFailsWith<BinanceException.Rejected> { client.batches.cancel(btc, listOf(OrderRef.Exchange(42))) }
                assertEquals(listOf("POST", "PUT", "DELETE"), calls.map { it.verb }, "Unexpected replay for HTTP $status")
            }
        }
    }

    private data class Call(
        val verb: String, val path: String, val query: String, val form: String,
        val key: String?, val contentType: String?,
    )

    private suspend fun withServer(
        status: Int,
        test: suspend (FuturesApi, ConcurrentLinkedQueue<Call>) -> Unit,
    ) {
        val calls = ConcurrentLinkedQueue<Call>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val local = "http://127.0.0.1:${server.address.port}"
        server.createContext("/") { exchange ->
            exchange.use {
                val url = it.requestURI
                val verb = it.requestMethod
                val form = it.requestBody.readBytes().decodeToString()
                val query = url.rawQuery.orEmpty()
                calls += Call(
                    verb, url.path, query, form, it.requestHeaders.getFirst("X-MBX-APIKEY"),
                    it.requestHeaders.getFirst("Content-Type"),
                )
                if (status == 307) it.responseHeaders.add("Location", "$local/redirect")
                if (status != 200) it.responseHeaders.add("Retry-After", "0")
                val body = when {
                    status != 200 -> """{"code":-1000}"""
                    verb == "POST" -> """[$ok,{"code":-2010,"msg":"test"}]"""
                    else -> "[$ok]"
                }.encodeToByteArray()
                it.sendResponseHeaders(status, body.size.toLong())
                it.responseBody.write(body)
            }
        }
        try {
            server.start()
            val wire = object : Transport {
                private val delegate = KtorTransport()
                override suspend fun execute(request: Request): Reply {
                    val path = request.url.removePrefix("https://demo-fapi.binance.com")
                    require(path.startsWith("/fapi/"))
                    return delegate.execute(Request(request.verb, local + path, request.key, request.headers, request.body))
                }
                override fun socket(url: String): Flow<String> = error("No sockets expected")
                override fun close() = delegate.close()
            }
            BinanceClient(demo(), wire).use { test(it.usdFutures, calls) }
        } finally {
            server.stop(0)
        }
    }
}
