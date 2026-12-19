# Module Binance KMP Connector

An independent Kotlin Multiplatform library for Binance REST, WebSocket requests and live data streams. [io.github.kaboom420.binance.BinanceClient] provides the product APIs. [io.github.kaboom420.binance.FuturesApi] provides typed market data, order book synchronization, trade recovery and per-order batch results.

## Find a method

1. Open the [product catalogue](https://github.com/KaBoom420/binance-kmp-connector/blob/v0.3.0/docs/products.md) or search for a symbol such as `aggTrades`.
2. Follow the official Binance link in the method documentation for weight limits, allowed combinations of parameters and response fields.
3. For live streams, choose a topic in [io.github.kaboom420.binance.Channels] and collect [io.github.kaboom420.binance.BinanceClient.stream]. For request and response, open a scoped session with [io.github.kaboom420.binance.SpotApi.withWebSocket].
4. For futures recording, see [io.github.kaboom420.binance.FuturesApi.tradeFeed] and [io.github.kaboom420.binance.FuturesApi.watchOrderBook]. Review the [batch order guide](https://github.com/KaBoom420/binance-kmp-connector/blob/v0.3.0/docs/batches.md) for partial outcomes.

## Trading permissions

Clients block production orders by default. Providing keys alone does not change this. See the [access guide](https://github.com/KaBoom420/binance-kmp-connector/blob/v0.3.0/docs/access.md) for Demo, live order entry and separate permissions for other changes. A client cannot grant server-side privileges or partner access.

BINANCE is a trademark of Binance Holdings Limited. This independent project is unaffiliated with Binance. [Trademark notice](https://github.com/KaBoom420/binance-kmp-connector/blob/v0.3.0/TRADEMARKS.md) · [License](https://github.com/KaBoom420/binance-kmp-connector/blob/v0.3.0/LICENSE)

# Package io.github.kaboom420.binance

REST functions suspend and return [io.github.kaboom420.binance.BinanceResponse]. Product methods preserve original response fields as JSON. Typed futures models retain price and quantity precision with [io.github.kaboom420.binance.Decimal]. [io.github.kaboom420.binance.RpcReply] matches one WebSocket request by ID. Subscriptions start on collection and close on cancellation. See [io.github.kaboom420.binance.BinanceException] for rejected requests, unknown outcomes and stream gaps.
