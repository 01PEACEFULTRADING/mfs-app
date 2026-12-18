package com.mallepu.peacefultrading

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Talks to the MFS consent system (Google Apps Script). */
object ConsentApi {
    private const val URL_EXEC =
        "https://script.google.com/macros/s/AKfycbycGPDdmtiq6TiHC0WEAecBa-WcZWE-NRG7ThB4izxTNjNdOhPJSJ7dAPwKIgtlxiv5yQ/exec"

    fun call(body: JSONObject): JSONObject {
        return try {
            // Apps Script answers a POST with a redirect; the result is fetched from the redirect with GET.
            val c = (URL(URL_EXEC).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("Content-Type", "text/plain; charset=utf-8")
            }
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            var code = c.responseCode
            var conn = c
            var hops = 0
            while (code in 300..399 && hops < 5) {
                val loc = conn.getHeaderField("Location") ?: break
                conn.disconnect()
                conn = (URL(loc).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 30_000
                }
                code = conn.responseCode
                hops++
            }
            val text = (if (code >= 400) conn.errorStream else conn.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
            conn.disconnect()
            JSONObject(text)
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("error", "Network error. Please check your internet and try again.")
        }
    }

    fun deviceInfo(c: Context): String {
        val m = c.resources.displayMetrics
        return "Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL} · ${m.widthPixels}x${m.heightPixels} · MFS app ${BuildConfig.VERSION_NAME}"
    }
}

/**
 * Clients must tick "I accept all terms & conditions and will follow them" and confirm
 * with an email OTP before the portal opens in the app. Already-accepted clients pass
 * after a quick check.
 */
class ConsentActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private var terms: JSONObject? = null
    private var lang = "en"
    private var otpSent = false

    private lateinit var termsText: TextView
    private lateinit var name: EditText
    private lateinit var email: EditText
    private lateinit var mobile: EditText
    private lateinit var agree: CheckBox
    private lateinit var otp: EditText
    private lateinit var otpBox: View
    private lateinit var sendBtn: MaterialButton
    private lateinit var verifyBtn: MaterialButton
    private lateinit var msg: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_consent)
        termsText = findViewById(R.id.termsText)
        name = findViewById(R.id.inName)
        email = findViewById(R.id.inEmail)
        mobile = findViewById(R.id.inMobile)
        agree = findViewById(R.id.cbAgree)
        otp = findViewById(R.id.inOtp)
        otpBox = findViewById(R.id.otpBox)
        sendBtn = findViewById(R.id.btnSendOtp)
        verifyBtn = findViewById(R.id.btnVerify)
        msg = findViewById(R.id.consentMsg)

        email.setText(Prefs.consentEmail(this))
        mobile.setText(Prefs.consentMobile(this))

        findViewById<MaterialButtonToggleGroup>(R.id.langGroup).addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            lang = when (id) { R.id.langTe -> "te"; R.id.langHi -> "hi"; else -> "en" }
            renderTerms()
        }
        agree.setOnCheckedChangeListener { _, _ -> sendBtn.isEnabled = agree.isChecked }
        sendBtn.isEnabled = false
        sendBtn.setOnClickListener { send() }
        verifyBtn.setOnClickListener { verify() }
        findViewById<View>(R.id.cCall).setOnClickListener { open("tel:+919505789689") }
        findViewById<View>(R.id.cWa).setOnClickListener { open("https://wa.me/919505789689") }
        findViewById<View>(R.id.cMail).setOnClickListener { open("mailto:peacefultradingbymfs@gmail.com") }

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) { override fun handleOnBackPressed() { moveTaskToBack(true) } })
        loadTerms()
    }


    private fun open(u: String) = try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } catch (_: Exception) { }

    private fun loadTerms() {
        termsText.text = getString(R.string.loading_terms)
        io.execute {
            val r = ConsentApi.call(JSONObject().put("action", "terms"))
            ui.post {
                if (r.optBoolean("ok")) { terms = r; renderTerms() }
                else termsText.text = r.optString("error", getString(R.string.loading_terms_failed))
            }
        }
    }

    private fun renderTerms() {
        val t = terms?.optJSONObject("terms")?.optJSONObject(lang) ?: return
        val sb = StringBuilder()
        sb.append(t.optString("title")).append("\n\n").append(t.optString("intro")).append("\n\n")
        val cl = t.optJSONArray("clauses")
        if (cl != null) for (i in 0 until cl.length()) {
            val c = cl.optJSONArray(i) ?: continue
            sb.append(i + 1).append(". ").append(c.optString(0)).append(": ").append(c.optString(1)).append("\n\n")
        }
        sb.append("✔ ").append(t.optString("declaration"))
        sb.append("\n\n").append(getString(R.string.terms_version, terms?.optString("version") ?: ""))
        termsText.text = sb.toString()
    }

    private fun form(action: String): JSONObject = JSONObject()
        .put("action", action)
        .put("name", name.text.toString().trim())
        .put("email", email.text.toString().trim())
        .put("mobile", mobile.text.toString().trim())
        .put("strategy", "All MFS Strategies (current and future)")
        .put("agreed", agree.isChecked)
        .put("device", ConsentApi.deviceInfo(this))
        .put("userAgent", "MFS Android app")
        .put("langViewed", lang)

    private fun busy(b: Boolean, button: MaterialButton, text: Int) {
        button.isEnabled = !b
        button.text = getString(if (b) R.string.please_wait else text)
    }

    private fun send() {
        msg.visibility = View.GONE
        busy(true, sendBtn, R.string.send_otp)
        io.execute {
            // Already accepted (or exempt)? Then no OTP is needed.
            val st = ConsentApi.call(JSONObject().put("action", "status")
                .put("email", email.text.toString().trim()).put("mobile", mobile.text.toString().trim()))
            if (st.optBoolean("accepted")) { ui.post { done() }; return@execute }
            val r = ConsentApi.call(form("send"))
            ui.post {
                busy(false, sendBtn, R.string.resend_otp)
                when {
                    r.has("skip") -> done()
                    r.optBoolean("ok") -> {
                        otpSent = true
                        otpBox.visibility = View.VISIBLE
                        show(getString(R.string.otp_sent_to, r.optString("maskedEmail")), false)
                        otp.requestFocus()
                    }
                    else -> show(r.optString("error", getString(R.string.try_again)), true)
                }
            }
        }
    }

    private fun verify() {
        val code = otp.text.toString().trim()
        if (code.length != 6) { show(getString(R.string.enter_6_digit), true); return }
        busy(true, verifyBtn, R.string.verify_accept)
        io.execute {
            val r = ConsentApi.call(form("verify").put("otp", code).put("ip", ""))
            ui.post {
                busy(false, verifyBtn, R.string.verify_accept)
                if (r.optBoolean("ok")) {
                    show(getString(R.string.accepted_ref, r.optString("refId")), false)
                    ui.postDelayed({ done() }, 1200)
                } else show(r.optString("error", getString(R.string.try_again)), true)
            }
        }
    }

    private fun show(text: String, error: Boolean) {
        msg.text = text
        msg.setBackgroundResource(if (error) R.drawable.chip_loss else R.drawable.chip_profit)
        msg.setTextColor(getColor(if (error) R.color.loss_dark else R.color.profit_dark))
        msg.visibility = View.VISIBLE
    }

    private fun done() {
        Prefs.setConsent(this, email.text.toString().trim(), mobile.text.toString().trim())
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }
}
