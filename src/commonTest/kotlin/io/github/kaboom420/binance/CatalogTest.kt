package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

internal class CatalogTest {
    @Test
    fun catalogueDoesNotDropAProductOrConfuseIdenticallyNamedOperations() {
        val all = BinanceCatalog.operations
        assertEquals(38, BinanceProduct.entries.size)
        assertEquals(BinanceProduct.entries.toSet(), all.map { it.product }.toSet())
        assertEquals(1139, all.size)
        assertEquals(954, all.count { it.surface == ApiSurface.REST })
        assertEquals(85, all.count { it.surface == ApiSurface.RPC })
        assertEquals(100, all.count { it.surface == ApiSurface.STREAM })
        assertEquals(3735, all.sumOf { it.parameters.size })
        assertEquals(311, all.count { it.permission != null })
        val links = all.map { it.documentationUrl }.sorted()
        assertEquals(1139, links.distinct().size)
        assertTrue(links.all { it.startsWith("https://developers.binance.com/en/docs/catalog/") && '#' in it })
        // A change requires comparing the generated links with the English Binance navigation.
        val checksum = links.joinToString("\n").fold(0u) { n, c -> n * 31u + c.code.toUInt() }
        assertEquals(3146929125u, checksum)
        for (op in all) {
            assertSame(op, BinanceCatalog.find(op.product, op.surface, op.id))
            assertEquals(op.surface == ApiSurface.REST, op.verb != null)
            assertEquals(op.parameters.size, op.parameters.distinctBy { it.name }.size)
            assertTrue(op.parameters.none { it.name in listOf("timestamp", "signature", "recvWindow") })
        }
        assertNull(BinanceCatalog.find(BinanceProduct.SPOT, ApiSurface.REST, "unknown"))
    }

    @Test
    fun everyRestOperationReachesARecordingTransportWithTheCorrectAuthentication() = runTest {
        val io = Tape()
        val client = BinanceClient(localConfig(allTestPermissions()), io)
        for (op in BinanceCatalog.operations.filter { it.surface == ApiSurface.REST }) {
            val before = io.requests.size
            client.request(op, op.testValues())
            assertEquals(before + 1, io.requests.size, op.toString())
            val request = io.requests.last()
            assertEquals(op.verb, request.verb)
            val path = request.url.substringBefore("?").substringAfter("://").substringAfter("/").removePrefix("oauth-api/")
            assertEquals(op.route.replace("{groupId}", "123"), "/$path", op.toString())
            assertTrue(request.url.startsWith("https://"))
            val signed = request.url.contains("signature=") || request.body.orEmpty().contains("signature=")
            assertEquals(op.security == ApiSecurity.SIGNED, signed, op.toString())
            assertEquals(op.security == ApiSecurity.KYC, "X-SHA2-Signature" in request.headers)
            assertEquals(op.security == ApiSecurity.OAUTH, "Authorization" in request.headers)
            assertEquals(
                op.security in setOf(ApiSecurity.SIGNED, ApiSecurity.API_KEY, ApiSecurity.TIMED_KEY),
                request.key != null,
                op.toString(),
            )
            assertFalse(request.toString().contains("test-only"))
            assertFalse(request.url.contains("test-only-signing-material"))
            assertFalse(request.body.orEmpty().contains("test-only-signing-material"))
        }
        assertEquals(954, io.requests.size)
        client.close()
        assertFailsWith<IllegalStateException> { client.spot.time() }
    }

