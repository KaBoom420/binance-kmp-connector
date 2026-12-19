package io.github.kaboom420.binance

import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.transform

/**
 * Per-collector retry budget with exponential backoff and jitter. Wait times are randomly
 * chosen between half the current ceiling and the ceiling, with a one-millisecond minimum.
 * Set [maxAttempts] to zero to disable recovery. The budget counts consecutive failures: a
 * connection that stays up for at least one minute and then delivers an item restores the full
 * budget and the initial delay, so a long-running feed survives the exchange's daily disconnects.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect)
 *
 * @throws IllegalArgumentException For a negative budget, sub-millisecond initial delay or invalid upper bound.
 *
 * @property maxAttempts Number of consecutive reconnects allowed without a stable connection in between.
 * @property initialDelay Upper bound before the first retry. Doubles on subsequent failures.
 * @property maxDelay Finite ceiling on each individual wait.
 */
public class ReconnectPolicy(
    public val maxAttempts: Int = 5,
    public val initialDelay: Duration = 1.seconds,
    public val maxDelay: Duration = 30.seconds,
) {
    init {
        require(maxAttempts >= 0) { "Negative reconnect budget" }
        require(initialDelay >= 1.milliseconds && maxDelay.isFinite() && initialDelay <= maxDelay) {
            "Invalid reconnect delays"
        }
    }

    internal fun backoff(attempt: Long): Duration {
        val cap = (initialDelay * (1L shl attempt.coerceAtMost(62).toInt()).toDouble()).coerceAtMost(maxDelay)
        return (cap * Random.nextDouble(0.5, 1.0)).coerceAtLeast(1.milliseconds)
    }
}

/**
 * Notification delivered before a recovery delay. Discard any old order book immediately.
 * An exception thrown by the callback ends recovery.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect)
 *
 * @property attempt One-based reconnect attempt since the last stable connection.
 * @property delay Selected wait before the next connection attempt.
 * @property cause Redacted transport failure or order book synchronization error.
 */
public data class Reconnect(
    public val attempt: Int,
    public val delay: Duration,
    public val cause: BinanceException,
)

/**
 * Origin of an individual trade delivered by [FuturesApi.tradeFeed].
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#aggregate-trade-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#aggregate-trade-streams)
 */
public enum class TradeSource {
    /** Received from the current WebSocket session. */
    WEBSOCKET,

    /** Recovered by an inclusive aggregate-ID query after a checkpoint or gap. */
    REST,
}

/**
 * Sequenced aggregate execution with its source. Use the symbol, product and aggregate ID
 * as the durable checkpoint key. Backfilled rows can lack a WebSocket event timestamp.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#aggregate-trade-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#aggregate-trade-streams)
 *
 * @property symbol Subscribed contract.
 * @property trade Validated aggregate execution, including the exchange trade timestamp.
 * @property source Live WebSocket notification or a REST gap-recovery page.
 */
public data class TradeEvent(
    public val symbol: Symbol,
    public val trade: AggregateTrade,
    public val source: TradeSource,
)

internal fun FuturesApi.recoveredTrades(
    symbol: Symbol,
    afterId: Long?,
    maxBackfill: Int,
    reconnect: ReconnectPolicy,
    onReconnect: suspend (Reconnect) -> Unit,
): Flow<TradeEvent> {
    require(afterId == null || afterId in 0 until Long.MAX_VALUE) { "Invalid aggregate trade checkpoint" }
    require(maxBackfill in 0..10_000) { "Backfill budget must be in 0..10000" }
    return flow {
        var last = afterId
        val feed = streams.aggregateTrades(symbol).transform { live ->
            val previous = last
            if (previous != null) {
                if (live.id <= previous) return@transform
                var next = previous + 1
                if (live.id - next > maxBackfill) throw BinanceException.TradeGap(symbol, next, live.id)
                while (next < live.id) {
                    val count = minOf(1_000L, live.id - next).toInt()
                    val page = market.aggregateTrades(symbol, count, fromId = next).data
                    if (page.size != count || page.indices.any { page[it].id != next + it }) {
                        throw BinanceException.TradeGap(symbol, next, live.id)
                    }
                    for (trade in page) {
                        emit(TradeEvent(symbol, trade, TradeSource.REST))
                        last = trade.id
                    }
                    next += count
                }
            }
            emit(TradeEvent(symbol, live, TradeSource.WEBSOCKET))
            last = live.id
        }
        emitAll(feed.recover(reconnect, onReconnect))
    }
}

// A connection that has delivered data for this long is treated as healthy again.
internal val STABLE_CONNECTION: Duration = 60.seconds

internal fun <T> Flow<T>.recover(
    policy: ReconnectPolicy,
    notify: suspend (Reconnect) -> Unit,
    clock: TimeSource = TimeSource.Monotonic,
): Flow<T> = flow {
    var failures = 0L
    var connected = clock.markNow()
    val attempts = onStart { connected = clock.markNow() }
        .onEach { if (failures > 0 && connected.elapsedNow() >= STABLE_CONNECTION) failures = 0 }
        .onCompletion { cause -> if (cause == null) throw BinanceException.Transport() }
        .retryWhen { cause, _ ->
            if (failures >= policy.maxAttempts) return@retryWhen false
            if (cause !is BinanceException.Transport && cause !is BinanceException.BookOutOfSync) return@retryWhen false
            val wait = policy.backoff(failures)
            failures++
            notify(Reconnect(failures.toInt(), wait, cause))
            delay(wait)
            true
        }
    emitAll(attempts)
}
