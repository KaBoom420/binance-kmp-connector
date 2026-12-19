package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Opt-in. Only public market reads, no credentials, no account and no trading. */
class PublicApiTest {
    @Test
    fun linearMarket() = verifyMarket(Product.USD_M, Symbol("BTCUSDT"))

    @Test
    fun inverseMarket() = verifyMarket(Product.COIN_M, Symbol("BTCUSD_PERP"))

    private fun verifyMarket(product: Product, symbol: Symbol) = runBlocking {
        BinanceFutures(BinanceConfig(product)).use { api ->
            val market = api.market
            market.ping()
            assertTrue(market.serverTime().data > 0)
            assertTrue(market.exchangeInfo().data.symbols.any { it.symbol == symbol })
            assertEquals(symbol, market.price(symbol).data.symbol)
            assertEquals(symbol, market.markPrice(symbol).data.symbol)
            assertEquals(symbol, market.bookTicker(symbol).data.symbol)
            assertEquals(symbol, market.openInterest(symbol).data.symbol)
            assertTrue(market.fundingRates(symbol, 1).data.isNotEmpty())
            assertTrue(market.trades(symbol, 1).data.isNotEmpty())
            assertTrue(market.aggregateTrades(symbol, 1).data.isNotEmpty())
            assertEquals(2, market.candles(symbol, Interval.M5, 2).data.size)
            val snapshot = market.depth(symbol, 5).data
            assertEquals(5, snapshot.bids.size)
            assertEquals(5, snapshot.asks.size)
        }
    }

    @Test
    fun linearStreams() = verifyStreams(Product.USD_M, Symbol("BTCUSDT"))

    @Test
    fun inverseStreams() = verifyStreams(Product.COIN_M, Symbol("BTCUSD_PERP"))

    private fun verifyStreams(product: Product, symbol: Symbol) = runBlocking {
        BinanceFutures(BinanceConfig(product)).use { api ->
            withTimeout(60.seconds) {
                val localBook = api.orderBook(symbol, levels = 5, snapshotLimit = 100).first()
                assertEquals(5, localBook.asks.size)
                assertEquals(5, localBook.bids.size)
                val streams = api.streams
                assertEquals(symbol, streams.bookTicker(symbol).first().symbol)
                assertEquals(symbol, streams.depth(symbol).first().symbol)
                assertEquals(symbol, streams.candles(symbol, Interval.M5).first().symbol)
                assertTrue(streams.aggregateTrades(symbol).first().id > 0)
                val incoming = streams.combined(Stream.bookTicker(symbol), Stream.markPrice(symbol, PriceSpeed.S1))
                val names = mutableSetOf<String>()
                incoming.first { names += it.stream; names.size == 2 }
                assertEquals(setOf(Stream.bookTicker(symbol).name, Stream.markPrice(symbol, PriceSpeed.S1).name), names)
            }
        }
    }
}
