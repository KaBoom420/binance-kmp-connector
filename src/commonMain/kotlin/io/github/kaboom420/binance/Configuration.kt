package io.github.kaboom420.binance

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Selects the contract family, REST prefix and WebSocket routing rules.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/common-definition) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/common-definition)
 */
public enum class Product {
    /** Linear contracts, including USDT and USDC markets. Example symbol `BTCUSDT`. */
    USD_M,

    /** Inverse contracts quoted in USD and settled in the underlying coin. Example `BTCUSD_PERP`. */
    COIN_M,
}

/**
 * Credentials and listen keys are specific to an environment.
 *
 * Binance documentation · [Spot Demo](https://developers.binance.com/en/docs/products/spot/demo-mode/general-info) · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/quick-start) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/quick-start)
 */
public enum class Environment {
    /** Live markets. Production mutations require an explicit [ProductionAccess] grant. */
    PRODUCTION,

    /** Binance Demo hosts. Orders here use the separate demo account and virtual balances. */
    DEMO,
}

/**
 * Supply an API key alone for key-only routes, or a key and an HMAC secret for signed routes.
 * Keep credentials in a trusted process. Never embed them in a browser or mobile bundle.
 * The client attaches credentials only to operations that require them. An asymmetric key can use
 * an [AsymmetricSigner] without exposing its private bytes to the connector.
 *
 * Binance documentation · [Spot REST](https://developers.binance.com/en/docs/products/spot/rest-api) · [Spot WebSocket API](https://developers.binance.com/en/docs/products/spot/web-socket-api)
 *
 * @param apiKey Printable, nonblank API key sent in the `X-MBX-APIKEY` header.
 * @param secret Optional HMAC signing secret for the same key and [Environment].
 * @throws IllegalArgumentException For an empty key, an unsafe header value or a blank secret.
 */
public class Credentials private constructor(
    internal val apiKey: String,
    internal val secret: String?,
    internal val algorithm: SigningAlgorithm?,
    internal val signer: AsymmetricSigner?,
) {
    /**
     * Create credentials for API key or HMAC authentication.
     *
     * @param apiKey Binance API key from the chosen environment.
     * @param secret Optional secret for HMAC-SHA256 requests.
     */
    public constructor(apiKey: String, secret: String? = null) : this(apiKey, secret, null, null)

    /**
     * Use a private key held outside the connector.
     *
     * @param apiKey API key associated with the public key registered at Binance.
     * @param algorithm Algorithm used by the registered key.
     * @param signer Platform or remote signing bridge, invoked only for signed requests.
     */
    public constructor(apiKey: String, algorithm: SigningAlgorithm, signer: AsymmetricSigner) :
        this(apiKey, null, algorithm, signer)

    init {
        require(apiKey.isNotEmpty() && apiKey.all { it.code in 33..126 }) { "Invalid Binance API key" }
        require(secret == null || secret.isNotBlank()) { "An HMAC secret must not be blank" }
    }

    /** Returns a constant redacted label safe to include in a diagnostic message. */
    override fun toString(): String = "Credentials([redacted])"
}

/**
 * Immutable connection settings. The clock supplies timestamps for signed requests.
 * Production order entry and account changes are disabled by default.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
 *
 * @property product Futures family shared by all requests from one client.
 * @property environment Host set and trading boundary. The default is [Environment.PRODUCTION].
 * @property credentials Optional credentials. Keep this null for a market-data-only client.
 * @property receiveWindow Validity window for signed requests. Sent as 1–60,000 whole milliseconds.
 * @property clock Source of UTC timestamps. The caller must keep the system clock synchronized.
 * @throws IllegalArgumentException When the window in whole milliseconds is outside the supported range.
 */
