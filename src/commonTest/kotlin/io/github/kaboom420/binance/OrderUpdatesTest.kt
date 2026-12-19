package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

class OrderUpdatesTest {
    private val key = ListenKey("only-a-test")
    private fun update(execution: String, status: String, last: String, total: String, extra: String) =
        """{"e":"ORDER_TRADE_UPDATE","E":7,"T":6,"o":{"s":"BTCUSDT","i":42,"c":"entry-xyz","S":"SELL","x":"$execution","X":"$status","l":"$last","z":"$total","L":"12.60",$extra}}"""

    @Test
    fun acknowledgeThenPartiallyFillAndFinish() = runTest {
        val tape = Tape()
        tape.reply = { Reply(200, """[{"symbol":"BTCUSDT","orderId":42,"clientOrderId":"entry-xyz","status":"NEW"}]""", emptyMap()) }
        tape.messages = {
            flowOf(
                """{"e":"ACCOUNT_UPDATE"}""",
                update("NEW", "NEW", "0", "0", """"N":null,"n":"0","t":0"""),
                update("TRADE", "PARTIALLY_FILLED", "1", "1", """"t":81,"N":"USDT","n":"0.02","rp":"-0.1""""),
                update("TRADE", "FILLED", "2", "3", """"t":82,"N":"USDT","n":"0.04","rp":"0.08""""),
            )
        }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val request = BatchOrder.Market(btc, Side.SELL, "entry-xyz", Decimal("3"))
            val ack = assertIs<BatchItem.Acknowledged>(client.batches.place(listOf(request)).data.items.single())
            val items = client.streams.orderUpdates(key).toList()
            assertEquals(3, items.size)
            assertTrue(items.all { it.matches(ack) })
            assertFalse(items.first().matches(ack.copy(symbol = inverse)))
            assertFalse(items.first().matches(ack.copy(orderId = 43)))
            assertFalse(items.first().matches(ack.copy(clientOrderId = "other")))
            assertNull(items.first().commissionAsset)
            assertNull(items.first().tradeId)
            assertEquals(81L, items[1].tradeId)
            assertEquals("PARTIALLY_FILLED", items[1].status)
            assertEquals(Decimal("-0.1"), items[1].realizedProfit)
            assertEquals("FILLED", items.last().status)
            assertEquals(Decimal("2"), items.last().lastQuantity)
            assertEquals(Decimal("3"), items.last().filledQuantity)
            assertEquals(Decimal("0.04"), items.last().commission)
            assertFalse("entry-xyz" in items.last().toString())
            assertFalse("entry-xyz" in ack.toString())
        }
    }

    @Test
    fun amendmentsAndListenKeyExpiryAreVisible() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.coinFutures
            val feed = client.streams.orderUpdates(key)
            tape.messages = { flowOf(update("AMENDMENT", "NEW", "0", "0", """"M":"44444"""")) }
            assertEquals(44_444L, feed.first().modifyId)
            tape.messages = { flowOf("""{"e":"listenKeyExpired","listenKey":"only-a-test"}""") }
            val error = assertFailsWith<BinanceException.ListenKeyExpired> { feed.first() }
            assertFalse(key.value in error.toString())
            tape.messages = { flowOf("""{"e":"ORDER_TRADE_UPDATE","o":{"i":7}}""") }
            assertFailsWith<BinanceException.Protocol> { feed.first() }
            assertTrue(tape.requests.isEmpty())
        }
    }
}
