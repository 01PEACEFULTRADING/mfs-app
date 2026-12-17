package com.mallepu.peacefultrading

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.CookieManager
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Low wallet balance: estimates how many trading days the wallet still covers from the platform's
 * daily "Deployment usage fee deducted for N deployments" debits, and warns 1-2 days before it runs out.
 * Ledger columns (client /wallet and admin ledger): S.No | Description | Date | Reference | Credit | Debit | Balance
 */
object WalletCheck {
    const val WARN_DAYS = 2

    data class Result(val balance: Double, val perDay: Double, val days: Int) {
        val low get() = perDay > 0 && days <= WARN_DAYS
    }

    private fun num(s: String) = s.replace(Regex("[^0-9.\\-]"), "").toDoubleOrNull() ?: 0.0
    private val fmt = SimpleDateFormat("dd MMM, yyyy", Locale.US)

    /** rows: table cells of the ledger, newest first. */
    fun estimate(rows: List<List<String>>, balanceText: String? = null): Result? {
        val r = rows.filter { it.size >= 7 && it[0].trim().matches(Regex("\\d+")) }
        if (r.isEmpty()) return null
        val bal = balanceText?.let { num(it) }?.takeIf { balanceText.any { c -> c.isDigit() } } ?: num(r.first()[6])
        val weekAgo = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -7) }.time
        val usage = r.firstOrNull { Regex("usage fee deducted", RegexOption.IGNORE_CASE).containsMatchIn(it[1]) }
        val recent = usage?.let { u -> try { fmt.parse(u[2].trim())?.after(weekAgo) == true } catch (_: Exception) { false } } ?: false
        if (usage == null || !recent) return Result(bal, 0.0, 999)          // no strategy running recently: nothing to warn
        val perDay = num(usage[5])
        if (perDay <= 0) return Result(bal, 0.0, 999)
        return Result(bal, perDay, (bal / perDay).toInt())
    }

    fun inr(v: Double) = "₹" + String.format(Locale("en", "IN"), "%,.0f", v)

    fun message(name: String, res: Result): String {
        val left = when (res.days) { 0 -> "may not cover the next trading day"; 1 -> "covers about 1 more trading day"; else -> "covers about ${res.days} more trading days" }
        return "Dear ${name.split(" ").first().ifBlank { "Client" }},\n\nYour PEACEFUL TRADING BY MFS wallet balance is ${inr(res.balance)}. " +
            "At the current daily usage of about ${inr(res.perDay)}, it $left.\n\nTo keep your strategies running without a break, please add money to your wallet:\n" +
            "mallepufinancialsolutions.com → Wallet → Add Money (or in our app: More → Wallet).\n\n" +
            "Need help? Call/WhatsApp 9505 789 689.\n\nWarm regards,\nPEACEFUL TRADING BY MFS\n(mallepufinancialsolutions.com)\n\n" +
            "Note: Trading involves market risk; past performance does not guarantee future returns. This is a service reminder, not investment advice.\n" +
            "Beware of fraud: add money only through the Wallet page of our website/app. MFS never asks you to pay into a personal account."
    }

    fun emailIntent(email: String, name: String, res: Result): Intent =
        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(email) + "?subject=" +
            Uri.encode("Low wallet balance – please add money to continue (PEACEFUL TRADING BY MFS)") + "&body=" + Uri.encode(message(name, res))))

    fun whatsappIntent(mobile: String, name: String, res: Result): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/91$mobile?text=" + Uri.encode(message(name, res))))

    /* ---------- Client app: one check a day while the app's background service runs ---------- */

    fun clientDaily(c: Context) {
        if (BuildConfig.IS_ADMIN) return
        val p = c.getSharedPreferences("mfs_prefs", Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(java.util.Date())
        if (p.getString("lowbal_day", "") == today) return
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
        if (cal.get(Calendar.HOUR_OF_DAY) < 8) return
        val base = PnlFetcher.BASE
        val cookie = CookieManager.getInstance().getCookie(base) ?: return
        try {
            val conn = (URL("$base/wallet").openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 15_000; readTimeout = 30_000
                setRequestProperty("Cookie", cookie); setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MFSApp/1.0")
            }
            if (conn.responseCode != 200) { conn.disconnect(); return }
            val doc = Jsoup.parse(conn.inputStream.bufferedReader().use { it.readText() })
            conn.disconnect()
            val rows = doc.select("table tbody tr").map { tr -> tr.children().map { it.text().trim() } }
            val res = estimate(rows, doc.selectFirst(".av-btn")?.text()) ?: return
            p.edit().putString("lowbal_day", today).apply()
            if (!res.low) return
            val left = if (res.days <= 0) "may run out before the next trading day" else "will last about ${res.days} trading day(s)"
            notify(c, 3301, "⚠️ Low wallet balance: ${inr(res.balance)}",
                "Your wallet $left (about ${inr(res.perDay)}/day). Add money to keep your strategies running.",
                Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_URL, "$base/wallet"))
        } catch (_: Exception) {}
    }

    /* ---------- Admin app: all clients whose wallet runs out within 2 trading days ---------- */

    data class Client(val uid: String, val name: String, val email: String, val mobile: String, val res: Result)

    fun scanAll(c: Context): List<Client> {
        val users = LinkedHashMap<String, JSONObject>()
        for (ex in listOf("LIVE AUTO", "PAPER TRADING")) {
            val q = "execution=" + URLEncoder.encode(ex, "UTF-8") + "&status=&exchange=&template_id=&broker_id=&user_id="
            var p = 1; var lp = 1
            do {
                val d = ReferralEngine.json("/all-deployed/strategies/all?$q&page=$p").optJSONObject("data") ?: break
                val arr = d.optJSONArray("data") ?: JSONArray()
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.optJSONObject("user")?.let { u -> users.putIfAbsent(u.optLong("id").toString(), u) }
                lp = d.optJSONObject("pagination")?.optInt("last_page", 1) ?: 1
                p++
            } while (p <= lp && p <= 40)
        }
        val out = ArrayList<Client>()
        for ((uid, u) in users) {
            try {
                val doc = ReferralEngine.page("/users/detail/$uid?type=ledger")
                val rows = doc.select("table tbody tr").map { tr -> tr.children().map { ReferralEngine.txt(it) } }
                val res = estimate(rows) ?: continue
                if (!res.low) continue
                val name = u.optString("name").ifBlank { listOf(u.optString("first_name"), u.optString("last_name")).joinToString(" ").trim() }.ifBlank { "User $uid" }
                out += Client(uid, name, u.optString("email"), CrmData.digits10(u.optString("mobile").ifBlank { u.optString("phone") }), res)
            } catch (e: ReferralEngine.LoggedOut) { throw e } catch (_: Exception) {}
        }
        val a = JSONArray()
        out.sortedBy { it.res.days }.forEach { x -> a.put(JSONObject().put("uid", x.uid).put("n", x.name).put("e", x.email).put("m", x.mobile)
            .put("b", x.res.balance).put("d", x.res.perDay).put("k", x.res.days)) }
        c.getSharedPreferences("mfs_lowbal", Context.MODE_PRIVATE).edit().putString("list", a.toString())
            .putString("at", SimpleDateFormat("dd MMM, h:mm a", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(java.util.Date())).apply()
        return out.sortedBy { it.res.days }
    }

    fun cached(c: Context): Pair<String, List<Client>> {
        val sp = c.getSharedPreferences("mfs_lowbal", Context.MODE_PRIVATE)
        val a = try { JSONArray(sp.getString("list", "[]")) } catch (_: Exception) { JSONArray() }
        return (sp.getString("at", "") ?: "") to (0 until a.length()).map { i -> a.getJSONObject(i).let {
            Client(it.optString("uid"), it.optString("n"), it.optString("e"), it.optString("m"), Result(it.optDouble("b"), it.optDouble("d"), it.optInt("k"))) } }
    }

    /** Owner alert: wallets that cannot cover the next 2 trading days (so it shows one trading day before they run out;
     *  on Friday it already covers Monday, so a wallet ending Monday is flagged on Friday). Weekends are skipped. */
    const val OWNER_DAYS = 1

    fun isWeekend(): Boolean { val d = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).get(Calendar.DAY_OF_WEEK); return d == Calendar.SATURDAY || d == Calendar.SUNDAY }

    fun urgent(list: List<Client>) = list.filter { it.res.days <= OWNER_DAYS }

    fun adminAlert(c: Context) {
        if (isWeekend()) return
        try {
            val tt = TradetronWallet.check(c)
            if (tt != null && tt.low) notify(c, 3303, "⚠️ Tradetron wallet low: ${inr(tt.balance)}", TradetronWallet.message(tt) + "\nTap to add money.",
                Intent(c, BrokerLoginActivity::class.java).putExtra(BrokerLoginActivity.EXTRA_URL, TradetronWallet.HOME))
        } catch (_: Exception) {}
        val all = try { scanAll(c) } catch (_: Exception) { return }
        val list = urgent(all)
        if (list.isEmpty()) return
        val names = list.take(5).joinToString(", ") { it.name.split(" ").first() } + if (list.size > 5) " +${list.size - 5} more" else ""
        val fri = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
        notify(c, 3302, "💰 ${list.size} wallet(s) run out ${if (fri) "on Monday" else "tomorrow"} – please remind",
            "$names\nTap to call / WhatsApp / email them a reminder.", Intent(c, LowBalanceActivity::class.java))
    }

    /** One pop-up a day in the admin app while any wallet is about to run out. */
    fun ownerPopup(a: android.app.Activity) {
        if (!BuildConfig.IS_ADMIN || isWeekend()) return
        val sp = a.getSharedPreferences("mfs_lowbal", Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(java.util.Date())
        if (sp.getString("popup_day", "") == today) return
        val list = urgent(cached(a).second)
        val tt = TradetronWallet.cached(a)?.takeIf { it.low }
        if (list.isEmpty() && tt == null) return
        sp.edit().putString("popup_day", today).apply()
        val fri = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
        val ttLine = if (tt != null) "⚠️ YOUR TRADETRON WALLET: " + TradetronWallet.message(tt) + (if (list.isNotEmpty()) "\n\nClients:\n" else "") else ""
        val body = ttLine + if (list.isEmpty()) "" else list.take(8).joinToString("\n") { "• ${it.name}: ${inr(it.res.balance)} (≈${inr(it.res.perDay)}/day)" } +
            (if (list.size > 8) "\n+${list.size - 8} more" else "") + (if (list.isEmpty()) "" else "\n\nThese wallets will run out ${if (fri) "on Monday – remind them today (Friday)" else "by tomorrow"}.")
        com.google.android.material.dialog.MaterialAlertDialogBuilder(a).setTitle("💰 Wallet balance alert")
            .setMessage(body)
            .setPositiveButton(if (list.isEmpty()) "Add money" else "Open list") { _, _ ->
                if (list.isEmpty()) a.startActivity(Intent(a, BrokerLoginActivity::class.java).putExtra(BrokerLoginActivity.EXTRA_URL, TradetronWallet.HOME))
                else a.startActivity(Intent(a, LowBalanceActivity::class.java)) }
            .setNegativeButton("Later", null).show()
    }

    private fun notify(c: Context, id: Int, title: String, text: String, open: Intent) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("wallet", "Wallet balance", NotificationManager.IMPORTANCE_HIGH))
        val pi = PendingIntent.getActivity(c, id, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, "wallet").setSmallIcon(R.drawable.ic_stat_trend).setContentTitle(title).setContentText(text.lines().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(pi).setAutoCancel(true).build()
        try { nm.notify(id, n) } catch (_: SecurityException) {}
    }
}

