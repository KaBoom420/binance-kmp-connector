package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private fun combined(wire: String): String = """{"stream":"$wire","data":{"n":1}}"""

internal class TopicTest {
    @Test
    fun everyStreamHasAWorkingSubscriptionAndEventDispatchPath() = runTest {
        val records = BinanceCatalog.operations.filter { it.surface == ApiSurface.STREAM }
        assertEquals(100, records.size)
        val tape = SocketTape()
        val client = BinanceClient(localConfig(), tape)
        for (op in records) {
            val channel = topic(op, op.testValues())
            val wire = channel.wire
            assertFalse('{' in wire || '}' in wire || '/' in wire || '?' in wire || '&' in wire)
            if (op.security == ApiSecurity.PUBLIC) assertEquals(wire, channel.publicName)
            else assertNull(channel.publicName)
            assertFalse("test-only" in channel.toString())
            tape.setup = { url ->
                when (op.product) {
                    BinanceProduct.ALPHA -> {
                        assertEquals("wss://nbstream.binance.com/w3w/wsa/stream", url)
                        onSend = { text ->
                            val request = json.parseToJsonElement(text).jsonObject
                            assertEquals(JsonPrimitive("SUBSCRIBE"), request["method"])
                            assertEquals(JsonArray(listOf(JsonPrimitive(wire))), request["params"])
                            enqueue("""{"id":1,"result":null}""")
                            enqueue(combined(wire))
                        }
                    }
                    BinanceProduct.PREDICTION -> {
                        assertTrue(url.startsWith("wss://api.binance.com/sapi/wss?"))
                        assertTrue("&topic=$wire&signature=" in url)
                        enqueue("""{"type":"COMMAND","data":"SUCCESS"}""")
                        enqueue("""{"type":"DATA","topic":"$wire","data":"{\"n\":1}"}""")
                    }
                    else -> {
                        assertTrue(url.endsWith("/stream?streams=" + wire.replace("+", "%2B")), "$op")
                        enqueue(combined(wire))
                    }
                }
            }
            val event = client.stream(channel).first()
            assertSame(channel, event.topic)
            assertEquals(JsonPrimitive(1), event.data.jsonObject["n"])
            assertFalse("test-only" in event.toString())
            assertTrue(tape.connections.last().closed, "$op")
            assertEquals(op.security == ApiSecurity.SAPI_STREAM, tape.headers.last() != null, "$op")
        }
        assertEquals(100, tape.connections.size)
    }

    @Test
    fun factoriesControlWireNamesAndProtectPrivateStreams() {
        assertEquals("btcusdt@aggTrade", Channels.spot.aggTrade("BTCUSDT").publicName)
        assertEquals("示例usdt@aggTrade", Channels.spot.aggTrade("示例USDT").publicName)
        assertEquals("ethusdt@depth5", Channels.spot.partialBookDepth("ETHUSDT", 5).publicName)
        assertEquals("ethusdt@depth5@100ms", Channels.spot.partialBookDepth("ETHUSDT", 5, "100ms").publicName)
        assertEquals("btcusdt@kline_1M@+08:00", Channels.spot.klineOffset("BTCUSDT", "1M").publicName)
        assertEquals("AAPL@quote", Channels.stocks.quoteStream("aapl").publicName)
        assertEquals("alpha_1usdt@aggTrade", Channels.alpha.aggregateTradeStream("ALPHA_1USDT").publicName)
        assertEquals("btcusdc@aggTrade", Channels.usdFutures.aggregateTradeStreams("BTCUSDC").publicName)
        assertEquals("btcusd_perp@aggTrade", Channels.coinFutures.aggregateTradeStreams("BTCUSD_PERP").publicName)
        val token = ListenKey("test-only-token")
        val key = Channels.stocks.orderReportStream(token)
        assertNull(key.publicName)
        assertNull(Channels.stockOptions.orderReportV2Stream(token).publicName)
        assertFalse(token.value in key.toString())
        assertNull(Channels.prediction.predictionOrderBookByMarketId("1234").publicName)
        for (symbol in listOf("", ".", "..", "BTC@trade", "BTC/ETH", "abc&x=3", "x%2Fy", "x\n", "a".repeat(129))) {
            assertFailsWith<IllegalArgumentException> { Channels.spot.aggTrade(symbol) }
        }
        assertFailsWith<IllegalArgumentException> { Channels.spot.partialBookDepth("ETHUSDT", 9) }
        assertFailsWith<IllegalArgumentException> { Channels.spot.diffBookDepth("ETHUSDT", "1ms") }
        assertFailsWith<IllegalArgumentException> { Channels.prediction.predictionOrderBookByMarketId("zzz") }
    }

