package com.mallepu.peacefultrading

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar

/**
 * Full-screen window for broker login / token generation and other outside pages (opened from the portal).
 * Normal phone layout with pinch-zoom; closes itself when the page comes back to the MFS site.
 */
class BrokerLoginActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_URL = "url"
        const val RESULT_URL = "back_url"
        fun isPortal(host: String?): Boolean {
            val h = host?.lowercase() ?: return true
            return h.endsWith("mallepufinancialsolutions.com") || h == "mallepu-admin.tradetron.tech"
        }
    }

    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = MaterialToolbar(this).apply {
            title = "Broker login"
            setBackgroundColor(getColor(R.color.brand_deep))
            setTitleTextColor(getColor(android.R.color.white))
            navigationIcon = getDrawable(androidx.appcompat.R.drawable.abc_ic_ab_back_material)?.mutate()?.apply { setTint(getColor(android.R.color.white)) }
            setNavigationOnClickListener { done(null) }
        }
        val prog = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true }
        web = WebView(this)
        root.addView(bar, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(prog, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            javaScriptCanOpenWindowsAutomatically = true
            userAgentString = "$userAgentString MFSApp/1.0"
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                if (u.scheme != "http" && u.scheme != "https") {
                    try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) {}
                    return true
                }
                if (isPortal(u.host)) { done(u.toString()); return true }
                return false
            }
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) { prog.visibility = View.VISIBLE }
            override fun onPageFinished(view: WebView, url: String) {
                prog.visibility = View.GONE
                CookieManager.getInstance().flush()
                view.title?.takeIf { it.isNotBlank() && !it.startsWith("http") }?.let { bar.title = it }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (web.canGoBack()) web.goBack() else done(null) }
        })
        web.loadUrl(intent.getStringExtra(EXTRA_URL) ?: return finish())
    }

    private fun done(back: String?) {
        CookieManager.getInstance().flush()
        setResult(Activity.RESULT_OK, Intent().putExtra(RESULT_URL, back))
        finish()
    }

    override fun onDestroy() { web.destroy(); super.onDestroy() }
}
