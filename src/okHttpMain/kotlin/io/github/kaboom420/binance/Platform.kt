package io.github.kaboom420.binance

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.RequestBody
import okio.BufferedSink

internal actual fun platformClient(): HttpClient = HttpClient(OkHttp) {
    connectorDefaults()
    engine {
        config {
            retryOnConnectionFailure(false)
            followRedirects(false)
            followSslRedirects(false)
            // OkHttp can replay HTTP 503 with Retry-After: 0 even when connection retries
            // are disabled. Mark every mutation as one-shot, including bodyless DELETE.
            addInterceptor { chain ->
                val request = chain.request()
                if (request.method == "GET" || request.method == "HEAD") {
                    chain.proceed(request)
                } else {
                    val body = OneShotBody(request.body)
                    chain.proceed(request.newBuilder().method(request.method, body).build())
                }
            }
        }
    }
}

private class OneShotBody(private val delegate: RequestBody?) : RequestBody() {
    override fun isOneShot(): Boolean = true
    override fun contentType() = delegate?.contentType()
    override fun contentLength(): Long = delegate?.contentLength() ?: 0L
    override fun writeTo(sink: BufferedSink) {
        delegate?.writeTo(sink)
    }
}
