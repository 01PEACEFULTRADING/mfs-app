package com.mallepu.peacefultrading

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.webkit.CookieManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.concurrent.thread

/**
 * MFS ADMIN app only. Daily referral reward check (default 10:00 AM IST):
 *   referred client has a Zebu broker connected, has loaded wallet money (Funds added),
 *   and has at least one live trade  ->  referrer's wallet is credited with the offer amount.
 * The offer (on/off, amount, dates, broker, limits, hidden referrers) is edited in the
 * "Referral Offer" tab of the MFS Google Sheet.
 * Each referred client is rewarded at most once: checked against the Sheet log, the
 * referrer's ledger (reference MFSREF-<id>) and this phone's own record.
 */
object ReferralEngine {
    const val KEY = "4952492102407f195dce4de2"
    private const val BASE = "https://mallepu-admin.tradetron.tech"
    private const val CH = "referral_rewards"
    private const val IST = "Asia/Kolkata"

    data class Item(
        val rid: String, val rname: String, val remail: String,
        val uid: String, val uname: String, val signup: String,
        var zebu: Boolean = false, var wallet: Boolean = false, var traded: Boolean = false,
        var reward: String = "", var note: String = ""
    ) {
        val eligible get() = zebu && wallet && traded
    }

    data class Report(
        val ok: Boolean, val message: String, val items: List<Item> = emptyList(),
        val credited: Int = 0, val loggedOut: Boolean = false, val at: String = ""
    )

    class LoggedOut : Exception("Admin login expired")

    @Volatile private var running = false

    /* ---------------- HTTP ---------------- */

    internal fun cookie(): String = CookieManager.getInstance().getCookie(BASE) ?: throw LoggedOut()

    internal fun open(path: String): HttpURLConnection =
        (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 20_000; readTimeout = 40_000
            setRequestProperty("Cookie", cookie())
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MFSAdmin/1.0")
        }

    internal fun page(path: String): Document {
        val c = open(path)
        val code = c.responseCode
        if (code in 300..399 || code == 401 || code == 419) { c.disconnect(); throw LoggedOut() }
        val body = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        val doc = Jsoup.parse(body, BASE)
        if (doc.selectFirst("input[name=password]") != null && doc.selectFirst(".page-content") == null) throw LoggedOut()
        return doc
    }

    internal fun json(path: String): JSONObject {
        val c = open(path).apply {
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Requested-With", "XMLHttpRequest")
        }
        val code = c.responseCode
        if (code in 300..399 || code == 401 || code == 419) { c.disconnect(); throw LoggedOut() }
        val body = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (!body.trimStart().startsWith("{")) throw LoggedOut()
        return JSONObject(body)
    }

    internal fun txt(e: org.jsoup.nodes.Element) = e.text().replace(Regex("\\s+"), " ").trim()

    /* ---------------- Reading the admin portal ---------------- */

    private fun referrers(): List<Pair<String, String>> {
        val out = LinkedHashMap<String, String>()
        var p = 1
        while (p <= 20) {
            val d = page("/referrals?page=$p")
            var added = 0
            d.select("table tbody tr").forEach { tr ->
                val c = tr.children().map { txt(it) }
                if (c.size >= 2 && c[0].matches(Regex("\\d+")) && !out.containsKey(c[0])) { out[c[0]] = c[1]; added++ }
            }
            val hasNext = d.select(".pagination a[href*=page=${p + 1}]").isNotEmpty()
            if (added == 0 || !hasNext) break
            p++
        }
        return out.map { it.key to it.value }
    }

    private fun referred(rid: String): List<Triple<String, String, String>> {
        val d = page("/users/detail/$rid?type=referrals")
        return d.select("table tbody tr").mapNotNull { tr ->
            val c = tr.children().map { txt(it) }
            if (c.size >= 4 && c[1].matches(Regex("\\d+"))) Triple(c[1], c[2], c[3]) else null
        }
    }

    private fun email(uid: String): String = try {
        val d = page("/users/detail/$uid?type=profile")
        val cf = d.selectFirst("[data-cfemail]")?.attr("data-cfemail")
        if (!cf.isNullOrBlank()) {
            val k = cf.substring(0, 2).toInt(16)
            (2 until cf.length step 2).map { (cf.substring(it, it + 2).toInt(16) xor k).toChar() }.joinToString("")
        } else Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+").find(d.select(".page-content").text())?.value ?: ""
    } catch (e: LoggedOut) { throw e } catch (_: Exception) { "" }

