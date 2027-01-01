package com.tomer.ontheway.core.data.sms

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.util.Log
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.tomer.ontheway.domain.model.PickupPointDetails
import com.tomer.ontheway.domain.sms.IsraelPostPageParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import javax.inject.Inject

/**
 * Opens Israel Post's own page for one of the user's parcels in the phone's browser engine and
 * reads the pickup point's details from it. The site has no public API and refuses plain HTTP
 * clients; this doesn't disguise itself, so when the page is refused the caller simply shows what
 * the text message said. Only called while the user is looking at that parcel.
 *
 * The address is built here from the tracking number. Links from text messages are never opened.
 */
class IsraelPostPageLoader @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    // JavaScript is needed both by the site itself and to read the finished page. No interface is exposed to it.
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun load(trackingNumber: String): PickupPointDetails? = withContext(Dispatchers.Main) {
        val webView = WebView(context)
        try {
            val loaded = CompletableDeferred<Unit>()
            webView.settings.javaScriptEnabled = true
            webView.settings.blockNetworkImage = true
            webView.settings.allowFileAccess = false
            webView.settings.allowContentAccess = false
            webView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = !isIsraelPost(request.url)

                override fun onPageFinished(view: WebView, url: String) {
                    loaded.complete(Unit)
                }
            }
            webView.loadUrl(pageUrl(trackingNumber))
            // A page that never quite finishes (a slow tracker) may still hold the details, so a timeout isn't a failure.
            withTimeoutOrNull(LOAD_TIMEOUT_MILLIS) { loaded.await() }
            val html = CompletableDeferred<String>()
            webView.evaluateJavascript("document.documentElement.outerHTML") { html.complete(it.orEmpty()) }
            val text = withTimeoutOrNull(READ_TIMEOUT_MILLIS) { html.await() }?.let { JSONTokener(it).nextValue() as? String }.orEmpty()
            withContext(Dispatchers.Default) { IsraelPostPageParser.parse(text, trackingNumber) }
                .also { Log.i(LOG_TAG, "Pickup point page: ${text.length} characters, details found: ${it != null}") }
        } finally {
            webView.stopLoading()
            webView.destroy()
        }
    }

    companion object {
        private const val LOG_TAG = "IsraelPostPage"
        private const val LOAD_TIMEOUT_MILLIS = 25_000L
        private const val READ_TIMEOUT_MILLIS = 5_000L

        fun pageUrl(trackingNumber: String): String =
            Uri.Builder().scheme("https").authority("israelpost.co.il").path("lp").appendQueryParameter("itemcode", trackingNumber).build().toString()

        private fun isIsraelPost(uri: Uri): Boolean =
            uri.scheme == "https" && uri.host.orEmpty().let { it == "israelpost.co.il" || it.endsWith(".israelpost.co.il") }
    }
}