public class BinanceConfig private constructor(
    public val product: Product,
    public val environment: Environment,
    public val credentials: Credentials?,
    public val receiveWindow: Duration,
    public val clock: Clock,
    /** Explicit production permissions, independent of Binance key scopes. */
    public val productionAccess: ProductionAccess,
) {
    /**
     * Build a futures configuration with production writes disabled.
     *
     * @param product Contract family to use.
     * @param environment Production or Demo endpoint set.
     * @param credentials Optional API credentials scoped to this environment.
     * @param receiveWindow Maximum signed request age, in whole milliseconds.
     * @param clock Source of UTC timestamps.
     */
    public constructor(
        product: Product = Product.USD_M,
        environment: Environment = Environment.PRODUCTION,
        credentials: Credentials? = null,
        receiveWindow: Duration = 5.seconds,
        clock: Clock = Clock.System,
    ) : this(product, environment, credentials, receiveWindow, clock, ProductionAccess.READ_ONLY)

    /**
     * Return a copy with [access] as the complete production allowlist. The original stays unchanged.
     * Creating this copy never submits a request or changes the host.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
     */
    public fun withProductionAccess(access: ProductionAccess): BinanceConfig =
        BinanceConfig(product, environment, credentials, receiveWindow, clock, access)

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
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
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
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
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

/**
 * Errors expose operation metadata, never raw request URLs, headers, credentials or response bodies.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/error-code) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/error-code)
 */
public sealed class BinanceException(message: String) : Exception(message) {
    /**
     * An HTTP failure or a Binance error object. A server timeout can leave order status unknown.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/error-code) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/error-code)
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
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/error-code) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/error-code)
     *
     * @property code Binance error code when the stream provided one.
     */
    public class Protocol internal constructor(
        public val code: Int? = null,
    ) : BinanceException("Invalid Binance response (code $code)")

    /**
     * A production effect was blocked locally, before credentials or the transport were used.
     *
     * Binance documentation · [Spot REST](https://developers.binance.com/en/docs/products/spot/rest-api)
     *
     * @property operation Registered operation that would have been sent.
     * @property permission Missing client-side production capability.
     */
    public class AccessDenied internal constructor(
        public val operation: ApiOperation,
        public val permission: ProductionPermission,
    ) : BinanceException("$operation requires explicit production access for $permission")

    /**
     * The exchange reported an error to a catalogue operation. An error response does not
     * guarantee a trading request failed to execute. Reconcile ambiguous outcomes by order ID.
     *
     * Binance documentation · [Spot errors](https://developers.binance.com/en/docs/products/spot/errors) · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/error-code) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/error-code)
     *
     * @property operation Registered operation without request values.
     * @property status Response status from HTTP or a WebSocket RPC envelope.
     * @property code Numeric exchange error when available.
     * @property usage Per-response rate limits and retry delay.
     */
    public class Rejected internal constructor(
        public val operation: ApiOperation,
        public val status: Int,
        public val code: Int?,
        public val usage: Usage,
    ) : BinanceException("$operation failed (status $status, code $code)")

    /**
     * No reliable response was received. Mutations may have reached the server.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
     */
    public class Transport internal constructor() : BinanceException("Binance transport failed")

    /**
     * The user-data session expired. Obtain a fresh listen key and reconcile outstanding orders.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/user-data-streams) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/user-data-streams)
     */
    public class ListenKeyExpired internal constructor() : BinanceException("Binance listen key expired")

    /**
     * Discard this book. Start with a new REST snapshot before publishing further levels.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/How-to-manage-a-local-order-book-correctly) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/How-to-manage-a-local-order-book-correctly)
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
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#aggregate-trade-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#aggregate-trade-streams)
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
     * The client blocked a signed write before sending a request. Despite the name, this is also
     * thrown on production when [permission] is missing from the client's production access.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/quick-start) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/quick-start)
     *
     * @property endpoint Operation blocked by the current production allowlist.
     * @property permission Missing production capability, or null for a helper that only runs on Demo.
     */
    public class DemoOnly internal constructor(
        public val endpoint: Endpoint,
        public val permission: ProductionPermission? = null,
    ) : BinanceException(
        if (permission == null) "$endpoint is available only on Demo"
        else "$endpoint requires explicit production access for $permission",
    )
}
