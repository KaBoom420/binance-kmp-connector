package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class ExamplesTest {
    @Test
    fun marketExamplesUseOnlyPublicReads() = runTest {
        val tape = Tape()
        tape.reply = { request ->
            val json = when (request.url.substringBefore('?').substringAfterLast('/')) {
                "bookTicker" -> """{"symbol":"BTCUSDT","bidPrice":"9","bidQty":"1","askPrice":"10","askQty":"2","time":7,"lastUpdateId":5}"""
                "openInterestHist" -> """[{"symbol":"BTCUSDT","sumOpenInterest":"100.000"}]"""
                "klines" -> """[[0,"10","11","10","11","3",9,"33",1,"3","33","0"]]"""
                "time" -> """{"serverTime":10}"""
                "depth" -> """{"lastUpdateId":5,"bids":[["9","1"],["8","1"],["7","1"],["6","1"],["5","1"]],"asks":[["10","1"],["11","1"],["12","1"],["13","1"],["14","1"]]}"""
                else -> error("Unexpected call")
            }
            Reply(200, json, mapOf("X-MBX-USED-WEIGHT-1M" to "4"))
        }
        tape.messages = { url ->
            flow {
                when {
                    "?streams=" in url -> repeat(3) { emit("""{"stream":"${url.substringAfter("streams=")}","data":{"n":$it}}""") }
                    "@depth" in url -> emit("""{"s":"BTCUSDT","E":9,"T":8,"U":4,"u":6,"pu":3,"b":[],"a":[]}""")
                    "@aggTrade" in url -> for (id in 1..3) {
                        emit("""{"s":"BTCUSDT","a":$id,"p":"10","q":"3","f":1,"l":4,"T":19,"m":true}""")
                    }
                    else -> error("Unexpected channel")
                }
                awaitCancellation()
            }
        }
        BinanceFutures(BinanceConfig(), tape).use { client ->
            readQuote(client)
            readRawStatistics(client)
            closedCandles(client)
            readChannels(client)
            resumeTrades(client, 0)
            readBook(client)
            assertTrue(tape.requests.all { it.key == null && it.verb == Verb.GET })
            assertEquals(5, tape.requests.size)
            assertEquals(4, tape.sockets.size)
        }
    }

    @Test
    fun demoExamplesUseOneRequestPerBatch() = runTest {
        val tape = Tape()
        val accepted = """{"symbol":"BTCUSDT","orderId":42,"clientOrderId":"idea-42-a","status":"NEW"}"""
        tape.reply = { request ->
            Reply(200, when (request.verb) {
                Verb.POST -> """[$accepted,{"code":-2010}]"""
                Verb.PUT -> "[$accepted]"
                Verb.DELETE -> "[$accepted,{}]"
                else -> error("Unexpected operation")
            }, emptyMap())
        }
        val update = """{"e":"ORDER_TRADE_UPDATE","E":7,"T":6,"o":{"s":"BTCUSDT","i":42,"c":"idea-42-a","S":"BUY","x":"NEW","X":"NEW","l":"0","z":"0","L":"0"}}"""
        tape.messages = { flowOf(update, update.replace("NEW", "CANCELED")) }
        BinanceFutures(demo(), tape).use { client ->
            submitDemoBatch(client)
            amendDemoBatch(client, 42)
            cancelDemoBatch(client)
            readOrderUpdates(client, ListenKey("local-example"))
            assertTrue(tape.requests.all { it.url.startsWith("https://demo-fapi.binance.com/") })
            assertEquals(listOf(Verb.POST, Verb.PUT, Verb.DELETE), tape.requests.map { it.verb })
        }

        // Even a client with explicit trading access must fail these Demo examples locally.
        val untouched = Tape()
        val policy = ProductionAccess.allow(ProductionPermission.TRADING)
        val live = BinanceConfig(credentials = demo().credentials).withProductionAccess(policy)
        BinanceFutures(live, untouched).use { client ->
            assertTrue(client.liveTradingEnabled)
            assertFailsWith<IllegalStateException> { submitDemoBatch(client) }
            assertFailsWith<IllegalStateException> { amendDemoBatch(client, 42) }
            assertFailsWith<IllegalStateException> { cancelDemoBatch(client) }
            assertTrue(untouched.requests.isEmpty())
        }
    }
}
