package io.github.kaboom420.binance

/**
 * Requested batching interval for depth updates. An omitted suffix selects the 250 ms default.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public#diff-book-depth-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#diff-book-depth-streams)
 */
public enum class DepthSpeed(internal val wire: String?) {
    /** Request updates every 100 milliseconds. */
    MS_100("100ms"),

    /** Request the default interval of 250 milliseconds. */
    MS_250(null),

    /** Request updates every 500 milliseconds. */
    MS_500("500ms"),
}

/**
 * Publication frequency for mark and index prices. The default omits the speed suffix.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#mark-price-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#mark-price-stream)
 */
public enum class PriceSpeed(internal val wire: String?) {
    /** Request one update per second. */
    S1("1s"),

    /** Request the default three-second interval. */
    S3(null),
}
