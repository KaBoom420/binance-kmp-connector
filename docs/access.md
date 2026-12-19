# Read, simulate or trade

[Back to the README](../README.md#switch-to-live-trading) · [Batch orders](batches.md) · [WebSockets](streams.md)

The constructor is the switch. Live market data and order entry are independent. Supplying production keys by itself leaves trading disabled.

## Choose a client

These examples construct clients, check the local policy and close the clients. None sends an order.

```kotlin
import io.github.kaboom420.binance.*

fun checkModes(keys: Credentials, demoKeys: Credentials) {
    BinanceClient(keys).use { client ->
        check(client.environment == Environment.PRODUCTION)
        check(!client.liveTradingEnabled)
    }

    BinanceClient.demo(demoKeys).use { client ->
        check(client.environment == Environment.DEMO)
        check(!client.liveTradingEnabled)
    }

    BinanceClient.liveTrading(keys).use { client ->
        check(client.environment == Environment.PRODUCTION)
        check(client.liveTradingEnabled)
    }
}
```

Use `client.usdFutures` for linear contracts and `client.coinFutures` for inverse contracts.
Their generated REST methods, typed helpers and WebSocket requests share the same local policy.
Public reads still omit credentials on a configured client.

Keep a client for the lifetime of related requests. Construct a new one when changing environments. The factory has no global switch. Existing clients, running subscriptions and in-flight requests keep their original settings. Closing a client does not cancel orders at the exchange.

The `liveTrading` factory grants only `ProductionPermission.TRADING`. It permits placements, amendments, cancellations, batches, trading conversions and matching WebSocket commands. It never grants permission to withdraw funds, change leverage or borrow. Margin instructions with a borrowing or repayment side effect also need `CREDIT`. Prediction orders that specify `fundTransferAmount` also need `TRANSFERS`.

## Supply signing credentials

The following example is JVM-only. Put the credentials in your own secret provider. A server-side process might receive them through environment variables.

```kotlin
import io.github.kaboom420.binance.*

fun serverCredentials(): Credentials = Credentials(
    apiKey = requireNotNull(System.getenv("BINANCE_API_KEY")),
    secret = requireNotNull(System.getenv("BINANCE_API_SECRET")),
)
```

Never package secrets in a desktop installer, web page or mobile application. Use separate key pairs for Demo and production. Keep the key's exchange permissions as narrow as possible. Signing requires an HMAC secret or an external `AsymmetricSigner`. An HMAC secret stays in process memory as a string for the client's lifetime. The connector clears only its temporary byte copies. Use an `AsymmetricSigner` backed by a key store to keep the private key out of the process. A key alone may be used for key-only reads. The live factory rejects credentials that cannot sign.

`liveTradingEnabled` reports local permission only. Binance can still reject an operation because of account permissions, product eligibility, filters, margin or geographic restrictions. The connector does not check these on construction. See Binance's [request security documentation](https://developers.binance.com/en/docs/products/spot/rest-api).

## Grant another capability deliberately

Clients that need more than the trading factory provides can set a dedicated allowlist. For example, a backend that needs both order entry and futures account configuration can opt into both. This example does not send any request.

```kotlin
import io.github.kaboom420.binance.*

fun configuredClient(keys: Credentials): BinanceClient {
    val policy = ProductionAccess.allow(
        ProductionPermission.TRADING,
        ProductionPermission.ACCOUNT_SETTINGS,
    )
    val config = ApiConfig(credentials = keys, productionAccess = policy)
    return BinanceClient(config)
}
```

Each operation exposes its required permission in `BinanceCatalog`. The capability is enforced before credentials are accessed. A grant is local to the client and cannot increase an exchange key's server-side rights.

## Handling failures

- A missing production grant raises `BinanceException.AccessDenied` with the requested operation and the precise `permission`.
- `account.demoLimitOrder` and `account.cancelDemoOrder` reject any production host with `BinanceException.DemoOnly`, even when the parent has trading permission.
- Exchange failures use `BinanceException.Rejected`. Inspect the status, error code and usage metadata. Avoid logging private payloads.
- A timeout, broken socket, cancellation or partial batch result can leave an execution outcome uncertain. Query by client order ID and reconcile before considering another submission. The connector does not retry trading requests.

[Migration from earlier versions](migration.md) covers the single client and error handling changes.

## Partner credentials

[OMS Fast API](https://developers.binance.com/en/docs/products/oms/Fast-API/base-urls) uses `FastApiToken`. [KYC SaaS](https://developers.binance.com/en/docs/products/kyc-saas/basics/2.request-signing) uses `KycCredentials`. Both are separate from regular exchange keys. The connector never enrolls a partner or grants product access. Keep personal data, tokens, signatures, request URLs and account payloads out of crash reports, issue trackers and logs.
