import io.github.kaboom420.binance.BinanceConfig
import io.github.kaboom420.binance.BinanceException
import io.github.kaboom420.binance.BinanceFutures
import io.github.kaboom420.binance.Product
import io.github.kaboom420.binance.Symbol
import io.github.kaboom420.binance.tradeFeed
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** No credentials. Usage: BTCUSDT 5 USD_M or BTCUSD_PERP 5 COIN_M. */
fun main(args: Array<String>) = runBlocking {
    val product = args.getOrNull(2)?.let(Product::valueOf) ?: Product.USD_M
    val fallback = if (product == Product.COIN_M) "BTCUSD_PERP" else "BTCUSDT"
    val symbol = Symbol(args.getOrNull(0)?.uppercase() ?: fallback)
    val count = args.getOrNull(1)?.toInt() ?: 5
    require(count in 1..1_000) { "Choose between 1 and 1000 trades" }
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
