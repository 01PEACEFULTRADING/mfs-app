package com.mallepu.mitra

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** The client app's bottom bar: Home, Markets, AI Algo, My Funds, Profile. It stays on screen everywhere, even inside the algo dashboard. */
class Tabs(private val a: Activity, private val open: (String) -> Unit) {
    private val base = BuildConfig.BASE_URL
    private val items = listOf(
        Triple("🏠", "Home", base + "#home"),
        Triple("📈", "Markets", base + "#markets"),
        Triple("🤖", "AI Algo", "https://mallepufinancialsolutions.com/dashboard"),
        Triple("💼", "My Funds", base + "my-funds.html"),
        Triple("👤", "Profile", base + "#profile")
    )
    private val views = mutableListOf<TextView>()

    private fun dp(v: Int) = (v * a.resources.displayMetrics.density).toInt()

    fun build(): View = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL
        setBackgroundColor(0xFF0F1F3D.toInt())
        setPadding(0, dp(4), 0, dp(4))
        items.forEachIndexed { i, (icon, label, url) ->
            val t = TextView(a).apply {
                text = "$icon\n$label"; gravity = Gravity.CENTER; textSize = 12f; setTextColor(0xCCFFFFFF.toInt())
                setPadding(0, dp(6), 0, dp(6)); contentDescription = label
                setOnClickListener { mark(url); open(url) }
            }
            views += t
            addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        }
        mark(base + BuildConfig.START)
    }

    /** Lights up the tab that matches the page on screen. */
    fun mark(url: String) {
        if (views.isEmpty()) return
        val i = when {
            url.contains("mallepufinancialsolutions.com") || url.contains("tradetron") || url.contains("#algo") -> 2
            url.contains("my-funds") || url.contains("#mf") -> 3
            url.contains("#markets") || url.contains("#commod") || url.contains("#ipo") -> 1
            url.contains("#profile") -> 4
            else -> 0
        }
        views.forEachIndexed { k, v ->
            v.setTextColor(if (k == i) 0xFFF2A516.toInt() else 0xCCFFFFFF.toInt())
            v.typeface = if (k == i) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            v.setBackgroundColor(if (k == i) 0x22FFFFFF else Color.TRANSPARENT)
        }
    }
}
