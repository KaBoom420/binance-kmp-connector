package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

class StreamTest {
    @Test
    fun everyStreamHasAnExactWireNameAndRoute() = runTest {
        val standard = listOf(
            Stream.aggregateTrades(btc) to "btcusdt@aggTrade",
            Stream.candles(btc, Interval.M1) to "btcusdt@kline_1m",
            Stream.candles(btc, Interval.MONTH) to "btcusdt@kline_1M",
            Stream.continuousCandles(btc, ContractType.PERPETUAL, Interval.H1) to "btcusdt_perpetual@continuousKline_1h",
            Stream.markPrice(btc) to "btcusdt@markPrice",
            Stream.markPrice(btc, PriceSpeed.S1) to "btcusdt@markPrice@1s",
            Stream.ticker(btc) to "btcusdt@ticker",
            Stream.allTickers() to "!ticker@arr",
            Stream.miniTicker(btc) to "btcusdt@miniTicker",
            Stream.allMiniTickers() to "!miniTicker@arr",
            Stream.liquidations(btc) to "btcusdt@forceOrder",
            Stream.allLiquidations() to "!forceOrder@arr",
            Stream.contractInfo() to "!contractInfo",
        )
        val book = listOf(
            Stream.bookTicker(btc) to "btcusdt@bookTicker",
            Stream.allBookTickers() to "!bookTicker",
            Stream.depth(btc) to "btcusdt@depth",
            Stream.depth(btc, DepthSpeed.MS_100) to "btcusdt@depth@100ms",
            Stream.depth(btc, DepthSpeed.MS_500) to "btcusdt@depth@500ms",
            Stream.partialDepth(btc, 5) to "btcusdt@depth5",
            Stream.partialDepth(btc, 10, DepthSpeed.MS_100) to "btcusdt@depth10@100ms",
            Stream.partialDepth(btc, 20, DepthSpeed.MS_500) to "btcusdt@depth20@500ms",
        )
        val usd = listOf(
            Stream.allMarkPrices() to "!markPrice@arr",
            Stream.allMarkPrices(PriceSpeed.S1) to "!markPrice@arr@1s",
            Stream.compositeIndex(btc) to "btcusdt@compositeIndex",
            Stream.assetIndexes() to "!assetIndex@arr",
            Stream.tradingSession() to "tradingSession",
        )
        val coin = listOf(
            Stream.indexPrice(Symbol("BTCUSD")) to "btcusd@indexPrice",
            Stream.indexPrice(Symbol("BTCUSD"), PriceSpeed.S1) to "btcusd@indexPrice@1s",
            Stream.indexCandles(Symbol("BTCUSD"), Interval.M5) to "btcusd@indexPriceKline_5m",
            Stream.markCandles(inverse, Interval.M15) to "btcusd_perp@markPriceKline_15m",
        )

        val tape = Tape()
        BinanceFutures(BinanceConfig(), tape).use { client ->
            for ((stream, name) in standard + usd) {
                client.streams.events(stream).collect()
                assertEquals("wss://fstream.binance.com/market/ws/$name", tape.sockets.last())
                assertEquals(name, stream.toString())
            }
            for ((stream, name) in book + (Stream.rpiDepth(btc) to "btcusdt@rpiDepth@500ms")) {
                client.streams.events(stream).collect()
                assertEquals("wss://fstream.binance.com/public/ws/$name", tape.sockets.last())
            }
            client.streams.userData(ListenKey("private-token")).collect()
            assertEquals("wss://fstream.binance.com/private/ws/private-token", tape.sockets.last())
            for ((stream, _) in coin) {
                assertFailsWith<IllegalArgumentException> { client.streams.events(stream) }
            }
        }
        BinanceFutures(BinanceConfig(Product.COIN_M), tape).use { client ->
            for ((stream, name) in standard + book + coin) {
                client.streams.events(stream).collect()
                assertEquals("wss://dstream.binance.com/ws/$name", tape.sockets.last())
            }
            client.streams.userData(ListenKey("private-token")).collect()
            assertEquals("wss://dstream.binance.com/ws/private-token", tape.sockets.last())
            for ((stream, _) in usd) {
                assertFailsWith<IllegalArgumentException> { client.streams.events(stream) }
            }
            assertFailsWith<IllegalArgumentException> { client.streams.events(Stream.rpiDepth(btc)) }
        }
        assertFailsWith<IllegalArgumentException> { Stream.partialDepth(btc, 50) }
    }

    @Test
    fun collectionIsColdAndFirstReleasesTheSession() = runTest {
        val tape = Tape()
        var released = 0
        tape.messages = {
            flow {
                try {
                    emit("""{"e":"test"}""")
                    awaitCancellation()
                } finally {
                    released++
                }
            }
        }
        val client = BinanceFutures(demo(), tape)
        val f = client.streams.events(Stream.miniTicker(btc))
        assertTrue(tape.sockets.isEmpty())
        f.first()
        f.first()
        assertEquals(2, released)
        assertEquals(List(2) { "wss://demo-fstream.binance.com/market/ws/btcusdt@miniTicker" }, tape.sockets)
        client.close()
        assertFailsWith<IllegalStateException> { f.first() }
    }

