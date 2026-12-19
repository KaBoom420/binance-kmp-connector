package io.github.kaboom420.binance

import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.getOrElse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.produceIn

/**
 * Reason the local order book can no longer guarantee the requested depth.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/How-to-manage-a-local-order-book-correctly) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/How-to-manage-a-local-order-book-correctly)
 */
public enum class BookIssue {
    /** First usable stream event did not span the REST snapshot's last update ID. */
    NO_BRIDGE,

    /** A diff's previous update ID differs from the last applied ID. */
    SEQUENCE_GAP,

    /** Fewer levels remain inside the verified price range than the caller requested. */
    INSUFFICIENT_DEPTH,

    /** Best bid equals or exceeds best ask in the assembled view. */
    CROSSED,
}

/**
 * Assemble a local book from an initial REST snapshot and WebSocket depth updates.
 * Each collector waits for the first socket event before starting the snapshot. Stale diffs
 * are ignored. The first usable diff must span the snapshot ID. Every subsequent diff must
 * reference the previously applied update. The implementation uses decimal price ordering.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/How-to-manage-a-local-order-book-correctly) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/How-to-manage-a-local-order-book-correctly)
 *
 * @param symbol Exact contract name from the selected product.
 * @param levels Number of verified prices returned per side, starting at the best price.
 * @param snapshotLimit Initial REST levels per side. Accepted values match [MarketData.depth].
 * @param speed Requested depth diff cadence.
 * @return A cold sequence of independent top-of-book views. Quiet symbols may take time to start.
 * @throws IllegalArgumentException For invalid depth or snapshot limits.
 * @throws BinanceException.BookOutOfSync For a gap, crossed book or exhaustion of the verified price range.
 * @see watchOrderBook
 */
public fun BinanceFutures.orderBook(
    symbol: Symbol,
    levels: Int = 20,
    snapshotLimit: Int = 500,
    speed: DepthSpeed = DepthSpeed.MS_250,
): Flow<Depth> = bookFlow(symbol, levels, snapshotLimit, speed, onSnapshotRefresh = null)

internal fun BinanceFutures.bookFlow(
    symbol: Symbol,
    levels: Int,
    snapshotLimit: Int,
    speed: DepthSpeed,
    onSnapshotRefresh: (suspend (BinanceException.BookOutOfSync) -> Unit)?,
): Flow<Depth> {
    require(snapshotLimit in DEPTH_LIMITS && levels in 1..snapshotLimit) { "Invalid snapshot or requested depth" }
    return flow {
        coroutineScope {
            val updates = streams.depth(symbol, speed).buffer(256).produceIn(this)
            try {
                // Receipt of the first frame establishes that the subscription is active.
                val first = updates.receiveCatching().getOrElse { error ->
                    if (error != null) throw error
                    return@coroutineScope
                }
                suspend fun snapshot() = LocalBook(market.depth(symbol, snapshotLimit).data, levels)
                var book = snapshot()
                var hasView = false
                var refreshed: TimeMark? = null

                suspend fun accept(event: DepthUpdate) {
                    val view = try {
                        book.apply(event)
                    } catch (error: BinanceException.BookOutOfSync) {
                        if (onSnapshotRefresh == null || !hasView || error.reason != BookIssue.INSUFFICIENT_DEPTH ||
                            refreshed?.elapsedNow()?.let { it < 30.seconds } == true
                        ) throw error

                        // The sequence is intact. Keep buffering diffs while replacing the price range.
                        hasView = false
                        refreshed = TimeSource.Monotonic.markNow()
                        onSnapshotRefresh(error)
                        book = snapshot()
                        // The triggering diff can bridge the replacement snapshot or be stale.
                        book.apply(event)
                    }
                    if (view != null) {
                        hasView = true
                        emit(view)
                    }
                }
                accept(first)
                for (event in updates) accept(event)
            } finally {
                updates.cancel()
            }
        }
    }
}

internal val DEPTH_LIMITS = setOf(5, 10, 20, 50, 100, 500, 1000)

/** Confined to a single collector. No network callbacks mutate these lists. */
internal class LocalBook(snapshot: Depth, private val levels: Int) {
    private val bids = BookSide(snapshot.bids, descending = true)
    private val asks = BookSide(snapshot.asks, descending = false)
    private var last = snapshot.lastUpdateId
    private var bridged = false

    init {
        checkBook()
    }

    private fun checkBook() {
        if (last < 0) throw BinanceException.Protocol()
        if (!bids.has(levels) || !asks.has(levels)) {
            throw BinanceException.BookOutOfSync(BookIssue.INSUFFICIENT_DEPTH, last)
        }
        if (bids.best >= asks.best) throw BinanceException.BookOutOfSync(BookIssue.CROSSED, last)
    }

    fun apply(event: DepthUpdate): Depth? {
        if (event.firstId > event.finalId) throw BinanceException.Protocol()
        if (event.finalId < last || (bridged && event.finalId == last)) return null
        if (!bridged && event.firstId > last) throw BinanceException.BookOutOfSync(BookIssue.NO_BRIDGE, last)
        if (bridged && event.previousId != last) throw BinanceException.BookOutOfSync(BookIssue.SEQUENCE_GAP, last)
        bids.update(event.bids)
        asks.update(event.asks)
        last = event.finalId
        bridged = true
        checkBook()
        return Depth(last, bids.top(levels), asks.top(levels), event.eventTime, event.transactionTime)
    }
}

private class BookSide(initial: List<Level>, private val descending: Boolean) {
    private class Entry(val key: PriceKey, val level: Level)

    private val rows = mutableListOf<Entry>()
    private val capacity = initial.size
    private var boundary: PriceKey? = null
    val best: PriceKey get() = rows.first().key

    init {
        update(initial)
        boundary = rows.lastOrNull()?.key
    }

    private fun compare(left: PriceKey, right: PriceKey): Int =
        if (descending) right.compareTo(left) else left.compareTo(right)

    fun has(levels: Int): Boolean = rows.size >= levels

    fun top(levels: Int): List<Level> = List(levels) { rows[it].level }

    fun update(levels: List<Level>) {
        for (level in levels) {
            val key = PriceKey(level.price)
            if (key.zero) throw BinanceException.Protocol()
            val edge = boundary
            // A new quote beyond the snapshot can hide unobserved, better prices.
            if (edge != null && compare(key, edge) > 0) continue
            val index = rows.binarySearch { compare(it.key, key) }
            if (PriceKey(level.quantity).zero) {
                if (index >= 0) rows.removeAt(index)
            } else if (index >= 0) {
                rows[index] = Entry(key, level)
            } else {
                rows.add(-index - 1, Entry(key, level))
            }
        }
        if (rows.size > capacity) {
            rows.subList(capacity, rows.size).clear()
            boundary = rows.last().key
        }
    }
}

// Compare fixed-point strings numerically without losing precision on JS or native targets.
private class PriceKey(decimal: Decimal) : Comparable<PriceKey> {
    private val whole: String
    private val fraction: String
    val zero: Boolean get() = whole.isEmpty() && fraction.isEmpty()

    init {
        val text = decimal.text
        if (text.startsWith('-') || text.contains('e', ignoreCase = true)) throw BinanceException.Protocol()
        whole = text.substringBefore('.').trimStart('0')
        fraction = text.substringAfter('.', "").trimEnd('0')
    }

    override fun compareTo(other: PriceKey): Int {
        val length = whole.length.compareTo(other.whole.length)
        if (length != 0) return length
        val units = whole.compareTo(other.whole)
        return if (units != 0) units else fraction.compareTo(other.fraction)
    }
}
