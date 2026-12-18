package com.mallepu.mitra

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.webkit.WebView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * AI Algo menu inside MFS Mitra: while the client is on the algo portal, a scrolling row of the same
 * options as the MFS AI Algo app (Dashboard, Strategies, Broker & Exchanges, Wallet, Referral, ...)
 * sits above the bottom bar. It also adds the AI Algo app's phone-friendly layout, strategy
 * performance badges and the low-balance warning to the portal pages.
 */
class AlgoBar(private val a: Activity, private val open: (String) -> Unit) {
    private val base = "https://mallepufinancialsolutions.com"
    private val items = listOf(
        Triple("📊", "Dashboard", "/dashboard"),
        Triple("🧩", "Strategies", "/strategies"),
        Triple("🔗", "Broker & Exchanges", "/broker-and-exchanges"),
        Triple("💰", "Wallet", "/wallet"),
        Triple("🎁", "Referral", "/referral"),
        Triple("📋", "My subscriptions", "/subscriptions/active"),
        Triple("📈", "Reports", "/reports"),
        Triple("🧾", "Invoices", "/invoices"),
        Triple("🛠", "Strategy builder", "/wizard/create"),
        Triple("👤", "Algo profile", "/profile")
    )
    private lateinit var root: HorizontalScrollView
    private val chips = mutableListOf<Pair<String, TextView>>()
    private val js by lazy { asset("mobile.js") }
    private val css by lazy { asset("mfs-mobile.css") ?: "" }
    private val perf by lazy { asset("perf.js") }
    private val lowBal by lazy { asset("lowbal.js") }

    private fun asset(n: String) = try { a.assets.open(n).bufferedReader().use { it.readText() } } catch (e: Exception) { null }
    private fun dp(v: Int) = (v * a.resources.displayMetrics.density).toInt()

    fun build(): View {
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(6), dp(8), dp(6)) }
        items.forEach { (icon, label, path) ->
            val t = TextView(a).apply {
                text = "$icon $label"; textSize = 13f; setTextColor(0xFF0F1F3D.toInt())
                setPadding(dp(12), dp(8), dp(12), dp(8)); contentDescription = label
                background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(0xFFFFFFFF.toInt()); setStroke(dp(1), 0xFFD5DCE6.toInt()) }
                setOnClickListener { open(base + path) }
            }
            chips += path to t
            row.addView(t, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        }
        root = HorizontalScrollView(a).apply {
            isHorizontalScrollBarEnabled = false; setBackgroundColor(0xFFEEF3F8.toInt()); visibility = View.GONE
            addView(row)
        }
        return root
    }

    /** Shows the row on algo portal pages and highlights the page on screen. */
    fun mark(url: String) {
        if (!::root.isInitialized) return
        val on = url.contains("mallepufinancialsolutions.com")
        root.visibility = if (on) View.VISIBLE else View.GONE
        if (!on) return
        chips.forEach { (path, t) ->
            val hit = url.substringAfter("mallepufinancialsolutions.com").startsWith(path)
            t.setTypeface(null, if (hit) Typeface.BOLD else Typeface.NORMAL)
            (t.background as GradientDrawable).setColor(if (hit) 0xFFF2A516.toInt() else 0xFFFFFFFF.toInt())
            if (hit) root.post { root.smoothScrollTo((t.left - dp(24)).coerceAtLeast(0), 0) }
        }
    }

    /** The AI Algo app's phone layout, performance badges and low-balance warning, on algo portal pages. */
    fun inject(web: WebView, url: String) {
        mark(url)
        if (!url.contains("mallepufinancialsolutions.com")) return
        js?.let { web.evaluateJavascript("window.__mfsCards=true;window.__mfsCss=${JSONObject.quote(css)};$it", null) }
        if (url.contains("/strategies")) perf?.let { web.evaluateJavascript("window.__mfsLang='en';$it", null) }
        lowBal?.let { web.evaluateJavascript("window.__mfsLang='en';$it", null) }
    }
}
