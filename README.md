<h1 align="center">
  <img src="docs/assets/cover.svg" alt="Binance KMP Connector" width="100%">
</h1>

<p align="center">
  <a href="https://github.com/KaBoom420/binance-kmp-connector/releases/latest"><img src="https://img.shields.io/github/v/release/KaBoom420/binance-kmp-connector?display_name=tag&amp;label=latest%20release&amp;labelColor=111e33&amp;color=ffce53&amp;style=for-the-badge&amp;logo=github&amp;logoColor=white" height="28" alt="Latest GitHub release"></a>
</p>

<p align="center">
  <a href="#quick-start"><strong>Quick start</strong></a> &nbsp;·&nbsp;
  <a href="docs/products.md">38 products</a> &nbsp;·&nbsp;
  <a href="docs/streams.md">WebSockets</a> &nbsp;·&nbsp;
  <a href="docs/batches.md">Batch orders</a> &nbsp;·&nbsp;
  <a href="#switch-to-live-trading">Trading modes</a> &nbsp;·&nbsp;
  <a href="docs/testing.md">Test matrix</a> &nbsp;·&nbsp;
  <a href="docs/beta.md">Beta testing</a>
</p>

**An independent Kotlin Multiplatform client for the Binance API.** Read Spot prices, stream Futures trades, query Options and access Margin, Wallet, Convert, Earn and other products from shared Kotlin code. Built with Ktor, coroutines, Flow and kotlinx.serialization.

**[v0.3.0](https://github.com/KaBoom420/binance-kmp-connector/releases/tag/v0.3.0)** &nbsp; · &nbsp; [Starter ZIP](https://github.com/KaBoom420/binance-kmp-connector/releases/download/v0.3.0/binance-kmp-connector-0.3.0-starter.zip) &nbsp; · &nbsp; [API docs (ZIP)](https://github.com/KaBoom420/binance-kmp-connector/releases/download/v0.3.0/binance-kmp-connector-0.3.0-dokka.zip) &nbsp; · &nbsp; [SHA-256](https://github.com/KaBoom420/binance-kmp-connector/releases/download/v0.3.0/SHA256SUMS) &nbsp; · &nbsp; [Apache 2.0](LICENSE)

| REST methods | WebSocket commands | Stream topics | Kotlin targets |
| ---: | ---: | ---: | ---: |
| **954** | **85** | **100** | **8** |

The [product catalogue](docs/products.md) maps **1,139 operations** to the 49 published schemas in this [Binance API reference snapshot](catalog/README.md). Every method links to its official specification. Some products require Binance approval. [Test results](docs/testing.md) distinguish local checks from public exchange tests.

> **Production trading is disabled by default.** Public data needs no key. Supplying keys alone leaves order entry and account changes disabled. Start with public data or [Demo](docs/access.md) for testing.

## Read REST, WebSocket RPC and streams in one coroutine

```kotlin
import io.github.kaboom420.binance.*
import kotlinx.coroutines.flow.take

suspend fun readMarket() {
    BinanceClient().use { client ->
        // REST. Keep the unmodified response fields and inspect rate-limit counters.
        val quote = client.spot.tickerBookTicker(symbol = "BTCUSDT")
        println(quote.data)
        println(quote.usage)

        // RPC. One connection supports concurrent requests with separate response IDs.
        client.spot.withWebSocket {
            println(tradesAggregate("BTCUSDT", limit = 3).result)
        }

        // Streaming. Taking five events closes this subscription.
        client.stream(client.usdFutures.channels.aggregateTradeStreams("BTCUSDT"))
            .take(5)
            .collect { event -> println(event.data) }
    }
}
```

## Quick start

Download the [starter ZIP](https://github.com/KaBoom420/binance-kmp-connector/releases/download/v0.3.0/binance-kmp-connector-0.3.0-starter.zip), [verify its checksum](docs/testing.md#verify-the-packaged-library) and extract it. With JDK 21, run one of these commands from the archive root. The [sample](samples/market-reader/src/main/kotlin/Main.kt) uses the included local Maven repository. It requires no account, keys or Android SDK. Gradle retrieves external dependencies on first use.

```sh
./gradlew -p samples/market-reader run --args="BTCUSDT 5 SPOT"
./gradlew -p samples/market-reader run --args="BTCUSDT 5 SPOT_RPC"
./gradlew -p samples/market-reader run --args="BTCUSDT 5 USD_M"
./gradlew -p samples/market-reader run --args="BTCUSD_PERP 5 COIN_M"
```

The first command streams five live Spot events. The second reads five recent aggregates in one WebSocket request. The Futures examples check trade IDs and mark any records recovered over REST.

### Build from source

Use the included Gradle wrapper, JDK 21 and Android SDK platform 37. Set `ANDROID_HOME` to your SDK directory. On Windows, use `gradlew.bat`.

```sh
git clone --branch v0.3.0 https://github.com/KaBoom420/binance-kmp-connector.git
cd binance-kmp-connector
./gradlew publishAllPublicationsToStagingRepository
./gradlew -p samples/market-reader run --args="BTCUSDT 5 SPOT"
```

### Use it in another Kotlin project

This release is available through GitHub. **Maven Central publication is pending.** Use the absolute path to `build/staging` from the starter ZIP or the source build. Keep the other repositories for transitive dependencies.

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("/absolute/path/to/binance-kmp-connector/build/staging")
            content { includeGroup("io.github.kaboom420") }
        }
    }
}
```

```kotlin
// build.gradle.kts
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("io.github.kaboom420:binance-kmp-connector:0.3.0")
        }
    }
}
```

## Switch to live trading

**Choose a constructor.** To switch from Demo to live order entry, replace `BinanceClient.demo(demoKeys)` with `BinanceClient.liveTrading(keys)` using a separate production key pair. The change applies only to the new client.

| Mode | One client for every supported product |
| --- | --- |
| Public reads | `BinanceClient()` |
| Private reads | `BinanceClient(keys)` |
| Virtual orders | `BinanceClient.demo(demoKeys)` |
| **Real orders** | **`BinanceClient.liveTrading(keys)`** |

```kotlin
import io.github.kaboom420.binance.*

