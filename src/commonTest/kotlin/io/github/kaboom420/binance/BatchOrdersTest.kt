package io.github.kaboom420.binance

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import io.ktor.http.content.OutgoingContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class BatchOrdersTest {
    private val first = BatchOrder.Limit(btc, Side.BUY, "batch/1:x", Decimal("0.001"), Decimal("41000.00"))
    private val next = BatchOrder.Market(btc, Side.SELL, "batch-2", Decimal("0.002"), reduceOnly = true)
    private val change = Amendment(inverse, OrderRef.Exchange(123L), Side.BUY, Decimal("1"), Decimal("10000.1"))

    @Test
    fun onePostContainsOrderedJsonAndOneSignatureEvenWhenOneItemFails() = runTest {
        var requests = 0
        val engine = MockEngine { req ->
            requests++
            assertEquals("POST", req.method.value)
            assertEquals("demo-fapi.binance.com", req.url.host)
            assertEquals("/fapi/v1/batchOrders", req.url.encodedPath)
            assertEquals("test-only-api-key", req.headers["X-MBX-APIKEY"])
            assertTrue(req.url.parameters.isEmpty())
            val fields = parseQueryString((req.body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
            val wire = fields.getAll("batchOrders")!!.single()
            val orders = json.parseToJsonElement(wire).jsonArray
            assertEquals(2, orders.size)
            assertEquals("batch/1:x", orders[0].jsonObject.getValue("newClientOrderId").jsonPrimitive.content)
            assertEquals("41000.00", orders[0].jsonObject.getValue("price").jsonPrimitive.content)
            assertEquals("true", orders[1].jsonObject.getValue("reduceOnly").jsonPrimitive.content)
            assertFalse("price" in orders[1].jsonObject)
            // Independent HMAC vector. This also catches double-encoding, reordering and decimal changes.
            assertEquals(
                "de9acae652e24f1f77ebcbe66077f05ee6837c0ce540842d70291633a0bf847e",
                fields.getAll("signature")!!.single(),
            )
            respond(
                """[{"symbol":"BTCUSDT","orderId":9007199254740993,"status":"NEW","clientOrderId":"batch/1:x"},{"code":-2010,"msg":"rejected"}]""",
                headers = headersOf("X-MBX-ORDER-COUNT-10S", "2"),
            )
        }
        BinanceClient(demo(), KtorTransport(HttpClient(engine) { connectorDefaults() })).use { exchange ->
            val client = exchange.usdFutures
            val response = client.batches.place(listOf(first, next))
            assertEquals(1, requests)
            assertEquals(2L, response.usage.orders["10s"])
            val result = response.data
            assertFalse(result.allAcknowledged)
            assertFalse(result.needsReconciliation)
            val ok = assertIs<BatchItem.Acknowledged>(result.items.first())
            assertEquals(0, ok.index)
            assertEquals(9_007_199_254_740_993L, ok.orderId)
            assertEquals("NEW", ok.status)
            val error = assertIs<BatchItem.Rejected>(result.items.last())
            assertEquals(1, error.index)
            assertEquals(-2010, error.code)
            assertEquals("rejected", error.message)
        }
        engine.close()
    }

    @Test
    fun modifyAndCancelUseCorrectIdsAndDoNotReplayARejection() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.coinFutures
            val orders = client.batches
            val order = """{"symbol":"BTCUSD_PERP","orderId":123,"clientOrderId":"abc"}"""
            val second = """{"symbol":"BTCUSD_PERP","orderId":124,"clientOrderId":"def"}"""
            tape.reply = { Reply(200, "[$order,$second]", emptyMap()) }
            assertTrue(orders.modify(listOf(change, change.copy(reference = OrderRef.Client("def")))).data.allAcknowledged)
            val request = tape.requests.single()
            assertEquals(Verb.PUT, request.verb)
            assertEquals("https://demo-dapi.binance.com/dapi/v1/batchOrders", request.url)
            val payload = requireNotNull(request.body)
            assertTrue(payload.startsWith("batchOrders=%5B"))
            assertTrue("%22orderId%22%3A123" in payload)
            assertTrue("%22origClientOrderId%22%3A%22def%22" in payload)
            val ids = listOf(OrderRef.Exchange(123), OrderRef.Exchange(124))
            assertTrue(orders.cancel(inverse, ids).data.allAcknowledged)
            assertTrue("orderIdList=%5B123%2C124%5D" in tape.requests[1].url)
            assertEquals(Verb.DELETE, tape.requests[1].verb)
            tape.reply = { Reply(200, """[$order,{"code":-2011,"msg":"unknown order"}]""", emptyMap()) }
            val mixed = orders.cancel(inverse, listOf(OrderRef.Client("abc"), OrderRef.Client("def"))).data
            assertTrue("origClientOrderIdList=%5B%22abc%22%2C%22def%22%5D" in tape.requests[2].url)
            assertIs<BatchItem.Acknowledged>(mixed.items[0])
            assertEquals(-2011, assertIs<BatchItem.Rejected>(mixed.items[1]).code)
            assertEquals(3, tape.requests.size)
        }
    }

    @Test
    fun incompleteOrMismatchedRepliesNeverBecomeFalseSuccess() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val wrongId = """{"symbol":"BTCUSDT","orderId":123,"clientOrderId":"other"}"""
            val correct = """{"symbol":"BTCUSDT","orderId":123,"clientOrderId":"batch/1:x"}"""
            for (bad in listOf(
                "[]", "{}", "[$correct]", "[$correct,{},{}]", "[$wrongId,null]", "[{},{}]",
                """[{"symbol":"ETHUSDT","clientOrderId":"batch/1:x","orderId":123},{}]""",
            )) {
                tape.reply = { Reply(200, bad, emptyMap()) }
                val result = client.batches.place(listOf(first, next)).data
                assertTrue(result.needsReconciliation)
                assertFalse(result.allAcknowledged)
                assertEquals(listOf(0, 1), result.items.map { it.index })
                assertTrue(result.items.all { it is BatchItem.Unconfirmed })
            }
            tape.reply = { Reply(200, "[$correct,$wrongId]", emptyMap()) }
            val result = client.batches.place(listOf(first, next)).data
            assertIs<BatchItem.Acknowledged>(result.items[0])
            assertIs<BatchItem.Unconfirmed>(result.items[1])
            tape.reply = { Reply(503, """{"code":-1008}""", emptyMap()) }
            val before = tape.requests.size
            assertFailsWith<BinanceException.Rejected> { client.batches.place(listOf(first)) }
            assertEquals(before + 1, tape.requests.size)
            tape.reply = { throw CancellationException("cancelled") }
            assertFailsWith<CancellationException> { client.batches.place(listOf(first)) }
            assertEquals(before + 2, tape.requests.size)
        }
    }

    @Test
    fun unknownExecutionAndConflictingIdentifiersNeedReconciliation() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val accepted = """{"symbol":"BTCUSDT","orderId":123,"clientOrderId":"batch/1:x","status":"NEW"}"""
            val rejected = """{"code":-2010,"msg":"rejected"}"""
            val pending = """{"code":-1007,"msg":"timeout"}"""
            tape.reply = { Reply(200, "[$accepted,$rejected,$pending]", emptyMap()) }
            val result = client.batches.place(listOf(first, next, next.copy(clientOrderId = "batch-3"))).data
            assertIs<BatchItem.Acknowledged>(result.items[0])
            assertIs<BatchItem.Rejected>(result.items[1])
            assertEquals(-1007, assertIs<BatchItem.Unconfirmed>(result.items[2]).code)
            assertTrue(result.needsReconciliation)
            assertEquals(1, tape.requests.size)
            val same = accepted.replace("batch/1:x", "batch-2")
            val conflict = """{"code":-2010,"clientOrderId":"wrong"}"""
            for (reply in listOf("[$accepted,$same]", "[$same,$accepted]", "[$conflict,$conflict]")) {
                tape.reply = { Reply(200, reply, emptyMap()) }
                assertTrue(client.batches.place(listOf(first, next)).data.items.all { it is BatchItem.Unconfirmed })
            }
        }
    }

    @Test
    fun amendmentCorrelationIsCheckedWhenEchoed() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.coinFutures
            val target = change.copy(modifyId = 987)
            tape.reply = { Reply(200, """[{"symbol":"BTCUSD_PERP","orderId":123,"modifyId":987}]""", emptyMap()) }
            assertTrue(client.batches.modify(listOf(target)).data.allAcknowledged)
            assertTrue("%22modifyId%22%3A987" in requireNotNull(tape.requests.single().body))
            assertTrue(client.batches.modify(listOf(change.copy(modifyId = 654))).data.needsReconciliation)
            assertFailsWith<IllegalArgumentException> { client.batches.modify(listOf(change, target)) }
        }
    }

    @Test
    fun limitsAndDuplicateIdsAreEnforcedBeforeIo() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val orders = client.batches
            val batch = List(6) { first.copy(clientOrderId = "id-$it") }
            val changes = List(6) { change.copy(reference = OrderRef.Exchange(it + 1L)) }
            val ids = List(11) { OrderRef.Client("ref-$it") }
            assertFailsWith<IllegalArgumentException> { orders.place(emptyList()) }
            assertFailsWith<IllegalArgumentException> { orders.place(batch) }
            assertFailsWith<IllegalArgumentException> { orders.place(listOf(first, first)) }
            assertFailsWith<IllegalArgumentException> { orders.place(listOf(first.copy(price = Decimal("-1")))) }
            assertFailsWith<IllegalArgumentException> { orders.place(listOf(next.copy(quantity = Decimal("0.00")))) }
            assertFailsWith<IllegalArgumentException> { orders.place(listOf(next.copy(positionSide = PositionSide.LONG))) }
            assertFailsWith<IllegalArgumentException> { orders.modify(emptyList()) }
            assertFailsWith<IllegalArgumentException> { orders.modify(changes) }
            assertFailsWith<IllegalArgumentException> { orders.modify(listOf(change, change)) }
            assertFailsWith<IllegalArgumentException> { orders.modify(listOf(change.copy(price = Decimal("0")))) }
            assertFailsWith<IllegalArgumentException> { orders.cancel(btc, ids) }
            assertFailsWith<IllegalArgumentException> { orders.cancel(btc, emptyList()) }
            assertFailsWith<IllegalArgumentException> { orders.cancel(btc, listOf(ids[0], ids[0])) }
            assertFailsWith<IllegalArgumentException> { orders.cancel(btc, listOf(ids[0], OrderRef.Exchange(1))) }
            assertFailsWith<IllegalArgumentException> { OrderRef.Client("bad&id") }
            assertFailsWith<IllegalArgumentException> { OrderRef.Exchange(-1) }
            assertTrue(tape.requests.isEmpty())
            orders.place(batch.take(5))
            orders.modify(changes.take(5))
            orders.cancel(btc, ids.take(10))
            assertEquals(3, tape.requests.size)
        }
    }

    @Test
    fun lowLevelBatchRequestsAreAlsoBounded() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            for (invalid in listOf("0", "[{}]", "[]", "invalid", "[{", "{}", """[{"x":1},1]""")) {
                assertFailsWith<IllegalArgumentException> {
                    exchange.request(usdRest("placeMultipleOrders"), arguments("batchOrders" to json.parseToJsonElement(invalid)))
                }
            }
            val malformed = listOf(
                usdRest("placeMultipleOrders") to """[{"x":1}]""",
                usdRest("placeMultipleOrders") to """[{"symbol":"BTCUSDT","side":"BUY"}]""",
                usdRest("placeMultipleOrders") to """[{"symbol":"BTCUSDT","side":"BUY","type":"LIMIT","newClientOrderId":"!"}]""",
                usdRest("modifyMultipleOrders") to """[{"symbol":"BTCUSDT","side":"BUY","orderId":0}]""",
                usdRest("modifyMultipleOrders") to """[{"symbol":"BTCUSDT","side":"BUY","orderId":1,"origClientOrderId":"t"}]""",
            )
            for ((endpoint, orders) in malformed) {
                assertFailsWith<IllegalArgumentException> { exchange.request(endpoint, arguments("batchOrders" to json.parseToJsonElement(orders))) }
            }
            for (invalid in listOf("[0]", "[1,1]", """["x"]""", "[1,2,3,4,5,6,7,8,9,10,11]")) {
                assertFailsWith<IllegalArgumentException> {
                    client.cancelMultipleOrders("XYZ", orderIdList = json.parseToJsonElement(invalid).jsonArray)
                }
            }
            assertFailsWith<IllegalArgumentException> {
                client.cancelMultipleOrders(
                    "XYZ", json.parseToJsonElement("[1]").jsonArray, json.parseToJsonElement("[]").jsonArray,
                )
            }
            assertTrue(tape.requests.isEmpty())
        }
        BinanceClient(ApiConfig(), tape).use { exchange ->
            val client = exchange.usdFutures
            assertFailsWith<BinanceException.AccessDenied> { client.batches.place(listOf(first)) }
            assertFailsWith<BinanceException.AccessDenied> { client.batches.modify(listOf(change)) }
            assertFailsWith<BinanceException.AccessDenied> { client.batches.cancel(btc, listOf(OrderRef.Client("abc"))) }
            assertTrue(tape.requests.isEmpty())
        }
    }
}
