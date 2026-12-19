package io.github.kaboom420.binance

import kotlinx.coroutines.channels.Channel as Queue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class MemorySocket : Duplex {
    val sent = mutableListOf<String>()
    val incoming = Queue<String>(Queue.UNLIMITED)
    var onSend: suspend (String) -> Unit = {}
    var closed = false
    var pings = 0

    override suspend fun send(text: String) {
        check(!closed)
        sent += text
        onSend(text)
    }

    override suspend fun receive(): String = incoming.receive()

    override suspend fun ping() {
        check(!closed)
        pings++
    }

    fun enqueue(text: String) {
        incoming.trySend(text).getOrThrow()
    }

    override fun close() {
        closed = true
        incoming.close()
    }
}

internal class SocketTape : Transport {
    val connections = mutableListOf<MemorySocket>()
    val urls = mutableListOf<String>()
    val headers = mutableListOf<String?>()
    var setup: MemorySocket.(String) -> Unit = {}
    var closed = false

    override suspend fun connect(url: String, key: String?): Duplex {
        check(!closed)
        urls += url
        headers += key
        return MemorySocket().also {
            connections += it
            it.setup(url)
        }
    }

    override suspend fun execute(request: Request): Reply = error("Unexpected HTTP request")
    override fun socket(url: String): Flow<String> = emptyFlow()
    override fun close() {
        closed = true
        connections.forEach(MemorySocket::close)
    }
}

// Use only with a recording transport. The keys, signatures and account data are synthetic.
internal fun allTestPermissions(): ProductionAccess = ProductionAccess.allow(
    ProductionPermission.TRADING,
    *ProductionPermission.entries.filterNot { it == ProductionPermission.TRADING }.toTypedArray(),
)

internal fun localConfig(access: ProductionAccess = ProductionAccess.READ_ONLY): ApiConfig = ApiConfig(
    credentials = Credentials("test-only-api-key", "test-only-signing-material"),
    productionAccess = access,
    clock = fixedClock,
    kyc = KycCredentials("test-only-business", "test-only-identity-material"),
    fastApi = FastApiToken("test-only-bearer"),
)

internal fun typedValue(field: ApiParameter): JsonElement {
    val option = field.allowedValues.firstOrNull()
    return when (field.kotlinType) {
        "Long" -> JsonPrimitive(123L)
        "Int" -> JsonPrimitive(option?.toIntOrNull() ?: 5)
        "Boolean" -> JsonPrimitive(true)
        "Decimal" -> JsonPrimitive("1.2500")
        "JsonObject" -> buildJsonObject { put("example", "synthetic") }
        "JsonArray" -> when (field.name) {
            "orders", "batchOrders" -> JsonArray(listOf(buildJsonObject {
                put("symbol", "BTCUSDT")
                put("side", "BUY")
                put("type", "LIMIT")
                put("quantity", "1")
                put("price", "100")
                put("orderId", 42)
            }))
            "orderIdList", "orderIds", "accountIds", "subUserIds" -> JsonArray(listOf(JsonPrimitive(42)))
            else -> JsonArray(listOf(JsonPrimitive("BTCUSDT")))
        }
        else -> JsonPrimitive(option ?: when (field.name) {
            "symbol", "pair", "underlying" -> "BTCUSDT"
            "lang" -> "en"
            "listenKey" -> "test-only-listen-key"
            "marketId" -> "234"
            "expirationDate" -> "261225"
            "contractType" -> "perpetual"
            "interval" -> "1m"
            "updateSpeed" -> "100ms"
            "sideEffectType" -> "NO_SIDE_EFFECT"
            "side" -> "BUY"
            "type" -> "LIMIT"
            else -> "test"
        })
    }
}

internal fun ApiOperation.testValues(): JsonObject = buildJsonObject {
    for (field in parameters) {
        if (field.name == "origClientOrderIdList") continue
        put(field.name, typedValue(field))
    }
}
