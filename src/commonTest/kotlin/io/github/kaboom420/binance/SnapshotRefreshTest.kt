package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

class SnapshotRefreshTest {
    private fun diff(id: Int, changes: String = "") =
        """{"s":"BTCUSDT","E":9,"T":8,"U":$id,"u":$id,"pu":${id - 1},"b":[$changes],"a":[]}"""

    private fun depth(id: Int, bid: Int): Reply = Reply(
        200, """{"lastUpdateId":$id,"bids":[["$bid","1"]],"asks":[["10","2"]]}""", emptyMap(),
    )

    private val first = diff(100)
    private val removed = diff(101, """["9","0"]""")

    @Test
    fun replacementBridgesBufferedUpdatesWithoutChangingSocket() = runTest {
        val tape = Tape()
        val notifications = mutableListOf<Long>()
        tape.messages = {
            flowOf(first, removed, diff(102, """["8","88"]"""), diff(103, """["8","2"]"""), diff(104))
        }
        tape.reply = { if (tape.requests.size == 1) depth(100, 9) else depth(103, 8) }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val views = client.watchOrderBook(
                btc, 1, 5,
                onSnapshotRefresh = {
                    assertEquals(BookIssue.INSUFFICIENT_DEPTH, it.reason)
                    assertEquals(1, tape.requests.size)
                    notifications += it.updateId
                },
                onReconnect = { error("Range exhaustion should keep the socket") },
            ).take(3).toList()
            assertEquals(listOf(101L), notifications)
            assertEquals(listOf(100L, 103L, 104L), views.map { it.lastUpdateId })
            assertEquals(listOf("9", "8", "8"), views.map { it.bids.single().price.text })
            assertEquals(listOf("1", "2", "2"), views.map { it.bids.single().quantity.text })
            assertEquals(2, tape.requests.size)
            assertEquals(1, tape.sockets.size)
        }
    }

    @Test
    fun staleReplacementFallsBackToANewSocketWithoutEmittingAnInvalidView() = runTest {
        val tape = Tape()
        val issues = mutableListOf<BookIssue>()
        tape.messages = { if (tape.sockets.size == 1) flowOf(first, removed) else flowOf(diff(200)) }
        tape.reply = {
            when (tape.requests.size) {
                1 -> depth(100, 9)
                2 -> depth(99, 8)
                else -> depth(200, 7)
            }
        }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val views = client.watchOrderBook(btc, 1, 5) {
                issues += assertIs<BinanceException.BookOutOfSync>(it.cause).reason
            }.take(2).toList()
            assertEquals(listOf(BookIssue.NO_BRIDGE), issues)
            assertEquals(listOf(100L, 200L), views.map { it.lastUpdateId })
            assertEquals(3, tape.requests.size)
            assertEquals(2, tape.sockets.size)
        }
    }

    @Test
    fun secondExhaustionUsesBackoffInsteadOfLoopingOnRest() = runTest {
        val tape = Tape()
        var refreshes = 0
        tape.messages = {
            if (tape.sockets.size == 1) flowOf(first, removed, diff(102, """["8","0"]""")) else flowOf(diff(200))
        }
        tape.reply = {
            when (tape.requests.size) {
                1 -> depth(100, 9)
                2 -> depth(101, 8)
                else -> depth(200, 7)
            }
        }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val views = client.watchOrderBook(
                btc, 1, 5, reconnect = ReconnectPolicy(1), onSnapshotRefresh = { refreshes++ },
            ).take(3).toList()
            assertEquals(listOf(100L, 101L, 200L), views.map { it.lastUpdateId })
            assertEquals(1, refreshes)
            assertEquals(3, tape.requests.size)
            assertEquals(2, tape.sockets.size)
        }
    }

    @Test
    fun rawAndZeroBudgetFlowsRemainFailFast() = runTest {
        val tape = Tape()
        tape.messages = { flowOf(first, removed) }
        tape.reply = { depth(100, 9) }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val raw = client.orderBookFlow(btc, 1, 5)
            val single = client.watchOrderBook(btc, 1, 5, reconnect = ReconnectPolicy(0))
            for (feed in listOf(raw, single)) {
                val error = assertFailsWith<BinanceException.BookOutOfSync> { feed.collect() }
                assertEquals(BookIssue.INSUFFICIENT_DEPTH, error.reason)
            }
            assertEquals(2, tape.requests.size)
            assertEquals(2, tape.sockets.size)
        }
    }

    @Test
    fun cancellingRefreshCancelsTheProducerBeforeAnyExtraRequest() = runTest {
        val tape = Tape()
        var stopped = false
        tape.messages = {
            flow {
                try {
                    emit(first)
                    emit(removed)
                    awaitCancellation()
                } finally {
                    stopped = true
                }
            }
        }
        tape.reply = { depth(100, 9) }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val feed = client.watchOrderBook(
                btc, 1, 5, onSnapshotRefresh = { throw CancellationException("consumer stopped") },
            )
            assertFailsWith<CancellationException> { feed.collect() }
            assertTrue(stopped)
            assertEquals(1, tape.requests.size)
            assertEquals(1, tape.sockets.size)
        }
    }
}
