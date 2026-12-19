package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

internal class ProductionAccessTest {
    @Test
    fun allowlistsAreIndependentAndDemoCallsNeverCrossHosts() = runTest {
        val io = Tape()
        val ordinary = BinanceConfig(credentials = demo().credentials, clock = fixedClock)
        val access = ProductionAccess.allow(ProductionPermission.TRADING)
        val configured = ordinary.withProductionAccess(access)
        assertFalse(ProductionPermission.TRADING in ordinary.productionAccess)
        assertTrue(ProductionPermission.TRADING in configured.productionAccess)
        assertFalse(ProductionPermission.WITHDRAWALS in configured.productionAccess)
        assertFalse(ProductionPermission.ACCOUNT_SETTINGS in configured.productionAccess)
        val client = BinanceFutures(configured, io)
        val account = client.account
        assertFailsWith<BinanceException.DemoOnly> {
            account.demoLimitOrder(btc, Side.BUY, Decimal("1"), Decimal("2"), "test-only")
        }
        assertNull(assertFailsWith<BinanceException.DemoOnly> { account.cancelDemoOrder(btc, 123) }.permission)
        val blocked = assertFailsWith<BinanceException.DemoOnly> {
            client.request(Endpoint.CHANGE_LEVERAGE, mapOf("symbol" to btc.value, "leverage" to "2"))
        }
        assertEquals(Endpoint.CHANGE_LEVERAGE.productionPermission, blocked.permission)
        assertTrue(io.requests.isEmpty())
        account.limitOrder(btc, Side.BUY, Decimal("1.0"), Decimal("2.00"), "test-only")
        account.cancelOrder(btc, 123)
        assertEquals(listOf(Verb.POST, Verb.DELETE), io.requests.map { it.verb })
        assertTrue(io.requests.all { it.url.startsWith("https://fapi.binance.com/fapi/v1/order?") })
        assertTrue(io.requests.first().url.contains("quantity=1.0&price=2.00"))
        client.close()
    }

    @Test
    fun everyFuturesMutationRequiresAnExplicitGrant() {
        for (endpoint in Endpoint.entries) {
            val mutation = endpoint.authentication == Authentication.SIGNED && endpoint.verb != Verb.GET
            assertEquals(mutation, endpoint.productionPermission != null, endpoint.name)
            assertEquals(mutation, endpoint.demoOnly)
            if (mutation) assertTrue(endpoint.productionPermission in setOf(
                ProductionPermission.TRADING, ProductionPermission.ACCOUNT_SETTINGS,
            ))
        }
    }

    @Test
    fun signingBridgeReceivesTheCanonicalRequestAndNeverLeaksExceptions() {
        var captured: String? = null
        var temporary: ByteArray? = null
        val credentials = Credentials("test-only-api-key", SigningAlgorithm.RSA) { message ->
            captured = message.decodeToString()
            temporary = message
            byteArrayOf(0xfb.toByte(), 0xff.toByte())
        }
        val config = BinanceConfig(credentials = credentials, clock = fixedClock)
        val rest = Rest(config, Tape())
        rest.prepare(Endpoint.TIME, emptyMap())
        assertNull(captured)
        val signed = rest.prepare(Endpoint.ACCOUNT, emptyMap())
        assertEquals("recvWindow=5000&timestamp=1700000000123", captured)
        assertTrue(requireNotNull(temporary).all { it == 0.toByte() })
        assertTrue(signed.url.endsWith("&signature=%2B%2F8%3D"))
        val broken = Credentials("test-only-api-key", SigningAlgorithm.ED25519) { error("private message") }
        val failure = assertFailsWith<IllegalStateException> {
            Rest(BinanceConfig(credentials = broken), Tape()).prepare(Endpoint.ACCOUNT, emptyMap())
        }
        assertNull(failure.cause)
        assertFalse("private message" in failure.toString())
    }
}
