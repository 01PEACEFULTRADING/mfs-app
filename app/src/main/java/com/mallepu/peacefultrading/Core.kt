package com.mallepu.peacefultrading

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Base64
import android.webkit.CookieManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/* ---------------- App: tracks lock state ---------------- */

class MfsApp : Application(), DefaultLifecycleObserver {
    var unlocked = false
    private var backgroundAt = 0L

    override fun onCreate() {
        super<Application>.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        Notif.createChannels(this)
        TickStore.dir = filesDir
        // Android 15+ draws apps edge to edge: every screen keeps its content clear of the status bar, navigation bar and keyboard.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: android.app.Activity) {
                val c = a.findViewById<android.view.View>(android.R.id.content) ?: return
                if (c.getTag(R.id.mfs_insets) != null) return
                c.setTag(R.id.mfs_insets, true)
                androidx.core.view.WindowCompat.getInsetsController(a.window, a.window.decorView).isAppearanceLightStatusBars = false
                c.setBackgroundColor(androidx.core.content.ContextCompat.getColor(a, R.color.brand_deep))
                androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(c) { v, ins ->
                    val b = ins.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.ime() or androidx.core.view.WindowInsetsCompat.Type.displayCutout())
                    v.setPadding(b.left, b.top, b.right, b.bottom); androidx.core.view.WindowInsetsCompat.CONSUMED
                }
                androidx.core.view.ViewCompat.requestApplyInsets(c)
            }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) {}
            override fun onActivityResumed(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivityStopped(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        })
    }

    override fun onStop(owner: LifecycleOwner) {
        backgroundAt = System.currentTimeMillis()
    }

    override fun onStart(owner: LifecycleOwner) {
        val mins = Prefs.lockMinutes(this)
        if (unlocked && backgroundAt > 0 && mins >= 0 &&
            System.currentTimeMillis() - backgroundAt >= mins * 60_000L
        ) {
            unlocked = false
        }
    }
}

/* ---------------- Settings (client controls) ---------------- */

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("mfs_prefs", Context.MODE_PRIVATE)

    fun flash(c: Context) = p(c).getBoolean("flash", true)
    fun setFlash(c: Context, v: Boolean) = p(c).edit().putBoolean("flash", v).apply()

    fun liveNotif(c: Context) = p(c).getBoolean("live_notif", true)
    fun setLiveNotif(c: Context, v: Boolean) = p(c).edit().putBoolean("live_notif", v).apply()

    fun tradeAlerts(c: Context) = p(c).getBoolean("trade_alerts", true)
    fun setTradeAlerts(c: Context, v: Boolean) = p(c).edit().putBoolean("trade_alerts", v).apply()

    fun ticker(c: Context) = p(c).getBoolean("ticker", true)
    fun setTicker(c: Context, v: Boolean) = p(c).edit().putBoolean("ticker", v).apply()

    fun cards(c: Context) = p(c).getBoolean("cards", true)
    fun setCards(c: Context, v: Boolean) = p(c).edit().putBoolean("cards", v).apply()

    fun biometric(c: Context) = p(c).getBoolean("biometric", true)
    fun setBiometric(c: Context, v: Boolean) = p(c).edit().putBoolean("biometric", v).apply()

    /** minutes in background before asking again; 0 = every time */
    fun lockMinutes(c: Context) = p(c).getInt("lock_minutes", 3)
    fun setLockMinutes(c: Context, v: Int) = p(c).edit().putInt("lock_minutes", v).apply()

    fun hasPin(c: Context) = p(c).contains("pin_hash")

    fun setPin(c: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val s = Base64.encodeToString(salt, Base64.NO_WRAP)
        p(c).edit().putString("pin_salt", s).putString("pin_hash", hash(s, pin)).apply()
    }

    fun checkPin(c: Context, pin: String): Boolean {
        val s = p(c).getString("pin_salt", null) ?: return false
        return hash(s, pin) == p(c).getString("pin_hash", "")
    }

    private fun hash(salt: String, pin: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray())
        return Base64.encodeToString(d, Base64.NO_WRAP)
    }

    fun consentOk(c: Context) = p(c).getBoolean("consent_ok", false)
    fun consentEmail(c: Context) = p(c).getString("consent_email", "") ?: ""
    fun consentMobile(c: Context) = p(c).getString("consent_mobile", "") ?: ""
    fun setConsent(c: Context, email: String, mobile: String) =
        p(c).edit().putBoolean("consent_ok", true).putString("consent_email", email).putString("consent_mobile", mobile).apply()
    fun clearConsent(c: Context) = p(c).edit().putBoolean("consent_ok", false).apply()

    fun lastOpenKeys(c: Context): Set<String> = p(c).getStringSet("open_keys", emptySet()) ?: emptySet()
    fun setLastOpenKeys(c: Context, v: Set<String>) = p(c).edit().putStringSet("open_keys", v).apply()
}

