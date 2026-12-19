package io.github.kaboom420.binance

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

internal val fixedClock = object : Clock {
    override fun now(): Instant = Instant.fromEpochMilliseconds(1_700_000_000_123)
}

internal val futuresProducts = listOf(BinanceProduct.USD_FUTURES, BinanceProduct.COIN_FUTURES)

internal fun usdRest(id: String): ApiOperation =
    BinanceCatalog.require(BinanceProduct.USD_FUTURES, ApiSurface.REST, id)

internal fun demo(): ApiConfig = ApiConfig(
    Environment.DEMO, Credentials("test-only-api-key", "test-only-signing-material"), clock = fixedClock,
)

internal class Tape : Transport {
    val requests = mutableListOf<Request>()
    val sockets = mutableListOf<String>()
    var closed = 0
    var reply: (Request) -> Reply = { Reply(200, "{}", emptyMap()) }
    var messages: (String) -> Flow<String> = { emptyFlow() }

    override suspend fun execute(request: Request): Reply {
        requests += request
        return reply(request)
    }

    override fun socket(url: String): Flow<String> {
        sockets += url
        return messages(url)
    }

    override fun close() {
        closed++
    }
}

internal val btc: Symbol = Symbol("BTCUSDT")
internal val inverse: Symbol = Symbol("BTCUSD_PERP")