    private fun ledgerRows(uid: String): List<List<String>> =
        page("/users/detail/$uid?type=ledger").select("table tbody tr").map { tr -> tr.children().map { txt(it) } }

    private fun hasBroker(uid: String, name: String): Boolean =
        page("/users/detail/$uid?type=broker").select(".broker-title").any { txt(it).contains(name, ignoreCase = true) }

    private fun loadedWallet(rows: List<List<String>>): Boolean =
        rows.any { it.size >= 5 && it[1].contains("funds added", true) && (it[4].replace(",", "").toDoubleOrNull() ?: 0.0) > 0 }

    private fun tradedLive(uid: String): Boolean {
        val j = json("/all-deployed/strategies/all?execution=LIVE%20AUTO&status=&exchange=&template_id=&broker_id=&user_id=$uid")
        val arr = j.optJSONObject("data")?.optJSONArray("data") ?: return false
        for (i in 0 until arr.length()) {
            val ps = arr.optJSONObject(i)?.optJSONArray("latest_positions") ?: continue
            for (k in 0 until ps.length()) if ((ps.optJSONObject(k)?.optDouble("entry_price", 0.0) ?: 0.0) > 0) return true
        }
        return false
    }

    /** Adds money to the referrer's wallet through the admin portal's own "Add Balance" form. */
    private fun credit(rid: String, amount: Int, reference: String): Boolean {
        val d = page("/users/detail/$rid?type=ledger")
        val form = d.selectFirst("form[action*=add/balance/$rid]") ?: throw IllegalStateException("Add Balance form not found")
        val token = form.selectFirst("input[name=_token]")?.attr("value").orEmpty()
        val body = listOf("_token" to token, "reference" to reference, "type" to "credit", "amount" to amount.toString())
            .joinToString("&") { URLEncoder.encode(it.first, "UTF-8") + "=" + URLEncoder.encode(it.second, "UTF-8") }
        val c = open("/users/add/balance/$rid").apply {
            requestMethod = "POST"; doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Referer", "$BASE/users/detail/$rid?type=ledger")
        }
        c.outputStream.use { it.write(body.toByteArray()) }
        c.responseCode
        c.disconnect()
        // Confirm it really landed in the ledger.
        return ledgerRows(rid).any { r -> r.any { it.contains(reference) } }
    }

    /* ---------------- Sheet (offer settings + records) ---------------- */

    private fun api(body: JSONObject): JSONObject = ConsentApi.call(body.put("key", KEY))

    /* ---------------- The daily run ---------------- */

