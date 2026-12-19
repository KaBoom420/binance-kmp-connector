package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** Only regularly updated channels. A liquidation or a contract change may not happen during a test. */
class PublicChannelsTest {
    @Test
    fun linear() = verify(Product.USD_M, Symbol("BTCUSDT"), Symbol("BTCUSDT"))

    @Test
    fun inverse() = verify(Product.COIN_M, Symbol("BTCUSD_PERP"), Symbol("BTCUSD"))

    private fun verify(product: Product, symbol: Symbol, pair: Symbol) = runBlocking {
        val channels = buildList {
            add(Stream.aggregateTrades(symbol))
            add(Stream.bookTicker(symbol))
            add(Stream.allBookTickers())
            add(Stream.depth(symbol, DepthSpeed.MS_100))
            add(Stream.partialDepth(symbol, 5))
            add(Stream.candles(symbol, Interval.M1))
            add(Stream.continuousCandles(pair, ContractType.PERPETUAL, Interval.M1))
            add(Stream.markPrice(symbol, PriceSpeed.S1))
            add(Stream.ticker(symbol))
            add(Stream.miniTicker(symbol))
            add(Stream.allTickers())
            add(Stream.allMiniTickers())
            if (product == Product.COIN_M) {
                add(Stream.indexPrice(pair))
                add(Stream.indexCandles(pair, Interval.M1))
                add(Stream.markCandles(symbol, Interval.M1))
                add(Stream.depth(symbol, DepthSpeed.MS_500))
            } else {
                add(Stream.rpiDepth(symbol))
                add(Stream.assetIndexes())
                add(Stream.allMarkPrices())
                add(Stream.compositeIndex(Symbol("BTCDOMUSDT")))
            }
        }
        BinanceFutures(BinanceConfig(product)).use { api ->
            val missing = channels.map { it.name }.toMutableSet()
            withTimeoutOrNull(35.seconds) {
                api.streams.combined(*channels.toTypedArray()).first { event ->
                    missing.remove(event.stream)
                    missing.isEmpty()
                }
            }
            assertTrue(missing.isEmpty(), "No live events for $missing")
        }
    }

    @Test
    fun markPriceForEachTradingContract() = runBlocking {
        BinanceFutures(BinanceConfig(Product.COIN_M)).use { api ->
            val missing = api.market.exchangeInfo().data.symbols
                .filter { it.pair == "BTCUSD" && it.contractStatus == "TRADING" }
                .map { it.symbol }.toMutableSet()
            assertTrue(missing.isNotEmpty())
            withTimeout(20.seconds) {
                api.pairMarkPrices(Symbol("BTCUSD"), PriceSpeed.S1).first {
                    missing.remove(it.symbol)
                    missing.isEmpty()
                }
                assertEquals(Symbol("BTCUSD_PERP"), api.streams.markPrice(Symbol("BTCUSD_PERP")).first().symbol)
            }
        }
    }

    @Test
    fun liveTradeFeedResumesFromRecentRestCheckpoint() = runBlocking {
        BinanceFutures().use { api ->
            withTimeout(45.seconds) {
                val symbol = Symbol("BTCUSDT")
                val recent = api.market.aggregateTrades(symbol, 5).data
                val checkpoint = recent.first().id
                val trades = api.tradeFeed(symbol, afterId = checkpoint).take(5).toList()
                assertEquals((1..5).map { checkpoint + it }, trades.map { it.trade.id })
                assertEquals(TradeSource.REST, trades.first().source)
                assertEquals(recent[1].price, trades.first().trade.price)
            }
        }
    }
}
