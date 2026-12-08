package com.raman.coverflix.data

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.util.concurrent.TimeUnit

/**
 * The one HTTP client used for everything that carries video: ExoPlayer's data source and the pre-play link probe.
 *
 * Differences from [Http]'s client, which is tuned for small JSON calls: no call timeout (a movie is one long call),
 * HTTP/2 with a pooled connection per CDN host so seeks and HLS segments reuse a warm socket, and a bigger dispatcher
 * so parallel segment / range requests are not queued behind each other.
 */
object PlaybackNet {
    /** Browser-like on purpose: plenty of CDNs refuse an unknown app User-Agent. A stream's own User-Agent header wins. */
    const val UA = "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 16 })
            .build()
    }
}
