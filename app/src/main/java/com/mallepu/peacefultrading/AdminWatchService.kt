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
import kotlin.math.abs

/**
 * Admin app only. Watches every client's LIVE strategies in the background and
 * alerts on each entry, exit and error, with the client's name, so the admin can
 * follow positions on the phone while busy. Polls every 40 s in market hours.
 */
class AdminWatchService : Service() {

    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private var lastOpen: Map<String, Pos> = emptyMap()
    private var lastErrors: Set<Long> = emptySet()
    private var initialised = false
    private var alertId = 3000
    private var names = HashMap<Long, JSONObject>()
    private var namesAt = 0L

    data class Pos(val key: String, val sid: Long, val client: String, val strategy: String, val instrument: String,
                   val qty: Double, val entry: Double, val pnl: Double)

    companion object {
        fun start(c: Context) {
            if (!BuildConfig.IS_ADMIN || !Prefs.tradeAlerts(c)) return
            try { ContextCompat.startForegroundService(c, Intent(c, AdminWatchService::class.java)) } catch (_: Exception) {}
        }
        fun stop(c: Context) { c.stopService(Intent(c, AdminWatchService::class.java)) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notif.createChannels(this)
        thread = HandlerThread("adminwatch").also { it.start() }
        handler = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(this, Notif.ID_LIVE, ongoing("Watching client positions", "Starting…"),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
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
            if (!Prefs.tradeAlerts(this@AdminWatchService)) { stopSelf(); return }
            val open = Market.isOpen()
            try { poll() } catch (_: LoggedOut) {
                show("Admin login needed", "Open the admin app and log in to keep watching client positions.")
            } catch (_: Exception) { /* network blip: keep last state */ }
            handler.postDelayed(this, if (open) 40_000L else 15 * 60_000L)
        }
    }

    private class LoggedOut : Exception()

    private val base = MainActivity.ADMIN_BASE

    private fun get(path: String): JSONObject {
        val cookie = CookieManager.getInstance().getCookie(base) ?: throw LoggedOut()
        val c = (URL(base + path).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false; connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Cookie", cookie); setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Requested-With", "XMLHttpRequest")
        }
        val code = c.responseCode
        if (code in 300..399 || code == 401 || code == 403 || code == 419) { c.disconnect(); throw LoggedOut() }
        val b = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (!b.trimStart().startsWith("{")) throw LoggedOut()
        return JSONObject(b)
    }