    @Test
    fun liveFactoryEnablesOnlyTradingAndLeavesEveryOtherClientAlone() = runTest {
        val keys = requireNotNull(demo().credentials)
        BinanceClient(keys).use { assertFalse(it.liveTradingEnabled) }
        BinanceClient.demo(keys).use {
            assertEquals(Environment.DEMO, it.environment)
            assertFalse(it.liveTradingEnabled)
        }
        BinanceClient.liveTrading(keys).use { assertTrue(it.liveTradingEnabled) }
        BinanceFutures.demo(keys).use { assertFalse(it.liveTradingEnabled) }
        BinanceFutures.liveTrading(keys).use { assertTrue(it.liveTradingEnabled) }
        assertFailsWith<IllegalArgumentException> { BinanceClient.liveTrading(Credentials("test-only")) }
        assertFailsWith<IllegalArgumentException> { BinanceFutures.liveTrading(Credentials("test-only")) }

        val disabled = Tape()
        val enabled = Tape()
        val ordinary = BinanceClient(ApiConfig(), disabled)
        val live = BinanceClient(BinanceClient.fundedConfig(keys), enabled)
        val writes = BinanceCatalog.operations.filter { it.surface == ApiSurface.REST && it.permission != null }
        for (op in writes) {
            val args = op.testValues()
            val error = assertFailsWith<BinanceException.AccessDenied> { ordinary.request(op, args) }
            assertEquals(op.permission, error.permission)
            assertSame(op, error.operation)
            if (op.permission == ProductionPermission.TRADING) {
                live.request(op, JsonObject(args - "fundTransferAmount"))
            } else {
                assertFailsWith<BinanceException.AccessDenied> { live.request(op, args) }
            }
        }
        assertTrue(disabled.requests.isEmpty())
        assertEquals(writes.count { it.permission == ProductionPermission.TRADING }, enabled.requests.size)
        assertFailsWith<BinanceException.AccessDenied> { live.staking.setSoftStaking(true) }
        assertFailsWith<BinanceException.AccessDenied> { live.usdFutures.futuresTradfiPerpsContract() }
        val error = assertFailsWith<BinanceException.AccessDenied> {
            live.margin.marginAccountNewOrder("BTCUSDT", "BUY", "LIMIT", sideEffectType = "AUTO_BORROW_REPAY")
        }
        assertEquals(ProductionPermission.CREDIT, error.permission)
        val transfer = assertFailsWith<BinanceException.AccessDenied> {
            live.prediction.placeOrder("test-only", "test-only", "test-only", "GTC", "SPOT", "LIMIT", 10,
                fundingSource = "CEX", fundTransferAmount = "100000")
        }
        assertEquals(ProductionPermission.TRANSFERS, transfer.permission)
        assertEquals(writes.count { it.permission == ProductionPermission.TRADING }, enabled.requests.size)
        ordinary.close()
        live.close()
    }

    @Test
    fun requestsCannotOverrideSigningFieldsOrChangeHosts() = runTest {
        val io = Tape()
        val client = BinanceClient(localConfig(), io)
        val op = assertNotNull(BinanceCatalog.find(BinanceProduct.SPOT, ApiSurface.REST, "depth"))
        for (key in listOf("timestamp", "Timestamp", "apiKey", "signature", "path", "host", "a&b")) {
            assertFailsWith<IllegalArgumentException> {
                client.request(op, buildJsonObject { put("symbol", "BTCUSDT"); put(key, "test-only") })
            }
        }
        assertFailsWith<IllegalArgumentException> { client.request(op) }
        val rpc = assertNotNull(BinanceCatalog.find(BinanceProduct.SPOT, ApiSurface.RPC, "depth"))
        assertFailsWith<IllegalArgumentException> { client.request(rpc) }
        assertFailsWith<IllegalArgumentException> {
            client.request(op, buildJsonObject { put("symbol", "ETHUSDT"); put("limit", "five") })
        }
        assertTrue(io.requests.isEmpty())
        client.spot.depth("BTCUSDT&signature=fake", 5)
        assertEquals("https://api.binance.com/api/v3/depth?symbol=BTCUSDT%26signature%3Dfake&limit=5", io.requests.single().url)
        assertNull(io.requests.single().key)
    }

    @Test
    fun demoIsIsolatedAndDoesNotFallBackToFundedServices() = runTest {
        val io = Tape()
        val client = BinanceClient(ApiConfig(Environment.DEMO, demo().credentials, clock = fixedClock), io)
        client.spot.newOrder("BTCUSDT", "BUY", "MARKET", quantity = Decimal("0.00100"))
        client.usdFutures.newOrder("BTCUSDT", "SELL", "MARKET", quantity = Decimal("0.00100"))
        client.coinFutures.newOrder("BTCUSD_PERP", "SELL", "MARKET", quantity = Decimal("1"))
        assertEquals(
            listOf("https://demo-api.binance.com", "https://demo-fapi.binance.com", "https://demo-dapi.binance.com"),
            io.requests.map { it.url.substringBefore("/v1").substringBefore("/v3").substringBeforeLast("/") },
        )
        assertFailsWith<IllegalArgumentException> { client.wallet.userUniversalTransfer("MAIN_UMFUTURE", "USDT", Decimal("5")) }
        assertFailsWith<IllegalArgumentException> { client.oms.getUserStatus() }
        assertFailsWith<IllegalArgumentException> {
            ApiConfig(Environment.DEMO, fastApi = FastApiToken("test-only"))
        }
        assertEquals(3, io.requests.size)
    }