    fun run(c: Context, dryRun: Boolean): Report {
        if (running) return Report(false, "A check is already running")
        running = true
        val at = now("dd MMM, hh:mm a")
        try {
            val cfg = api(JSONObject().put("action", "refConfig"))
            if (!cfg.optBoolean("ok")) return save(c, Report(false, "Could not read the offer settings: " + cfg.optString("error"), at = at))
            val today = cfg.optString("today")
            val amount = cfg.optInt("amount", 0)
            val start = cfg.optString("start")
            val end = cfg.optString("end")
            val broker = cfg.optString("broker", "Zebu").ifBlank { "Zebu" }
            val cap = cfg.optInt("dailyCap", 0)
            val offerOn = cfg.optBoolean("active") && amount > 0 &&
                (start.isBlank() || today >= start) && (end.isBlank() || today <= end)

            val done = HashSet<String>()
            cfg.optJSONArray("rewarded")?.let { a -> for (i in 0 until a.length()) done += a.optString(i) }
            done += prefs(c).getStringSet("rewarded", emptySet())!!
            val uncertain = prefs(c).getStringSet("uncertain", emptySet())!!

            val items = ArrayList<Item>()
            val rewards = JSONArray()
            var credited = 0
            var creditedToday = prefs(c).getInt("count_$today", 0)

            // Referrals from the portal (signed up with the link) + clients the owner mapped by hand.
            data class Link(val rid: String, val rname: String, val uid: String, val uname: String, val signup: String, val note: String)
            val links = ArrayList<Link>()
            for ((rid, rname) in referrers()) for ((uid, uname, signup) in referred(rid)) links += Link(rid, rname, uid, uname, signup, "")
            val linked = links.map { it.uid }.toHashSet()
            manual(c).forEach { m -> if (m.uid !in linked) links += Link(m.rid, m.rname, m.uid, m.uname, "mapped " + m.added, "Mapped by admin" + (if (m.note.isNotBlank()) ": " + m.note else "")) }
            val mailOf = HashMap<String, String>()
            val ledgerOf = HashMap<String, List<List<String>>>()
            for (ln in links) {
                val rid = ln.rid; val rname = ln.rname; val uid = ln.uid; val uname = ln.uname
                val remail = mailOf.getOrPut(rid) { email(rid) }
                val refLedger = ledgerOf.getOrPut(rid) { ledgerRows(rid) }
                run {
                    val it = Item(rid, rname, remail, uid, uname, ln.signup, note = ln.note)
                    try {
                        it.zebu = hasBroker(uid, broker)
                        it.wallet = loadedWallet(ledgerRows(uid))
                        it.traded = tradedLive(uid)
                    } catch (e: LoggedOut) { throw e } catch (e: Exception) { it.note = listOf(it.note, "Check failed: ${e.message}").filter { n -> n.isNotBlank() }.joinToString(" · ") }

                    val ref = "MFSREF-$uid"
                    val inLedger = refLedger.any { r -> r.any { cell -> cell.contains(ref) } }
                    when {
                        done.contains(uid) || inLedger -> it.reward = "CREDITED (earlier)"
                        uncertain.contains(uid) -> it.reward = "CHECK MANUALLY"
                        !it.eligible -> it.reward = "Waiting"
                        !offerOn -> it.reward = "Eligible - offer not active today"
                        cap in 1..creditedToday -> it.reward = "Eligible - daily limit reached"
                        dryRun -> it.reward = "Eligible - will be credited at the daily check"
                        else -> {
                            val reference = "$ref referral reward for $uname".take(120)
                            var result: String
                            try {
                                result = if (credit(rid, amount, reference)) "CREDITED" else "NOT CONFIRMED"
                            } catch (e: LoggedOut) {
                                throw e
                            } catch (e: Exception) {
                                result = "NOT CONFIRMED"
                                it.note = listOf(it.note, "Credit error: ${e.message}").filter { n -> n.isNotBlank() }.joinToString(" · ")
                            }
                            if (result == "CREDITED") {
                                done += uid; credited++; creditedToday++
                                remember(c, "rewarded", uid)
                                prefs(c).edit().putInt("count_$today", creditedToday).apply()
                                it.reward = "CREDITED Rs $amount on $today"
                                notify(c, uid.hashCode(), "₹$amount added to $rname", "Referral reward for $uname ($uid)")
                            } else {
                                // Never retried automatically: the owner checks the ledger once.
                                remember(c, "uncertain", uid)
                                it.reward = "CHECK MANUALLY"
                                notify(c, uid.hashCode(), "Check referral reward for $rname", "Could not confirm the ₹$amount credit for $uname ($uid). Please check the ledger.")
                            }
                            rewards.put(JSONObject().put("rid", rid).put("rname", rname).put("uid", uid).put("uname", uname)
                                .put("amount", amount).put("result", result).put("reference", reference))
                        }
                    }
                    items += it
                }
            }

            val status = JSONArray()
            items.forEach { i ->
                status.put(JSONObject().put("rid", i.rid).put("rname", i.rname).put("remail", i.remail).put("uid", i.uid)
                    .put("uname", i.uname).put("signup", i.signup).put("zebu", i.zebu).put("wallet", i.wallet)
                    .put("traded", i.traded).put("reward", i.reward).put("note", i.note))
            }
            api(JSONObject().put("action", "refReport").put("fullStatus", true).put("status", status).put("rewards", rewards))

            val eligibleWaiting = items.count { it.reward.startsWith("Eligible") }
            val msg = when {
                !offerOn -> "Offer is not active today (see the Referral Offer tab). ${items.size} referrals checked."
                dryRun -> "Check only: ${items.size} referrals, $eligibleWaiting ready for reward."
                else -> "${items.size} referrals checked, $credited rewarded now."
            }
            return save(c, Report(true, msg, items, credited, at = at))
        } catch (e: LoggedOut) {
            notify(c, 77, "Referral check needs your login", "Open MFS ADMIN and log in to the admin portal, then tap Run check now.")
            return save(c, Report(false, "Admin login expired. Log in on the Dashboard tab, then run again.", loggedOut = true, at = at))
        } catch (e: Exception) {
            return save(c, Report(false, "Error: ${e.message}", at = at))
        } finally {
            running = false
        }
    }