    private fun poll() {
        val q = "execution=" + URLEncoder.encode("LIVE AUTO", "UTF-8") + "&status=&exchange=&template_id=&broker_id=&user_id="
        if (System.currentTimeMillis() - namesAt > 5 * 60_000L || names.isEmpty()) {
            val m = HashMap<Long, JSONObject>()
            var p = 1; var last = 1
            do {
                val d = get("/all-deployed/strategies/all?$q&page=$p").optJSONObject("data") ?: break
                val arr = d.optJSONArray("data") ?: JSONArray()
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { m[it.optLong("id")] = it }
                last = d.optJSONObject("pagination")?.optInt("last_page", 1) ?: 1
                p++
            } while (p <= last && p <= 40)
            names = m; namesAt = System.currentTimeMillis()
        }
        class Acc(var qty: Double = 0.0, var pnl: Double = 0.0, var entry: Double = 0.0)
        val acc = LinkedHashMap<String, Acc>()
        val seen = HashSet<Long>()
        var total = 0.0
        var p = 1; var last = 1
        do {
            val d = get("/all-deployed/summary/all?$q&page=$p").optJSONObject("data") ?: break
            val cp = d.optJSONArray("combined_position") ?: JSONArray()
            for (i in 0 until cp.length()) {
                val x = cp.optJSONObject(i) ?: continue
                if (!seen.add(x.optLong("id"))) continue
                val key = "${x.optLong("strategy_id")}|${x.optString("Instrument", x.optString("underlying"))}"
                val a = acc.getOrPut(key) { Acc() }
                val qn = x.optDouble("quantity", 0.0).let { if (it.isNaN()) 0.0 else it }
                if (abs(a.qty) < 1e-9) a.entry = x.optDouble("entry_price", 0.0)
                a.qty += qn
                val pnl = x.optDouble("pnl", 0.0).let { if (it.isNaN()) 0.0 else it }
                a.pnl += pnl; total += pnl
            }
            last = d.optJSONObject("summary_strategy")?.optInt("last_page", 1) ?: 1
            p++
        } while (p <= last && p <= 40)

        fun clientOf(sid: Long) = names[sid]?.optJSONObject("user")?.optString("name").orEmpty().ifBlank { "Client" }
        fun stratOf(sid: Long) = Fmt.shortName(names[sid]?.optJSONObject("template")?.optString("name").orEmpty().ifBlank { "Strategy" })
        val all = acc.map { (k, a) ->
            val sid = k.substringBefore('|').toLongOrNull() ?: 0L
            Pos(k, sid, clientOf(sid), stratOf(sid), k.substringAfter('|'), a.qty, a.entry, a.pnl)
        }
        val now = all.filter { abs(it.qty) > 1e-9 }.associateBy { it.key }
        val errors = names.values.filter { it.optString("status").contains("Error", true) }.associateBy { it.optLong("id") }

        if (initialised) {
            now.values.filter { it.key !in lastOpen }.forEach { e ->
                alert("📈 Entry · ${e.client}", "${e.strategy}\n${if (e.qty > 0) "BUY" else "SELL"} ${e.instrument} · Qty ${abs(e.qty).toLong()}" +
                    (if (e.entry > 0) " @ ₹${"%.2f".format(e.entry)}" else ""))
            }
            lastOpen.values.filter { it.key !in now }.forEach { x ->
                val closed = all.firstOrNull { it.key == x.key }
                val pnl = closed?.pnl ?: x.pnl
                alert("${if (pnl >= 0) "✅" else "🔻"} Exit · ${x.client}", "${x.strategy}\n${x.instrument} closed · P&L ${Fmt.inr(pnl)}")
            }
            errors.keys.filter { it !in lastErrors }.forEach { sid ->
                alert("⚠️ Error · ${clientOf(sid)}", "${stratOf(sid)} · ${errors[sid]?.optString("status")}\nOpen the Today tab to check.")
            }
        }
        initialised = true
        lastOpen = now
        lastErrors = errors.keys

        val clients = now.values.map { it.client }.distinct()
        show("${Fmt.dot(total)} Clients P&L ${Fmt.inr(total)}",
            (if (clients.isEmpty()) "No open positions" else "${clients.size} client(s) open: " + clients.take(4).joinToString(", ")) +
                (if (errors.isNotEmpty()) " · ⚠️ ${errors.size} error(s)" else ""))
    }

    private fun openToday(): PendingIntent = PendingIntent.getActivity(this, 7,
        Intent(this, AdminTodayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun ongoing(title: String, text: String): Notification =
        NotificationCompat.Builder(this, Notif.CH_LIVE).setSmallIcon(R.drawable.ic_stat_trend)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setContentIntent(openToday()).build()

    private fun show(title: String, text: String) {
        try { NotificationManagerCompat.from(this).notify(Notif.ID_LIVE, ongoing(title, text)) } catch (_: SecurityException) {}
    }

    private fun alert(title: String, text: String) {
        val n = NotificationCompat.Builder(this, Notif.CH_TRADES).setSmallIcon(R.drawable.ic_stat_trend)
            .setContentTitle(title).setContentText(text.substringBefore('\n'))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setAutoCancel(true).setContentIntent(openToday()).build()
        try { NotificationManagerCompat.from(this).notify(alertId++, n) } catch (_: SecurityException) {}
        if (alertId > 3900) alertId = 3000
    }
}
