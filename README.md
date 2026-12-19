<h1 align="center">
  <img src="docs/assets/cover.svg" alt="Binance KMP Connector" width="100%">
</h1>

<p align="center">
  <a href="#quick-start"><strong>Quick start</strong></a> &nbsp;·&nbsp;
  <a href="docs/streams.md">WebSockets</a> &nbsp;·&nbsp;
  <a href="docs/batches.md">Batch orders</a> &nbsp;·&nbsp;
  <a href="docs/coverage.md">API coverage</a> &nbsp;·&nbsp;
  <a href="docs/testing.md">Test matrix</a> &nbsp;·&nbsp;
  <a href="docs/beta.md">Beta testing</a> &nbsp;·&nbsp;
  <a href="https://github.com/KaBoom420/binance-kmp-connector/releases/download/v0.1.0/binance-kmp-connector-0.1.0-dokka.zip">API docs (ZIP)</a>
</p>

An independent **Kotlin Multiplatform** client for **Binance USDⓈ-M and COIN-M Futures**. Read quotes, follow aggregate trades in order and maintain a local order book from shared Kotlin code.

**[v0.1.0](https://github.com/KaBoom420/binance-kmp-connector/releases/tag/v0.1.0)** &nbsp; · &nbsp; Kotlin 2.5.0 &nbsp; · &nbsp; Ktor 3.6.3 &nbsp; · &nbsp; Coroutines 1.11.0 &nbsp; · &nbsp; [Apache 2.0](LICENSE)

## Read a quote and follow trades

The default configuration reads public market data without an API key. Signed trading and account changes are restricted to **Binance Demo**, including calls through the low-level REST API.

```kotlin
import io.github.kaboom420.binance.*
import kotlinx.coroutines.flow.take

suspend fun readMarket() {
    val symbol = Symbol("BTCUSDT")
    BinanceFutures().use { client ->
        val quote = client.market.bookTicker(symbol)
        println("bid=${quote.data.bidPrice} ask=${quote.data.askPrice}")

        client.tradeFeed(symbol).take(5).collect { event ->
            val t = event.trade
            println("${t.id} ${t.aggressor} ${t.quantity} @ ${t.price} (${event.source})")
        }
    }
}
```

`Decimal` keeps the original text, including trailing zeros. Identifiers are Kotlin `Long` values on every target. Keep the client alive while collecting. Share a client across coroutines and call `close()` once when done.

## Quick start

**Try the prebuilt library.** Download the [starter ZIP](https://github.com/KaBoom420/binance-kmp-connector/releases/download/v0.1.0/binance-kmp-connector-0.1.0-starter.zip) and [checksums](https://github.com/KaBoom420/binance-kmp-connector/releases/download/v0.1.0/SHA256SUMS). Extract the archive, open its top-level folder and run the sample with JDK 21. Gradle downloads the external dependencies on first use. No Android SDK, account or API key is needed for this sample.

```sh
./gradlew -p samples/market-reader run --args="BTCUSDT 5 USD_M"
```

**Build from source.** To rebuild all publications, use JDK 21, the Android SDK with platform 37 and the included Gradle wrapper. Set `ANDROID_HOME` to your SDK directory.

```sh
git clone --branch v0.1.0 https://github.com/KaBoom420/binance-kmp-connector.git
cd binance-kmp-connector
./gradlew publishAllPublicationsToStagingRepository
./gradlew -p samples/market-reader run --args="BTCUSDT 5 USD_M"
```

For inverse contracts, try `BTCUSD_PERP 5 COIN_M`. The [runnable sample](samples/market-reader/src/main/kotlin/Main.kt) prints the bid and ask, then five aggregate trades and their source.

### Use it in another Kotlin project

The starter ZIP and the source build both provide a local Maven repository under `build/staging`. Point Gradle at its absolute path and keep the usual repositories for transitive dependencies. Maven Central publication is pending.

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
            implementation("io.github.kaboom420:binance-kmp-connector:0.1.0")
        }
    }
}
```

## Choose an API

| What you need | Entry point | Behavior |
| --- | --- | --- |
| Recent trades, quotes, candles and funding | `market` | Typed results with rate-limit counters |
| Raw or combined streams | `streams.events`, `streams.combined` | Partitions subscriptions by route and closes sockets on cancellation |
| Consecutive aggregate trades | `tradeFeed` | Deduplicates IDs, marks REST replays and stops at unresolved gaps |
| A synchronized book | `orderBook`, `watchOrderBook` | Checks update IDs and refreshes the snapshot on the active socket when the verified range runs out |
| Demo batch orders | `batches` | Per-item acknowledgments, rejections and uncertain results |
| Order updates | `streams.orderUpdates` | Distinguishes the last fill from cumulative volume |
| Other REST operations | `request(Endpoint, …)` | 164 product-specific routes with fixed hosts, verbs and authentication |

For a multi-symbol feed, see [a watchlist of 50 symbols](docs/streams.md#a-watchlist-of-50-symbols). For a recorder, start with [durable checkpoints and gap recovery](docs/streams.md#resume-an-aggregate-trade-recorder). Each [batch result](docs/batches.md#place-and-inspect-every-result) preserves the input index, including partial failures.

## Targets

| Kotlin target | Network engine | Runtime |
| --- | --- | --- |
| JVM | OkHttp | Java 17+ |
| Android | OkHttp | API 26+ with the app's Internet permission |
| Linux x64 | Curl | Kotlin/Native |
| macOS arm64, iOS arm64, iOS Simulator arm64 | Darwin | Apple Silicon and iOS devices |
| JS, Wasm JS | Ktor JS | Node.js and browsers with Fetch and WebSocket support |

Browser requests depend on CORS and local network access. Keep API secrets on trusted servers. The connector does not load environment variables, files or credentials on its own.

## Build and test

```sh
./gradlew check
./gradlew publicApiTest
./gradlew streamSoakTest -PsoakSeconds=600
./gradlew dokkaGenerate
```

`check` runs deterministic tests for enabled host targets and checks the public ABI. The network tasks are opt-in and use only keyless endpoints. The [API reference](https://github.com/KaBoom420/binance-kmp-connector/releases/download/v0.1.0/binance-kmp-connector-0.1.0-dokka.zip) includes the complete HTML site. For local search and navigation, [serve the generated documentation](docs/testing.md#build-locally) on localhost. See the [test matrix](docs/testing.md) for platform prerequisites, device checks and known limits.

## Project map

- [Public API and wire models](src/commonMain/kotlin/io/github/kaboom420/binance) · shared Kotlin code
- [Compiled examples](src/commonTest/kotlin/io/github/kaboom420/binance/Examples.kt) · examples used by Dokka and the test suite
- [Market reader](samples/market-reader) · a separate JVM project consuming the staged artifacts
- [Release notes](CHANGELOG.md) · changes and limitations by version

## Scope and license

This is an unofficial Futures client. Spot, Options, the request/response WebSocket trading API and live order placement are outside this release. The connector provides data and transport, with no trading strategy or background service.

[Apache License 2.0](LICENSE) · [Notice and upstream attribution](NOTICE) · [Binance MIT license](licenses/Binance-MIT.txt) · [Third-party notices](THIRD-PARTY-NOTICES.txt)
