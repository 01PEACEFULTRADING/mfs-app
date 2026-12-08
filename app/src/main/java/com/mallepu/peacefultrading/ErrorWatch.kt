package com.mallepu.peacefultrading

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.webkit.CookieManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One deployment that needs attention (order error, exit pending, blocked). */
data class Issue(
    val sid: Long,
    val client: String,
    val email: String,
    val strategy: String,
    val status: String,
    val url: String,
    val reason: String = "",
    val at: String = ""
) {
    val key: String get() = "$sid|$status"

    fun toJson(): JSONObject = JSONObject()
        .put("sid", sid).put("client", client).put("email", email)
        .put("strategy", strategy).put("status", status).put("url", url)
        .put("reason", reason).put("at", at)

    companion object {
        fun fromJson(j: JSONObject) = Issue(
            j.optLong("sid"), j.optString("client"), j.optString("email"),
            j.optString("strategy"), j.optString("status"), j.optString("url"),
            j.optString("reason"), j.optString("at")
        )
    }
}

/**
 * Finds live deployments whose status shows a problem, remembers which ones were
 * already reported, and explains each status in plain words.
 * It only READS statuses: it never presses Try Again / Cancel / Completed Manually.
 */
object ErrorWatch {

    fun isProblem(status: String): Boolean {
        val s = status.lowercase().replace('_', '-').replace(' ', '-')
        return s.contains("error") || s.contains("exit-pending") || s.contains("blocked") ||
            s.contains("reject") || s.contains("fail")
    }

    /** Plain-language meaning of a status, for the owner. */
    fun meaning(status: String): String {
        val s = status.lowercase().replace('_', '-').replace(' ', '-')
        return when {
            s.contains("exit-pending") -> "An exit was sent but is not confirmed. The position may still be OPEN at the broker."
            s.contains("error") -> "The broker did not complete an order (margin, price band, token or broker rejection). The strategy is waiting for a decision."
            s.contains("blocked") -> "The strategy is blocked and is not checking any conditions."
            else -> "The order or strategy needs attention."
        }
    }

    /** Short, calm message for clients (no technical detail, no action asked from them). */
    fun clientText(i: Issue) =
        "${i.strategy}\nStatus: ${i.status}" + (if (i.at.isNotBlank()) "  ·  ${i.at}" else "") +
            "\nReason: " + i.reason.ifBlank { "the broker did not complete an order." } +
            "\nWhat to do: ${clientHint(i.reason)}" +
            "\nQuestions? Call / WhatsApp 9505 789 689."

    private val errWords = Regex("(?i)(error|not_ok|reject|fail|insufficient|exception|invalid|margin|denied|timeout|timed out|rms|blocked)")
    private val emsg = Regex("""['"]emsg['"]\s*:\s*['"]([^'"]+)""")

    /** Makes a raw engine / broker log line readable. */
    fun cleanReason(raw: String): String {
        emsg.find(raw)?.let { return it.groupValues[1].trim().take(220) }
        var t = raw.replace(Regex("^\\d{2}:\\d{2}:\\d{2},\\d+ - [A-Z]+ - \\d+ \\| \\d+ :?"), "").trim()
        t = t.replace(Regex("\\s+"), " ")
        return t.take(220)
    }

    /** Suggested next step for the owner, from the reason text. */
    fun hint(reason: String): String {
        val r = reason.lowercase()
        return when {
            Regex("margin|insufficient|fund|balance").containsMatchIn(r) -> "Likely low funds/margin in the client's Zebu account: ask them to add funds, then Clear Errors and Retry."
            Regex("token|session|login|auth|unauthori|expired").containsMatchIn(r) -> "Broker login expired: the client must log in to the broker again in the portal, then Clear Errors and Retry."
            Regex("price|band|circuit|ltp|freeze|tick").containsMatchIn(r) -> "Price band / limit price issue: check the option's price at the broker, then Retry or Cancel."
            Regex("rms|block|not allowed|ban").containsMatchIn(r) -> "Broker RMS rejected it: check the client's account limits at Zebu before retrying."
            Regex("timeout|timed out|connection|network").containsMatchIn(r) -> "Broker did not answer in time: check at Zebu whether the order went through before retrying."
            else -> "Open the notification log, check the client's positions at Zebu, then choose Retry, Cancel or Completed Manually."
        }
    }

