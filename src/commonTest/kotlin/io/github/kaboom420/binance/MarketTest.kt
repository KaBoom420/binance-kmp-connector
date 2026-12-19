package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

class MarketTest {
    @Test
    fun mismatchedSymbolsCannotEnterSnapshotsOrReplayedPages() = runTest {
        val tape = Tape()
        BinanceClient(ApiConfig(), tape).use { exchange ->
            val client = exchange.usdFutures
            val api = client.market
            fun respond(body: String) {
                tape.reply = { Reply(200, body, emptyMap()) }
            }
            respond("""{"symbol":"ETHUSDT","lastUpdateId":10,"bids":[["9","1"]],"asks":[["10","2"]]}""")
            assertFailsWith<BinanceException.Protocol> { api.depth(btc) }
            respond("""[{"id":11,"symbol":"ETHUSDT","price":"42","qty":"3","time":22,"isBuyerMaker":false}]""")
            assertFailsWith<BinanceException.Protocol> { api.trades(btc) }
            respond("""[{"s":"ETHUSDT","a":42,"p":"3","q":"1.0","f":1,"l":3,"T":4,"m":true}]""")
            assertFailsWith<BinanceException.Protocol> { api.aggregateTrades(btc) }
            respond("""[{"symbol":"BTCUSDT","fundingRate":"0.001","fundingTime":7},
                {"symbol":"ETHUSDT","fundingRate":"0.001","fundingTime":8}]""")
            assertFailsWith<BinanceException.Protocol> { api.fundingRates(btc) }
            assertEquals(4, tape.requests.size)
        }
    }

    private inline fun <reified T> roundTrip(value: T): T = Json.decodeFromString<T>(Json.encodeToString(value))

    @Test
    fun persistedMarketRecordsRetainIdentifiersAndDecimalScale() {
        val contract = Contract(inverse, "BTCUSD", "PERPETUAL", "BTC", "USD", emptyList(), contractStatus = "TRADING")
        val info = ExchangeInfo(13L, listOf(contract))
        assertEquals(info, roundTrip(info))
        assertEquals("BTC", roundTrip(info).symbols.single().baseAsset)
        val mark = MarkPrice(btc, Decimal("3.1000"), Decimal("3.0"), 9L, 19L, "-0.010")
        assertEquals(mark, roundTrip(mark))
        val funding = FundingRate(btc, 13L, Decimal("-0.00001000"), "3.1000")
        assertEquals(funding, roundTrip(funding))
        val interest = OpenInterest(btc, Decimal("123456789.123456789"), 13L)
        assertEquals(interest, roundTrip(interest))
        val trade = AggregateTrade(
            9_007_199_254_740_998L, Decimal("2.00"), Decimal("4.00"), 10L, 11L, 13L, false,
            normalQuantity = Decimal("3.10"), eventTime = 14L,
        )
        val stored = roundTrip(trade)
        assertEquals(trade, stored)
        assertEquals(Side.BUY, stored.aggressor)
        assertEquals("3.10", stored.normalQuantity?.text)
        assertEquals(10L..11L, stored.firstTradeId..stored.lastTradeId)
    }

