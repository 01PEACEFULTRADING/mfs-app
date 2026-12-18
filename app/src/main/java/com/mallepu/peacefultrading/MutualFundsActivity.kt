package com.mallepu.peacefultrading

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat

/** Client's mutual funds (the same page as the website), with fingerprint or PIN. */
class MutualFundsActivity : AppCompatActivity() {
    companion object { const val URL = "https://01peacefultrading.github.io/mfs-app/my-funds.html" }
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.fitsSystemWindows = true
        setContentView(web)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.addJavascriptInterface(Bridge(), "MFSNative")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                if (req.url.toString().startsWith(URL)) return false
                try { startActivity(Intent(Intent.ACTION_VIEW, req.url)) } catch (_: Exception) {}
                return true
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (web.canGoBack()) web.goBack() else finish() }
        })
        web.loadUrl(URL)
    }

    inner class Bridge {
        /** My Funds statement: saves the PDF and opens the share sheet. */
        @JavascriptInterface fun sharePdf(name: String, b64: String) {
            val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "-").take(80).let { if (it.endsWith(".pdf")) it else "$it.pdf" }
            val f = java.io.File(ShareFiles.dir(this@MutualFundsActivity), safe)
            f.writeBytes(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
            val send = Intent(Intent.ACTION_SEND).setType("application/pdf")
                .putExtra(Intent.EXTRA_STREAM, ShareFiles.uri(this@MutualFundsActivity, safe)).putExtra(Intent.EXTRA_SUBJECT, "Mutual fund statement")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runOnUiThread { startActivity(Intent.createChooser(send, "Share or save statement").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
        }
        @JavascriptInterface fun hasBio(): Boolean = (application as? MfsApp)?.unlocked == true ||
            BiometricManager.from(this@MutualFundsActivity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

        @JavascriptInterface fun askBio() {
            runOnUiThread {
                fun done(ok: Boolean) { web.evaluateJavascript("window.mfsBio&&window.mfsBio($ok)", null) }
                // the app was already opened with PIN or fingerprint: no second prompt
                if ((application as? MfsApp)?.unlocked == true) { done(true); return@runOnUiThread }
                BiometricPrompt(this@MutualFundsActivity, ContextCompat.getMainExecutor(this@MutualFundsActivity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done(true)
                        override fun onAuthenticationError(code: Int, msg: CharSequence) = done(false)
                    }).authenticate(BiometricPrompt.PromptInfo.Builder()
                        .setTitle(getString(R.string.t_mf))
                        .setNegativeButtonText(getString(R.string.mf_use_pin))
                        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK).build())
            }
        }
    }

    override fun onDestroy() { web.destroy(); super.onDestroy() }
}
