import io.github.kaboom420.binance.BinanceClient
import io.github.kaboom420.binance.BinanceConfig
import io.github.kaboom420.binance.Channels
import io.github.kaboom420.binance.BinanceException
import io.github.kaboom420.binance.BinanceFutures
import io.github.kaboom420.binance.Product
import io.github.kaboom420.binance.Symbol
import io.github.kaboom420.binance.tradeFeed
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Public reads only. Choose SPOT, SPOT_RPC, USD_M or COIN_M as the third argument. */
fun main(args: Array<String>) = runBlocking {
    val market = args.getOrNull(2)?.uppercase() ?: "SPOT"
    val fallback = if (market == "COIN_M") "BTCUSD_PERP" else "BTCUSDT"
    val symbol = Symbol(args.getOrNull(0)?.uppercase() ?: fallback)
    val count = args.getOrNull(1)?.toInt() ?: 5
    require(count in 1..1_000) { "Choose between 1 and 1000 trades" }
    if (market == "SPOT" || market == "SPOT_RPC") {
        withTimeout(60.seconds) { readSpot(symbol.value, count, market == "SPOT_RPC") }
        return@runBlocking
    }
    require(market == "USD_M" || market == "COIN_M") { "Use SPOT, SPOT_RPC, USD_M or COIN_M" }
    val product = Product.valueOf(market)
    BinanceFutures(BinanceConfig(product)).use { api ->
        try {
            withTimeout(60.seconds) {
                val quote = api.market.bookTicker(symbol).data
                println("$product $symbol    bid ${quote.bidPrice}    ask ${quote.askPrice}")
                println("AGGREGATE ID    TAKER    PRICE    QUANTITY    SOURCE")
                api.tradeFeed(symbol) { notice ->
                    println("Reconnecting in ${notice.delay}    attempt ${notice.attempt}")
                }.take(count).collect { event ->
                    val t = event.trade
                    println("${t.id}    ${t.aggressor}    ${t.price}    ${t.quantity}    ${event.source}")
                }
            }
        } catch (gap: BinanceException.TradeGap) {
            System.err.println("Cannot establish continuity from ${gap.expectedId} for ${gap.symbol}")
            throw gap
        }
    }
}

private suspend fun readSpot(symbol: String, count: Int, rpc: Boolean) {
    BinanceClient().use { client ->
        val quote = client.spot.tickerBookTicker(symbol = symbol).data.jsonObject
        println("SPOT $symbol    bid ${quote.field("bidPrice")}    ask ${quote.field("askPrice")}")
        println("AGGREGATE ID    TAKER    PRICE    QUANTITY    SOURCE")
        if (rpc) {
            client.spot.withWebSocket {
                val recent = tradesAggregate(symbol, limit = count)
                recent.result.jsonArray.forEach { printTrade(it.jsonObject, "RPC") }
            }
        } else {
            client.stream(Channels.spot.aggTrade(symbol)).take(count).collect {
                printTrade(it.data.jsonObject, "WEBSOCKET")
            }
        }
    }
}

private fun JsonObject.field(name: String): String = getValue(name).jsonPrimitive.content

private fun printTrade(row: JsonObject, source: String) {
    val taker = if (row.field("m").toBooleanStrict()) "SELL" else "BUY"
    println("${row.field("a")}    $taker    ${row.field("p")}    ${row.field("q")}    $source")
}
