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
        val usd = listOf(
            Channels.usdFutures.aggregateTradeStreams(btc.value) to "market/ws/btcusdt@aggTrade",
            Channels.usdFutures.klineCandlestickStreams(btc.value, Interval.M1.wire) to "market/ws/btcusdt@kline_1m",
            Channels.usdFutures.klineCandlestickStreams(btc.value, Interval.MONTH.wire) to "market/ws/btcusdt@kline_1M",
            Channels.usdFutures.continuousContractKlineCandlestickStreams(btc.value, "perpetual", Interval.H1.wire) to "market/ws/btcusdt_perpetual@continuousKline_1h",
            Channels.usdFutures.markPriceStream(btc.value) to "market/ws/btcusdt@markPrice",
            Channels.usdFutures.markPriceStream(btc.value, PriceSpeed.S1.wire) to "market/ws/btcusdt@markPrice@1s",
            Channels.usdFutures.individualSymbolTickerStreams(btc.value) to "market/ws/btcusdt@ticker",
            Channels.usdFutures.allMarketTickersStreams() to "market/ws/!ticker@arr",
            Channels.usdFutures.individualSymbolMiniTickerStream(btc.value) to "market/ws/btcusdt@miniTicker",
            Channels.usdFutures.allMarketMiniTickersStream() to "market/ws/!miniTicker@arr",
            Channels.usdFutures.liquidationOrderStreams(btc.value) to "market/ws/btcusdt@forceOrder",
            Channels.usdFutures.allMarketLiquidationOrderStreams() to "market/ws/!forceOrder@arr",
            Channels.usdFutures.contractInfoStream() to "market/ws/!contractInfo",
            Channels.usdFutures.individualSymbolBookTickerStreams(btc.value) to "public/ws/btcusdt@bookTicker",
            Channels.usdFutures.allBookTickersStream() to "public/ws/!bookTicker",
            Channels.usdFutures.diffBookDepthStreams(btc.value) to "public/ws/btcusdt@depth",
            Channels.usdFutures.diffBookDepthStreams(btc.value, DepthSpeed.MS_100.wire) to "public/ws/btcusdt@depth@100ms",
            Channels.usdFutures.diffBookDepthStreams(btc.value, DepthSpeed.MS_500.wire) to "public/ws/btcusdt@depth@500ms",
            Channels.usdFutures.partialBookDepthStreams(btc.value, 5) to "public/ws/btcusdt@depth5",
            Channels.usdFutures.partialBookDepthStreams(btc.value, 10, DepthSpeed.MS_100.wire) to "public/ws/btcusdt@depth10@100ms",
            Channels.usdFutures.partialBookDepthStreams(btc.value, 20, DepthSpeed.MS_500.wire) to "public/ws/btcusdt@depth20@500ms",
            Channels.usdFutures.markPriceStreamForAllMarket() to "market/ws/!markPrice@arr",
            Channels.usdFutures.markPriceStreamForAllMarket(PriceSpeed.S1.wire) to "market/ws/!markPrice@arr@1s",
            Channels.usdFutures.compositeIndexSymbolInformationStreams(btc.value) to "market/ws/btcusdt@compositeIndex",
            Channels.usdFutures.assetIndex() to "market/ws/!assetIndex@arr",
            Channels.usdFutures.tradingSessionStream() to "market/ws/tradingSession",
            Channels.usdFutures.rpiDiffBookDepthStreams(btc.value) to "public/ws/btcusdt@rpiDepth@500ms",
        )
        val coin = listOf(
            Channels.coinFutures.aggregateTradeStreams(btc.value) to "ws/btcusdt@aggTrade",
            Channels.coinFutures.klineCandlestickStreams(btc.value, Interval.M1.wire) to "ws/btcusdt@kline_1m",
            Channels.coinFutures.klineCandlestickStreams(btc.value, Interval.MONTH.wire) to "ws/btcusdt@kline_1M",
            Channels.coinFutures.continuousContractKlineCandlestickStreams(btc.value, "perpetual", Interval.H1.wire) to "ws/btcusdt_perpetual@continuousKline_1h",
            Channels.coinFutures.markPriceStream(btc.value) to "ws/btcusdt@markPrice",
            Channels.coinFutures.markPriceStream(btc.value, PriceSpeed.S1.wire) to "ws/btcusdt@markPrice@1s",
            Channels.coinFutures.individualSymbolTickerStreams(btc.value) to "ws/btcusdt@ticker",
            Channels.coinFutures.allMarketTickersStreams() to "ws/!ticker@arr",
            Channels.coinFutures.individualSymbolMiniTickerStream(btc.value) to "ws/btcusdt@miniTicker",
            Channels.coinFutures.allMarketMiniTickersStream() to "ws/!miniTicker@arr",
            Channels.coinFutures.marketLiquidationOrderStreams(btc.value) to "ws/btcusdt@forceOrder",
            Channels.coinFutures.allMarketLiquidationOrderStreams() to "ws/!forceOrder@arr",
            Channels.coinFutures.contractInfoStream() to "ws/!contractInfo",
            Channels.coinFutures.individualSymbolBookTickerStreams(btc.value) to "ws/btcusdt@bookTicker",
            Channels.coinFutures.allBookTickersStream() to "ws/!bookTicker",
            Channels.coinFutures.diffBookDepthStreams(btc.value) to "ws/btcusdt@depth",
            Channels.coinFutures.diffBookDepthStreams(btc.value, DepthSpeed.MS_100.wire) to "ws/btcusdt@depth@100ms",
            Channels.coinFutures.diffBookDepthStreams(btc.value, DepthSpeed.MS_500.wire) to "ws/btcusdt@depth@500ms",
            Channels.coinFutures.partialBookDepthStreams(btc.value, 5) to "ws/btcusdt@depth5",
            Channels.coinFutures.partialBookDepthStreams(btc.value, 10, DepthSpeed.MS_100.wire) to "ws/btcusdt@depth10@100ms",
            Channels.coinFutures.partialBookDepthStreams(btc.value, 20, DepthSpeed.MS_500.wire) to "ws/btcusdt@depth20@500ms",
            Channels.coinFutures.indexPriceStream("BTCUSD") to "ws/btcusd@indexPrice",
            Channels.coinFutures.indexPriceStream("BTCUSD", PriceSpeed.S1.wire) to "ws/btcusd@indexPrice@1s",
            Channels.coinFutures.indexKlineCandlestickStreams("BTCUSD", Interval.M5.wire) to "ws/btcusd@indexPriceKline_5m",
            Channels.coinFutures.markPriceKlineCandlestickStreams(inverse.value, Interval.M15.wire) to "ws/btcusd_perp@markPriceKline_15m",
        )
        val tape = Tape()
        BinanceClient(ApiConfig(), tape).use { client ->
            for ((topic, suffix) in usd + coin) {
                val host = if (topic.operation.product == BinanceProduct.USD_FUTURES) "fstream" else "dstream"
                client.singleTopic(topic).collect()
                assertEquals("wss://$host.binance.com/$suffix", tape.sockets.last())
                assertEquals(suffix.substringAfterLast('/'), topic.publicName)
            }
            client.usdFutures.streams.userData(ListenKey("private-token")).collect()
            assertEquals("wss://fstream.binance.com/private/ws/private-token", tape.sockets.last())
            client.coinFutures.streams.userData(ListenKey("private-token")).collect()
            assertEquals("wss://dstream.binance.com/ws/private-token", tape.sockets.last())
        }
        assertFailsWith<IllegalArgumentException> { Channels.usdFutures.partialBookDepthStreams(btc.value, 50) }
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
        val client = BinanceClient(demo(), tape)
        val f = client.singleTopic(client.usdFutures.channels.individualSymbolMiniTickerStream(btc.value))
        assertTrue(tape.sockets.isEmpty())
        f.first()
        f.first()
        assertEquals(2, released)
        assertEquals(List(2) { "wss://demo-fstream.binance.com/market/ws/btcusdt@miniTicker" }, tape.sockets)
        client.close()
        assertFailsWith<IllegalStateException> { f.first() }
    }

    @Test
    fun combinedStreamsRejectDuplicatesAndPartitionByConnection() = runTest {
        for (product in futuresProducts) {
            val tape = Tape()
            tape.messages = { url ->
                flow {
                    for (stream in url.substringAfter("streams=").split('/')) {
                        emit("""{"stream":"$stream","data":{"count":1}}""")
                    }
                    awaitCancellation()
                }
            }
            BinanceClient(demo(), tape).use { exchange ->
                val client = exchange.futures(product)
                val topics = client.select(
                    usd = {
                        listOf(
                            channels.individualSymbolBookTickerStreams(btc.value),
                            channels.individualSymbolTickerStreams(btc.value),
                            channels.markPriceStream(btc.value),
                        )
                    },
                    coin = {
                        listOf(
                            channels.individualSymbolBookTickerStreams(btc.value),
                            channels.individualSymbolTickerStreams(btc.value),
                            channels.markPriceStream(btc.value),
                        )
                    },
                )
                val result = exchange.stream(topics[0], topics[1], topics[2]).take(3).toList()
                assertEquals(
                    setOf("btcusdt@bookTicker", "btcusdt@ticker", "btcusdt@markPrice"),
                    result.map { it.topic.publicName }.toSet(),
                )
                assertEquals(3, result.size)
                assertEquals("""{"count":1}""", result.first().data.toString())
                val expected = if (product == BinanceProduct.USD_FUTURES) {
                    setOf(
                        "wss://demo-fstream.binance.com/public/stream?streams=btcusdt@bookTicker",
                        "wss://demo-fstream.binance.com/market/stream?streams=btcusdt@ticker/btcusdt@markPrice",
                    )
                } else {
                    setOf("wss://demo-dstream.binance.com/stream?streams=btcusdt@bookTicker/btcusdt@ticker/btcusdt@markPrice")
                }
                assertEquals(expected, tape.sockets.toSet())
                assertFailsWith<IllegalArgumentException> { marketStream(exchange, emptyList()) }
                assertFailsWith<IllegalArgumentException> { exchange.stream(topics[0], topics[0]) }
                tape.messages = { flowOf("""{"stream":"wrong","data":{}}""") }
                assertFailsWith<BinanceException.Protocol> { exchange.stream(topics[1]).first() }
            }
        }
    }

    @Test
    fun typedStreamsCheckTheSymbolAndConsumeWireFields() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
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
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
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
