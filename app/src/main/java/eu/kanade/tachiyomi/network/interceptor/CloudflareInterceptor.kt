package eu.kanade.tachiyomi.network.interceptor

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.raman.coverflix.MainActivity
import com.raman.coverflix.cs.CfClearance
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Clears Cloudflare's JavaScript challenge for extension sources.
 *
 * The class name matters: current Keiyoushi extensions refuse to build their client unless the app's default
 * client holds an interceptor whose simple name is exactly "CloudflareInterceptor". Don't rename or minify it.
 *
 * The challenge is solved in a WebView that sits behind the app's UI, so nothing pops up. A challenge that needs a
 * tap fails with a message asking the reader to open the site in the in-app WebView, which shares these cookies.
 */
class CloudflareInterceptor(
    private val context: Context,
    private val defaultUserAgent: () -> String,
) : Interceptor {

    private val locks = ConcurrentHashMap<String, Any>()
    private val failedUntil = ConcurrentHashMap<String, Long>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (!isChallenge(response)) return response
        // Searches fan out across many sources; don't hold each one up with a solve.
        if (CfClearance.searchDepth.get() > 0) return response
        response.close()

        // Solve for the address that was actually challenged (it may differ after redirects).
        val url = response.request.url
        val before = clearance(url)
        synchronized(locks.getOrPut(url.host) { Any() }) {
            // Another request may have solved it while this one waited for the lock.
            val current = clearance(url)
            if (current == null || current == before) {
                if ((failedUntil[url.host] ?: 0L) > System.currentTimeMillis()) throw IOException(MESSAGE)
                if (!solve(request, url)) {
                    failedUntil[url.host] = System.currentTimeMillis() + RETRY_AFTER_MS
                    throw IOException(MESSAGE)
                }
                failedUntil.remove(url.host)
            }
        }

        val retried = chain.proceed(request)
        if (isChallenge(retried)) {
            retried.close()
            throw IOException(MESSAGE)
        }
        return retried
    }

    private fun isChallenge(response: Response): Boolean {
        if (response.header("cf-mitigated").equals("challenge", ignoreCase = true)) return true
        if (response.code != 403 && response.code != 503) return false
        if (response.header("Server")?.startsWith("cloudflare", ignoreCase = true) != true) return false
        val body = runCatching { response.peekBody(64 * 1024L).string() }.getOrDefault("")
        return "_cf_chl_opt" in body || "challenge-platform" in body || "cf-browser-verification" in body ||
            "challenge-error-title" in body || "Just a moment" in body
    }

    private fun clearance(url: HttpUrl): String? =
        CookieManager.getInstance().getCookie(url.toString())
            ?.split(';')
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("cf_clearance=") }

    @SuppressLint("SetJavaScriptEnabled")
    private fun solve(request: Request, url: HttpUrl): Boolean {
        val main = Handler(Looper.getMainLooper())
        if (Looper.myLooper() == Looper.getMainLooper()) return false

        val latch = CountDownLatch(1)
        var webView: WebView? = null
        var solved = false
        var finished = false
        val old = clearance(url)

        val poll = object : Runnable {
            override fun run() {
                if (finished) return
                val now = clearance(url)
                if (now != null && now != old) {
                    solved = true
                    CookieManager.getInstance().flush()
                    latch.countDown()
                } else {
                    main.postDelayed(this, 300)
                }
            }
        }

        main.post {
            try {
                val activity = MainActivity.current?.get()
                val view = WebView(activity ?: context)
                webView = view
                view.settings.javaScriptEnabled = true
                view.settings.domStorageEnabled = true
                // cf_clearance is bound to the User-Agent, so solve with the one the source sends.
                view.settings.userAgentString = request.header("User-Agent") ?: defaultUserAgent()
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
                view.webViewClient = WebViewClient()
                // Index 0 keeps it underneath the app: it renders at full size but is never seen or touched.
                activity?.findViewById<ViewGroup>(android.R.id.content)?.addView(
                    view,
                    0,
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                )
                view.loadUrl(url.toString())
                main.postDelayed(poll, 500)
            } catch (_: Throwable) {
                latch.countDown()
            }
        }

        try {
            latch.await(SOLVE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }

        main.post {
            finished = true
            main.removeCallbacks(poll)
            webView?.let {
                (it.parent as? ViewGroup)?.removeView(it)
                it.stopLoading()
                it.destroy()
            }
        }
        return solved
    }

    private companion object {
        const val SOLVE_TIMEOUT_SECONDS = 30L
        const val RETRY_AFTER_MS = 30_000L
        const val MESSAGE = "Cloudflare check needed. Tap \"Open in WebView\", finish the check, then tap Retry."
    }
}
