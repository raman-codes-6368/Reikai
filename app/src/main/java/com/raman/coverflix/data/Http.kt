package com.raman.coverflix.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.FormBody
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A non-2xx answer. Extends IllegalStateException so existing `catch (e: Exception)` call sites keep working. */
class HttpException(val code: Int, val body: String, val retryAfterSec: Int = 0) : IllegalStateException("HTTP $code")

/**
 * OkHttp-backed client. Unlike HttpURLConnection, a cancelled coroutine really aborts the socket,
 * so timeouts and "user typed another letter" cancellations free the connection immediately.
 */
object Http {
    private val UA = "Mozilla/5.0 (Linux; Android 14) Reikai/${com.raman.coverflix.BuildConfig.VERSION_NAME}"
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun get(url: String, timeoutMs: Int = 15_000, headers: Map<String, String> = emptyMap()): String {
        val b = Request.Builder().url(url).header("User-Agent", UA).header("Accept", "application/json, */*")
        headers.forEach { (k, v) -> b.header(k, v) }
        return execute(b.get().build(), timeoutMs)
    }

    suspend fun postJson(url: String, json: String, timeoutMs: Int = 15_000, headers: Map<String, String> = emptyMap()): String {
        val body = json.toRequestBody("application/json".toMediaType())
        val b = Request.Builder().url(url).header("User-Agent", UA).header("Accept", "application/json")
        headers.forEach { (k, v) -> b.header(k, v) }
        return execute(b.post(body).build(), timeoutMs)
    }

    /** application/x-www-form-urlencoded POST / PUT (MyAnimeList). */
    suspend fun sendForm(method: String, url: String, fields: Map<String, String>, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 20_000): String {
        val form = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        val b = Request.Builder().url(url).header("User-Agent", UA).header("Accept", "application/json")
        headers.forEach { (k, v) -> b.header(k, v) }
        return execute(b.method(method, form).build(), timeoutMs)
    }

    suspend fun delete(url: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 20_000): String {
        val b = Request.Builder().url(url).header("User-Agent", UA)
        headers.forEach { (k, v) -> b.header(k, v) }
        return execute(b.delete().build(), timeoutMs)
    }

    private suspend fun execute(req: Request, timeoutMs: Int): String {
        val c = client.newBuilder()
            .callTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .build()
        var last: Exception? = null
        for (attempt in 0..2) {
            var wait = 600L * (attempt + 1)
            try {
                val r = call(c, req)
                if (r.code in 200..299) return r.body
                last = HttpException(r.code, r.body, r.retryAfterSec)
                if (r.code == 429) {
                    // Short waits are honoured here; a long one is handed to the caller (it queues the work for later).
                    val ra = r.retryAfterSec
                    if (ra > 10 || attempt == 2) throw last
                    if (ra > 0) wait = ra * 1000L
                } else if (r.code !in 502..504) throw last // only transient server errors are worth retrying
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                throw e
            } catch (e: IOException) {
                last = e
            }
            delay(wait)
        }
        throw last ?: IllegalStateException("Request failed")
    }

    private class Reply(val code: Int, val body: String, val retryAfterSec: Int)

    private suspend fun call(c: OkHttpClient, req: Request): Reply =
        suspendCancellableCoroutine { cont ->
            val call = c.newCall(req)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { r ->
                        val text = try {
                            r.body?.string().orEmpty()
                        } catch (e: IOException) {
                            if (cont.isActive) cont.resumeWithException(e)
                            return
                        }
                        val ra = r.header("Retry-After")?.trim()?.toIntOrNull() ?: 0
                        if (cont.isActive) cont.resume(Reply(r.code, text, ra))
                    }
                }
            })
        }

    /** Streams [url] into [dest] (plugin files). Cancelling the coroutine closes the socket. */
    suspend fun download(url: String, dest: java.io.File, timeoutMs: Int = 60_000) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val c = client.newBuilder().callTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS).readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS).build()
        val call = c.newCall(Request.Builder().url(url).header("User-Agent", UA).build())
        try {
            call.execute().use { r ->
                if (!r.isSuccessful) throw HttpException(r.code, "")
                val tmp = java.io.File(dest.parentFile, dest.name + ".part")
                r.body.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
                if (tmp.length() == 0L) throw IOException("Empty download")
                dest.delete()
                if (!tmp.renameTo(dest)) throw IOException("Couldn’t save the plugin file")
            }
        } catch (e: CancellationException) {
            call.cancel(); throw e
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** Path-segment style encoding (spaces as %20) for Stremio catalog extras. */
    fun encPath(s: String): String = enc(s).replace("+", "%20")
}

/**
 * Runs a loader and returns an empty list on any failure, but never swallows cancellation
 * (runCatching does, which let stale searches overwrite fresh results).
 */
suspend fun <T> softLoad(block: suspend () -> List<T>): List<T> =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

/** Like [softLoad] for a single value: null on any failure, cancellation still propagates. */
suspend fun <T> softCall(block: suspend () -> T): T? =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
