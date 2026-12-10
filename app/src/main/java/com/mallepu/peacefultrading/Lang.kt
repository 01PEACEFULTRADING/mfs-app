package com.mallepu.peacefultrading

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import com.google.android.material.bottomsheet.BottomSheetDialog

/** App language: English, Telugu, Hindi, Punjabi. The choice is kept by AndroidX and applied on every start. */
object Lang {
    data class L(val code: String, val native: String, val english: String, val hello: String)

    val ALL = listOf(
        L("en", "English", "English", "Welcome"),
        L("te", "తెలుగు", "Telugu", "స్వాగతం"),
        L("hi", "हिंदी", "Hindi", "स्वागत है"),
        L("pa", "ਪੰਜਾਬੀ", "Punjabi", "ਜੀ ਆਇਆਂ ਨੂੰ")
    )

    private fun p(c: Context) = c.getSharedPreferences("mfs_prefs", Context.MODE_PRIVATE)
    fun chosen(c: Context) = p(c).getBoolean("lang_chosen", false)

    fun current(): String {
        val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val code = tags.substringBefore(',').substringBefore('-')
        return if (ALL.any { it.code == code }) code else "en"
    }

    fun set(c: Context, code: String) {
        p(c).edit().putBoolean("lang_chosen", true).apply()
        if (code == current() && AppCompatDelegate.getApplicationLocales().toLanguageTags().isNotEmpty()) return
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))
    }

    /** A clean bottom sheet with four big language cards. */
    fun choose(a: Activity, firstTime: Boolean = false, onDone: () -> Unit = {}) {
        val d = BottomSheetDialog(a)
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), a.resources.displayMetrics).toInt()
        fun round(color: Int, stroke: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(16).toFloat(); setStroke(dp(2), stroke) }
        val brand = ContextCompat.getColor(a, R.color.brand_deep)
        val root = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(14), dp(18), dp(26)) }
        root.addView(TextView(a).apply { text = "🌐"; textSize = 34f; gravity = Gravity.CENTER })
        root.addView(TextView(a).apply {
            text = a.getString(R.string.lang_title) + "\nభాషను ఎంచుకోండి · भाषा चुनें · ਭਾਸ਼ਾ ਚੁਣੋ"
            textSize = 17f; setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER; setTextColor(brand)
        })
        root.addView(TextView(a).apply {
            text = a.getString(R.string.lang_sub); textSize = 12.5f; gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(a, R.color.muted)); setPadding(0, dp(4), 0, dp(12))
        })
        val cur = current()
        val grid = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        ALL.chunked(2).forEach { pair ->
            val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { l ->
                val sel = chosen(a) && l.code == cur
                val card = LinearLayout(a).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    setPadding(dp(8), dp(16), dp(8), dp(16))
                    background = round(if (sel) Color.parseColor("#E6F4EA") else Color.WHITE, if (sel) Color.parseColor("#137333") else Color.parseColor("#D5DEE5"))
                    isClickable = true; isFocusable = true
                    setOnClickListener { d.dismiss(); set(a, l.code); onDone() }
                }
                card.addView(TextView(a).apply { text = l.native; textSize = 22f; setTypeface(typeface, Typeface.BOLD); setTextColor(brand); gravity = Gravity.CENTER })
                card.addView(TextView(a).apply { text = (if (sel) "✓ " else "") + l.english + " · " + l.hello; textSize = 12f; gravity = Gravity.CENTER; setTextColor(ContextCompat.getColor(a, R.color.muted)) })
                row.addView(card, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
            }
            grid.addView(row)
        }
        root.addView(grid)
        root.addView(TextView(a).apply {
            text = a.getString(R.string.lang_web_note); textSize = 11.5f; gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(a, R.color.muted)); setPadding(dp(6), dp(10), dp(6), 0)
        })
        d.setContentView(root)
        if (firstTime) { d.setCancelable(false) }
        d.show()
    }
}
