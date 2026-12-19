package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

private data class Expected(
    val product: Product,
    val endpoint: Endpoint,
    val method: Verb,
    val path: String,
    val auth: Authentication,
)

private val inventory = contracts.map { line ->
    val (product, id, verb, path, auth) = line.trim().split(' ')
    Expected(Product.valueOf(product), Endpoint.valueOf(id), Verb.valueOf(verb), path, Authentication.valueOf(auth))
}

class EndpointTest {
    @Test
    fun catalogueHasNoDuplicatesOrUnlistedRoutes() {
        assertEquals(164, inventory.size)
        assertEquals(inventory.size, inventory.distinctBy { Triple(it.product, it.method, it.path) }.size)
        assertEquals(inventory.size, inventory.distinctBy { it.product to it.endpoint }.size)
        assertEquals(Endpoint.entries.toSet(), inventory.map { it.endpoint }.toSet())
        Product.entries.forEach { product ->
            val reference = inventory.filter { it.product == product }.map { it.endpoint }.toSet()
            assertEquals(reference, Endpoint.entries.filter { it.path(product) != null }.toSet())
        }
    }

    @Test
    fun everySupportedRouteUsesExpectedHostVerbPathAndAuth() = runTest {
        for (product in Product.entries) {
            val tape = Tape()
            val host = if (product == Product.USD_M) "demo-fapi.binance.com" else "demo-dapi.binance.com"
            BinanceFutures(demo(product), tape).use { client ->
                val expected = inventory.filter { it.product == product }
                expected.forEach { spec ->
                    val operation = spec.endpoint
                    assertEquals(spec.auth, operation.authentication, operation.name)
                    val params = fixtureParameters(operation, product)
                    val before = params.toMap()
                    client.request(operation, params)
                    assertEquals(before, params)
                    val req = tape.requests.last()
                    assertEquals(spec.method, req.verb, operation.name)
                    assertEquals("https://$host${spec.path}", req.url.substringBefore('?'), operation.name)
                    val expectedKey = if (spec.auth == Authentication.PUBLIC) null else "test-only-api-key"
                    assertEquals(expectedKey, req.key, operation.name)
                    assertEquals(spec.auth == Authentication.SIGNED, "signature=" in req.url, operation.name)
                    assertEquals(spec.auth == Authentication.SIGNED, "timestamp=1700000000123" in req.url)
                    assertTrue("test-only" !in req.url)
                    if (spec.auth == Authentication.SIGNED) {
                        val query = req.url.substringAfter('?')
                        val signedPart = query.substringBeforeLast("&signature=")
                        assertEquals(sign("test-only-signing-material", signedPart), query.substringAfterLast('='))
                    }
                }
                assertEquals(expected.size, tape.requests.size)
                Endpoint.entries.filter { it.path(product) == null }.forEach { endpoint ->
                    assertFailsWith<IllegalArgumentException> { client.request(endpoint) }
                }
                assertEquals(expected.size, tape.requests.size)
            }
        }
    }

    @Test
    fun mutationsAndMissingCredentialsCannotReachProduction() = runTest {
        for (product in Product.entries) {
            val tape = Tape()
            val prod = BinanceConfig(product, credentials = Credentials("key", "only-for-local-tests"))
            BinanceFutures(prod, tape).use { client ->
                inventory.filter {
                    it.product == product && it.auth == Authentication.SIGNED && it.method != Verb.GET
                }.forEach { spec ->
                    val e = assertFailsWith<BinanceException.DemoOnly> {
                        client.request(spec.endpoint, fixtureParameters(spec.endpoint, product))
                    }
                    assertEquals(spec.endpoint, e.endpoint)
                }
            }
            BinanceFutures(BinanceConfig(product, Environment.DEMO), tape).use { client ->
                inventory.filter { it.product == product && it.auth != Authentication.PUBLIC }.forEach { spec ->
                    assertFailsWith<IllegalArgumentException> {
                        client.request(spec.endpoint, fixtureParameters(spec.endpoint, product))
                    }
                }
            }
            assertTrue(tape.requests.isEmpty())
        }
    }

    @Test
    fun requiredParametersAreCheckedBeforeDispatch() = runTest {
        for (product in Product.entries) {
            val tape = Tape()
            BinanceFutures(demo(product), tape).use { client ->
                inventory.filter { it.product == product }.forEach { spec ->
                    val params = fixtureParameters(spec.endpoint, product)
                    for (field in params.keys) {
                        assertFailsWith<IllegalArgumentException>("${spec.endpoint} / $field") {
                            client.request(spec.endpoint, params - field)
                        }
                    }
                }
            }
            assertTrue(tape.requests.isEmpty())
        }
    }