/* ---------------- Formatting ---------------- */

object Fmt {
    private val nf: NumberFormat = NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
        minimumFractionDigits = 2; maximumFractionDigits = 2
    }

    fun inr(v: Double, sign: Boolean = true): String {
        val s = nf.format(abs(v))
        val prefix = if (!sign) (if (v < 0) "-" else "") else if (v > 0.004) "+" else if (v < -0.004) "-" else ""
        return "₹ $prefix$s"
    }

    fun dot(v: Double) = if (v >= 0) "🟢" else "🔴"

    /** "MFS MOMENTUM PRO SCALPER-(NIFTYBANK-CAPITAL50K)-Very HIGH RISK" -> "NIFTYBANK-CAPITAL50K" */
    fun shortName(name: String): String {
        // New style: "NIFTY 50 PRO SCALPER | ₹50K Capital | Intraday Options | VERY HIGH RISK" -> "NIFTY 50 PRO SCALPER · ₹50K"
        if (name.contains("|")) {
            val p = name.split("|").map { it.trim() }
            return (p[0] + (p.getOrNull(1)?.replace(Regex("(?i)\\s*capital"), "")?.let { " · $it" } ?: "")).take(40)
        }
        val m = Regex("\\(([^)]+)\\)").find(name)
        return m?.groupValues?.get(1)?.trim() ?: name.take(32)
    }
}

/* ---------------- Market hours (IST) ---------------- */

object Market {
    fun isOpen(): Boolean {
        val c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
        val d = c.get(Calendar.DAY_OF_WEEK)
        if (d == Calendar.SATURDAY || d == Calendar.SUNDAY) return false
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        return m in (9 * 60 + 5)..(15 * 60 + 40)
    }
}

/* ---------------- Reads the same data the dashboard shows ---------------- */

data class Position(
    val key: String,
    val strategy: String,
    val instrument: String,
    val side: String,
    val qty: Double,
    val entryPrice: Double,
    val ltp: Double,
    val pnl: Double
)

data class Snapshot(
    val ok: Boolean,
    val loggedOut: Boolean = false,
    val pnl: Double = 0.0,
    val capital: Double = 0.0,
    val open: List<Position> = emptyList(),
    val runCount: Int = 0,
    val strategyPnl: Map<String, Double> = emptyMap(),
    val error: String? = null,
    val errors: List<StratError> = emptyList(),
    val raw: JSONObject? = null
)

/** A deployed strategy that the portal shows in an error state. */
data class StratError(val id: Long, val strategy: String, val message: String)

object PnlFetcher {
    const val BASE = "https://mallepufinancialsolutions.com"

    fun fetch(): Snapshot {
        val cookie = try {
            CookieManager.getInstance().getCookie(BASE)
        } catch (e: Throwable) {
            null
        }
        if (cookie.isNullOrBlank()) return Snapshot(ok = false, loggedOut = true)

        return try {
            val conn = (URL("$BASE/end-points/deployed/summary").openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Cookie", cookie)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-Requested-With", "XMLHttpRequest")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MFSApp/1.0")
            }
            val code = conn.responseCode
            if (code in 300..399 || code == 401 || code == 403 || code == 419) {
                conn.disconnect(); return Snapshot(ok = false, loggedOut = true)
            }
            val body = (if (code >= 400) conn.errorStream else conn.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
            conn.disconnect()
            if (!body.trimStart().startsWith("{")) return Snapshot(ok = false, loggedOut = true)
            parse(JSONObject(body))
        } catch (e: Exception) {
            Snapshot(ok = false, error = e.message ?: "Network error")
        }
    }

