package io.github.kaboom420.binance

import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

internal class CatalogRest(private val config: ApiConfig, private val transport: Transport) {
    fun prepare(operation: ApiOperation, parameters: JsonObject): Request {
        operation.checkRegistration(ApiSurface.REST)
        val host = config.restHost(operation)
        val values = JsonObject(parameters.toMap())
        config.validate(operation, values)
        val query = linkedMapOf<String, JsonElement>()
        val body = linkedMapOf<String, JsonElement>()
        val headers = linkedMapOf<String, String>()
        var path = operation.route
        val credentials = when (operation.security) {
            ApiSecurity.SIGNED, ApiSecurity.API_KEY, ApiSecurity.TIMED_KEY ->
                requireNotNull(config.credentials) { "Exchange credentials required for $operation" }
            ApiSecurity.OAUTH -> {
                val token = requireNotNull(config.fastApi) { "Fast API token required" }
                headers["Authorization"] = "Bearer ${token.token}"
                null
            }
            ApiSecurity.KYC -> {
                val key = requireNotNull(config.kyc) { "KYC credentials required" }
                body["bizEntityKey"] = JsonPrimitive(key.businessKey)
                null
            }
            ApiSecurity.PUBLIC -> null
            else -> error("Invalid REST authentication policy")
        }
        for (field in operation.parameters) {
            val value = values[field.name] ?: continue
            when (field.location) {
                'q' -> query[field.name] = value
                'b' -> body[field.name] = if (operation.encoding == "JSON") asJson(field, value) else value
                'p' -> {
                    val part = value.wireText()
                    require(part.isNotEmpty() && part.all { it in '0'..'9' }) { "Invalid group identifier" }
                    path = path.replace("{${field.name}}", part)
                }
                'h' -> {
                    val locale = value.wireText()
                    require(field.name == "lang" && LOCALE.matches(locale)) { "Invalid locale" }
                    headers[field.name] = locale
                }
                else -> error("Unknown parameter location")
            }
        }
        check('{' !in path && '}' !in path)
        if (operation.timing != "-") {
            val destination = if (operation.timing.first() == 'q') query else body
            if (operation.timing.endsWith('W')) {
                destination["recvWindow"] = JsonPrimitive(config.receiveWindow.inWholeMilliseconds)
            }
            destination["timestamp"] = JsonPrimitive(config.clock.now().toEpochMilliseconds())
        }
        var encoded = encodeParameters(query)
        var payload: String? = when (operation.encoding) {
            "FORM" -> {
                headers["Content-Type"] = "application/x-www-form-urlencoded"
                encodeParameters(body)
            }
            "JSON" -> {
                headers["Content-Type"] = "application/json"
                JsonObject(body).toString()
            }
            else -> null
        }
        when (operation.security) {
            ApiSecurity.SIGNED -> {
                // SAPI markup updates sign the query only. For mixed form requests the signature
                // covers the concatenated query and form bytes without an inserted separator.
                val message = if (operation.product == BinanceProduct.VIP_CAAS && operation.encoding == "JSON") {
                    encoded
                } else {
                    encoded + payload.orEmpty()
                }
                val signature = checkNotNull(credentials).signature(message).encodeURLParameter()
                if (operation.encoding == "FORM" && encoded.isEmpty()) {
                    payload = appendSignature(payload.orEmpty(), signature)
                } else {
                    encoded = appendSignature(encoded, signature)
                }
            }
            ApiSecurity.KYC -> {
                headers["X-SHA2-Signature"] = sign(checkNotNull(config.kyc).signingSecret, checkNotNull(payload))
            }
            else -> Unit
        }
        val url = host + path + if (encoded.isEmpty()) "" else "?$encoded"
        return Request(checkNotNull(operation.verb), url, credentials?.apiKey, headers, payload)
    }

    suspend fun call(operation: ApiOperation, parameters: JsonObject): BinanceResponse<JsonElement> {
        currentCoroutineContext().ensureActive()
        val request = prepare(operation, parameters)
        val reply = transport.executeOnce(request)
        val usage = usage(reply.headers)
        val data = try {
            if (reply.status == 204 && reply.body.isBlank()) JsonNull else parseRestData(reply.body)
        } catch (_: IllegalArgumentException) {
            if (reply.status !in 200..299) throw BinanceException.Rejected(operation, reply.status, null, usage)
            throw BinanceException.Protocol()
        }
        val envelope = data as? JsonObject
        val code = (envelope?.get("code") as? JsonPrimitive)?.intOrNull
        val success = (envelope?.get("success") as? JsonPrimitive)?.booleanOrNull
        if (reply.status !in 200..299 || success == false || (code != null && code < 0)) {
            throw BinanceException.Rejected(operation, reply.status, code, usage)
        }
        return BinanceResponse(data, usage)
    }
}

// The JSON tree parser also accepts bare tokens. Reject plain-text error pages returned
// with HTTP 200 without excluding valid scalar results from partner APIs.
private val JSON_NUMBER: Regex = Regex("""-?(0|[1-9][0-9]*)(\.[0-9]+)?([Ee][+-]?[0-9]+)?""")

private fun parseRestData(body: String): JsonElement = json.parseToJsonElement(body).also { value ->
    if (value is JsonPrimitive && !value.isString && value !== JsonNull) {
        require(value.content == "true" || value.content == "false" || JSON_NUMBER.matches(value.content))
    }
}

private val LOCALE: Regex = Regex("[A-Za-z0-9_-]{1,32}")

private fun asJson(field: ApiParameter, value: JsonElement): JsonElement = when (field.kotlinType) {
    "Int", "Long", "Decimal", "Boolean" -> try {
        json.parseToJsonElement(value.wireText())
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException("Invalid JSON scalar for ${field.name}")
    }
    else -> value
}

private fun encodeParameters(parameters: Map<String, JsonElement>): String =
    parameters.entries.joinToString("&") { (k, v) -> "$k=${v.wireText().encodeURLParameter()}" }

private fun appendSignature(encoded: String, signature: String): String =
    (if (encoded.isEmpty()) "" else "$encoded&") + "signature=$signature"

internal suspend fun Transport.executeOnce(request: Request): Reply = try {
    execute(request)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (problem: BinanceException) {
    throw problem
} catch (_: Exception) {
    currentCoroutineContext().ensureActive()
    // Never propagate an engine exception that may contain the authenticated URL.
    throw BinanceException.Transport()
}
