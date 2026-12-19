package io.github.kaboom420.binance

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.ConcurrentLinkedQueue
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull

/** Receive real HTTP bytes on loopback. Neither the host nor the synthetic credentials can be overridden. */
class CatalogTransportTest {
    @Test
    fun everyRestOperationPreservesItsSignedBytesAtTheHttpBoundary() = runBlocking {
        loopback(204) { client, calls ->
            val operations = BinanceCatalog.operations.filter { it.surface == ApiSurface.REST }
            for (op in operations) {
                val response = client.request(op, op.testValues())
                assertEquals(JsonNull, response.data)
                assertEquals(1, calls.size, "$op")
                val call = calls.remove()
                assertEquals(op.verb?.name, call.verb, "$op")
                val base = if (op.security == ApiSecurity.OAUTH) "/oauth-api" else ""
                assertEquals(base + op.route.replace("{groupId}", "123"), call.path, "$op")
                assertEquals(when (op.encoding) {
                    "FORM" -> "application/x-www-form-urlencoded"
                    "JSON" -> "application/json"
                    else -> null
                }, call.type?.substringBefore(';'), "$op")
                val exchangeKey = op.security in setOf(ApiSecurity.SIGNED, ApiSecurity.API_KEY, ApiSecurity.TIMED_KEY)
                assertEquals(if (exchangeKey) "test-only-api-key" else null, call.key, "$op")
                if (op.security == ApiSecurity.OAUTH) {
                    assertEquals("Bearer test-only-bearer", call.bearer, "$op")
                } else {
                    assertNull(call.bearer, "$op")
                }
                if (op.security == ApiSecurity.KYC) {
                    assertEquals(mac("test-only-identity-material", call.body), call.kyc, "$op")
                } else {
                    assertNull(call.kyc, "$op")
                }
                if (op.security == ApiSecurity.SIGNED) {
                    val query = call.query.substringBeforeLast("&signature=").removePrefixSignature()
                    val data = call.body.substringBeforeLast("&signature=")
                    val signature = if (call.query.contains("signature=")) call.query.substringAfterLast("signature=")
                    else call.body.substringAfterLast("signature=")
                    val expected = if (op.product == BinanceProduct.VIP_CAAS && op.encoding == "JSON") {
                        query
                    } else {
                        query + data
                    }
                    assertEquals(mac("test-only-signing-material", expected), signature, "$op")
                } else {
                    assertFalse("signature=" in call.query || "signature=" in call.body, "$op")
                }
            }
            assertEquals(954, operations.size)
        }
    }

    @Test
    fun unicodeAndReservedSymbolsAreSignedOnceWithoutFormOrUrlInjection() = runBlocking {
        loopback(204) { client, calls ->
            client.spot.newOrder("示例USDT", "BUY", "LIMIT", price = Decimal("1.0200"),
                quantity = Decimal("0.00100"), newClientOrderId = "test+one /%&=")
            val call = calls.remove()
            assertEquals("", call.query)
            assertTrue("symbol=%E7%A4%BA%E4%BE%8BUSDT" in call.body)
            assertTrue("newClientOrderId=test%2Bone%20%2F%25%26%3D" in call.body)
            assertTrue("price=1.0200" in call.body)
            assertTrue("quantity=0.00100" in call.body)
            assertEquals(mac("test-only-signing-material", call.body.substringBeforeLast("&signature=")),
                call.body.substringAfterLast("&signature="))
            client.spot.depth("示例USDT&limit=1", 5)
            val public = calls.remove()
            assertEquals("symbol=%E7%A4%BA%E4%BE%8BUSDT%26limit%3D1&limit=5", public.query)
            assertNull(public.key)
        }
    }

    @Test
    fun noRedirectOrRetryCanReplayAnOrderOrTheGetBasedStakingMutation() = runBlocking {
        for (code in listOf(307, 408, 429, 503)) {
            loopback(code) { client, calls ->
                assertEquals(code, assertFailsWith<BinanceException.Rejected> {
                    client.spot.newOrder("BTCUSDT", "BUY", "MARKET", quantity = Decimal("0.001"))
                }.status)
                assertEquals(code, assertFailsWith<BinanceException.Rejected> {
                    client.staking.setSoftStaking(true)
                }.status)
                assertEquals(listOf("/api/v3/order", "/sapi/v1/soft-staking/set"), calls.map { it.path })
            }
        }
    }

    private fun String.removePrefixSignature(): String = if (startsWith("signature=")) "" else this

    private fun mac(secret: String, data: String): String = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(secret.encodeToByteArray(), "HmacSHA256"))
        doFinal(data.encodeToByteArray()).toHexString()
    }

    private class Call(
        val verb: String,
        val path: String,
        val query: String,
        val type: String?,
        val key: String?,
        val bearer: String?,
        val kyc: String?,
        val body: String,
    )

    private suspend fun loopback(
        status: Int,
        test: suspend (BinanceClient, ConcurrentLinkedQueue<Call>) -> Unit,
    ) {
        val calls = ConcurrentLinkedQueue<Call>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val local = "http://127.0.0.1:${server.address.port}"
        server.createContext("/") { exchange ->
            exchange.use {
                val headers = it.requestHeaders
                calls += Call(
                    it.requestMethod, it.requestURI.path, it.requestURI.rawQuery.orEmpty(),
                    headers.getFirst("Content-Type"), headers.getFirst("X-MBX-APIKEY"),
                    headers.getFirst("Authorization"), headers.getFirst("X-SHA2-Signature"),
                    it.requestBody.readBytes().decodeToString(),
                )
                if (status == 307) it.responseHeaders.add("Location", "$local/redirect")
                if (status != 204) it.responseHeaders.add("Retry-After", "0")
                it.sendResponseHeaders(status, -1)
            }
        }
        try {
            server.start()
            val wire = object : Transport {
                private val delegate = KtorTransport()
                override suspend fun execute(request: Request): Reply {
                    val uri = URI.create(request.url)
                    val path = uri.rawPath + (uri.rawQuery?.let { "?$it" } ?: "")
                    require(path.startsWith('/') && !path.startsWith("//"))
                    val localOnly = Request(request.verb, local + path, request.key, request.headers, request.body)
                    return delegate.execute(localOnly)
                }

                override fun socket(url: String): Flow<String> = error("No sockets expected")
                override fun close() = delegate.close()
            }
            BinanceClient(localConfig(allTestPermissions()), wire).use { test(it, calls) }
        } finally {
            server.stop(0)
        }
    }
}
