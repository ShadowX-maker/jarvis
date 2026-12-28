package com.jarvis.assistant.core

import okhttp3.CertificatePinner
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.util.concurrent.TimeUnit

/**
 * Shared tuned HTTP/2 OkHttpClient pool reused across Gemini, Groq, and Tavily agents.
 * Supports optional backend proxy base URLs and opt-in TLS Certificate Pinning without
 * hardcoding rotating leaf pins that could unexpectedly break live voice traffic.
 */
object HttpClientPool {

    data class ApiProxyConfig(
        val geminiBaseUrl: String = "https://generativelanguage.googleapis.com",
        val groqBaseUrl: String = "https://api.groq.com",
        val tavilyBaseUrl: String = "https://api.tavily.com"
    )

    @Volatile
    var proxyConfig: ApiProxyConfig = ApiProxyConfig()

    @Volatile
    private var customPins: Map<String, List<String>> = emptyMap()

    @Volatile
    private var cachedClient: OkHttpClient? = null

    private val pool = ConnectionPool(8, 5, TimeUnit.MINUTES)

    /**
     * Configure SHA-256 SPKI certificate pins (e.g., "sha256/AAAA...") per hostname.
     * Rebuilds the shared pooled client cleanly when pins are updated.
     */
    fun configureCertificatePins(pinsByHost: Map<String, List<String>>) {
        customPins = pinsByHost.filterValues { it.isNotEmpty() }
        synchronized(this) {
            cachedClient = buildClient(connectSec = 4L, readSec = 6L)
        }
    }

    fun hasCertificatePins(): Boolean = customPins.isNotEmpty()

    /** Fast pooled client tuned for Groq/Tavily/Gemini API calls (<4s connect, 6s read). */
    val shared: OkHttpClient
        get() = cachedClient ?: synchronized(this) {
            cachedClient ?: buildClient(connectSec = 4L, readSec = 6L).also { cachedClient = it }
        }

    /** Slightly longer read client derived from the same connection pool (heavy research/AI drafts). */
    val researchClient: OkHttpClient by lazy {
        shared.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    /** Safe HEAD redirect expander without downloading bodies or following arbitrary loops. */
    val noRedirectClient: OkHttpClient by lazy {
        shared.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    /** Long-lived WebSocket client for Gemini Live sharing the same pool and cert pins. */
    val liveWebSocketClient: OkHttpClient by lazy {
        shared.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    private fun buildClient(connectSec: Long, readSec: Long): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectionPool(pool)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .retryOnConnectionFailure(true)
            .connectTimeout(connectSec, TimeUnit.SECONDS)
            .readTimeout(readSec, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)

        if (customPins.isNotEmpty()) {
            val pinner = CertificatePinner.Builder().apply {
                customPins.forEach { (host, pins) ->
                    pins.forEach { pin -> add(host, pin) }
                }
            }.build()
            builder.certificatePinner(pinner)
        }
        return builder.build()
    }
}
