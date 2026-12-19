package io.github.kaboom420.binance

import kotlin.io.encoding.Base64
import kotlinx.coroutines.CancellationException

/**
 * Independent production capabilities. A key with exchange-side permissions is insufficient
 * by itself. Opt in on a particular client as well. Keep this list empty for data collection.
 *
 * The connector never enables a capability in response to an authentication or API error.
 * An exchange account can have further restrictions, including product and regional rules.
 *
 * Binance documentation · [Spot REST](https://developers.binance.com/en/docs/products/spot/rest-api)
 */
public enum class ProductionPermission {
    /** Place, amend and cancel live orders and execute conversions. Includes order tests. */
    TRADING,

    /** Change leverage, margin settings, protection settings, fee preferences or position mode. */
    ACCOUNT_SETTINGS,

    /** Move balances between accounts or wallets. Includes internal transfers of collateral. */
    TRANSFERS,

    /** Initiate or cancel a withdrawal or change a withdrawal control. */
    WITHDRAWALS,

    /** Borrow, repay, change a loan or liquidate an account. */
    CREDIT,

    /** Subscribe to, redeem or manage investment, lending and staking products. */
    EARN,

    /** Manage fiat deposits, gift cards and payments. */
    PAYMENTS,

    /** Manage linked accounts, commission groups and other institutional resources. */
    PARTNER_ADMINISTRATION,

    /** Create, modify or revoke credentials, API access or IP allowlists. */
    CREDENTIAL_MANAGEMENT,

    /** Submit, share or change identity or compliance information. */
    IDENTITY,

    /** Send an explicit contract, confirmation or self-certification request. */
    AGREEMENTS,
}

/**
 * An immutable, client-local allowlist for production effects. Each client starts with [READ_ONLY].
 * This policy does not supply credentials, select an environment or make any calls.
 * User-data subscriptions and their listen-key lifecycle are available for private reads.
 *
 * Binance documentation · [Spot REST](https://developers.binance.com/en/docs/products/spot/rest-api)
 */
public class ProductionAccess private constructor(private val approvals: Set<ProductionPermission>) {
    /** Test whether this client has explicitly enabled [permission]. */
    public operator fun contains(permission: ProductionPermission): Boolean = permission in approvals

    /** Factory methods for least-privilege configurations. */
    public companion object {
        /** Blocks order submission and account changes, even with working credentials. */
        public val READ_ONLY: ProductionAccess = ProductionAccess(emptySet())

        /**
         * Opt into exactly the supplied production operations. Real funds may be affected.
         * Enabling trading does not enable withdrawals, API key management or account settings.
         *
         * Binance documentation · [Spot REST](https://developers.binance.com/en/docs/products/spot/rest-api)
         *
         * @param first First independent permission to grant.
         * @param others Additional independent permissions, copied on construction.
         * @return A new immutable allowlist. Other clients keep their original settings.
         */
        public fun allow(first: ProductionPermission, vararg others: ProductionPermission): ProductionAccess =
            ProductionAccess(setOf(first, *others))
    }
}

/**
 * Asymmetric key type associated with a Binance API key.
 *
 * Binance documentation · [Spot REST](https://developers.binance.com/en/docs/products/spot/rest-api) · [Spot WebSocket API](https://developers.binance.com/en/docs/products/spot/web-socket-api)
 */
public enum class SigningAlgorithm {
    /** Ed25519 over the supplied message bytes. Required for WebSocket session logon. */
    ED25519,

    /** RSA with SHA-256 and PKCS#1 v1.5 padding. */
    RSA,
}

/**
 * Bridge to a trusted signing implementation, such as a platform keystore.
 * Implementations must support concurrent calls if the client is shared.
 *
 * Binance documentation · [Spot REST](https://developers.binance.com/en/docs/products/spot/rest-api) · [Spot WebSocket API](https://developers.binance.com/en/docs/products/spot/web-socket-api)
 */
public fun interface AsymmetricSigner {
    /**
     * Sign the exact canonical bytes using the registered algorithm.
     *
     * Binance documentation · [Spot REST](https://developers.binance.com/en/docs/products/spot/rest-api) · [Spot WebSocket API](https://developers.binance.com/en/docs/products/spot/web-socket-api)
     *
     * @param payload Temporary UTF-8 message. Do not retain, modify or log it.
     * @return The raw signature bytes. The connector handles Base64 and URL encoding.
     */
    public fun sign(payload: ByteArray): ByteArray
}

internal fun Credentials.requireSigner(): Credentials = apply {
    require(secret != null || signer != null) { "Live trading requires signing credentials" }
}

internal fun Credentials.signature(payload: String): String {
    val external = signer ?: return sign(requireNotNull(secret) { "A signing secret is required" }, payload)
    val bytes = payload.encodeToByteArray()
    try {
        val signature = external.sign(bytes)
        require(signature.isNotEmpty())
        return Base64.encode(signature)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // A provider exception may contain key material or the canonical request.
        throw IllegalStateException("The configured Binance signer failed")
    } finally {
        bytes.fill(0)
    }
}