    /* ---------------- Clients mapped by hand (joined without the link but suggested by a client) ---------------- */

    data class Manual(val rid: String, val rname: String, val uid: String, val uname: String, val note: String, val added: String)

    fun manual(c: Context): List<Manual> = try {
        val a = JSONArray(prefs(c).getString("manual", "[]"))
        (0 until a.length()).map { i -> a.getJSONObject(i).let { Manual(it.optString("rid"), it.optString("rname"), it.optString("uid"), it.optString("uname"), it.optString("note"), it.optString("added")) } }
    } catch (_: Exception) { emptyList() }

    fun addManual(c: Context, m: Manual) {
        val a = JSONArray(); (manual(c).filter { it.uid != m.uid } + m).forEach { x ->
            a.put(JSONObject().put("rid", x.rid).put("rname", x.rname).put("uid", x.uid).put("uname", x.uname).put("note", x.note).put("added", x.added)) }
        prefs(c).edit().putString("manual", a.toString()).commit()
    }

    fun removeManual(c: Context, uid: String) {
        val a = JSONArray(); manual(c).filter { it.uid != uid }.forEach { x ->
            a.put(JSONObject().put("rid", x.rid).put("rname", x.rname).put("uid", x.uid).put("uname", x.uname).put("note", x.note).put("added", x.added)) }
        prefs(c).edit().putString("manual", a.toString()).commit()
    }

    fun today(): String = now("yyyy-MM-dd")

    /** Finds a client on the admin portal by user ID or email. Returns (id, name, email) or null. */
    fun findClient(q: String): Triple<String, String, String>? {
        val k = q.trim()
        if (k.isBlank()) return null
        if (k.matches(Regex("\\d+"))) {
            val d = page("/users/detail/$k?type=profile")
            val nm = d.selectFirst(".page-content h4, .page-content h5, .page-content .card-title")?.let { txt(it) }.orEmpty()
            return Triple(k, nm.ifBlank { "Client $k" }, email(k))
        }
        var p = 1
        while (p <= 60) {
            val d = page("/users?page=$p")
            var added = 0
            for (tr in d.select("table tbody tr")) {
                val id = Regex("/users/detail/(\\d+)").find(tr.select("a[href*=/users/detail/]").firstOrNull()?.attr("href").orEmpty())?.groupValues?.get(1)
                    ?: txt(tr.child(0)).takeIf { it.matches(Regex("\\d+")) } ?: continue
                added++
                val cf = tr.selectFirst("[data-cfemail]")?.attr("data-cfemail")
                val mail = if (!cf.isNullOrBlank()) { val kk = cf.substring(0, 2).toInt(16); (2 until cf.length step 2).map { (cf.substring(it, it + 2).toInt(16) xor kk).toChar() }.joinToString("") }
                    else Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+").find(txt(tr))?.value.orEmpty()
                if (mail.equals(k, true)) {
                    val tds = tr.select("td").map { txt(it) }
                    val nm = tds.firstOrNull { it.isNotBlank() && !it.matches(Regex("\\d+")) && !it.contains("@") }.orEmpty()
                    return Triple(id, nm.ifBlank { mail.substringBefore('@') }, mail)
                }
            }
            if (added == 0 || d.select(".pagination a[href*=page=${p + 1}]").isEmpty()) break
            p++
        }
        return null
    }

    /** One bonus credited by the owner's tap, with the client's name in the ledger note so the referrer can see what it was for. */
    fun bonus(rid: String, amount: Int, forName: String, forUid: String): Boolean {
        val ref = (if (forUid.isNotBlank()) "MFSREF-$forUid" else "MFSBONUS-" + now("yyyyMMddHHmm")) + " referral bonus for $forName"
        return credit(rid, amount, ref.take(120))
    }

