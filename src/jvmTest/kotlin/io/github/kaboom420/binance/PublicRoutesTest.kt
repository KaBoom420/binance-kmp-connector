package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** Opt-in coverage of the entire keyless HTTP catalogue. All requests are reads. */
class PublicRoutesTest {
    @Test
    fun linearPublicRoutes() = verify(Product.USD_M)

    @Test
    fun inversePublicRoutes() = verify(Product.COIN_M)

    private fun verify(product: Product) = runBlocking {
        val failures = mutableListOf<String>()
        val routes = Endpoint.entries.filter { it.authentication == Authentication.PUBLIC && it.path(product) != null }
        BinanceFutures(BinanceConfig(product)).use { api ->
            for (endpoint in routes) {
                assertEquals(Verb.GET, endpoint.verb)
                try {
                    api.request(endpoint, parameters(endpoint, product))
                } catch (problem: BinanceException) {
                    if (problem is BinanceException.Api && problem.status in setOf(418, 429)) throw problem
                    failures += "$endpoint $problem"
                }
                delay(250)
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString())
    }

    private fun parameters(endpoint: Endpoint, product: Product): Map<String, String> {
        val usd = product == Product.USD_M
        val symbol = mapOf("symbol" to if (usd) "BTCUSDT" else "BTCUSD_PERP")
        val pair = mapOf("pair" to if (usd) "BTCUSDT" else "BTCUSD")
        val contract = mapOf("contractType" to "PERPETUAL")
        val candle = mapOf("interval" to "5m", "limit" to "2")
        val history = mapOf("period" to "5m", "limit" to "2")
        return when (endpoint) {
            Endpoint.PING, Endpoint.TIME, Endpoint.EXCHANGE_INFO, Endpoint.FUNDING_INFO, Endpoint.ASSET_INDEX,
            Endpoint.COMPOSITE_INDEX, Endpoint.INSURANCE_BALANCE, Endpoint.TRADING_SCHEDULE,
            Endpoint.CONVERT_PAIRS -> emptyMap()
            Endpoint.DEPTH -> symbol + ("limit" to "5")
            Endpoint.RECENT_TRADES, Endpoint.AGGREGATE_TRADES, Endpoint.FUNDING_RATE -> symbol + ("limit" to "2")
            Endpoint.KLINES, Endpoint.MARK_PRICE_KLINES, Endpoint.PREMIUM_INDEX_KLINES -> symbol + candle
            Endpoint.INDEX_PRICE_KLINES -> pair + candle
            Endpoint.CONTINUOUS_KLINES -> pair + contract + candle
            Endpoint.INDEX_CONSTITUENTS -> mapOf("symbol" to pair.getValue("pair"))
            Endpoint.OPEN_INTEREST_HISTORY, Endpoint.TAKER_VOLUME -> (if (usd) symbol else pair + contract) + history
            Endpoint.TOP_ACCOUNT_RATIO, Endpoint.TOP_POSITION_RATIO, Endpoint.GLOBAL_ACCOUNT_RATIO ->
                (if (usd) symbol else pair) + history
            Endpoint.BASIS -> pair + contract + history
            Endpoint.DELIVERY_PRICE -> pair
            Endpoint.RPI_DEPTH, Endpoint.TICKER_PRICE, Endpoint.TICKER_PRICE_V1, Endpoint.BOOK_TICKER,
            Endpoint.MARK_PRICE, Endpoint.TICKER_24H, Endpoint.OPEN_INTEREST, Endpoint.ADL_RISK -> symbol
            else -> error("Provide a safe example for $endpoint")
        }
    }
}
