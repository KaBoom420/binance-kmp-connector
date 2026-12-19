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
        val ordinary = ApiConfig(credentials = demo().credentials, clock = fixedClock)
        val access = ProductionAccess.allow(ProductionPermission.TRADING)
        val configured = ApiConfig(credentials = ordinary.credentials, clock = fixedClock, productionAccess = access)
        assertFalse(ProductionPermission.TRADING in ordinary.productionAccess)
        assertTrue(ProductionPermission.TRADING in configured.productionAccess)
        assertFalse(ProductionPermission.WITHDRAWALS in configured.productionAccess)
        assertFalse(ProductionPermission.ACCOUNT_SETTINGS in configured.productionAccess)
        val client = BinanceClient(configured, io)
        val account = client.usdFutures.account
        assertFailsWith<BinanceException.DemoOnly> {
            account.demoLimitOrder(btc, Side.BUY, Decimal("1"), Decimal("2"), "test-only")
        }
        assertEquals(
            usdRest("cancelOrder"),
            assertFailsWith<BinanceException.DemoOnly> { account.cancelDemoOrder(btc, 123) }.operation,
        )
        val blocked = assertFailsWith<BinanceException.AccessDenied> {
            client.usdFutures.changeInitialLeverage(symbol = btc.value, leverage = 2)
        }
        assertEquals(ProductionPermission.ACCOUNT_SETTINGS, blocked.permission)
        assertEquals(usdRest("changeInitialLeverage"), blocked.operation)
        assertTrue(io.requests.isEmpty())
        account.limitOrder(btc, Side.BUY, Decimal("1.0"), Decimal("2.00"), "test-only")
        account.cancelOrder(btc, 123)
        assertEquals(listOf(Verb.POST, Verb.DELETE), io.requests.map { it.verb })
        assertTrue(io.requests.all { it.url.startsWith("https://fapi.binance.com/fapi/v1/order") })
        assertTrue(requireNotNull(io.requests.first().body).contains("quantity=1.0&price=2.00"))
        client.close()
    }

    @Test
    fun everyFuturesMutationRequiresAnExplicitGrant() {
        for (endpoint in BinanceCatalog.operations) {
            if (endpoint.product !in futuresProducts || endpoint.surface != ApiSurface.REST) continue
            val mutation = endpoint.security == ApiSecurity.SIGNED && endpoint.verb != Verb.GET
            assertEquals(mutation, endpoint.permission != null, endpoint.id)
            if (mutation) assertTrue(endpoint.permission in setOf(
                ProductionPermission.TRADING, ProductionPermission.ACCOUNT_SETTINGS, ProductionPermission.AGREEMENTS,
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
        val config = ApiConfig(credentials = credentials, clock = fixedClock)
        val rest = CatalogRest(config, Tape())
        rest.prepare(usdRest("checkServerTime"), arguments())
        assertNull(captured)
        val signed = rest.prepare(usdRest("accountInformationV3"), arguments())
        assertEquals("recvWindow=5000&timestamp=1700000000123", captured)
        assertTrue(requireNotNull(temporary).all { it == 0.toByte() })
        assertTrue(signed.url.endsWith("&signature=%2B%2F8%3D"))
        val broken = Credentials("test-only-api-key", SigningAlgorithm.ED25519) { error("private message") }
        val failure = assertFailsWith<IllegalStateException> {
            CatalogRest(ApiConfig(credentials = broken), Tape()).prepare(usdRest("accountInformationV3"), arguments())
        }
        assertNull(failure.cause)
        assertFalse("private message" in failure.toString())
    }
}
