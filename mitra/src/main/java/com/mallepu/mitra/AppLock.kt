package com.mallepu.mitra

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.text.InputFilter
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The app's own lock: a 4-digit PIN chosen on this phone, with fingerprint or face if the phone has it.
 * Shown when the app opens and after 5 minutes away. The PIN is stored only as a salted hash on this phone.
 * "Forgot PIN" signs the phone out (cookies and saved page data are cleared) and asks for a new PIN.
 */
class AppLock(private val a: Activity, private val root: FrameLayout, private val onForget: () -> Unit) {
    private val p = a.getSharedPreferences("mitra_lock", Context.MODE_PRIVATE)
    private var view: View? = null
    private var awayAt = 0L
    private var wrong = 0

    val isShown get() = view != null

    fun away() { awayAt = System.currentTimeMillis() }
    fun back() { if (view == null && awayAt > 0 && System.currentTimeMillis() - awayAt > 5 * 60_000L) show() }

    private fun hash(pin: String, salt: String) =
        Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest((salt + ":" + pin).toByteArray()), Base64.NO_WRAP)

    private fun dp(v: Int) = (v * a.resources.displayMetrics.density).toInt()

    fun show() {
        if (view != null) return
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(48), dp(28), dp(28))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF0F1F3D.toInt(), 0xFF0B5D3F.toInt()))
            isClickable = true
        }
        box.addView(ImageView(a).apply { setImageResource(R.mipmap.ic_launcher) }, LinearLayout.LayoutParams(dp(96), dp(96)))
        box.addView(TextView(a).apply {
            text = "PEACEFUL TRADING BY MFS"; setTextColor(Color.WHITE); textSize = 20f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })
        box.addView(TextView(a).apply { text = "(mallepufinancialsolutions.com)"; setTextColor(0xCCFFFFFF.toInt()); textSize = 13f; gravity = Gravity.CENTER })
        val title = TextView(a).apply { setTextColor(Color.WHITE); textSize = 17f; gravity = Gravity.CENTER; setPadding(0, dp(30), 0, dp(10)) }
        val pin = EditText(a).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(4)); gravity = Gravity.CENTER; textSize = 26f; letterSpacing = 0.6f
            setTextColor(0xFF0F1F3D.toInt()); hint = "••••"
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(14).toFloat() }
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        val msg = TextView(a).apply { setTextColor(0xFFFFD27A.toInt()); textSize = 14f; gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) }
        fun btn(t: String, solid: Boolean) = Button(a).apply {
            text = t; isAllCaps = false; textSize = 16f
            setTextColor(if (solid) 0xFF0F1F3D.toInt() else Color.WHITE)
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); if (solid) setColor(0xFFF2A516.toInt()) else { setColor(Color.TRANSPARENT); setStroke(dp(1), Color.WHITE) } }
        }
        val ok = btn("Open", true)
        val bio = btn("Use fingerprint", false)
        val forgot = TextView(a).apply { text = "Forgot PIN?"; setTextColor(Color.WHITE); textSize = 15f; gravity = Gravity.CENTER; setPadding(0, dp(18), 0, 0); paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG }
        val help = TextView(a).apply { text = "Help: call or WhatsApp 9505 789 689"; setTextColor(0xCCFFFFFF.toInt()); textSize = 13f; gravity = Gravity.CENTER; setPadding(0, dp(24), 0, 0) }
        val lp = { LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) } }
        box.addView(title); box.addView(pin, lp()); box.addView(msg); box.addView(ok, lp()); box.addView(bio, lp()); box.addView(forgot); box.addView(help)

        var first = ""
        val saved = p.getString("h", null)
        fun setMode() {
            title.text = when { saved != null -> "Enter your 4-digit PIN"; first.isEmpty() -> "Choose a 4-digit PIN for this phone"; else -> "Enter the same PIN again" }
            bio.visibility = if (saved != null && canBio()) View.VISIBLE else View.GONE
            forgot.visibility = if (saved != null) View.VISIBLE else View.GONE
        }
        setMode()
        ok.setOnClickListener {
            val v = pin.text.toString()
            if (v.length != 4) { msg.text = "Please enter 4 digits."; return@setOnClickListener }
            if (saved != null) {
                if (hash(v, p.getString("s", "")!!) == saved) { wrong = 0; hide() }
                else { wrong++; pin.setText(""); msg.text = if (wrong >= 5) "Too many wrong tries. Use Forgot PIN." else "Wrong PIN. Try again."; if (wrong >= 5) ok.isEnabled = false }
            } else if (first.isEmpty()) { first = v; pin.setText(""); msg.text = ""; setMode() }
            else if (first == v) {
                val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.let { Base64.encodeToString(it, Base64.NO_WRAP) }
                p.edit().putString("s", salt).putString("h", hash(v, salt)).apply(); hide()
            } else { first = ""; pin.setText(""); msg.text = "The two PINs were different. Choose again."; setMode() }
        }
        bio.setOnClickListener { askBio() }
        forgot.setOnClickListener {
            AlertDialog.Builder(a).setTitle("Forgot PIN?")
                .setMessage("For your safety this phone will be signed out of MFS Mitra, your algo account and mutual funds. Then choose a new PIN and log in again with your email and password.")
                .setPositiveButton("Sign out and reset") { _, _ -> p.edit().clear().apply(); onForget(); hideNow(); show() }
                .setNegativeButton("Cancel", null).show()
        }
        view = box
        root.addView(box, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (saved != null && canBio()) box.post { askBio() } else pin.requestFocus()
    }

    private fun canBio() = Build.VERSION.SDK_INT >= 28 && (a.packageManager.hasSystemFeature("android.hardware.fingerprint") || a.packageManager.hasSystemFeature("android.hardware.biometrics.face"))

    private fun askBio() {
        if (Build.VERSION.SDK_INT < 28) return
        try {
            BiometricPrompt.Builder(a).setTitle("Open MFS Mitra").setNegativeButton("Use PIN", a.mainExecutor) { _, _ -> }
                .build().authenticate(CancellationSignal(), a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { wrong = 0; hide() }
                })
        } catch (_: Exception) { }
    }

    private fun hideNow() { view?.let { root.removeView(it) }; view = null }
    private fun hide() {
        view?.let { (a.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(it.windowToken, 0) }
        hideNow(); awayAt = 0
    }
}
