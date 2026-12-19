[Home](../README.md) / Testing &nbsp; · &nbsp; [WebSockets](streams.md) &nbsp; · &nbsp; [Batch orders](batches.md) &nbsp; · &nbsp; [Coverage](coverage.md)

# Verification guide

The default suite uses deterministic examples, simulated exchange replies and local loopback servers. The network tasks below only read public data. None of the test tasks require API credentials, open a private session or send orders to an exchange.

## Release matrix

The following checks were run for 0.2.0. Counts refer to test cases in each run, so a shared test appears on multiple targets.

| Target | Runtime used | Tests and coverage |
| --- | --- | --- |
| JVM | Linux, JDK 21, OkHttp | 78 shared and 8 JVM-specific tests. 22 separate public tests plus 3 with `-Plive=true`. |
| Android host | JVM, OkHttp | 78 shared tests plus 3 public transport checks |
| Android device | Android 14 emulator, API 34 | 78 shared tests plus 3 public transport checks |
| Linux x64 | Kotlin/Native, Curl | 78 shared tests plus 3 public transport checks |
| macOS arm64 | Apple Silicon, Darwin | 78 shared tests plus 3 public transport checks |
| iOS Simulator arm64 | Booted iOS simulator, Darwin | 78 shared tests plus 3 public transport checks |
| iOS arm64 | Kotlin/Native | Compiled. No physical iPhone test. |
| JavaScript | Node.js and headless Chrome | 78 shared tests plus 3 public transport checks in each runtime |
| Wasm JS | Node.js and headless Chrome | 78 shared tests plus 3 public transport checks in each runtime |

The [common suite](../src/commonTest/kotlin/io/github/kaboom420/binance) includes signing vectors, every catalogue binding, cancellation, input validation, sequence gaps, out-of-range order books, malformed responses, partial batch outcomes, order updates and compiled Dokka examples. The [public transport checks](../src/publicTest/kotlin/io/github/kaboom420/binance/PublicEngineTest.kt) read a BTCUSDT Futures depth snapshot and best quote, then verify Spot aggregate trades via REST, RPC and a stream.

## Build locally

Use JDK 21, Android SDK platform 37 and the included Gradle wrapper. Set `ANDROID_HOME` to the SDK root. Gradle can download toolchains, JavaScript dependencies and native libraries on the first run. A local Chrome installation is required for browser tests. Set `CHROME_BIN` if the browser is outside the usual search path.

```sh
python3 tools/generate.py --check
./gradlew jvmTest checkKotlinAbi
./gradlew check
./gradlew dokkaGenerate
python3 tools/verify_docs.py
```

