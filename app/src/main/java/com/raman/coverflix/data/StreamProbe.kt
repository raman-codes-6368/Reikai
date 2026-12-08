package com.raman.coverflix.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * A 2 KB look at a stream before the player is opened on it. Catches the common dead ends in under a second or two:
 * expired links, 403 / 404 / 5xx, and hosts that answer with an HTML or JSON error page instead of video.
 *
 * It only ever DEMOTES a stream: if every probe fails (some CDNs reject range probes yet play fine), the caller still
 * falls back to the best-ranked link, and the player's own failover covers a link that really is dead.
 */
object StreamProbe {
    private const val TIMEOUT_MS = 6_000L

    suspend fun ok(s: Stream): Boolean {
        if (s.torrent || s.external) return true // nothing cheap to check; the swarm is judged at start
        return withTimeoutOrNull(TIMEOUT_MS) {
            try {
                val b = Request.Builder().url(s.url).get()
                    .header("Range", "bytes=0-2047").header("Accept", "*/*")
                var hasUa = false
                s.headers.forEach { (k, v) -> if (k.equals("User-Agent", true)) hasUa = true; b.header(k, v) }
                if (!hasUa) b.header("User-Agent", PlaybackNet.UA)
                val call = PlaybackNet.client.newCall(b.build())
                call.await().use { r -> judge(s, r) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        } ?: false
    }

    private suspend fun judge(s: Stream, r: Response): Boolean = withContext(Dispatchers.IO) {
        val code = r.code
        if (code == 416) return@withContext true // the range was past the end of a tiny file: it exists
        if (code !in 200..299) return@withContext false
        val ct = r.header("Content-Type").orEmpty().lowercase()
        val head = runCatching {
            r.body.byteStream().use { st ->
                val buf = ByteArray(256)
                val n = st.read(buf)
                if (n > 0) String(buf, 0, n, Charsets.ISO_8859_1) else ""
            }
        }.getOrDefault("").trimStart()
        val playlist = s.url.substringBefore('?').contains(".m3u8", true) || ct.contains("mpegurl")
        when {
            playlist -> head.startsWith("#EXTM3U")
            ct.startsWith("text/html") || ct.contains("json") -> false
            head.startsWith("<") || head.startsWith("{") -> false // an error page served as video/*
            else -> true
        }
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { cancel() } }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) { cont.resume(response) }
        })
    }
}
