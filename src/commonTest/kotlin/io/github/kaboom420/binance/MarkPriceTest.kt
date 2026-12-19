package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

class MarkPriceTest {
    private val payload = """{"s":"BTCUSD_PERP","E":100,"p":"5.01","i":"5.02","r":"0.0010","T":120}"""

    @Test
    fun supportsFundingAndMissingOptionalFields() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.coinFutures
            tape.messages = { flowOf(payload) }
            val update = client.streams.markPrice(inverse).first()
            assertEquals(Decimal("5.01"), update.markPrice)
            assertEquals(Decimal("0.0010"), update.fundingRate)
            assertEquals(120L, update.nextFundingTime)
            assertEquals(100L, update.eventTime)
            assertFailsWith<BinanceException.Protocol> { client.streams.markPrice(btc).first() }
            tape.messages = { flowOf("""{"s":"BTCUSD_PERP","E":101,"p":"2","i":"3","r":""}""") }
            val dated = client.streams.markPrice(inverse).first()
            assertNull(dated.fundingRate)
            assertNull(dated.nextFundingTime)
        }
    }

    @Test
    fun pairIncludesOnlyTradingSymbolsAndRefreshesEachCollection() = runTest {
        val tape = Tape()
        var quarter = "BTCUSD_261225"
        fun contract(name: String, status: String, pair: String = "BTCUSD"): String =
            """{"symbol":"$name","pair":"$pair","contractType":"PERPETUAL","baseAsset":"BTC","quoteAsset":"USD","filters":[],"contractStatus":"$status"}"""
        tape.reply = {
            val contracts = listOf(
                contract("BTCUSD_PERP", "TRADING"), contract(quarter, "TRADING"),
                contract("BTCUSD_190628", "EXPIRED"), contract("NOT_BTC", "TRADING", "XYZ"),
            )
            Reply(200, """{"serverTime":1,"symbols":$contracts}""", emptyMap())
        }
        tape.messages = {
            flow {
                emit("""{"stream":"btcusd_perp@markPrice@1s","data":$payload}""")
                awaitCancellation()
            }
        }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.coinFutures
            val marks = client.pairMarkPrices(Symbol("BTCUSD"), PriceSpeed.S1)
            assertTrue(tape.requests.isEmpty())
            assertEquals(inverse, marks.first().symbol)
            assertTrue(tape.sockets.single().endsWith("streams=btcusd_perp@markPrice@1s/btcusd_261225@markPrice@1s"))
            quarter = "BTCUSD_270326"
            assertEquals("5.02", marks.first().indexPrice.text)
            assertEquals(2, tape.requests.size)
            assertTrue(tape.sockets.last().endsWith("/btcusd_270326@markPrice@1s"))
            assertFailsWith<IllegalArgumentException> { client.pairMarkPrices(Symbol("ABSENT")).first() }
            assertEquals(2, tape.sockets.size)

            val dated = payload.replace("BTCUSD_PERP", quarter)
            tape.messages = {
                flow {
                    emit("""{"stream":"btcusd_perp@markPrice@1s","data":$payload}""")
                    emit("""{"stream":"btcusd_270326@markPrice@1s","data":$dated}""")
                    awaitCancellation()
                }
            }
            assertEquals(listOf(inverse, Symbol(quarter)), marks.take(2).toList().map { it.symbol })
            tape.messages = {
                flow {
                    emit("""{"stream":"btcusd_perp@markPrice@1s","data":$dated}""")
                    awaitCancellation()
                }
            }
            assertFailsWith<BinanceException.Protocol> { marks.first() }
        }
    }
}
