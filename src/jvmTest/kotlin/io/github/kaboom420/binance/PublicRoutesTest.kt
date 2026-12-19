package io.github.kaboom420.binance

import kotlin.test.Test
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** Opt-in coverage of the entire keyless HTTP catalogue. All requests are reads. */
class PublicRoutesTest {
    @Test
    fun linearPublicRoutes() = verify(BinanceProduct.USD_FUTURES)

    @Test
    fun inversePublicRoutes() = verify(BinanceProduct.COIN_FUTURES)

    private fun verify(product: BinanceProduct) = runBlocking {
        val failures = mutableListOf<String>()
        val routes = BinanceCatalog.operations.filter {
            it.surface == ApiSurface.REST && it.product == product && it.security == ApiSecurity.PUBLIC
        }
        BinanceClient().use { api ->
            for (endpoint in routes) {
                assertEquals(Verb.GET, endpoint.verb)
                try {
                    api.request(endpoint, JsonObject(parameters(endpoint, product).mapValues { JsonPrimitive(it.value) }))
                } catch (problem: BinanceException) {
                    if (problem is BinanceException.Rejected && problem.status in setOf(418, 429)) throw problem
                    failures += "$endpoint $problem"
                }
                delay(250)
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString())
    }

    private fun parameters(endpoint: ApiOperation, product: BinanceProduct): Map<String, String> {
        val usd = product == BinanceProduct.USD_FUTURES
        val symbol = mapOf("symbol" to if (usd) "BTCUSDT" else "BTCUSD_PERP")
        val pair = mapOf("pair" to if (usd) "BTCUSDT" else "BTCUSD")
        val contract = mapOf("contractType" to "PERPETUAL")
        val candle = mapOf("interval" to "5m", "limit" to "2")
        val history = mapOf("period" to "5m", "limit" to "2")
        return when (endpoint.id) {
            "testConnectivity", "checkServerTime", "exchangeInformation", "getFundingRateInfo", "assetIndex",
            "compositeIndexSymbolInformation", "queryInsuranceFundBalanceSnapshot", "tradingSchedule",
            "listAllConvertPairs" -> emptyMap()
            "orderBook" -> symbol + ("limit" to "5")
            "recentTradesList", "compressedAggregateTradesList", "getFundingRateHistory", "getFundingRateHistoryOfPerpetualFutures" -> symbol + ("limit" to "2")
            "klineCandlestickData", "markPriceKlineCandlestickData", "premiumIndexKlineData" -> symbol + candle
            "indexPriceKlineCandlestickData" -> pair + candle
            "continuousContractKlineCandlestickData" -> pair + contract + candle
            "queryIndexPriceConstituents" -> mapOf("symbol" to pair.getValue("pair"))
            "openInterestStatistics", "takerBuySellVolume" -> (if (usd) symbol else pair + contract) + history
            "topTraderLongShortRatioAccounts", "topTraderLongShortRatioPositions", "longShortRatio" ->
                (if (usd) symbol else pair) + history
            "basis" -> pair + contract + history
            "quarterlyContractSettlementPrice" -> pair
            "rpiOrderBook", "symbolPriceTickerV2", "symbolPriceTicker", "symbolOrderBookTicker",
            "markPrice", "indexPriceAndMarkPrice", "ticker24hrPriceChangeStatistics", "openInterest", "adlRisk" -> symbol
            else -> error("Provide a safe example for $endpoint")
        }
    }
}
