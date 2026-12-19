package io.github.kaboom420.binance

import kotlinx.coroutines.flow.Flow

/**
 * Typed operations shared by [BinanceClient.usdFutures] and [BinanceClient.coinFutures].
 * Each service uses its parent's credentials, clock, access policy and connections. No
 * additional client or subscription is created until a call runs or a flow is collected.
 *
 * Use [market] for a snapshot, [streams] for a single live connection and [watchOrderBook]
 * or [tradeFeed] for sequence-aware recovery. The generated operations remain available
 * directly on each product for callers that prefer raw JSON.
 *
 * [USDⓈ-M reference](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info)
 * · [COIN-M reference](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
 *
 * @property product The contract family selected by the parent client.
 */
public sealed class FuturesApi protected constructor(
    internal val client: BinanceClient,
    public val product: BinanceProduct,
) {
    /** Typed public snapshots from the generated [BinanceCatalog]. */
    public val market: MarketData = MarketData(this)

    /** Cold typed WebSocket flows, using the same topics as [BinanceClient.stream]. */
    public val streams: FuturesStreams = FuturesStreams(this)

    /** Account reads, order helpers and private user-stream lifecycle. */
    public val account: Account = Account(this)

    /** Validated order batches with explicit outcomes per input row. */
    public val batches: BatchOrders = BatchOrders(this)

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
    public fun orderBookFlow(
        symbol: Symbol,
        levels: Int = 20,
        snapshotLimit: Int = 500,
        speed: DepthSpeed = DepthSpeed.MS_250,
    ): Flow<Depth> = bookFlow(symbol, levels, snapshotLimit, speed, onSnapshotRefresh = null)

    /**
     * Follow [orderBookFlow] with bounded recovery. A broken sequence starts a new subscription
     * and fetches a new snapshot. If the sequence is intact but the verified range runs out
     * after a valid view, refresh the snapshot on the existing connection. This can happen
     * at most once per 30 seconds per socket and does not consume a reconnect attempt.
     * A second failure during that interval falls back to the reconnect budget.
     * Invalidate the old view on either callback and when collection ends.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/How-to-manage-a-local-order-book-correctly) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/How-to-manage-a-local-order-book-correctly)
     *
     * @param symbol Contract to subscribe to.
     * @param levels Visible depth per side from 1 through [snapshotLimit].
     * @param snapshotLimit REST snapshot size. A larger verified price range may reduce resynchronizations.
     * @param speed Depth update cadence requested from the exchange.
     * @param reconnect Backoff and retry budget. Zero attempts also disables in-place snapshot refreshes.
     * @param onSnapshotRefresh Called before fetching a replacement snapshot on the active socket.
     * @param onReconnect Called before a retry. See [BinanceException.BookOutOfSync.reason] for book failures.
     * @return A cold flow of consistent best-first views. Updates during recovery are not interpolated.
     * @throws BinanceException.BookOutOfSync When a valid book cannot be maintained within the budget.
     * @sample io.github.kaboom420.binance.readBook
     */
    public fun watchOrderBook(
        symbol: Symbol,
        levels: Int = 20,
        snapshotLimit: Int = 500,
        speed: DepthSpeed = DepthSpeed.MS_250,
        reconnect: ReconnectPolicy = ReconnectPolicy(),
        onSnapshotRefresh: suspend (BinanceException.BookOutOfSync) -> Unit = {},
        onReconnect: suspend (Reconnect) -> Unit = {},
    ): Flow<Depth> = bookFlow(
        symbol, levels, snapshotLimit, speed, onSnapshotRefresh.takeIf { reconnect.maxAttempts > 0 },
    ).recover(reconnect, onReconnect)


    /**
     * Follow aggregate trades in ascending ID order. Start at the first live frame or resume
     * strictly after a stored checkpoint. Older and duplicate IDs are ignored. The next live trade
     * sets the upper bound of a gap. Each REST page is checked before any of its rows are emitted.
     * An API rejection, including rate limiting, or a protocol error is never retried.
     *
     * Save the symbol, product and last processed ID together with the corresponding data.
     * This cold flow has no durable state. Recovery on a quiet contract waits for a new trade.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#aggregate-trade-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#aggregate-trade-streams) · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#compressed-aggregate-trades-list) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#compressed-aggregate-trades-list)
     *
     * @param symbol Contract to follow. Use separate checkpoints for each product and environment.
     * @param afterId Last committed aggregate ID. Use null to skip historical catch-up.
     * @param maxBackfill Maximum records per gap, from 0 to 10,000. Pages contain at most 1,000 records.
     * @param reconnect Retry ceiling and delays for network failures during this collection.
     * @param onReconnect Suspending callback before a reconnect delay. It may abort collection by throwing.
     * @return [TradeEvent] values tagged with their actual data source.
     * @throws BinanceException.TradeGap For a gap over budget or a missing, partial or disordered REST page.
     * @throws BinanceException.Transport When the retry budget has been exhausted.
     * @sample io.github.kaboom420.binance.resumeTrades
     */
    public fun tradeFeed(
        symbol: Symbol,
        afterId: Long? = null,
        maxBackfill: Int = 1_000,
        reconnect: ReconnectPolicy = ReconnectPolicy(),
        onReconnect: suspend (Reconnect) -> Unit = {},
    ): Flow<TradeEvent> = recoveredTrades(symbol, afterId, maxBackfill, reconnect, onReconnect)

    /**
     * Resolve trading contracts from [MarketData.exchangeInfo] once per collection and subscribe
     * to individual symbol mark prices over one combined socket. Each event identifies its contract.
     * Recollect after a listing or expiry to refresh the instrument list.
     *
     * Binance documentation · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#mark-price-of-all-symbols-of-a-pair)
     *
     * @param pair Underlying exchange pair, for example `BTCUSD` for inverse BTC contracts.
     * @param speed Requested price update interval for all selected symbols.
     * @return A flow of individual [MarkPriceUpdate] events in exchange delivery order.
     * @throws IllegalArgumentException On collection when no trading contracts match the pair.
     */
    public fun pairMarkPrices(
        pair: Symbol,
        speed: PriceSpeed = PriceSpeed.S3,
    ): Flow<MarkPriceUpdate> = streams.pairPrices(pair, speed)

    // Dispatch to generated methods. Changes to operation names or types must fail the build.
    internal inline fun <T> select(usd: UsdFuturesApi.() -> T, coin: CoinFuturesApi.() -> T): T =
        when (this) {
            is UsdFuturesApi -> usd()
            is CoinFuturesApi -> coin()
        }

    internal fun requireDemo(id: String) {
        client.ensureOpen()
        if (client.environment != Environment.DEMO) {
            throw BinanceException.DemoOnly(BinanceCatalog.require(product, ApiSurface.REST, id))
        }
    }
}
