package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject

private data class Expected(
    val product: BinanceProduct,
    val id: String,
    val method: Verb,
    val path: String,
    val auth: ApiSecurity,
) {
    val operation: ApiOperation get() = BinanceCatalog.require(product, ApiSurface.REST, id)
}

private val inventory = contracts.map { line ->
    val (product, id, verb, path, auth) = line.trim().split(' ')
    Expected(BinanceProduct.valueOf(product), id, Verb.valueOf(verb), path, ApiSecurity.valueOf(auth))
}

class FuturesCatalogTest {
    @Test
    fun catalogueHasNoDuplicatesOrUnlistedRoutes() {
        assertEquals(165, inventory.size)
        assertEquals(inventory.size, inventory.distinctBy { Triple(it.product, it.method, it.path) }.size)
        assertEquals(inventory.size, inventory.distinctBy { it.product to it.id }.size)
        val catalog = BinanceCatalog.operations.filter { it.product in futuresProducts && it.surface == ApiSurface.REST }
        assertEquals(catalog.toSet(), inventory.map { it.operation }.toSet())
    }

    @Test
    fun everySupportedRouteUsesExpectedHostVerbPathAndAuth() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { client ->
            for (spec in inventory) {
                val host = if (spec.product == BinanceProduct.USD_FUTURES) "demo-fapi" else "demo-dapi"
                val operation = spec.operation
                assertEquals(spec.auth, operation.security, spec.id)
                val params = operation.testValues()
                val before = params.toMap()
                client.request(operation, params)
                assertEquals(before, params.toMap())
                val req = tape.requests.last()
                assertEquals(spec.method, req.verb, spec.id)
                assertEquals("https://$host.binance.com${spec.path}", req.url.substringBefore('?'), spec.id)
                val expectedKey = if (spec.auth == ApiSecurity.PUBLIC) null else "test-only-api-key"
                assertEquals(expectedKey, req.key, spec.id)
                val wire = req.url.substringAfter('?', "") + req.body.orEmpty()
                assertEquals(spec.auth == ApiSecurity.SIGNED, "signature=" in wire, spec.id)
                assertEquals(spec.auth == ApiSecurity.SIGNED, "timestamp=1700000000123" in wire, spec.id)
                assertTrue("test-only" !in wire)
                if (spec.auth == ApiSecurity.SIGNED) {
                    assertEquals(1, wire.split("signature=").size - 1)
                    val signedPart = wire.substringBeforeLast("&signature=")
                    assertEquals(sign("test-only-signing-material", signedPart), wire.substringAfterLast('='), spec.id)
                }
            }
            assertEquals(inventory.size, tape.requests.size)
        }
    }

    @Test
    fun mutationsAndMissingCredentialsCannotReachProduction() = runTest {
        val tape = Tape()
        BinanceClient(ApiConfig(credentials = demo().credentials), tape).use { client ->
            inventory.filter { it.auth == ApiSecurity.SIGNED && it.method != Verb.GET }.forEach { spec ->
                val error = assertFailsWith<BinanceException.AccessDenied> {
                    client.request(spec.operation, spec.operation.testValues())
                }
                assertEquals(spec.operation, error.operation)
                assertEquals(spec.operation.permission, error.permission)
            }
        }
        BinanceClient(ApiConfig(environment = Environment.DEMO), tape).use { client ->
            inventory.filter { it.auth != ApiSecurity.PUBLIC }.forEach { spec ->
                assertFailsWith<IllegalArgumentException> {
                    client.request(spec.operation, spec.operation.testValues())
                }
            }
        }
        assertTrue(tape.requests.isEmpty())
    }

    @Test
    fun requiredAndConditionalParametersAreCheckedBeforeDispatch() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { client ->
            for (spec in inventory) {
                val operation = spec.operation
                val params = operation.testValues()
                val required = operation.parameters.filter { it.required }.map { setOf(it.name) }
                val either = when (operation.id) {
                    "queryOrder", "queryCurrentOpenOrder", "cancelOrder" -> listOf(setOf("orderId", "origClientOrderId"))
                    "modifyOrder" -> listOf(setOf("orderId", "origClientOrderId"), setOf("price", "priceMatch"))
                    "cancelMultipleOrders" -> listOf(setOf("orderIdList", "origClientOrderIdList"))
                    "cancelAlgoOrder", "queryAlgoOrder" -> listOf(setOf("algoId", "clientAlgoId"))
                    "sendQuoteRequest" -> listOf(setOf("fromAmount", "toAmount"))
                    "orderStatus" -> listOf(setOf("quoteId", "orderId"))
                    else -> emptyList()
                }
                for (omit in required + either) {
                    assertFailsWith<IllegalArgumentException>("$operation / $omit") {
                        client.request(operation, JsonObject(params - omit))
                    }
                }
            }
        }
        assertTrue(tape.requests.isEmpty())
    }
}
