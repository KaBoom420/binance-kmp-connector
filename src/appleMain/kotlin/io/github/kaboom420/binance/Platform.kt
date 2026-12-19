package io.github.kaboom420.binance

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin

internal actual fun platformClient(): HttpClient = HttpClient(Darwin) {
    connectorDefaults()
}