    @Test
    fun marketModelsPreservePrecisionAndIgnoreUnknownFields() = runTest {
        val tape = Tape()
        BinanceClient(ApiConfig(), tape).use { exchange ->
            val client = exchange.usdFutures
            val api = client.market
            fun respond(body: String) {
                tape.reply = { Reply(200, body, emptyMap()) }
            }
            respond("""{"serverTime":1700000000123,"future":true}""")
            assertEquals(1_700_000_000_123L, api.serverTime().data)
            respond("""{"serverTime":3,"symbols":[{"symbol":"BTCUSDT","pair":"BTCUSDT","contractType":"PERPETUAL","baseAsset":"BTC","quoteAsset":"USDT","filters":[{"filterType":"PRICE_FILTER"}],"status":"TRADING"}]}""")
            val listed = api.exchangeInfo().data.symbols.single()
            assertEquals(btc, listed.symbol)
            assertEquals("TRADING", listed.status)
            assertEquals(1, listed.filters.size)

            respond("""{"symbol":"BTCUSDT","price":"10111.00000000000001","time":4}""")
            assertEquals("10111.00000000000001", api.price(btc).data.price.text)
            assertEquals("https://fapi.binance.com/fapi/v2/ticker/price?symbol=BTCUSDT", tape.requests.last().url)

            respond("""{"symbol":"BTCUSDT","bidPrice":"201.10","bidQty":"1","askPrice":"201.20","askQty":"2","time":4,"lastUpdateId":9007199254740993}""")
            val top = api.bookTicker(btc).data
            assertEquals(9_007_199_254_740_993L, top.lastUpdateId)
            assertEquals("201.10", top.bidPrice.text)

            respond("""{"symbol":"BTCUSDT","markPrice":"201","indexPrice":"200","time":9,"lastFundingRate":"-0.01"}""")
            assertEquals("-0.01", api.markPrice(btc).data.lastFundingRate)
            respond("""{"symbol":"BTCUSDT","openInterest":"20.000","time":7}""")
            assertEquals(Decimal("20.000"), api.openInterest(btc).data.openInterest)
            respond("""[{"symbol":"BTCUSDT","fundingRate":"-0.00081600","fundingTime":7}]""")
            assertEquals("-0.00081600", api.fundingRates(btc, 2, 1, 8).data.single().fundingRate.text)

            respond("""{"lastUpdateId":9,"bids":[["1.23","77"]],"asks":[["1.24","81"]],"E":10,"T":9}""")
            val depth = api.depth(btc).data
            assertEquals(9L, depth.lastUpdateId)
            assertEquals(10L, depth.eventTime)
            assertEquals("1.23", depth.bids.single().price.text)
            assertEquals("81", depth.asks.single().quantity.text)
            respond("""[{"id":11,"price":"42","qty":"3","time":22,"isBuyerMaker":false}]""")
            assertEquals(Trade(11, Decimal("42"), Decimal("3"), 22, false), api.trades(btc).data.single())
            respond("""[{"a":42,"p":"3","q":"1.0","f":1,"l":3,"T":4,"m":true}]""")
            assertTrue(api.aggregateTrades(btc, 1, 42).data.single().isBuyerMaker)
            assertTrue(tape.requests.last().url.endsWith("fromId=42&limit=1"))
            respond("""[[100,"3","5","1","2.20","8",199,"14",12,"4","6","0"]]""")
            val c = api.candles(btc, Interval.MONTH, 2, 0, 200).data.single()
            assertEquals(100L, c.openTime)
            assertEquals(199L, c.closeTime)
            assertEquals("2.20", c.close.text)
            assertEquals(12L, c.trades)
            assertEquals("6", c.takerBuyTurnover.text)
            assertTrue(tape.requests.last().url.endsWith("interval=1M&startTime=0&endTime=200&limit=2"))
        }
        assertEquals(1, tape.closed)
    }

    @Test
    fun inverseTickersCanArriveAsSingleItemArrays() = runTest {
        val tape = Tape()
        BinanceClient(ApiConfig(), tape).use { exchange ->
            val client = exchange.coinFutures
            tape.reply = { Reply(200, """[{"symbol":"BTCUSD_PERP","price":"47.990","time":1}]""", emptyMap()) }
            assertEquals(Price(inverse, Decimal("47.990"), 1), client.market.price(inverse).data)
            assertEquals("https://dapi.binance.com/dapi/v1/ticker/price?symbol=BTCUSD_PERP", tape.requests.single().url)
            assertFailsWith<BinanceException.Protocol> { client.market.price(btc) }
            tape.reply = { Reply(200, "[]", emptyMap()) }
            assertFailsWith<BinanceException.Protocol> { client.market.price(inverse) }
        }
    }

    @Test
    fun invalidParametersDoNotGenerateNetworkTraffic() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val api = client.market
            for (s in listOf("", " BTC", "A/B", "X?y", "@bad", "..", "X\n", "A&b", "X#Y")) {
                assertFailsWith<IllegalArgumentException> { Symbol(s) }
            }
            for (d in listOf("NaN", "1.1.1", "1.e-3", "Infinity", "", " 2", "1,23")) {
                assertFailsWith<IllegalArgumentException> { Decimal(d) }
            }
            assertEquals("0E-8", Decimal("0E-8").toString())
            assertFailsWith<IllegalArgumentException> { api.depth(btc, 2) }
            assertFailsWith<IllegalArgumentException> { api.trades(btc, 1001) }
            assertFailsWith<IllegalArgumentException> { api.aggregateTrades(btc, fromId = -1) }
            assertFailsWith<IllegalArgumentException> { api.candles(btc, Interval.M1, 1501) }
            assertFailsWith<IllegalArgumentException> { api.candles(btc, Interval.M1, startTime = 3, endTime = 1) }
            assertFailsWith<IllegalArgumentException> { api.fundingRates(btc, startTime = -1) }
            assertFailsWith<IllegalArgumentException> { api.fundingRates(btc, endTime = -1) }
            assertTrue(tape.requests.isEmpty())
        }
    }

    @Test
    fun rejectMalformedCandleAndDepthOrMismatchedTypes() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            tape.reply = { Reply(200, "[[1]]", emptyMap()) }
            assertFailsWith<BinanceException.Protocol> { client.market.candles(btc, Interval.M1) }
            tape.reply = { Reply(200, """{"lastUpdateId":9,"bids":[["1"]],"asks":[]}""", emptyMap()) }
            assertFailsWith<BinanceException.Protocol> { client.market.depth(btc) }
            tape.reply = { Reply(200, """{"symbol":"BTCUSDT","price":"NaN","time":4}""", emptyMap()) }
            assertFailsWith<BinanceException.Protocol> { client.market.price(btc) }
            assertFailsWith<BinanceException.Protocol> { client.market.ping() }
        }
    }
}
