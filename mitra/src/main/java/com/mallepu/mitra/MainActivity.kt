package com.mallepu.mitra

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.view.Gravity

// Opens the hosted MFS Money Mitra app full screen. Client, employee and admin apps differ only in START.
class MainActivity : Activity() {
    @Deprecated("Android 12 and older")
    override fun onBackPressed() { if (!lock.isShown && web.canGoBack()) web.goBack() else super.onBackPressed() }

    private lateinit var web: WebView
    private lateinit var lock: AppLock
    private val tabs = Tabs(this) { url -> web.loadUrl(url) }
    private val algo = AlgoBar(this) { url -> web.loadUrl(url) }
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private val pickCode = 41

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this)
        web = WebView(this)
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val offline = TextView(this).apply {
            text = "No internet connection.\nPlease connect and reopen MFS Mitra.\n\nHelp: 9505 789 689"
            gravity = Gravity.CENTER; textSize = 17f; visibility = View.GONE; setPadding(48, 48, 48, 48)
        }
        // page area on top, the client app's tab bar below; the lock screen covers both
        val page = FrameLayout(this)
        page.addView(web, FrameLayout.LayoutParams(-1, -1))
        page.addView(bar, FrameLayout.LayoutParams(-1, 8))
        page.addView(offline, FrameLayout.LayoutParams(-1, -1))
        val col = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
        col.addView(page, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
        if (BuildConfig.TABS) {
            col.addView(algo.build(), android.widget.LinearLayout.LayoutParams(-1, -2))
            col.addView(tabs.build(), android.widget.LinearLayout.LayoutParams(-1, -2))
        }
        root.addView(col, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        // Android 15+ draws apps edge to edge: keep the page clear of the status bar, navigation bar and keyboard.
        if (Build.VERSION.SDK_INT >= 30) { root.setBackgroundColor(0xFF0F1F3D.toInt()); root.setOnApplyWindowInsetsListener { v, ins -> val b = ins.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.ime() or android.view.WindowInsets.Type.displayCutout()); v.setPadding(b.left, b.top, b.right, b.bottom); android.view.WindowInsets.CONSUMED } }
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { if (!lock.isShown && web.canGoBack()) web.goBack() else finish() }

        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = true
            allowFileAccess = false
            userAgentString = "$userAgentString MFSMitraApp/${BuildConfig.VERSION_NAME}"
        }
        // keep the algo portal signed in when it runs inside the app
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        val home = Uri.parse(BuildConfig.BASE_URL).host
        web.addJavascriptInterface(BioBridge(), "MFSNative")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                // MFS app, algo client portal and algo admin portal open inside the app
                val inside = setOf(home, "mallepufinancialsolutions.com", "www.mallepufinancialsolutions.com", "mallepu-admin.tradetron.tech")
                val h = u.host ?: ""
                if (h in inside || h.endsWith(".tradetron.tech") || h == "tradetron.tech" || h.endsWith(".mallepufinancialsolutions.com")) return false
                // broker login and token pages opened from the algo portal stay inside the app, like the AI Algo app
                val fromAlgo = (view.url ?: "").contains("mallepufinancialsolutions.com")
                val ext = h.contains("whatsapp") || h == "wa.me" || h.contains("play.google") || h.contains("youtube") || h.contains("youtu.be")
                if (fromAlgo && req.isForMainFrame && (u.scheme == "https" || u.scheme == "http") && !ext) return false
                // WhatsApp, phone, email and other sites open in their own apps
                return try { startActivity(Intent(Intent.ACTION_VIEW, u)); true } catch (e: Exception) { true }
            }
            override fun onPageFinished(view: WebView, url: String) { bar.visibility = View.GONE; offline.visibility = View.GONE; tabs.mark(url); algo.inject(view, url) }
            override fun doUpdateVisitedHistory(view: WebView, url: String, reload: Boolean) { tabs.mark(url); algo.mark(url) }
            override fun onReceivedError(view: WebView, code: Int, desc: String?, url: String?) {
                if (url == null || url.startsWith(BuildConfig.BASE_URL)) offline.visibility = View.VISIBLE
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) { bar.progress = p; bar.visibility = if (p < 100) View.VISIBLE else View.GONE }
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null); fileCb = cb
                return try { startActivityForResult(params.createIntent(), pickCode); true } catch (e: Exception) { fileCb = null; false }
            }
        }
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl(BuildConfig.BASE_URL + BuildConfig.START)
        lock = AppLock(this, root) {
            CookieManager.getInstance().removeAllCookies(null); CookieManager.getInstance().flush()
            android.webkit.WebStorage.getInstance().deleteAllData(); web.clearCache(true); web.clearHistory()
            web.loadUrl(BuildConfig.BASE_URL + BuildConfig.START)
        }
        lock.show()
    }

    override fun onStop() { super.onStop(); lock.away(); CookieManager.getInstance().flush() }
    override fun onStart() { super.onStart(); if (::lock.isInitialized) lock.back() }

    // Fingerprint / face for the Mutual Funds tab. It only tells the page yes or no; nothing else is shared.
    inner class BioBridge {
        /** My Funds statement: saves the PDF and opens the share sheet (WhatsApp, Gmail, Drive, Files...). */
        @JavascriptInterface fun sharePdf(name: String, b64: String) {
            val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "-").take(80).let { if (it.endsWith(".pdf")) it else "$it.pdf" }
            val f = java.io.File(ShareFiles.dir(this@MainActivity), safe)
            f.writeBytes(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
            val u = ShareFiles.uri(this@MainActivity, safe)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/pdf")
                .putExtra(android.content.Intent.EXTRA_STREAM, u).putExtra(android.content.Intent.EXTRA_SUBJECT, "Mutual fund statement")
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runOnUiThread { startActivity(android.content.Intent.createChooser(send, "Share or save statement").addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
        }
        // the app itself is opened with PIN or fingerprint, so My Funds can use that unlock (client app)
        @JavascriptInterface fun hasBio(): Boolean = BuildConfig.TABS ||
            (Build.VERSION.SDK_INT >= 28 && packageManager.hasSystemFeature("android.hardware.fingerprint"))

        @JavascriptInterface fun askBio() {
            runOnUiThread {
                val ours = web.url?.startsWith(BuildConfig.BASE_URL) == true
                fun done(ok: Boolean) { web.evaluateJavascript("window.mfsBio&&window.mfsBio($ok)", null) }
                if (!ours) { done(false); return@runOnUiThread }
                // one unlock for the whole app: the client already opened MFS Mitra with PIN or fingerprint
                if (BuildConfig.TABS && !lock.isShown) { done(true); return@runOnUiThread }
                if (Build.VERSION.SDK_INT < 28) { done(false); return@runOnUiThread }
                BiometricPrompt.Builder(this@MainActivity)
                    .setTitle("Open my mutual funds")
                    .setNegativeButton("Use PIN", mainExecutor) { _, _ -> done(false) }
                    .build()
                    .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done(true)
                        override fun onAuthenticationError(code: Int, msg: CharSequence) = done(false)
                    })
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == pickCode) { fileCb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data)); fileCb = null }
        else super.onActivityResult(requestCode, resultCode, data)
    }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); web.saveState(out) }
}