/** Admin: list of clients whose wallet runs out within 2 trading days, with Call / WhatsApp / Email reminder. */
class LowBalanceActivity : SimpleScreen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build("Low wallet balance")
        show()
        refresh()
    }

    private fun refresh() {
        body.addView(text("Checking all clients' wallets…", 13f, true, R.color.brand, 10), 0)
        io.execute {
            try { TradetronWallet.check(applicationContext) } catch (_: Exception) {}
            val err = try { WalletCheck.scanAll(applicationContext); null } catch (e: ReferralEngine.LoggedOut) { "Admin login needed: open the Dashboard tab, log in, then come back." } catch (e: Exception) { "Could not check: ${e.message}" }
            ui.post { show(err) }
        }
    }

    private fun show(err: String? = null) {
        body.removeAllViews()
        val (at, list) = WalletCheck.cached(this)
        run {
            val tt = TradetronWallet.cached(this)
            val (c, b) = card(if (tt?.low == true) R.color.loss else R.color.brand_light)
            b.addView(text("🏦 Your Tradetron wallet", 15f, true))
            if (tt == null) b.addView(text("Not connected yet. Log in to tradetron.tech once here; the app then checks it at 9 AM and 6 PM on trading days.", 13f, top = 4))
            else b.addView(text("${WalletCheck.inr(tt.balance)} · about ${WalletCheck.inr(tt.perDay)}/day${if (tt.estimated) " (estimate)" else ""} · ~${tt.days} trading days left" +
                (if (tt.low) "\n⚠️ " + TradetronWallet.message(tt) else "") + "\nChecked ${TradetronWallet.checkedAt(this)}", 13f, top = 4))
            b.addView(button(if (tt == null) "🔑 Log in to Tradetron" else "➕ Add money / open Tradetron", outlined = tt != null) {
                startActivity(Intent(this, BrokerLoginActivity::class.java).putExtra(BrokerLoginActivity.EXTRA_URL, if (tt == null) "https://tradetron.tech/login" else TradetronWallet.HOME))
            })
            body.addView(c)
        }
        body.addView(text("Clients whose wallet will run out within ${WalletCheck.WARN_DAYS} trading days, based on their recent daily usage fee." +
            (if (at.isNotBlank()) "\nLast checked: $at" else ""), 13f, colorId = R.color.muted))
        if (err != null) body.addView(text(err, 13f, true, R.color.loss_dark, 8))
        body.addView(button("↻ Check again now", outlined = true) { refresh() })
        if (list.isEmpty() && err == null) body.addView(text("✅ No client is low on wallet balance right now.", 15f, true, R.color.profit_dark, 14))
        list.forEach { cl ->
            val (c, b) = card(if (cl.res.days <= 0) R.color.loss else R.color.line)
            b.addView(text("${cl.name}  (${cl.uid})", 15f, true))
            val left = if (cl.res.days <= 0) "⛔ may not cover the next trading day" else "⏳ about ${cl.res.days} trading day(s) left"
            b.addView(text("Balance ${WalletCheck.inr(cl.res.balance)} · uses ~${WalletCheck.inr(cl.res.perDay)}/day\n$left", 13f, top = 4))
            if (cl.mobile.isNotBlank() || cl.email.isNotBlank()) b.addView(text(listOf(cl.mobile, cl.email).filter { it.isNotBlank() }.joinToString(" · "), 12f, colorId = R.color.muted, top = 2))
            val row = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
            fun act(t: String, go: () -> Unit) = button(t, outlined = true, click = go).apply {
                layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3) }; textSize = 12f; minWidth = 0; setPadding(dp(4), 0, dp(4), 0) }
            if (cl.mobile.isNotBlank()) {
                row.addView(act("📞 Call") { start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + cl.mobile))) })
                row.addView(act("💬 WhatsApp") { start(WalletCheck.whatsappIntent(cl.mobile, cl.name, cl.res)) })
            }
            if (cl.email.isNotBlank()) row.addView(act("✉️ Email") { start(WalletCheck.emailIntent(cl.email, cl.name, cl.res)) })
            b.addView(row)
            b.addView(button("📒 Open wallet ledger", outlined = true) {
                startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_URL, "${MainActivity.ADMIN_BASE}/users/detail/${cl.uid}?type=ledger")
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            })
            body.addView(c)
        }
    }

    private fun start(i: Intent) { try { startActivity(i) } catch (_: Exception) { android.widget.Toast.makeText(this, "No app found for this", android.widget.Toast.LENGTH_SHORT).show() } }
}

