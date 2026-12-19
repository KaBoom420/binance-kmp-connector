package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest

class AccountTest {
    @Test
    fun queriesAndDemoOrdersStayOnTheSelectedHost() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val api = exchange.usdFutures
            val account = api.account
            account.information()
            account.balances()
            account.positions()
            account.positions(btc)
            account.openOrders()
            account.openOrders(btc)
            account.order(btc, 123)
            account.demoLimitOrder(btc, Side.BUY, Decimal("0.001"), Decimal("41000.00"), "sandbox:1")
            account.cancelDemoOrder(btc, 123)
            val urls = tape.requests.map {
                (it.url + (it.body?.let { body -> "?$body" } ?: "")).substringBefore("recvWindow=").trimEnd('?', '&')
            }
            assertEquals("application/x-www-form-urlencoded", tape.requests[7].headers["Content-Type"])
            assertEquals(
                listOf(
                    "v3/account", "v3/balance", "v3/positionRisk", "v3/positionRisk?symbol=BTCUSDT",
                    "v1/openOrders", "v1/openOrders?symbol=BTCUSDT", "v1/order?symbol=BTCUSDT&orderId=123",
                    "v1/order?symbol=BTCUSDT&side=BUY&type=LIMIT&timeInForce=GTC&quantity=0.001&price=41000.00&newClientOrderId=sandbox%3A1",
                    "v1/order?symbol=BTCUSDT&orderId=123",
                ).map { "https://demo-fapi.binance.com/fapi/$it" },
                urls,
            )
            assertEquals(Verb.POST, tape.requests[7].verb)
            assertEquals(Verb.DELETE, tape.requests[8].verb)
            for (bad in listOf("0.00", "-12", "1e10")) {
                assertFailsWith<IllegalArgumentException> {
                    account.demoLimitOrder(btc, Side.SELL, Decimal(bad), Decimal("1"), "id")
                }
            }
            assertFailsWith<IllegalArgumentException> { account.order(btc, 0) }
            assertFailsWith<IllegalArgumentException> {
                account.demoLimitOrder(btc, Side.SELL, Decimal("1"), Decimal("1"), "x&y")
            }
            assertEquals(9, tape.requests.size)
        }
    }

    @Test
    fun listenKeyOperationsUseOnlyTheApiKey() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val api = exchange.coinFutures
            tape.reply = { Reply(200, """{"listenKey":"example-listen-key"}""", emptyMap()) }
            val key = api.account.startUserStream()
            assertEquals("example-listen-key", key.data.value)
            assertFalse("example-listen-key" in key.toString())
            assertFalse("example-listen-key" in key.data.toString())
            api.account.keepUserStream()
            api.account.closeUserStream()
            assertEquals(listOf(Verb.POST, Verb.PUT, Verb.DELETE), tape.requests.map { it.verb })
            assertTrue(tape.requests.all { it.key != null && it.url == "https://demo-dapi.binance.com/dapi/v1/listenKey" })
            tape.reply = { Reply(200, """{"listenKey":null}""", emptyMap()) }
            assertFailsWith<BinanceException.Protocol> { api.account.startUserStream() }
            assertFailsWith<IllegalArgumentException> { ListenKey("x?leak") }
        }
    }

    @Test
    fun concurrentQueriesHaveIndependentParameters() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val api = exchange.usdFutures
            (1L..16L).map { id -> async { api.account.order(btc, id) } }.awaitAll()
            val ids = tape.requests.map { it.url.substringAfter("orderId=").substringBefore('&').toLong() }
            assertEquals((1L..16L).toList(), ids.sorted())
        }
    }

    @Test
    fun inverseRiskUsesPairAndLinearRiskUsesSymbol() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { client ->
            client.coinFutures.account.positions(Symbol("BTCUSD"))
            client.usdFutures.account.positions(btc)
            assertTrue("/dapi/v1/positionRisk?pair=BTCUSD&" in tape.requests[0].url)
            assertTrue("/fapi/v3/positionRisk?symbol=BTCUSDT&" in tape.requests[1].url)
        }
    }
}