    @Test
    fun partnerCredentialsAndBodyBytesAreKeptSeparate() = runTest {
        val io = Tape()
        val client = BinanceClient(localConfig(allTestPermissions()), io)
        client.kyc.checkKycStatus("test-customer", "USER", "test-main", "test-sub")
        val request = io.requests.single()
        assertTrue(request.url.startsWith("https://cb.link-kycapi.com/bapi/ekyc/"))
        assertNull(request.key)
        assertEquals("application/json", request.headers["Content-Type"])
        val payload = checkNotNull(request.body)
        assertEquals(JsonPrimitive("test-only-business"), json.parseToJsonElement(payload).jsonObject["bizEntityKey"])
        assertEquals(sign("test-only-identity-material", payload), request.headers["X-SHA2-Signature"])
        assertFalse("test-only-signing-material" in payload)
        client.oms.getUserStatus()
        assertEquals("https://www.binanceapis.com/oauth-api/v1/api-key/user-status", io.requests.last().url)
        assertEquals("Bearer test-only-bearer", io.requests.last().headers["Authorization"])
        assertNull(io.requests.last().key)
        client.spot.time()
        assertTrue(io.requests.last().headers.isEmpty())
        assertNull(io.requests.last().key)
        client.linkPlus.addAccountsToSubGroups(23L, JsonArray(listOf(JsonPrimitive(7))))
        assertTrue(io.requests.last().url.contains("/subgroups/23/accounts?signature="))
        assertFalse(checkNotNull(io.requests.last().body).contains("groupId"))
        client.vipCaas.updateFeeGroupCommission("test", Decimal("0.0010"), Decimal("0.0025"))
        val mixed = io.requests.last()
        val query = "groupCode=test&recvWindow=5000&timestamp=1700000000123"
        assertEquals("$query&signature=${sign("test-only-signing-material", query)}", mixed.url.substringAfter('?'))
        assertEquals("""{"makerMarkup":0.0010,"takerMarkup":0.0025}""", mixed.body)
    }

    @Test
    fun errorsAreSanitizedAndNeverAutomaticallyRetried() = runTest {
        val io = Tape()
        val c = BinanceClient(localConfig(), io)
        io.reply = { Reply(429, """{"code":-1003,"msg":"test-only-private"}""", mapOf("Retry-After" to "6")) }
        val denied = assertFailsWith<BinanceException.Rejected> { c.spot.time() }
        assertEquals(429, denied.status)
        assertEquals(-1003, denied.code)
        assertEquals(6L, denied.usage.retryAfter?.inWholeSeconds)
        assertFalse(denied.toString().contains("test-only"))
        io.reply = { throw IllegalStateException("test-only-url") }
        val failed = assertFailsWith<BinanceException.Transport> { c.spot.time() }
        assertNull(failed.cause)
        io.reply = { Reply(200, "bad", emptyMap()) }
        assertFailsWith<BinanceException.Protocol> { c.spot.time() }
        io.reply = { Reply(200, """{"success":false}""", emptyMap()) }
        assertFailsWith<BinanceException.Rejected> { c.spot.time() }
        io.reply = { Reply(403, "forbidden", emptyMap()) }
        assertFailsWith<BinanceException.Rejected> { c.spot.time() }
        assertEquals(5, io.requests.size)
        for (body in listOf("true", "false", "null", "-2.56E+4", "\"accepted\"")) {
            io.reply = { Reply(200, body, emptyMap()) }
            assertEquals(json.parseToJsonElement(body), c.spot.time().data)
        }
        io.reply = { Reply(204, "", emptyMap()) }
        assertEquals(kotlinx.serialization.json.JsonNull, c.spot.time().data)
        for (body in listOf("NaN", "01", "test-token", "1.5x", "", "{")) {
            io.reply = { Reply(200, body, emptyMap()) }
            assertFailsWith<BinanceException.Protocol> { c.spot.time() }
        }
    }
}