/** Owner's own Tradetron account wallet (tradetron.tech), read with the app's tradetron.tech login. */
object TradetronWallet {
    const val HOME = "https://tradetron.tech/user/dashboard"
    data class State(val balance: Double, val perDay: Double, val estimated: Boolean, val days: Int) {
        val low get() = balance < 60 || balance < perDay * 2
    }

    private fun sp(c: Context) = c.getSharedPreferences("mfs_ttwallet", Context.MODE_PRIVATE)
    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(java.util.Date())

    /** null = not logged in to tradetron.tech in the app (or no network). */
    fun read(): Double? {
        val cookie = CookieManager.getInstance().getCookie("https://tradetron.tech") ?: return null
        return try {
            val conn = (URL("https://tradetron.tech/master/logged/user").openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 15_000; readTimeout = 20_000
                setRequestProperty("Cookie", cookie); setRequestProperty("Accept", "application/json")
                setRequestProperty("X-Requested-With", "XMLHttpRequest"); setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MFSApp/1.0")
            }
            if (conn.responseCode != 200) { conn.disconnect(); return null }
            val j = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }); conn.disconnect()
            j.optJSONObject("data")?.optString("wallet_balance")?.toDoubleOrNull()
        } catch (_: Exception) { null }
    }

    /** Reads, logs today's balance and works out daily use from the last 10 readings (top-ups ignored). */
    fun check(c: Context): State? {
        val bal = read() ?: return cached(c)
        val log = try { JSONObject(sp(c).getString("log", "{}")) } catch (_: Exception) { JSONObject() }
        log.put(today(), bal)
        val keys = log.keys().asSequence().sorted().toList()
        val keep = JSONObject(); keys.takeLast(30).forEach { keep.put(it, log.getDouble(it)) }
        val vals = keys.takeLast(10).map { log.getDouble(it) }
        val steps = vals.zipWithNext()
        val falls = steps.sumOf { (a, b) -> if (b < a) a - b else 0.0 }
        val est = vals.size < 3 || falls <= 0
        val per = if (est) 40.0 else falls / steps.size
        val st = State(bal, per, est, (bal / per).toInt())
        sp(c).edit().putString("log", keep.toString()).putFloat("bal", bal.toFloat()).putFloat("per", per.toFloat())
            .putBoolean("est", est).putString("at", SimpleDateFormat("dd MMM, h:mm a", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(java.util.Date())).apply()
        return st
    }

    fun cached(c: Context): State? {
        val s = sp(c); if (!s.contains("bal")) return null
        val b = s.getFloat("bal", 0f).toDouble(); val p = s.getFloat("per", 40f).toDouble().coerceAtLeast(1.0)
        return State(b, p, s.getBoolean("est", true), (b / p).toInt())
    }
    fun checkedAt(c: Context) = sp(c).getString("at", "") ?: ""

    fun message(st: State): String {
        val fri = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
        return "Balance ${WalletCheck.inr(st.balance)}, using about ${WalletCheck.inr(st.perDay)} a day${if (st.estimated) " (estimate)" else ""}. " +
            "It may run out ${if (fri) "on Monday – add money today" else "after the next trading day"}."
    }
}
