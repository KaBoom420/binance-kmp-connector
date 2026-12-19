package io.github.kaboom420.binance

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Identity service credentials issued by Binance for KYC SaaS. They never accompany a trading
 * request. Keep them on an approved, IP-allowlisted backend.
 *
 * Binance documentation · [KYC SaaS](https://developers.binance.com/en/docs/products/kyc-saas/integration-guide)
 *
 * @param businessKey Entity identifier assigned to your integration.
 * @param signingSecret Separate HMAC secret issued for this service.
 */
public class KycCredentials(internal val businessKey: String, internal val signingSecret: String) {
    init {
        require(businessKey.isNotBlank() && signingSecret.isNotBlank()) { "KYC credentials are incomplete" }
    }

    /** Return a constant label that omits both values. */
    override fun toString(): String = "KycCredentials([redacted])"
}

/**
 * OAuth authorization for OMS Fast API. The application is responsible for gathering consent
 * and obtaining a valid token from Binance. Supply only the token, without the Bearer prefix.
 *
 * Binance documentation · [Fast API](https://developers.binance.com/en/docs/products/oms/Fast-API/overview)
 *
 * @param token Unexpired OAuth access token for this integration.
 */
public class FastApiToken(internal val token: String) {
    init {
        require(token.isNotEmpty() && token.all { it.code in 33..126 }) { "Invalid Fast API token" }
    }

    /** Return a constant label that omits the token. */
    override fun toString(): String = "FastApiToken([redacted])"
}

/**
 * Connection policy for [BinanceClient]. Signatures and tenant credentials are selected from
 * the operation catalogue. Unsupported Demo services fail locally with no production fallback.
 * Constructing a client never signs a request, creates an account or accepts terms.
 *
 * Binance documentation · [Spot REST](https://developers.binance.com/en/docs/products/spot/rest-api) · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
 *
 * @property environment Host family. The default uses live data with writes blocked.
 * @property credentials Optional exchange API key and signing capability for this environment.
 * @property productionAccess Allowlist for specific effects outside Demo. Empty by default.
 * @property receiveWindow Validity of signed exchange requests where the endpoint supports it.
 * @property clock UTC time source. Keep the system clock synchronized with the exchange.
 * @property socketTimeout Maximum time for one RPC send and reply. A timeout does not cancel an order.
 * @property kyc Separate authorization for the KYC service. Unused by regular exchange requests.
 * @property fastApi Separate OAuth token for OMS Fast API. Unused by regular exchange requests.
 */
public class ApiConfig(
    public val environment: Environment = Environment.PRODUCTION,
    public val credentials: Credentials? = null,
    public val productionAccess: ProductionAccess = ProductionAccess.READ_ONLY,
    public val receiveWindow: Duration = 5.seconds,
    public val clock: Clock = Clock.System,
    public val socketTimeout: Duration = 20.seconds,
    public val kyc: KycCredentials? = null,
    public val fastApi: FastApiToken? = null,
) {
    init {
        require(receiveWindow.inWholeMilliseconds in 1..60_000) { "Receive window must be 1–60000 ms" }
        require(socketTimeout.isFinite() && socketTimeout.inWholeMilliseconds > 0) { "Invalid RPC timeout" }
        require(environment == Environment.PRODUCTION || (kyc == null && fastApi == null)) {
            "The partner credentials are not used in Demo"
        }
    }

    internal fun requireAccess(operation: ApiOperation, permission: ProductionPermission? = operation.permission) {
        if (environment == Environment.PRODUCTION && permission != null && permission !in productionAccess) {
            throw BinanceException.AccessDenied(operation, permission)
        }
    }

    internal fun restHost(operation: ApiOperation): String {
        if (environment == Environment.DEMO) {
            return when (operation.product) {
                BinanceProduct.SPOT -> "https://demo-api.binance.com"
                BinanceProduct.USD_FUTURES -> "https://demo-fapi.binance.com"
                BinanceProduct.COIN_FUTURES -> "https://demo-dapi.binance.com"
                else -> throw IllegalArgumentException("This product has no supported Demo endpoint")
            }
        }
        return when (operation.product) {
            BinanceProduct.USD_FUTURES -> "https://fapi.binance.com"
            BinanceProduct.COIN_FUTURES -> "https://dapi.binance.com"
            BinanceProduct.OPTIONS -> "https://eapi.binance.com"
            BinanceProduct.PORTFOLIO_MARGIN -> "https://papi.binance.com"
            BinanceProduct.ALPHA -> "https://www.binance.com"
            BinanceProduct.KYC -> "https://cb.link-kycapi.com"
            BinanceProduct.OMS -> when {
                operation.security == ApiSecurity.OAUTH -> "https://www.binanceapis.com/oauth-api"
                operation.route.startsWith("/fapi/") -> "https://fapi.binance.com"
                operation.route.startsWith("/papi/") -> "https://papi.binance.com"
                else -> "https://api.binance.com"
            }
            else -> "https://api.binance.com"
        }
    }
}
