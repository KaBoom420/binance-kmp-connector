# Binance API reference snapshot

[Products](../docs/products.md) · [Access](../docs/access.md) · [Verification](../docs/testing.md) · [Binance Developer Docs](https://developers.binance.com/en/docs/catalog)

On 19 December 2026 we checked **49 published schemas** covering **38 products**. Each operation has a named Kotlin binding, request metadata and a link to the corresponding Binance reference. The library ships the Kotlin code. Applications do not need Python, a generator or access to the documentation site at runtime.

| Surface | Count | Kotlin entry point |
| --- | ---: | --- |
| REST | 954 | `client.spot.aggTrades("BTCUSDT", limit = 3)` |
| WebSocket RPC | 85 | `client.spot.withWebSocket { tradesAggregate("BTCUSDT", limit = 3) }` |
| Stream | 100 | `client.stream(Channels.spot.aggTrade("BTCUSDT"))` |

A product, surface and case-sensitive operation ID together identify a binding. One stream template counts once across all symbols. The [Futures helper routes](../docs/coverage.md) overlap these totals. The generated methods expose 3,735 parameter positions, including repeated field names across operations. Replies retain the original JSON. Nested arrays and objects remain JSON values. The [typed Futures client](../docs/streams.md#typed-futures-streams) adds domain models and recovery.

## Inspect a method offline

```kotlin
import io.github.kaboom420.binance.*

fun describeSpotTrades() {
    val operation = requireNotNull(
        BinanceCatalog.find(BinanceProduct.SPOT, ApiSurface.REST, "aggTrades")
    )
    println(operation.documentationUrl)
    println(operation.security)
    for (field in operation.parameters) {
        println("${field.name}  ${field.kotlinType}  required=${field.required}")
    }
}
```

## Read the manifests

- [sources.tsv](sources.tsv) lists each product, API family, operation count, source URL and SHA-256 digest. The URLs can change content even if the version in the URL stays the same.
- [operations.tsv](operations.tsv) stores the protocol facts used for code generation. `verb` and `route` describe the request. `group` selects a reference section. `auth` describes the authentication contract. `timing` marks a managed timestamp in a query (`q`) or body (`b`), with `W` when the schema has a receive window. `encoding` selects query, form or JSON serialization.
- `fields` uses `location.name:Type`. Locations are `p` for path, `q` for query, `b` for body and `h` for header. A trailing `?` denotes a schema-optional field. An operation can require additional fields depending on the order type or account. `choices` lists advertised enum values. A dash denotes an absent section.
- `permission` is a connector policy reviewed separately from the Binance specification. A primary grant can require additional permissions depending on specific arguments. Read [the access guide](../docs/access.md) before signing any request.
- [fields.tsv](fields.tsv) contains the English parameter glossary used by KDoc. The original Binance schemas and documentation pages remain upstream.

## Reproduce the checks

From the repository root, use Python 3.9 or later for the tools. The first command checks the committed Kotlin files and product table with no network access. The second requires local copies of the 49 published schemas and PyYAML. Save each file from the source manifest under a distinct name ending in `.yaml` in one directory. The verifier identifies files by digest.

```sh
python3 tools/generate.py --check
python3 tools/verify_binance_schemas.py /path/to/binance-schemas
./gradlew jvmTest dokkaGenerate
python3 tools/verify_docs.py
```

[The schema checker](../tools/verify_binance_schemas.py) verifies identities, request methods, routes, authentication metadata, field names, types, required flags and enum values. It rejects missing or changed snapshots. To update the library, review upstream changes, edit the manifests, run `python3 tools/generate.py` and inspect the resulting code and public ABI. Recheck permissions, actual wire behavior and [test coverage](../docs/testing.md) before release.

## Scope

This snapshot measures the JSON API bindings published in those 49 schemas. A schema can describe partner-only functionality. It grants no account entitlements or sandbox credentials. The connector does not implement protocols or separate service APIs outside this snapshot, such as FIX or binary SBE feeds. Tests on public endpoints cannot validate private trading, access approval or undocumented server behavior.
