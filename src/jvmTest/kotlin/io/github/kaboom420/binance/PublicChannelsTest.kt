package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** Only regularly updated channels. A liquidation or a contract change may not happen during a test. */
class PublicChannelsTest {
    @Test
    fun linear() = verify(BinanceProduct.USD_FUTURES, Symbol("BTCUSDT"), Symbol("BTCUSDT"))

    @Test
    fun inverse() = verify(BinanceProduct.COIN_FUTURES, Symbol("BTCUSD_PERP"), Symbol("BTCUSD"))

    private fun verify(product: BinanceProduct, symbol: Symbol, pair: Symbol) = runBlocking {
        val topics = if (product == BinanceProduct.COIN_FUTURES) {
            listOf(
                Channels.coinFutures.aggregateTradeStreams(symbol.value),
                Channels.coinFutures.individualSymbolBookTickerStreams(symbol.value),
                Channels.coinFutures.allBookTickersStream(),
                Channels.coinFutures.diffBookDepthStreams(symbol.value, DepthSpeed.MS_100.wire),
                Channels.coinFutures.partialBookDepthStreams(symbol.value, 5),
                Channels.coinFutures.klineCandlestickStreams(symbol.value, Interval.M1.wire),
                Channels.coinFutures.continuousContractKlineCandlestickStreams(pair.value, "perpetual", Interval.M1.wire),
                Channels.coinFutures.markPriceStream(symbol.value, PriceSpeed.S1.wire),
                Channels.coinFutures.individualSymbolTickerStreams(symbol.value),
                Channels.coinFutures.individualSymbolMiniTickerStream(symbol.value),
                Channels.coinFutures.allMarketTickersStreams(),
                Channels.coinFutures.allMarketMiniTickersStream(),
                Channels.coinFutures.indexPriceStream(pair.value),
                Channels.coinFutures.indexKlineCandlestickStreams(pair.value, Interval.M1.wire),
                Channels.coinFutures.markPriceKlineCandlestickStreams(symbol.value, Interval.M1.wire),
                Channels.coinFutures.diffBookDepthStreams(symbol.value, DepthSpeed.MS_500.wire),
            )
        } else {
            listOf(
                Channels.usdFutures.aggregateTradeStreams(symbol.value),
                Channels.usdFutures.individualSymbolBookTickerStreams(symbol.value),
                Channels.usdFutures.allBookTickersStream(),
                Channels.usdFutures.diffBookDepthStreams(symbol.value, DepthSpeed.MS_100.wire),
                Channels.usdFutures.partialBookDepthStreams(symbol.value, 5),
                Channels.usdFutures.klineCandlestickStreams(symbol.value, Interval.M1.wire),
                Channels.usdFutures.continuousContractKlineCandlestickStreams(pair.value, "perpetual", Interval.M1.wire),
                Channels.usdFutures.markPriceStream(symbol.value, PriceSpeed.S1.wire),
                Channels.usdFutures.individualSymbolTickerStreams(symbol.value),
                Channels.usdFutures.individualSymbolMiniTickerStream(symbol.value),
                Channels.usdFutures.allMarketTickersStreams(),
                Channels.usdFutures.allMarketMiniTickersStream(),
                Channels.usdFutures.rpiDiffBookDepthStreams(symbol.value),
                Channels.usdFutures.assetIndex(),
                Channels.usdFutures.markPriceStreamForAllMarket(),
                Channels.usdFutures.compositeIndexSymbolInformationStreams("BTCDOMUSDT"),
            )
        }
        BinanceClient().use { client ->
            val missing = topics.map { it.publicName }.toMutableSet()
            withTimeoutOrNull(35.seconds) {
                client.stream(topics.first(), *topics.drop(1).toTypedArray()).first { event ->
                    missing.remove(event.topic.publicName)
                    missing.isEmpty()
                }
            }
            assertTrue(missing.isEmpty(), "No live events for $missing")
        }
    }

    @Test
    fun markPriceForEachTradingContract() = runBlocking {
        BinanceClient(ApiConfig()).use { exchange ->
            val api = exchange.coinFutures
            val missing = api.market.exchangeInfo().data.symbols
                .filter { it.pair == "BTCUSD" && it.contractStatus == "TRADING" }
                .map { it.symbol }.toMutableSet()
            assertTrue(missing.isNotEmpty())
            withTimeout(20.seconds) {
                api.pairMarkPrices(Symbol("BTCUSD"), PriceSpeed.S1).first {
                    missing.remove(it.symbol)
                    missing.isEmpty()
                }
                assertEquals(Symbol("BTCUSD_PERP"), api.streams.markPrice(Symbol("BTCUSD_PERP")).first().symbol)
            }
        }
    }

    @Test
    fun liveTradeFeedResumesFromRecentRestCheckpoint() = runBlocking {
        BinanceClient().use { exchange ->
            val api = exchange.usdFutures
            withTimeout(45.seconds) {
                val symbol = Symbol("BTCUSDT")
                val recent = api.market.aggregateTrades(symbol, 5).data
                val checkpoint = recent.first().id
                val trades = api.tradeFeed(symbol, afterId = checkpoint).take(5).toList()
                assertEquals((1..5).map { checkpoint + it }, trades.map { it.trade.id })
                assertEquals(TradeSource.REST, trades.first().source)
                assertEquals(recent[1].price, trades.first().trade.price)
            }
        }
    }
}
