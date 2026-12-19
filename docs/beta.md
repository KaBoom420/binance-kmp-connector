[Home](../README.md) / Beta testing &nbsp; · &nbsp; [Test matrix](testing.md) &nbsp; · &nbsp; [WebSockets](streams.md)

# Test the connector

A useful beta report describes an observable difference between what you expected and what the connector returned. A first run needs no account, wallet, API key or funds.

## Five minutes with public data

1. Download the starter ZIP and `SHA256SUMS` from [Releases](https://github.com/KaBoom420/binance-kmp-connector/releases).
2. [Verify the checksum](testing.md#verify-the-packaged-library), extract the archive and open its top-level directory. Use JDK 21. On Windows, use `gradlew.bat`.
3. Run the independent sample. It uses the prebuilt library in the archive.

```sh
./gradlew -p samples/market-reader run --args="BTCUSDT 5 SPOT"
./gradlew -p samples/market-reader run --args="BTCUSDT 5 SPOT_RPC"
./gradlew -p samples/market-reader run --args="BTCUSDT 5 USD_M"
```

Each run prints a quote and five rows. `SPOT` waits for new trades. `SPOT_RPC` requests recent history, so the two sets of IDs will usually differ. For `USD_M`, check for consecutive aggregate IDs. `WEBSOCKET` identifies live trades and `REST` identifies recovered trades. Try `BTCUSD_PERP 5 COIN_M` for an inverse contract. Quiet markets can take longer.

## Where testing helps

| Area | Try this | Record |
| --- | --- | --- |
| Integration | Add the [local dependency](../README.md#use-it-in-another-kotlin-project) to a small app. | Target, Kotlin version and any missing variant |
| Streams | Start and cancel a subscription several times. | Time to first event and whether the collector closes |
| WebSocket RPC | Run [two concurrent public requests](streams.md#send-websocket-requests). | Product, command names, status codes and request order |
| Other products | Compare a public operation from the [catalogue](products.md) with its linked Binance documentation. | Operation ID, expected field and observed JSON type |
| Recovery | Run [publicApiTest](testing.md#exercise-public-endpoints) on a supported build host. | Test name and redacted error, including the first unexpected aggregate ID |
| Order book | Compare a time-aligned snapshot and update sequence. | Symbol, update IDs and UTC times |
| Order batches | Run `./gradlew jvmTest` with the included synthetic fixtures. | Input order, result indexes and statuses in a minimal reproducer |

**Use public feeds, local fixtures or a separate demo account for beta testing.** No one maintaining this project needs your credentials. Do not send funds or place live trades to demonstrate a bug. Check [the release notes](../CHANGELOG.md) for the capabilities of the version you installed. A test failure can also reflect market inactivity, regional access or rate limits.

## Report a problem

[Open a public bug report](https://github.com/KaBoom420/binance-kmp-connector/issues/new?template=bug_report.yml) with the smallest reproducible Kotlin example. Replace account fields and identifiers with fictitious values. Never post credentials, signatures, signed URLs, listen keys, headers, raw private responses, financial details, or screenshots that contain them. Report vulnerabilities privately through the [Security tab](https://github.com/KaBoom420/binance-kmp-connector/security) when private reporting is available. Do not post sensitive details in a public issue.