    @Test
    fun combinedStreamsDeduplicateAndPartitionByConnection() = runTest {
        for (product in Product.entries) {
            val tape = Tape()
            tape.messages = { url ->
                flow {
                    for (stream in url.substringAfter("streams=").split('/')) {
                        emit("""{"stream":"$stream","data":{"count":1}}""")
                    }
                    awaitCancellation()
                }
            }
            BinanceFutures(demo(product), tape).use { client ->
                val streams = client.streams
                val result = streams.combined(
                    Stream.bookTicker(btc), Stream.ticker(btc), Stream.bookTicker(btc), Stream.markPrice(btc),
                ).take(3).toList()
                assertEquals(setOf("btcusdt@bookTicker", "btcusdt@ticker", "btcusdt@markPrice"), result.map { it.stream }.toSet())
                assertEquals(3, result.size)
                assertEquals("""{"count":1}""", result.first().data.toString())
                val expected = if (product == Product.USD_M) {
                    setOf(
                        "wss://demo-fstream.binance.com/public/stream?streams=btcusdt@bookTicker",
                        "wss://demo-fstream.binance.com/market/stream?streams=btcusdt@ticker/btcusdt@markPrice",
                    )
                } else {
                    setOf("wss://demo-dstream.binance.com/stream?streams=btcusdt@bookTicker/btcusdt@ticker/btcusdt@markPrice")
                }
                assertEquals(expected, tape.sockets.toSet())
                assertFailsWith<IllegalArgumentException> { streams.combined() }
                assertFailsWith<IllegalArgumentException> {
                    streams.combined(*Array(1025) { Stream.ticker(Symbol("T$it")) })
                }
                tape.messages = { flowOf("""{"stream":"wrong","data":{}}""") }
                assertFailsWith<BinanceException.Protocol> { streams.combined(Stream.ticker(btc)).first() }
            }
        }
    }

    @Test
    fun typedStreamsCheckTheSymbolAndConsumeWireFields() = runTest {
        val tape = Tape()
        BinanceFutures(demo(), tape).use { client ->
            val api = client.streams
            tape.messages = { flowOf("""{"a":77,"s":"BTCUSDT","p":"100.01","q":"3","f":1,"l":4,"T":19,"m":false}""") }
            val trade = api.aggregateTrades(btc).single()
            assertEquals(77L, trade.id)
            assertFalse(trade.isBuyerMaker)
            assertFailsWith<BinanceException.Protocol> { api.aggregateTrades(inverse).first() }
            tape.messages = { flowOf("""{"s":"BTCUSDT","u":77,"b":"9.13","B":"100","a":"9.14","A":"15","T":22}""") }
            val tick = api.bookTicker(btc).single()
            assertEquals(77L, tick.lastUpdateId)
            assertEquals("100", tick.bidQty.text)
            assertEquals("9.14", tick.askPrice.text)
            tape.messages = { flowOf("""{"s":"BTCUSDT","E":20,"k":{"t":1,"T":9,"i":"5m","o":"1","h":"3","l":"1","c":"2.2","v":"5","q":"7.2","n":9,"V":"3","Q":"4","x":true}}""") }
            val update = api.candles(btc, Interval.M5).single()
            assertEquals("2.2", update.candle.close.text)
            assertEquals(9L, update.candle.trades)
            assertTrue(update.closed)
            assertFailsWith<BinanceException.Protocol> { api.candles(btc, Interval.M1).first() }
            tape.messages = { flowOf("""{"s":"BTCUSDT","E":9,"T":8,"U":22,"u":31,"pu":21,"b":[["5","0"]],"a":[]}""") }
            val diff = api.depth(btc).single()
            assertEquals(21L, diff.previousId)
            assertEquals(31L, diff.finalId)
            assertEquals("0", diff.bids.single().quantity.text)
            assertTrue(diff.asks.isEmpty())
        }
    }

    @Test
    fun upstreamErrorsAreRedactedAndConsumerErrorsAreUnchanged() = runTest {
        val tape = Tape()
        BinanceFutures(demo(), tape).use { client ->
            val stream = client.streams.userData(ListenKey("sensitive-example"))
            tape.messages = { url -> flow { throw IllegalStateException(url) } }
            val error = assertFailsWith<BinanceException.Transport> { stream.first() }
            assertNull(error.cause)
            assertFalse("sensitive-example" in error.toString())
            tape.messages = { flowOf("""{"code":-42,"msg":"example"}""") }
            assertEquals(-42, assertFailsWith<BinanceException.Protocol> { stream.first() }.code)
            tape.messages = { flowOf("garbage") }
            assertFailsWith<BinanceException.Protocol> { stream.first() }
            tape.messages = { flow { throw CancellationException("end") } }
            assertFailsWith<CancellationException> { stream.first() }
            tape.messages = { flowOf("{}") }
            assertFailsWith<IllegalStateException> { stream.collect { error("consumer failed") } }
        }
    }
}