    // Minimal local requirements only. Exchange filters and order-specific business rules still apply.
    private fun fixtureParameters(endpoint: Endpoint, product: Product): Map<String, String> {
        val usd = product == Product.USD_M
        val instrument = if (usd) "symbol" else "pair"
        val keys = when (endpoint) {
            Endpoint.DEPTH, Endpoint.RPI_DEPTH, Endpoint.RECENT_TRADES, Endpoint.HISTORICAL_TRADES,
            Endpoint.AGGREGATE_TRADES, Endpoint.OPEN_INTEREST, Endpoint.INDEX_CONSTITUENTS,
            Endpoint.POSITION_MARGIN_HISTORY, Endpoint.COMMISSION_RATE, Endpoint.AMENDMENT_HISTORY,
            Endpoint.ALL_ALGO_ORDERS, Endpoint.CANCEL_ALL, Endpoint.CANCEL_ALL_ALGO_ORDERS -> "symbol"
            Endpoint.USER_TRADES -> if (usd) "symbol" else ""
            Endpoint.FUNDING_RATE -> if (usd) "" else "symbol"
            Endpoint.KLINES, Endpoint.MARK_PRICE_KLINES, Endpoint.PREMIUM_INDEX_KLINES -> "symbol interval"
            Endpoint.INDEX_PRICE_KLINES -> "pair interval"
            Endpoint.CONTINUOUS_KLINES -> "pair contractType interval"
            Endpoint.BASIS -> "pair contractType period"
            Endpoint.TOP_ACCOUNT_RATIO, Endpoint.TOP_POSITION_RATIO, Endpoint.GLOBAL_ACCOUNT_RATIO -> "$instrument period"
            Endpoint.OPEN_INTEREST_HISTORY, Endpoint.TAKER_VOLUME ->
                if (usd) "symbol period" else "pair contractType period"
            Endpoint.DELIVERY_PRICE -> "pair"
            Endpoint.PORTFOLIO_MARGIN_ACCOUNT -> "asset"
            Endpoint.ORDER, Endpoint.OPEN_ORDER, Endpoint.CANCEL_ORDER -> "symbol orderId"
            Endpoint.ALGO_ORDER, Endpoint.CANCEL_ALGO_ORDER -> "algoId"
            Endpoint.CHANGE_POSITION_MODE -> "dualSidePosition"
            Endpoint.CHANGE_MULTI_ASSETS_MODE -> "multiAssetsMargin"
            Endpoint.CHANGE_LEVERAGE -> "symbol leverage"
            Endpoint.CHANGE_MARGIN_TYPE -> "symbol marginType"
            Endpoint.CHANGE_POSITION_MARGIN -> "symbol amount type"
            Endpoint.CHANGE_FEE_BURN -> "feeBurn"
            Endpoint.NEW_ORDER, Endpoint.TEST_ORDER -> "symbol side type"
            Endpoint.MODIFY_ORDER -> if (usd) "symbol side orderId quantity price" else "symbol side orderId price"
            Endpoint.NEW_BATCH, Endpoint.MODIFY_BATCH -> "batchOrders"
            Endpoint.CANCEL_BATCH -> "symbol orderIdList"
            Endpoint.COUNTDOWN_CANCEL_ALL -> "symbol countdownTime"
            Endpoint.NEW_ALGO_ORDER -> "algoType symbol side type"
            Endpoint.REQUEST_INCOME_EXPORT, Endpoint.REQUEST_ORDERS_EXPORT, Endpoint.REQUEST_TRADES_EXPORT -> "startTime endTime"
            Endpoint.INCOME_EXPORT, Endpoint.ORDERS_EXPORT, Endpoint.TRADES_EXPORT -> "downloadId"
            Endpoint.CONVERT_QUOTE -> "fromAsset toAsset fromAmount"
            Endpoint.CONVERT_STATUS, Endpoint.ACCEPT_QUOTE -> "quoteId"
            else -> ""
        }
        return keys.split(' ').filter(String::isNotBlank).associateWith { key ->
            when (key) {
                "batchOrders" -> if (endpoint == Endpoint.NEW_BATCH) {
                    """[{"symbol":"BTCUSDT","side":"BUY","type":"MARKET","quantity":"1"}]"""
                } else """[{"symbol":"BTCUSDT","side":"BUY","orderId":1,"price":"55","quantity":"1"}]"""
                "orderIdList" -> "[1]"
                else -> "1"
            }
        }
    }
}
