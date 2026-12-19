package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Included only when -Plive=true is set. Exercises the platform's real transport. */
class PublicEngineTest {
    @Test
    fun https() = runTest(timeout = 40.seconds) {
        withContext(Dispatchers.Default) {
            BinanceFutures().use { api ->
                val result = api.market.depth(Symbol("BTCUSDT"), 5)
                assertEquals(5, result.data.asks.size)
                assertEquals(5, result.data.bids.size)
            }
        }
    }

    @Test
    fun wss() = runTest(timeout = 45.seconds) {
        withContext(Dispatchers.Default) {
            BinanceFutures().use { api ->
                val symbol = Symbol("BTCUSDT")
                val quote = withTimeout(30.seconds) { api.streams.bookTicker(symbol).first() }
                assertEquals(symbol, quote.symbol)
                assertTrue(quote.lastUpdateId > 0)
            }
        }
    }
}
