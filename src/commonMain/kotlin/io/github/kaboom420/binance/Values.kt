package io.github.kaboom420.binance

import kotlin.jvm.JvmInline
import kotlinx.serialization.Serializable

/**
 * Exact decimal text. Trailing zeroes and scale are preserved. Equality compares text, so
 * `1.00` and `1` remain distinct. Use decimal arithmetic for calculations. The order helpers
 * also require positive, fixed-point values that meet the symbol's trading filters.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/common-definition) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/common-definition)
 *
 * @throws IllegalArgumentException If the value is malformed or longer than 128 characters.
 *
 * @property text Original decimal representation with an optional sign and exponent.
 */
@JvmInline
@Serializable
public value class Decimal(public val text: String) {
    init {
        require(text.length in 1..128 && DECIMAL.matches(text)) { "Invalid decimal" }
    }

    /** Return the exact decimal string without parsing or rounding. */
    override fun toString(): String = text
}

private val DECIMAL = Regex("""-?[0-9]+(\.[0-9]+)?([eE][+-]?[0-9]+)?""")

/**
 * Instrument name or underlying pair, such as `BTCUSDT` or `BTCUSD_PERP`. Copy the spelling
 * from [Contract.symbol] or [Contract.pair]. Validation checks syntax only.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/common-definition) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/common-definition)
 *
 * @property value Wire name. Stream factories lowercase it while REST requests preserve its case.
 */
@JvmInline
@Serializable
public value class Symbol(public val value: String) {
    init {
        require(value.length in 1..80 && value.first().isLetterOrDigit() &&
            value.all { it.isLetterOrDigit() || it == '_' || it == '-' }) { "Invalid symbol" }
    }

    internal val streamName: String get() = value.lowercase()

    /** Return the symbol in its original case. */
    override fun toString(): String = value
}

/**
 * Supported exchange candle durations. Case matters, particularly for [MONTH] and [M1].
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/common-definition) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/common-definition)
 *
 * @property wire Exact REST and WebSocket interval suffix.
 */
public enum class Interval(public val wire: String) {
    /** One minute. */
    M1("1m"),

    /** Three minutes. */
    M3("3m"),

    /** Five minutes. */
    M5("5m"),

    /** Fifteen minutes. */
    M15("15m"),

    /** Thirty minutes. */
    M30("30m"),

    /** One hour. */
    H1("1h"),

    /** Two hours. */
    H2("2h"),

    /** Four hours. */
    H4("4h"),

    /** Six hours. */
    H6("6h"),

    /** Eight hours. */
    H8("8h"),

    /** Twelve hours. */
    H12("12h"),

    /** One day. */
    D1("1d"),

    /** Three days. */
    D3("3d"),

    /** One week. */
    W1("1w"),

    /** One calendar month. Its duration varies. */
    MONTH("1M"),
}

/**
 * Contract series used by [Stream.continuousCandles].
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/common-definition) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/common-definition)
 */
public enum class ContractType {
    /** Perpetual series with no fixed expiry. */
    PERPETUAL,

    /** Dated series settling in the current quarter. */
    CURRENT_QUARTER,

    /** Dated series settling in the next quarter. */
    NEXT_QUARTER,
}

/**
 * Buy or sell side of an order or the aggressor in a reported trade.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/common-definition) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/common-definition)
 */
public enum class Side {
    /** Buy the contract or identify a buyer-initiated trade. */
    BUY,

    /** Sell the contract or identify a seller-initiated trade. */
    SELL,
}

/**
 * Sensitive user-stream token, bound to one account and environment. Pass the object directly
 * to [FuturesStreams.userData]. Avoid logging the underlying value.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/user-data-streams) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/user-data-streams)
 *
 * @property value Unescaped token returned by the listen-key endpoint.
 */
public class ListenKey(public val value: String) {
    init {
        require(value.length in 1..512 && value.all {
            it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-'
        }) { "Invalid listen key" }
    }

    /** Return a redacted label that omits the actual listen key. */
    override fun toString(): String = "ListenKey([redacted])"
}
