package io.github.kaboom420.binance

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Selects the contract family, REST prefix and WebSocket routing rules. */
public enum class Product {
    /** Linear contracts, including USDT and USDC markets. Example symbol `BTCUSDT`. */
    USD_M,

    /** Inverse contracts quoted in USD and settled in the underlying coin. Example `BTCUSD_PERP`. */
    COIN_M,
}

/** Credentials and listen keys are specific to an environment. */
public enum class Environment {
    /** Live market data, private reads and listen-key lifecycle. Signed writes are blocked. */
    PRODUCTION,

    /** Binance Demo hosts. Orders here use the separate demo account and virtual balances. */
    DEMO,
}

/**
 * Supply an API key alone for key-only routes, or a key and an HMAC secret for signed routes.
 * Keep credentials in a trusted process. Never embed them in a browser or mobile bundle.
 * The client attaches credentials only to routes whose [Endpoint.authentication] requires them.
 *
 * @param apiKey Printable, nonblank API key sent in the `X-MBX-APIKEY` header.
 * @param secret Optional HMAC signing secret for the same key and [Environment].
 * @throws IllegalArgumentException For an empty key, an unsafe header value or a blank secret.
 */
public class Credentials(internal val apiKey: String, internal val secret: String? = null) {
    init {
        require(apiKey.isNotEmpty() && apiKey.all { it.code in 33..126 }) { "Invalid Binance API key" }
        require(secret == null || secret.isNotBlank()) { "An HMAC secret must not be blank" }
    }

    /** Returns a constant redacted label safe to include in a diagnostic message. */
    override fun toString(): String = "Credentials([redacted])"
}

/**
 * Immutable connection settings. The clock supplies timestamps for signed requests.
 * The connector restricts order entry and account changes to the demo environment.
 *
 * @property product Futures family shared by all requests from one client.
 * @property environment Host set and trading boundary. The default is [Environment.PRODUCTION].
 * @property credentials Optional credentials. Keep this null for a market-data-only client.
 * @property receiveWindow Validity window for signed requests. Sent as 1–60,000 whole milliseconds.
 * @property clock Source of UTC timestamps. The caller must keep the system clock synchronized.
 * @throws IllegalArgumentException When the window in whole milliseconds is outside the supported range.
 */
public class BinanceConfig(
    public val product: Product = Product.USD_M,
    public val environment: Environment = Environment.PRODUCTION,
    public val credentials: Credentials? = null,
    public val receiveWindow: Duration = 5.seconds,
    public val clock: Clock = Clock.System,
) {
    init {
        require(receiveWindow.inWholeMilliseconds in 1..60_000) { "Receive window must be 1–60000 ms" }
    }

    private val prefix: String = if (environment == Environment.DEMO) "demo-" else ""
    internal val restBase: String =
        "https://$prefix" + if (product == Product.USD_M) "fapi.binance.com" else "dapi.binance.com"
    internal val socketBase: String =
        "wss://$prefix" + if (product == Product.USD_M) "fstream.binance.com" else "dstream.binance.com"
}

/**
 * Rate-limit metadata from one HTTP response. Missing headers yield empty maps or null.
 * Browser clients may see fewer headers than a server-side client.
 *
 * @property weight Consumed IP request weight per interval, for example `1m`.
 * @property orders Consumed order count per interval, for example `10s`.
 * @property retryAfter Delay parsed from a numeric HTTP Retry-After value in seconds.
 */
public data class Usage(
    public val weight: Map<String, Long> = emptyMap(),
    public val orders: Map<String, Long> = emptyMap(),
    public val retryAfter: Duration? = null,
)

/**
 * A successful HTTP exchange. A [BatchResult] can still contain rejected or unresolved items.
 *
 * @param T Decoded response type, including raw JSON for untyped routes.
 * @property data Parsed payload. Private responses can contain sensitive account information.
 * @property usage Per-response counters and any retry delay reported by the exchange.
 */
public class BinanceResponse<out T> internal constructor(public val data: T, public val usage: Usage) {
    internal inline fun <R> map(transform: (T) -> R): BinanceResponse<R> = BinanceResponse(transform(data), usage)
    /** Returns usage metadata without including the potentially sensitive body. */
    override fun toString(): String = "BinanceResponse(usage=$usage)"
}

/** Errors expose operation metadata, never raw request URLs, headers, credentials or response bodies. */
public sealed class BinanceException(message: String) : Exception(message) {
    /**
     * An HTTP failure or a Binance error object. A server timeout can leave order status unknown.
     *
     * @property status HTTP status. A negative Binance code can also appear with HTTP 200.
     * @property code Numeric exchange code if a JSON error was available.
     * @property usage Response counters, including any rate-limit delay.
     * @property endpoint Operation that failed. Request parameters are deliberately excluded.
     */
    public class Api(
        public val status: Int,
        public val code: Int?,
        public val usage: Usage,
        public val endpoint: Endpoint,
    ) : BinanceException("Binance $endpoint failed (HTTP $status, code $code)")

    /**
     * Unexpected JSON, invalid market fields, an oversized response or a WebSocket protocol error.
     *
     * @property code Binance error code when the stream provided one.
     */
    public class Protocol internal constructor(
        public val code: Int? = null,
    ) : BinanceException("Invalid Binance response (code $code)")

    /** No reliable response was received. Mutations may have reached the server. */
    public class Transport internal constructor() : BinanceException("Binance transport failed")

    /** The user-data session expired. Obtain a fresh listen key and reconcile outstanding orders. */
    public class ListenKeyExpired internal constructor() : BinanceException("Binance listen key expired")

    /**
     * Discard this book. Start with a new REST snapshot before publishing further levels.
     *
     * @property reason Invariant that failed while constructing or updating the local book.
     * @property updateId Last depth ID examined by the local book.
     */
    public class BookOutOfSync internal constructor(
        public val reason: BookIssue,
        public val updateId: Long,
    ) : BinanceException("Depth needs a fresh snapshot ($reason, update $updateId)")

    /**
     * The next contiguous section of the aggregate tape could not be verified.
     *
     * @property symbol Contract whose sequence is incomplete.
     * @property expectedId First aggregate ID still required for recovery.
     * @property observedId Live ID that exposed the unresolved gap. It has not been emitted.
     */
    public class TradeGap internal constructor(
        public val symbol: Symbol,
        public val expectedId: Long,
        public val observedId: Long,
    ) : BinanceException("Missing aggregate trades for $symbol (expected $expectedId, received $observedId)")

    /**
     * The client blocked a signed write before sending a request.
     *
     * @property endpoint Operation that requires [Environment.DEMO].
     */
    public class DemoOnly internal constructor(
        public val endpoint: Endpoint,
    ) : BinanceException("$endpoint is available only in the demo environment")
}
