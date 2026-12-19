package io.github.kaboom420.binance

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

internal fun arguments(vararg fields: Pair<String, Any?>): JsonObject = JsonObject(buildMap {
    for ((name, value) in fields) {
        this[name] = when (value) {
            null -> continue
            is JsonElement -> value
            is String -> JsonPrimitive(value)
            is Decimal -> JsonPrimitive(value.text)
            is Number -> JsonPrimitive(value)
            is Boolean -> JsonPrimitive(value)
            is ListenKey -> JsonPrimitive(value.value)
            else -> error("Unexpected generated argument type")
        }
    }
})

internal fun JsonElement.wireText(): String = if (this is JsonPrimitive) content else toString()

private fun ApiParameter.accepts(value: JsonElement): Boolean {
    if (value === JsonNull) return false
    val primitive = value as? JsonPrimitive
    return when (kotlinType) {
        "JsonObject" -> value is JsonObject
        "JsonArray" -> value is JsonArray
        "Int" -> primitive?.intOrNull != null
        "Long" -> primitive?.longOrNull != null
        "Boolean" -> primitive?.booleanOrNull != null
        "Decimal" -> primitive != null && isDecimal(primitive.content)
        "String", "ListenKey" -> primitive != null && primitive.isString && (!required || primitive.content.isNotBlank())
        else -> false
    }
}

private fun isDecimal(value: String): Boolean = try {
    Decimal(value)
    true
} catch (_: IllegalArgumentException) {
    false
}

internal fun ApiConfig.validate(operation: ApiOperation, parameters: JsonObject) {
    requireAccess(operation)
    for ((name, value) in parameters) {
        val field = requireNotNull(operation.parameter(name)) { "Unexpected or reserved parameter for $operation" }
        require(field.accepts(value)) { "Invalid field ${field.name} for $operation" }
    }
    for (field in operation.parameters) {
        require(!field.required || field.name in parameters) { "$operation requires ${field.name}" }
    }
    if (operation.permission == ProductionPermission.TRADING) {
        val effect = parameters["sideEffectType"]?.wireText()
        if (effect != null && effect != "NO_SIDE_EFFECT") requireAccess(operation, ProductionPermission.CREDIT)
        // Prediction orders may request a separate transfer before the trade.
        if ("fundTransferAmount" in parameters) requireAccess(operation, ProductionPermission.TRANSFERS)
    }
    if (operation.surface == ApiSurface.REST &&
        (operation.product == BinanceProduct.USD_FUTURES || operation.product == BinanceProduct.COIN_FUTURES)
    ) validateFuturesArguments(operation, parameters)
    if (operation.route.endsWith("/batchOrders")) validateBatchArguments(operation, parameters)
}

private fun validateBatchArguments(operation: ApiOperation, values: JsonObject) {
    if (operation.product == BinanceProduct.OPTIONS) {
        if (operation.verb == Verb.POST) {
            val rows = values.getValue("orders") as JsonArray
            require(rows.size in 1..10 && rows.all { it is JsonObject }) { "Expected 1–10 option orders" }
        } else {
            require(listOf("orderIds", "clientOrderIds").any { (values[it] as? JsonArray)?.isNotEmpty() == true }) {
                "Provide at least one option order reference"
            }
        }
        return
    }
    validateBatch(requireNotNull(operation.verb), values)
}

// Some conditional fields are optional in the upstream schema. Enforce these invariants
// for both generated methods and descriptor-based calls before touching the network.
private fun validateFuturesArguments(operation: ApiOperation, parameters: JsonObject) {
    fun present(name: String): Boolean = !parameters[name]?.wireText().isNullOrBlank()
    fun requireEither(first: String, second: String) {
        require(present(first) || present(second)) { "$operation requires $first or $second" }
    }
    when (operation.id) {
        "queryOrder", "queryCurrentOpenOrder", "cancelOrder" -> requireEither("orderId", "origClientOrderId")
        "modifyOrder" -> {
            requireEither("orderId", "origClientOrderId")
            requireEither("price", "priceMatch")
        }
        "queryAlgoOrder", "cancelAlgoOrder" -> requireEither("algoId", "clientAlgoId")
        "orderStatus" -> requireEither("orderId", "quoteId")
        "sendQuoteRequest" -> requireEither("fromAmount", "toAmount")
    }
}
