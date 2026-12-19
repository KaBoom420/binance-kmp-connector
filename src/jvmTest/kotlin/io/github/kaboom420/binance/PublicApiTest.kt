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
    fun linearMarket() = verifyMarket(BinanceProduct.USD_FUTURES, Symbol("BTCUSDT"))

    @Test
    fun inverseMarket() = verifyMarket(BinanceProduct.COIN_FUTURES, Symbol("BTCUSD_PERP"))

    private fun verifyMarket(product: BinanceProduct, symbol: Symbol) = runBlocking {
        BinanceClient(ApiConfig()).use { exchange ->
            val api = exchange.futures(product)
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
    fun linearStreams() = verifyStreams(BinanceProduct.USD_FUTURES, Symbol("BTCUSDT"))

    @Test
    fun inverseStreams() = verifyStreams(BinanceProduct.COIN_FUTURES, Symbol("BTCUSD_PERP"))

    private fun verifyStreams(product: BinanceProduct, symbol: Symbol) = runBlocking {
        BinanceClient(ApiConfig()).use { exchange ->
            val api = exchange.futures(product)
            withTimeout(60.seconds) {
                val localBook = api.orderBookFlow(symbol, levels = 5, snapshotLimit = 100).first()
                assertEquals(5, localBook.asks.size)
                assertEquals(5, localBook.bids.size)
                val streams = api.streams
                assertEquals(symbol, streams.bookTicker(symbol).first().symbol)
                assertEquals(symbol, streams.depth(symbol).first().symbol)
                assertEquals(symbol, streams.candles(symbol, Interval.M5).first().symbol)
                assertTrue(streams.aggregateTrades(symbol).first().id > 0)
                val (book, mark) = api.select(
                    usd = {
                        channels.individualSymbolBookTickerStreams(symbol.value) to
                            channels.markPriceStream(symbol.value, "1s")
                    },
                    coin = {
                        channels.individualSymbolBookTickerStreams(symbol.value) to
                            channels.markPriceStream(symbol.value, "1s")
                    },
                )
                val seen = mutableSetOf<StreamTopic>()
                exchange.stream(book, mark).first { seen.add(it.topic) && seen.size == 2 }
                assertEquals(setOf(book, mark), seen)
            }
        }
    }
}