`check` runs supported host tests and compares the JVM, Android and KLIB ABI against [the checked-in baseline](../api). The available native runtimes depend on the host. Review ABI changes before intentionally regenerating baselines with `updateKotlinAbi`. Dokka treats undocumented public declarations and documentation warnings as build failures. The [documentation check](../tools/verify_docs.py) compares the coverage table with the test fixtures, verifies all 1,139 Binance deep links in the generated HTML and checks local links and source line numbers. [Schema verification](../catalog/README.md#reproduce-the-checks) is a separate offline check using the exact pinned Binance files. To preview the API with sidebar navigation and search, run `python3 -m http.server 8000 --bind 127.0.0.1 --directory build/dokka/html` and open `http://127.0.0.1:8000/`. Some browsers restrict loading a local search index directly from disk.

The [toolchain versions](../gradle/libs.versions.toml) and wrapper version are pinned. The library produces Java 17 bytecode. See the [Kotlin Multiplatform compatibility guide](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html) and the [Ktor engine matrix](https://ktor.io/docs/client-engines.html) when changing targets.

## Exercise public endpoints

```sh
./gradlew publicApiTest
./gradlew streamSoakTest -PsoakSeconds=600
```

- `publicApiTest` uses the JVM transport. It queries the 59 public REST routes in the typed Futures client, exercises the typed market helpers and waits for regularly changing USDⓈ-M and COIN-M streams. Additional checks include demo market data, a checkpoint replay, [interrupted trade and depth feeds](../src/jvmTest/kotlin/io/github/kaboom420/binance/PublicRecoveryTest.kt), mark prices per active contract, depth reconstruction and a 50-symbol watchlist. Regional access, rate limits and quiet markets can affect results.
- [Additional product tests](../src/jvmTest/kotlin/io/github/kaboom420/binance/PublicCatalogTest.kt) compare Spot REST and concurrent RPC replies by trade ID, subscribe to Spot and Futures streams, query Options and Alpha, check Wallet system status and Portfolio Margin connectivity, and use public Spot Demo endpoints. Use `./gradlew -Plive=true publicApiTest` to include the three common transport tests.
- `streamSoakTest` listens to aggregate trades and local depth for BTCUSDT and BTCUSD_PERP. It checks consecutive aggregate IDs, ten levels per side, increasing book IDs within each sequence and recent activity at the deadline. The duration defaults to 600 seconds and accepts 30 through 86,400. The report separates REST replays, in-place snapshot refreshes and socket reconnects.
- Scheduled notifications and liquidations can remain silent for the entire test window. The common tests verify their route names. No claim is made that every rare event was observed live.

## Test individual engines

Choose the tasks appropriate to the host. The `live` property adds three public tests to the common suite. JVM network tests have their own `publicApiTest` task.

```sh
# Linux, web and Android host
./gradlew -Plive=true linuxX64Test jsNodeTest wasmJsNodeTest jsBrowserTest wasmJsBrowserTest testAndroidHostTest

# Use a dedicated Android emulator with network access
./gradlew -Plive=true connectedAndroidDeviceTest

# Apple Silicon with Xcode and an installed simulator runtime
./gradlew macosArm64Test iosSimulatorArm64Test compileKotlinIosArm64
./gradlew -Plive=true macosArm64Test linkDebugTestIosSimulatorArm64
```

For iOS network tests, run the linked test executable in a fully booted simulator. Pass the UDID of a test simulator you control as `SIMULATOR_UDID`. Wait for its network and certificate services to be ready.

```sh
xcrun simctl bootstatus "$SIMULATOR_UDID" -b
xcrun simctl spawn "$SIMULATOR_UDID" "$PWD/build/bin/iosSimulatorArm64/debugTest/test.kexe"
```

An unbooted simulator can fail certificate validation even when the offline tests pass. Leave TLS verification enabled. Browser tests are also subject to CORS, the local proxy and the browser's network policy.

## Verify the packaged library

The [starter ZIP](https://github.com/KaBoom420/binance-kmp-connector/releases/download/v0.2.0/binance-kmp-connector-0.2.0-starter.zip) contains the tagged source tree and a prebuilt local repository. To verify the download on Linux, put [SHA256SUMS](https://github.com/KaBoom420/binance-kmp-connector/releases/download/v0.2.0/SHA256SUMS) beside the archive and run `sha256sum --check --ignore-missing SHA256SUMS`. On macOS, compare `shasum -a 256 binance-kmp-connector-0.2.0-starter.zip` with the matching line in that file. Extract it and skip the first command below to check the packaged files before rebuilding.

```sh
./gradlew publishAllPublicationsToStagingRepository
python3 tools/verify_publication.py
./gradlew -p samples/market-reader run --args="BTCUSDT 5 USD_M"
```

Staging writes only to `build/staging`. The [verification script](../tools/verify_publication.py) uses Python 3.9 or later and its standard library. It checks the root component and eight target publications, including Gradle metadata, checksums, sources and HTML documentation. The sample resolves the actual JVM publication from staging and reads public quotes.

## Limits of these checks

- Local test transports exercise [954 REST bindings](../src/commonTest/kotlin/io/github/kaboom420/binance/CatalogTest.kt), [85 WebSocket RPC commands](../src/commonTest/kotlin/io/github/kaboom420/binance/RpcTest.kt) and [100 stream templates](../src/commonTest/kotlin/io/github/kaboom420/binance/TopicTest.kt). These tests check dispatch and protocol handling. They do not prove that the exchange will accept each parameter combination.
- Private REST requests and user-data streams are tested with synthetic credentials and fixtures. No authenticated trade or account test has been executed against Binance.
- The [loopback HTTP suite](../src/jvmTest/kotlin/io/github/kaboom420/binance/BatchTransportTest.kt) checks the encoded payload received by the server and guards against repeated writes on redirects and retry hints. This transport-level check runs on JVM OkHttp. Other engines share the connector's no-retry logic and have separate public connectivity tests.
- The [loopback WebSocket suite](../src/jvmTest/kotlin/io/github/kaboom420/binance/SocketTransportTest.kt) exercises fragmentation, interleaved ping/pong, binary frames, remote closure and local cancellation.
- A successful market-data test cannot establish order execution, authorization, long-term uptime or support for every exchange feature. See [the product catalogue](products.md) for the full binding list and [Futures coverage](coverage.md) for the specialized helpers.