    @Test
    fun combinedSocketsAreRoutedGroupedAndClosedOnCancellation() = runTest {
        val tape = SocketTape()
        val client = BinanceClient(localConfig(), tape)
        tape.setup = { url ->
            url.substringAfter("streams=").split('/').forEach { enqueue(combined(it.replace("%2B", "+"))) }
        }
        val a = Channels.spot.aggTrade("BTCUSDT")
        val b = Channels.spot.klineOffset("BTCUSDT", "1m")
        val c = Channels.usdFutures.aggregateTradeStreams("BTCUSDT")
        val d = Channels.usdFutures.individualSymbolBookTickerStreams("BTCUSDT")
        val e = Channels.coinFutures.aggregateTradeStreams("BTCUSD_PERP")
        val f = Channels.options.tradeStreams("BTC-261225-100000-C")
        assertFailsWith<IllegalArgumentException> { client.stream(a, Channels.spot.aggTrade("btcusdt")) }
        val events = client.stream(a, b, c, d, e, f).take(6).toList()
        assertEquals(setOf(a, b, c, d, e, f), events.map { it.topic }.toSet())
        assertEquals(4, tape.urls.size)
        assertTrue("wss://stream.binance.com:9443/stream?streams=btcusdt@aggTrade/btcusdt@kline_1m@%2B08:00" in tape.urls)
        assertTrue("wss://fstream.binance.com/market/stream?streams=btcusdt@aggTrade" in tape.urls)
        assertTrue("wss://fstream.binance.com/public/stream?streams=btcusdt@bookTicker/btc-261225-100000-c@optionTrade" in tape.urls)
        assertTrue("wss://dstream.binance.com/stream?streams=btcusd_perp@aggTrade" in tape.urls)
        assertTrue(tape.headers.all { it == null })
        assertTrue(tape.connections.all { it.closed })
    }

    @Test
    fun oneHundredAndOneTopicsOpenTwoConnectionsAndNoGlobalStreams() = runTest {
        val tape = SocketTape()
        tape.setup = { url -> url.substringAfter("streams=").split('/').forEach { enqueue(combined(it)) } }
        val client = BinanceClient(ApiConfig(), tape)
        val symbols = (1..101).map { Channels.spot.aggTrade("ASSET${it}USDT") }
        val events = client.stream(symbols.first(), *symbols.drop(1).toTypedArray()).take(101).toList()
        assertEquals(symbols.toSet(), events.map { it.topic }.toSet())
        assertEquals(listOf(1, 100), tape.urls.map { it.substringAfter("streams=").split('/').size }.sorted())
        assertTrue(tape.connections.all { it.closed })
    }

    @Test
    fun privateStreamsUseTheirOwnConnectionAndSapiSignsTheHandshake() = runTest {
        val tape = SocketTape()
        val client = BinanceClient(localConfig(), tape)
        val first = Channels.prediction.predictionOrderBookByMarketId("1234")
        val second = Channels.prediction.rewardClaimSucceeded()
        val result = async(start = CoroutineStart.UNDISPATCHED) { client.stream(first, second).first() }
        val socket = tape.connections.single()
        val url = tape.urls.single()
        assertEquals("test-only-api-key", tape.headers.single())
        assertFalse("test-only" in url)
        val query = url.substringAfter('?').substringBefore("&signature=")
        assertTrue(Regex("random=[0-9a-f]{32}").matches(query.substringBefore('&')))
        assertEquals("recvWindow=5000&timestamp=1700000000123&topic=web3_prediction_orderbook_1234|" +
            "web3_prediction_pm_claim_success", query.substringAfter('&'))
        assertEquals(sign("test-only-signing-material", query), url.substringAfter("&signature="))
        delay(61_000)
        assertEquals(2, socket.pings)
        socket.enqueue("""{"type":"DATA","topic":"${second.wire}","data":{"status":"ok"}}""")
        val event = result.await()
        assertSame(second, event.topic)
        assertEquals("ok", event.data.jsonObject.getValue("status").jsonPrimitive.content)
        assertTrue(socket.closed)
        val noKey = BinanceClient(ApiConfig(), tape)
        assertFailsWith<IllegalArgumentException> { noKey.stream(first) }
        assertEquals(1, tape.urls.size)
    }

    @Test
    fun unknownMessagesAreRejectedAndNeverPrinted() = runTest {
        val tape = SocketTape()
        val client = BinanceClient(localConfig(), tape)
        for ((topic, invalid) in listOf(
            Channels.alpha.allTickerStream() to """{"id":2,"result":null}""",
            Channels.alpha.allTickerStream() to """{"id":1,"code":9,"msg":"test-only-error"}""",
            Channels.spot.aggTrade("BTCUSDT") to """{"stream":"test-only-other","data":{}}""",
            Channels.spot.trade("ETHUSDT") to """{"stream":"ethusdt@trade","data":null}""",
            Channels.prediction.rewardClaimFailed() to """{"type":"COMMAND","data":"test-only-error"}""",
            Channels.prediction.rewardClaimFailed() to """{"type":"DATA","topic":"test-only","data":{}}""",
            Channels.prediction.rewardClaimFailed() to """{"code":-1111,"msg":"test-only-error"}""",
        )) {
            tape.setup = { enqueue(invalid) }
            val failure = assertFailsWith<BinanceException.Protocol> { client.stream(topic).first() }
            assertFalse("test-only" in failure.toString())
            assertTrue(tape.connections.last().closed)
        }
        tape.setup = { incoming.close() }
        assertFailsWith<BinanceException.Transport> { client.stream(Channels.spot.trade("BTCUSDT")).collect() }
    }

    @Test
    fun demoAndClosedClientsNeverLeakSubscriptionsToOtherHosts() = runTest {
        val tape = SocketTape()
        tape.setup = { url -> enqueue(combined(url.substringAfter("streams="))) }
        val client = BinanceClient(ApiConfig(environment = Environment.DEMO), tape)
        val spot = Channels.spot.aggTrade("BTCUSDT")
        val channel = client.stream(spot)
        assertTrue(tape.connections.isEmpty())
        assertNotNull(channel.first())
        assertTrue(tape.urls.single().startsWith("wss://demo-stream.binance.com:9443/"))
        assertFailsWith<IllegalArgumentException> { client.stream(spot, Channels.stocks.calendarStream()) }
        client.close()
        client.close()
        assertFailsWith<IllegalStateException> { channel.first() }
        assertEquals(1, tape.connections.size)
    }
}
