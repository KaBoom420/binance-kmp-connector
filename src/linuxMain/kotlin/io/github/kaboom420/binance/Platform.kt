package io.github.kaboom420.binance

import io.ktor.client.HttpClient
import io.ktor.client.engine.curl.Curl

internal actual fun platformClient(): HttpClient = HttpClient(Curl) {
    connectorDefaults()
}
