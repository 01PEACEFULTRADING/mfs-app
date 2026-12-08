package com.mallepu.peacefultrading

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Runs in the background (also when the phone is locked) and keeps the
 * lock-screen notification updated with live P&L. Sends an alert on every
 * entry and exit. Polls every 30 s in market hours, every 15 min otherwise.
 */
class PnlService : Service() {
    private var lastListCheck = 0L
    private var listIssues: List<Issue> = emptyList()


    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private var lastOpen: MutableMap<String, Position> = HashMap()
    private var initialised = false
    private var lastRuns = -1
    private var loggedOutNotified = false
    private var everOk = false
    private var alertId = 2000

    companion object {
        fun start(c: Context) {
            if (BuildConfig.IS_ADMIN) return
            if (!Prefs.liveNotif(c) && !Prefs.tradeAlerts(c)) return
            try {
                ContextCompat.startForegroundService(c, Intent(c, PnlService::class.java))
            } catch (_: Exception) { }
        }

        fun stop(c: Context) {
            c.stopService(Intent(c, PnlService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("pnl").also { it.start() }
        handler = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = liveNotification(getString(R.string.connecting), getString(R.string.app_name))
        ServiceCompat.startForeground(
            this, Notif.ID_LIVE, n,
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
            if (!Prefs.liveNotif(this@PnlService) && !Prefs.tradeAlerts(this@PnlService)) {
                stopSelf(); return
            }
            val open = Market.isOpen()
            val s = PnlFetcher.fetch()
            handle(s, open)
            handler.postDelayed(this, if (open) 30_000L else 15 * 60_000L)
        }
    }

    private fun handle(s: Snapshot, marketOpen: Boolean) {
        if (s.loggedOut) {
            update(getString(R.string.login_again_title), getString(R.string.login_again_text))
            if (everOk && !loggedOutNotified && Prefs.tradeAlerts(this)) {
                alert(getString(R.string.login_again_title), getString(R.string.login_again_text))
                loggedOutNotified = true
            }
            return
        }
        if (!s.ok) return // keep last value on network blips
        loggedOutNotified = false
        everOk = true

        val title = "${Fmt.dot(s.pnl)} P&L ${Fmt.inr(s.pnl)}"
        val text = buildString {
            append(if (s.open.isEmpty()) "No open positions" else "${s.open.size} open position(s)")
            append(if (marketOpen) " · Live" else " · Market closed")
        }
        update(title, text, s)

        // ----- order-error alerts (always on: they matter even if trade alerts are off) -----
        // Check the client's deployment list (with reasons) once a minute; between checks keep the last result.
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastListCheck >= 60_000L) {
            lastListCheck = nowMs
            ErrorWatch.fetchClient().issues?.let { listIssues = it }
        }
        val issues = (listIssues + s.issues).distinctBy { it.sid }
        val (fresh, resolved) = ErrorWatch.update(this, issues)
        fresh.forEach { i ->
            ErrorWatch.notify(this, ErrorWatch.notifId(i), "⚠️ Order needs attention · ${i.strategy}", ErrorWatch.clientText(i), i.url)
        }
        resolved.forEach { i ->
            ErrorWatch.notify(this, ErrorWatch.notifId(i), "✅ Order issue resolved · ${i.strategy}", "Everything is running normally again.", null)
        }

        // ----- entry / exit alerts -----
        val nowOpen = s.open.associateBy { it.key }
        if (!initialised) {
            // first run after start: remember positions, alert only for ones we didn't know
            val known = Prefs.lastOpenKeys(this)
            if (known.isNotEmpty()) {
                nowOpen.values.filter { it.key !in known }.forEach { entryAlert(it, s) }
            }
            initialised = true
        } else if (Prefs.tradeAlerts(this)) {
            var any = false
            nowOpen.values.filter { it.key !in lastOpen }.forEach { entryAlert(it, s); any = true }
            lastOpen.values.filter { it.key !in nowOpen }.forEach { exitAlert(it, s); any = true }
            if (!any && lastRuns >= 0 && s.runCount > lastRuns) {
                alert("⚡ Trade executed · ${Fmt.dot(s.pnl)} ${Fmt.inr(s.pnl)}", "A trade was placed and closed. Total P&L ${Fmt.inr(s.pnl)}")
            }
        }
        lastOpen = nowOpen.toMutableMap()
        lastRuns = s.runCount
        Prefs.setLastOpenKeys(this, nowOpen.keys)
    }

    private fun entryAlert(p: Position, s: Snapshot) {
        if (!Prefs.tradeAlerts(this)) return
        val price = if (p.entryPrice > 0) " @ ₹${"%.2f".format(p.entryPrice)}" else ""
        alert(
            "📈 Entry · ${Fmt.shortName(p.strategy)}",
            "${p.side} ${p.instrument} · Qty ${p.qty.toLong()}$price\nTotal P&L ${Fmt.inr(s.pnl)}"
        )
    }

    private fun exitAlert(p: Position, s: Snapshot) {
        if (!Prefs.tradeAlerts(this)) return
        val strat = s.strategyPnl[p.strategy]
        val icon = if ((strat ?: s.pnl) >= 0) "✅" else "🔻"
        alert(
            "$icon Exit · ${Fmt.shortName(p.strategy)}",
            "${p.instrument} closed" + (if (strat != null) " · Strategy P&L ${Fmt.inr(strat)}" else "") +
                "\nTotal P&L ${Fmt.inr(s.pnl)}"
        )
    }

    private fun openAppIntent(): PendingIntent =
        PendingIntent.getActivity(
            this, 0,
            Intent(this, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun liveNotification(title: String, text: String, s: Snapshot? = null): Notification {
        val b = NotificationCompat.Builder(this, Notif.CH_LIVE)
            .setSmallIcon(R.drawable.ic_stat_trend)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent())
            .setColor(ContextCompat.getColor(this, if ((s?.pnl ?: 0.0) >= 0) R.color.profit else R.color.loss))
        if (s != null && s.strategyPnl.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
            s.strategyPnl.entries.take(6).forEach { (k, v) -> style.addLine("${Fmt.dot(v)} ${Fmt.shortName(k)}  ${Fmt.inr(v)}") }
            style.setSummaryText(text)
            b.setStyle(style)
        }
        return b.build()
    }

    private fun update(title: String, text: String, s: Snapshot? = null) {
        val n = if (Prefs.liveNotif(this)) liveNotification(title, text, s)
        else liveNotification(getString(R.string.alerts_active), getString(R.string.alerts_active_text))
        try {
            NotificationManagerCompat.from(this).notify(Notif.ID_LIVE, n)
        } catch (_: SecurityException) { }
    }

    private fun alert(title: String, text: String) {
        val n = NotificationCompat.Builder(this, Notif.CH_TRADES)
            .setSmallIcon(R.drawable.ic_stat_trend)
            .setContentTitle(title)
            .setContentText(text.substringBefore('\n'))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        try {
            NotificationManagerCompat.from(this).notify(alertId++, n)
        } catch (_: SecurityException) { }
        if (alertId > 2900) alertId = 2000
    }
}

/** Restarts live P&L after the phone reboots or the app updates. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (BuildConfig.IS_ADMIN) { ReferralEngine.schedule(context); CrmEngine.schedule(context); AdminWatchService.start(context); return }
        if (Prefs.hasPin(context)) PnlService.start(context)
    }
}
