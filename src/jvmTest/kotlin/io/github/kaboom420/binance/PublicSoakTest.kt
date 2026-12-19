package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Opt-in, bounded soak. Four public subscriptions. No credentials, storage or order entry. */
class PublicSoakTest {
    @Test
    fun streamContinuity() = runBlocking {
        val duration = System.getProperty("binance.soak.seconds", "600").toLong()
        require(duration in 30..86_400)
        val markets = mapOf(BinanceProduct.USD_FUTURES to Symbol("BTCUSDT"), BinanceProduct.COIN_FUTURES to Symbol("BTCUSD_PERP"))
        val stats = markets.values.associateWith { Counters() }
        val finished = withTimeoutOrNull(duration.seconds) {
            for ((product, symbol) in markets) {
                val counters = stats.getValue(symbol)
                launch {
                    BinanceClient(ApiConfig()).use { exchange ->
                        val api = exchange.futures(product)
                        coroutineScope {
                            launch {
                                api.tradeFeed(symbol, maxBackfill = 5_000, onReconnect = { counters.tradeRetries++ })
                                    .collect { event ->
                                        val previous = counters.lastTrade
                                        if (previous != null) assertEquals(previous + 1, event.trade.id)
                                        counters.lastTrade = event.trade.id
                                        counters.trades++
                                        if (event.source == TradeSource.REST) counters.rest++
                                        counters.tradeTime = TimeSource.Monotonic.markNow()
                                    }
                            }
                            launch {
                                api.watchOrderBook(
                                    symbol, levels = 10, speed = DepthSpeed.MS_100, reconnect = ReconnectPolicy(20),
                                    onSnapshotRefresh = {
                                        counters.refreshes++
                                        println("$symbol snapshot=${counters.refreshes} after=${counters.books} reason=${it.reason}")
                                    },
                                    onReconnect = {
                                        counters.bookRetries++
                                        println("$symbol reconnect=${it.attempt} after=${counters.books} reason=${it.cause.message}")
                                        counters.lastDepth = null
                                    },
                                ).collect { book ->
                                    assertEquals(10, book.bids.size)
                                    assertEquals(10, book.asks.size)
                                    counters.lastDepth?.let { assertTrue(book.lastUpdateId > it) }
                                    counters.lastDepth = book.lastUpdateId
                                    counters.books++
                                    counters.bookTime = TimeSource.Monotonic.markNow()
                                }
                            }
                        }
                    }
                }
            }
            true
        }
        assertEquals(null, finished, "A feed stopped before the test deadline")
        for ((symbol, s) in stats) {
            println("$symbol seconds=$duration trades=${s.trades} replayed=${s.rest} books=${s.books} " +
                "tradeReconnects=${s.tradeRetries} bookReconnects=${s.bookRetries} snapshots=${s.refreshes}")
            assertTrue(s.trades > 0 && s.books > 0)
            assertTrue(s.tradeTime.elapsedNow() < 30.seconds && s.bookTime.elapsedNow() < 30.seconds)
        }
    }

    // All updates are confined to the runBlocking event loop.
    private class Counters {
        var lastTrade: Long? = null
        var lastDepth: Long? = null
        var tradeTime = TimeSource.Monotonic.markNow()
        var bookTime = TimeSource.Monotonic.markNow()
        var trades = 0L
        var rest = 0L
        var books = 0L
        var tradeRetries = 0
        var bookRetries = 0
        var refreshes = 0
    }
}