    private fun istTime(utc: String): String = try {
        val inF = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        val outF = java.text.SimpleDateFormat("dd MMM, hh:mm a", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("Asia/Kolkata") }
        outF.format(inF.parse(utc.take(19))!!)
    } catch (e: Exception) { "" }

    /** Reads the deployment's notification log in the admin portal and picks the newest error line. */
    fun fetchReason(base: String, sid: Long): Pair<String, String> = try {
        val arr = get(base, "/all-deployed/strategy/notification/$sid").optJSONArray("data") ?: JSONArray()
        var pick: JSONObject? = null
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            if (errWords.containsMatchIn(m.optString("message"))) { pick = m; break }
        }
        val m = pick ?: arr.optJSONObject(0)
        if (m == null) "" to "" else cleanReason(m.optString("message")) to istTime(m.optString("timestamp"))
    } catch (e: Exception) { "" to "" }

    /** What each option in the portal's Manage menu does. The owner chooses; the app never clicks it. */
    const val ADMIN_GUIDE =
        "Open the deployment in the portal → Manage / Notification log, read the reason, then choose:\n" +
            "• Clear Errors and Retry – sends the same order to the broker again (use when the cause is fixed: margin added, broker login refreshed).\n" +
            "• Cancel – drops the order; the strategy carries on without it (use when the order is no longer wanted).\n" +
            "• Completed Manually – you placed or closed it yourself at the broker; Tradetron marks it done.\n" +
            "Check the client's positions at Zebu first, so nothing stays open by mistake."

    private class LoggedOut : Exception()

    private fun get(base: String, path: String): JSONObject {
        val cookie = CookieManager.getInstance().getCookie(base)
        if (cookie.isNullOrBlank()) throw LoggedOut()
        val c = (URL(base + path).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Cookie", cookie)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Requested-With", "XMLHttpRequest")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MFSAdmin/1.0")
        }
        val code = c.responseCode
        if (code in 300..399 || code == 401 || code == 403 || code == 419) { c.disconnect(); throw LoggedOut() }
        val body = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (!body.trimStart().startsWith("{")) throw LoggedOut()
        return JSONObject(body)
    }

    /** Result of an admin check: issues found, or why the check could not run. */
    class Check(val issues: List<Issue>?, val loggedOut: Boolean = false)

    /** Every LIVE AUTO client deployment whose status shows a problem. */
    fun fetchAdmin(): Check {
        val base = MainActivity.ADMIN_BASE
        return try {
            val q = "execution=" + URLEncoder.encode("LIVE AUTO", "UTF-8") + "&status=&exchange=&template_id=&broker_id=&user_id="
            val out = ArrayList<Issue>()
            var page = 1
            var last = 1
            do {
                val d = get(base, "/all-deployed/strategies/all?$q&page=$page").optJSONObject("data") ?: break
                val arr = d.optJSONArray("data") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    val st = s.optString("status")
                    if (!isProblem(st)) continue
                    val sid = s.optLong("id")
                    val u = s.optJSONObject("user")
                    val t = s.optJSONObject("template")
                    val (why, at) = fetchReason(base, sid)
                    out += Issue(
                        sid,
                        u?.optString("name").orEmpty().ifBlank { "Client" },
                        u?.optString("email").orEmpty(),
                        Fmt.shortName(t?.optString("name").orEmpty().ifBlank { "Strategy #$sid" }),
                        st,
                        s.optString("profile_url").ifBlank { "$base/all-deployed/list" },
                        why, at
                    )
                }
                last = d.optJSONObject("pagination")?.optInt("last_page", 1) ?: 1
                page++
            } while (page <= last && page <= 40)
            Check(out)
        } catch (e: LoggedOut) {
            Check(null, loggedOut = true)
        } catch (e: Exception) {
            Check(null)
        }
    }

    /** Client: problem statuses in the same summary the P&L chip reads. */
    fun fromClientSummary(data: JSONObject): List<Issue> {
        val arr = data.optJSONArray("summary_strategy") ?: return emptyList()
        val out = ArrayList<Issue>()
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val st = s.optString("status").ifBlank { s.optString("deployment_status") }
            if (!isProblem(st)) continue
            val sid = s.optLong("id")
            out += Issue(
                sid, "", "", Fmt.shortName(s.optString("template_name", "Strategy")), st,
                "${PnlFetcher.BASE}/dashboard"
            )
        }
        return out
    }

    /** Client-friendly next step, from the reason text. */
    fun clientHint(reason: String): String {
        val r = reason.lowercase()
        return when {
            Regex("margin|insufficient|fund|balance").containsMatchIn(r) -> "Please add funds to your Zebu trading account. Our team will retry the order after that."
            Regex("token|session|login|auth|unauthori|expired").containsMatchIn(r) -> "Your broker login has expired. Please log in to your broker again from the app (Brokers). Our team will retry after that."
            else -> "Our team has been alerted and is fixing it. Please don't change anything in your broker account."
        }
    }

    /** Reads a client's own notification log (same data as the website's notification button). */
    private fun clientReason(base: String, sid: Long): Pair<String, String> {
        val paths = listOf(
            "/end-points/deployed/strategy/notification/$sid",
            "/end-points/deployed/notification/$sid",
            "/end-points/strategy/notification/$sid"
        )
        for (p in paths) {
            try {
                val arr = get(base, p).optJSONArray("data") ?: continue
                var pick: JSONObject? = null
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    if (errWords.containsMatchIn(m.optString("message"))) { pick = m; break }
                }
                val m = pick ?: arr.optJSONObject(0) ?: continue
                return cleanReason(m.optString("message")) to istTime(m.optString("timestamp"))
            } catch (_: Exception) { }
        }
        return "" to ""
    }

    /** Client: the client's own deployments (same list the website dashboard loads), with reasons for any error. */
    fun fetchClient(): Check {
        val base = PnlFetcher.BASE
        return try {
            val out = ArrayList<Issue>()
            var page = 1
            var last = 1
            do {
                val d = get(base, "/end-points/deployed/list?page=$page").optJSONObject("data") ?: break
                val arr = d.optJSONArray("data") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    val st = s.optString("status")
                    if (!isProblem(st)) continue
                    val sid = s.optLong("id")
                    val name = s.optJSONObject("template")?.optString("name").orEmpty()
                        .ifBlank { s.optString("template_name") }.ifBlank { s.optString("name") }.ifBlank { "Strategy" }
                    val (why, at) = clientReason(base, sid)
                    out += Issue(sid, "", "", Fmt.shortName(name), st, "$base/dashboard", why, at)
                }
                last = d.optJSONObject("pagination")?.optInt("last_page", 1) ?: 1
                page++
            } while (page <= last && page <= 10)
            Check(out)
        } catch (e: LoggedOut) {
            Check(null, loggedOut = true)
        } catch (e: Exception) {
            Check(null)
        }
    }

    /* ----- memory: which issues were already reported ----- */

    private fun prefs(c: Context) = c.getSharedPreferences("mfs_errors", Context.MODE_PRIVATE)

    fun active(c: Context): List<Issue> {
        val arr = try { JSONArray(prefs(c).getString("active", "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(Issue::fromJson) }
    }

    /** Saves the current list and returns (newly appeared, resolved since last check). */
    fun update(c: Context, now: List<Issue>): Pair<List<Issue>, List<Issue>> {
        val before = active(c)
        val beforeKeys = before.map { it.key }.toSet()
        val nowKeys = now.map { it.key }.toSet()
        val arr = JSONArray().also { a -> now.forEach { a.put(it.toJson()) } }
        prefs(c).edit().putString("active", arr.toString()).apply()
        return now.filter { it.key !in beforeKeys } to before.filter { it.key !in nowKeys }
    }

    /** Sends a high-priority alert that opens the given page in the app. */
    fun notify(c: Context, id: Int, title: String, text: String, url: String?) {
        val intent = Intent(c, LockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (url != null) intent.putExtra(MainActivity.EXTRA_URL, url)
        val pi = PendingIntent.getActivity(c, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, Notif.CH_ERRORS)
            .setSmallIcon(R.drawable.ic_stat_trend)
            .setContentTitle(title)
            .setContentText(text.substringBefore('\n'))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try { NotificationManagerCompat.from(c).notify(id, n) } catch (_: SecurityException) { }
    }

    fun notifId(i: Issue) = 3000 + (i.key.hashCode() and 0x3FF)
}

/**
 * Admin app only: watches every client's LIVE deployment in the background
 * (every 30 s in market hours) and raises an alert the moment one goes into
 * error / exit pending / blocked, and again when it is resolved.
 */
class AdminWatchService : Service() {

    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private var loggedOutNotified = false

    companion object {
        const val ID_WATCH = 1002

        fun start(c: Context) {
            if (!BuildConfig.IS_ADMIN) return
            try { ContextCompat.startForegroundService(c, Intent(c, AdminWatchService::class.java)) } catch (_: Exception) { }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("adminwatch").also { it.start() }
        handler = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this, ID_WATCH, status("Watching client orders…", "Checks every 30 s in market hours"),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        )
        handler.removeCallbacksAndMessages(null)
        handler.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        thread.quitSafely()
        super.onDestroy()
    }

    private val tick = object : Runnable {
        override fun run() {
            val open = Market.isOpen()
            check()
            handler.postDelayed(this, if (open) 30_000L else 15 * 60_000L)
        }
    }

    private fun check() {
        val r = ErrorWatch.fetchAdmin()
        if (r.loggedOut) {
            show("Please log in to MFS ADMIN again", "Order-error watch is paused until you log in.")
            if (!loggedOutNotified) {
                ErrorWatch.notify(this, 2999, "MFS ADMIN: log in again", "Order-error watch is paused until you open the admin app and log in.", null)
                loggedOutNotified = true
            }
            return
        }
        val now = r.issues ?: return // network blip: keep the last state
        loggedOutNotified = false
        val (fresh, resolved) = ErrorWatch.update(this, now)
        fresh.forEach { i ->
            ErrorWatch.notify(
                this, ErrorWatch.notifId(i),
                "⚠️ ${i.client} · ${i.strategy}",
                "Status: ${i.status}" + (if (i.at.isNotBlank()) " · ${i.at}" else "") +
                    (if (i.reason.isNotBlank()) "\nWhy: ${i.reason}" else "\n${ErrorWatch.meaning(i.status)}") +
                    "\nFix: ${ErrorWatch.hint(i.reason)}",
                i.url
            )
        }
        resolved.forEach { i ->
            ErrorWatch.notify(this, ErrorWatch.notifId(i), "✅ Resolved · ${i.client}", "${i.strategy} is no longer in ${i.status}.", null)
        }
        if (now.isEmpty()) show("✅ All live client orders OK", if (Market.isOpen()) "Checked just now · every 30 s" else "Market closed")
        else show("⚠️ ${now.size} live deployment(s) need attention", now.joinToString(" · ") { "${it.client}: ${it.status}" })
    }

    private fun status(title: String, text: String): Notification {
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, Notif.CH_LIVE)
            .setSmallIcon(R.drawable.ic_stat_trend)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setShowWhen(true).setWhen(System.currentTimeMillis())
            .setContentIntent(pi)
            .build()
    }

    private fun show(title: String, text: String) {
        try { NotificationManagerCompat.from(this).notify(ID_WATCH, status(title, text)) } catch (_: SecurityException) { }
    }
}