fun tradingClient(keys: Credentials): BinanceClient {
    val client = BinanceClient.liveTrading(keys)
    check(client.liveTradingEnabled)
    return client // The caller owns this client and closes it when finished.
}
```

Creating a client sends no request. A live client can place, modify and cancel orders, including batches, and execute conversions. Withdrawals, transfers, borrowing and leverage changes need separate permissions. `liveTradingEnabled` reports local policy only. The exchange decides which operations your account and key may use. See [access and key handling](docs/access.md) for scope, migration and Demo limits.

## Choose an API

| Goal | Entry point | Details |
| --- | --- | --- |
| Find a product or request | `BinanceClient`, `BinanceCatalog` | [Product index and official references](docs/products.md) |
| Receive one or many event streams | `client.stream(Channels.…, …)` | [Grouping, routing and cancellation](docs/streams.md#subscribe-to-several-products) |
| Use a bidirectional connection | `client.spot.withWebSocket { … }` | [Request IDs, user updates and timeouts](docs/streams.md#send-websocket-requests) |
| Get typed Futures data | `client.usdFutures.market` | [Quotes, candles, executions, funding and order books](docs/coverage.md) |
| Record consecutive Futures trades | `client.usdFutures.tradeFeed` | [Deduplication, checkpointing and gap recovery](docs/streams.md#resume-an-aggregate-trade-recorder) |
| Maintain a synchronized Futures book | `client.coinFutures.watchOrderBook` | [Snapshot and sequence checks](docs/streams.md#keep-a-local-order-book) |
| Submit or reconcile Futures batches | `client.usdFutures.batches` | [Per-item outcomes and partial fills](docs/batches.md) |

### One client for snapshots and reliable streams

```kotlin
import io.github.kaboom420.binance.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take

suspend fun record() {
    BinanceClient().use { client ->
        val futures = client.usdFutures
        val btc = Symbol("BTCUSDT")
        val book = futures.watchOrderBook(btc, levels = 5).first()
        println(book.bids.first().price)

        val cursor = futures.market.aggregateTrades(btc, limit = 1).data.single().id
        futures.tradeFeed(btc, afterId = cursor).take(5).collect { event ->
            println("${event.trade.id}  ${event.source}  ${event.trade.price}")
        }
    }
}
```

Use `client.coinFutures` for inverse contracts. Each service offers raw JSON, typed data,
private account helpers and recovery on the same connection pool. See the [165 Futures REST
bindings](docs/coverage.md).

## Targets

| Kotlin target | Network engine | Runtime |
| --- | --- | --- |
| JVM | OkHttp | Java 17+ |
| Android | OkHttp | API 26+ with the app's Internet permission |
| Linux x64 | Curl | Kotlin/Native |
| macOS arm64, iOS arm64, iOS Simulator arm64 | Darwin | Apple Silicon and iOS devices |
| JS, Wasm JS | Ktor JS | Node.js and browsers with Fetch and WebSocket support |

Browser access depends on CORS and browser WebSocket restrictions. Keep signing keys on a trusted backend. The library never loads credentials from files or environment variables by itself.

## Build and test

Built with Kotlin 2.5.0, Ktor 3.6.3 and Coroutines 1.11.0.

```sh
python3 tools/generate.py --check
./gradlew check
./gradlew publicApiTest
./gradlew streamSoakTest -PsoakSeconds=600
./gradlew dokkaGenerate
python3 tools/verify_docs.py
```

`check` uses local fixtures and checks the public ABI. The two network tasks use public market data without credentials. See the [verification guide](docs/testing.md), [beta checklist](docs/beta.md) and [changelog](CHANGELOG.md). To browse locally, [serve the generated documentation](docs/testing.md#build-locally).

## Support the project

[![GitHub Sponsors](https://img.shields.io/badge/GitHub_Sponsors-242938?logo=githubsponsors&logoColor=ff73ad&style=flat-square)](https://github.com/sponsors/KaBoom420)
[![Buy Me a Coffee](https://img.shields.io/badge/Buy_Me_a_Coffee-FFDD00?logo=buymeacoffee&logoColor=171717&style=flat-square)](https://buymeacoffee.com/kaboom420)

Feedback, reproducible bug reports and examples help keep this project useful. Sponsorship is optional. All features remain available under the same open-source license.

## License and trademarks

**BINANCE is a trademark of Binance Holdings Limited.** This project is independent. Binance does not sponsor, endorse or certify it. The name describes API compatibility. See the [trademark notice](TRADEMARKS.md), [WIPO record](https://www.wipo.int/amc/en/domains/decisions/pdf/2023/dae2023-0008.pdf#page=2) and [Binance terms](https://www.binance.com/en/terms).

[Apache License 2.0](LICENSE) · [Attribution](NOTICE) · [Third-party notices](THIRD-PARTY-NOTICES.txt) · [Binance Developer Docs](https://developers.binance.com/en/docs/catalog)
