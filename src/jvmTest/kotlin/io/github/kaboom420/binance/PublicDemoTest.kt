package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Check demo routing without a key. This test never submits, cancels or changes an order. */
class PublicDemoTest {
    @Test
    fun demoMarkets() = runBlocking {
        for ((product, symbol) in listOf(BinanceProduct.USD_FUTURES to Symbol("BTCUSDT"), BinanceProduct.COIN_FUTURES to Symbol("BTCUSD_PERP"))) {
            BinanceClient(ApiConfig(environment = Environment.DEMO)).use { exchange ->
                val api = exchange.futures(product)
                withTimeout(60.seconds) {
                    assertTrue(api.market.serverTime().data > 0)
                    assertEquals(symbol, api.streams.bookTicker(symbol).first().symbol)
                    assertTrue(api.streams.aggregateTrades(symbol).first().id > 0)
                }
            }
        }
    }
}
