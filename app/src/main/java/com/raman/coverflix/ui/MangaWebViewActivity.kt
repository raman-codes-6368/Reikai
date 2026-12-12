package com.raman.coverflix.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout

/** A source's website inside the app, so a Cloudflare check or a login leaves its cookies where sources read them. */
class MangaWebViewActivity : Activity() {
    private var web: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(URL)?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?: return finish()
        val view = WebView(this).also { web = it }
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        intent.getStringExtra(USER_AGENT)?.let { view.settings.userAgentString = it }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        view.webViewClient = WebViewClient()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
        }
        val done = Button(this).apply {
            text = "Done"
            setOnClickListener { finish() }
        }
        root.addView(done, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        view.loadUrl(url)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        val view = web
        if (view != null && view.canGoBack()) view.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        CookieManager.getInstance().flush()
        web?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
        web = null
        super.onDestroy()
    }

    companion object {
        private const val URL = "url"
        private const val USER_AGENT = "ua"

        fun open(context: Context, url: String, userAgent: String?) {
            context.startActivity(
                Intent(context, MangaWebViewActivity::class.java)
                    .putExtra(URL, url)
                    .putExtra(USER_AGENT, userAgent)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