    /** Error text of one strategy, if its status (or any status-like field) says "Error". */
    fun errorOf(s: JSONObject): String? {
        val keys = listOf("status", "strategy_status", "deployment_status", "state", "broker_status")
        val st = keys.map { s.optString(it) }.firstOrNull { it.contains("error", true) } ?: return null
        val msgKeys = listOf("error_message", "last_error", "error", "message", "status_message", "remarks", "reason")
        val msg = msgKeys.map { k -> s.opt(k)?.takeIf { it is String }?.toString().orEmpty() }
            .firstOrNull { it.isNotBlank() && !it.equals(st, true) && it.length < 400 }
        return listOfNotNull(st.trim(), msg?.trim()).joinToString(" — ")
    }

    private fun parse(root: JSONObject): Snapshot {
        val data = root.optJSONObject("data") ?: return Snapshot(ok = false, error = "No data")
        val strategies = data.optJSONArray("summary_strategy") ?: JSONArray()
        val names = HashMap<Long, String>()
        val errs = ArrayList<StratError>()
        val stratPnl = LinkedHashMap<String, Double>()
        var total = 0.0
        var capital = 0.0
        var runs = 0
        for (i in 0 until strategies.length()) {
            val s = strategies.optJSONObject(i) ?: continue
            val name = s.optString("template_name", "Strategy")
            names[s.optLong("id")] = name
            val pnl = s.optDouble("sum_of_pnl", 0.0).let { if (it.isNaN()) 0.0 else it }
            total += pnl
            capital += s.optDouble("capital", 0.0).let { if (it.isNaN()) 0.0 else it }
            runs += s.optInt("run_counter", 0)
            stratPnl[name] = (stratPnl[name] ?: 0.0) + pnl
            errorOf(s)?.let { errs += StratError(s.optLong("id"), name, it) }
        }
        val positions = data.optJSONArray("combined_position") ?: JSONArray()
        // Buy and sell legs of the same option are listed separately: net them per strategy + instrument.
        class Acc(var qty: Double = 0.0, var pnl: Double = 0.0, var side: String = "", var entry: Double = 0.0, var ltp: Double = 0.0, var strat: String = "")
        val acc = LinkedHashMap<String, Acc>()
        for (i in 0 until positions.length()) {
            val p = positions.optJSONObject(i) ?: continue
            val q = p.optDouble("quantity", 0.0).let { if (it.isNaN()) 0.0 else it }
            val sid = p.optLong("strategy_id")
            val instrument = p.optString("Instrument", p.optString("underlying", "Position"))
            val a = acc.getOrPut("$sid|$instrument") { Acc(strat = names[sid] ?: p.optString("deployment", "Strategy")) }
            if (abs(a.qty) < 1e-9) { // first leg decides the direction and entry price
                a.side = if (q >= 0) "BUY" else "SELL"
                a.entry = p.optDouble("entry_price", 0.0)
            }
            a.qty += q
            a.pnl += p.optDouble("pnl", 0.0).let { if (it.isNaN()) 0.0 else it }
            a.ltp = p.optDouble("ltp", a.ltp)
            TickStore.add(instrument, p.optDouble("ltp", 0.0))
        }
        val open = acc.filter { abs(it.value.qty) > 1e-9 }.map { (k, a) ->
            Position(
                key = k, strategy = a.strat, instrument = k.substringAfter('|'),
                side = if (a.qty > 0) "BUY" else "SELL", qty = abs(a.qty),
                entryPrice = a.entry, ltp = a.ltp, pnl = a.pnl
            )
        }
        return Snapshot(ok = true, pnl = total, capital = capital, open = open, runCount = runs, strategyPnl = stratPnl, errors = errs, raw = data)
    }
}

/* ---------------- Notification channels ---------------- */

object Notif {
    const val CH_LIVE = "live_pnl"
    const val CH_TRADES = "trade_alerts"
    const val ID_LIVE = 1001

    fun createChannels(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_LIVE, c.getString(R.string.ch_live), NotificationManager.IMPORTANCE_LOW).apply {
                description = c.getString(R.string.ch_live_desc)
                setShowBadge(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_TRADES, c.getString(R.string.ch_trades), NotificationManager.IMPORTANCE_HIGH).apply {
                description = c.getString(R.string.ch_trades_desc)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                enableVibration(true)
            }
        )
    }
}
