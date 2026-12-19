package io.github.kaboom420.binance

import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js

internal actual fun platformClient(): HttpClient = HttpClient(Js) {
    connectorDefaults()
}