    /* ---------------- Local record ---------------- */

    private fun prefs(c: Context) = c.getSharedPreferences("mfs_referrals", Context.MODE_PRIVATE)

    private fun remember(c: Context, key: String, uid: String) {
        val s = HashSet(prefs(c).getStringSet(key, emptySet())!!); s += uid
        prefs(c).edit().putStringSet(key, s).commit()
    }

    fun clearUncertain(c: Context, uid: String) {
        val s = HashSet(prefs(c).getStringSet("uncertain", emptySet())!!); s -= uid
        prefs(c).edit().putStringSet("uncertain", s).apply()
    }

    private fun save(c: Context, r: Report): Report {
        val arr = JSONArray()
        r.items.forEach { i ->
            arr.put(JSONObject().put("rid", i.rid).put("rname", i.rname).put("uid", i.uid).put("uname", i.uname)
                .put("signup", i.signup).put("zebu", i.zebu).put("wallet", i.wallet).put("traded", i.traded)
                .put("reward", i.reward).put("note", i.note))
        }
        prefs(c).edit().putString("last", JSONObject().put("ok", r.ok).put("message", r.message).put("at", r.at)
            .put("credited", r.credited).put("items", arr).toString()).apply()
        return r
    }

    fun last(c: Context): Report? {
        val raw = prefs(c).getString("last", null) ?: return null
        return lastOf(raw)
    }

    private fun lastOf(raw: String): Report? = try {
        val j = JSONObject(raw)
        val a = j.optJSONArray("items") ?: JSONArray()
        Report(j.optBoolean("ok"), j.optString("message"), (0 until a.length()).map { k ->
            val o = a.getJSONObject(k)
            Item(o.optString("rid"), o.optString("rname"), "", o.optString("uid"), o.optString("uname"), o.optString("signup"),
                o.optBoolean("zebu"), o.optBoolean("wallet"), o.optBoolean("traded"), o.optString("reward"), o.optString("note"))
        }, j.optInt("credited"), at = j.optString("at"))
    } catch (_: Exception) { null }

    private fun now(f: String) = SimpleDateFormat(f, Locale.US).apply { timeZone = TimeZone.getTimeZone(IST) }.format(Date())

    private fun notify(c: Context, id: Int, title: String, text: String) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                val nm = c.getSystemService(android.app.NotificationManager::class.java)
                nm.createNotificationChannel(android.app.NotificationChannel(CH, "Referral rewards", android.app.NotificationManager.IMPORTANCE_HIGH))
            }
            val pi = PendingIntent.getActivity(c, 0, Intent(c, AdminReferralsActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            NotificationManagerCompat.from(c).notify(id, NotificationCompat.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_stat_trend).setContentTitle(title).setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pi).setAutoCancel(true).build())
        } catch (_: SecurityException) { }
    }

    /* ---------------- Daily schedule (10:00 AM IST by default) ---------------- */

    fun schedule(c: Context, hhmm: String = prefs(c).getString("check_time", "10:00") ?: "10:00") {
        if (!BuildConfig.IS_ADMIN) return
        prefs(c).edit().putString("check_time", hhmm).apply()
        val (h, m) = hhmm.split(":").let { (it.getOrNull(0)?.toIntOrNull() ?: 10) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        val cal = Calendar.getInstance(TimeZone.getTimeZone(IST)).apply {
            set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 30_000) add(Calendar.DAY_OF_YEAR, 1)
        }
        val pi = PendingIntent.getBroadcast(c, 501, Intent(c, ReferralAlarm::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
    }

    fun startJob(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java)
        js.schedule(JobInfo.Builder(502, ComponentName(c, ReferralJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setOverrideDeadline(15 * 60_000L)
            .build())
    }
}

/** Fires at the daily check time; the work itself runs in a job (needs network, can take a few minutes). */
class ReferralAlarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!BuildConfig.IS_ADMIN) return
        ReferralEngine.startJob(context)
        ReferralEngine.schedule(context)
    }
}

class ReferralJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread {
            try { ReferralEngine.run(applicationContext, dryRun = false) } finally { jobFinished(params, false) }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}
