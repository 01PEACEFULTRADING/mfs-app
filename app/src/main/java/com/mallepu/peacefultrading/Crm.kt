package com.mallepu.peacefultrading

import android.Manifest
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.webkit.CookieManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.concurrent.thread

/* =====================================================================
 *  MFS CRM (admin app only)
 *  - Website sign-ups are read from the admin portal (auto, with the admin login)
 *  - Business contacts are read from the phone's contacts and grouped by their name tags
 *  - Status, next follow-up date and comments are kept on the phone (crm.json)
 *  - Free personalised WhatsApp / email to a selected group, one tap per person
 *  - Daily 9:00 AM reminder; weekdays 3:45 PM "today's strategy results" ready to send
 * ===================================================================== */

const val CRM_IST = "Asia/Kolkata"

enum class CrmStatus(val label: String, val color: Int) {
    NEW("🆕 New", R.color.brand),
    NOT_CONTACTED("Not contacted", R.color.muted),
    CONTACTED("Contacted", R.color.brand_dark),
    INTERESTED("⭐ Interested", R.color.profit),
    FOLLOW_UP("⏰ Follow-up", R.color.brand),
    CONVERTED("✅ Converted", R.color.profit_dark),
    NOT_REQUIRED("Not required", R.color.muted),
    CLOSED("Closed", R.color.loss_dark);

    val hidden get() = this == NOT_REQUIRED || this == CLOSED

    companion object {
        fun of(s: String?) = values().firstOrNull { it.name == s }
    }
}

data class CrmPerson(
    val key: String,
    val name: String,
    val mobile: String,          // last 10 digits, may be blank
    val email: String,
    val source: String,          // "Website" or "Contacts"
    val group: String,
    val stage: String = "",      // website users: where they are stuck
    val joined: String = "",     // website users: joined date text
    val joinedDays: Int = 9999,  // days since joining
    val url: String = ""         // website users: portal page
) {
    val notTrading get() = source == "Website" && (stage == CrmData.ST_NONE || stage == CrmData.ST_PAPER)
}

/* ---------------- Storage: status / follow-up / comments ---------------- */

object CrmStore {
    private var cache: JSONObject? = null
    private fun file(c: Context) = File(c.filesDir, "crm.json")

    @Synchronized fun root(c: Context): JSONObject {
        cache?.let { return it }
        val r = try { JSONObject(file(c).readText()) } catch (_: Exception) { JSONObject() }
        if (!r.has("r")) r.put("r", JSONObject())
        if (!r.has("seen")) r.put("seen", JSONArray())
        cache = r
        return r
    }

    @Synchronized fun save(c: Context) {
        val r = cache ?: return
        try { file(c).writeText(r.toString()) } catch (_: Exception) {}
    }

    fun rec(c: Context, key: String): JSONObject? = root(c).getJSONObject("r").optJSONObject(key)

    private fun recOrNew(c: Context, key: String): JSONObject {
        val all = root(c).getJSONObject("r")
        return all.optJSONObject(key) ?: JSONObject().also { all.put(key, it) }
    }

    fun status(c: Context, p: CrmPerson): CrmStatus {
        CrmStatus.of(rec(c, p.key)?.optString("s"))?.let { return it }
        return when {
            p.source == "Website" && p.stage == CrmData.ST_LIVE -> CrmStatus.CONVERTED
            p.source == "Website" && p.joinedDays <= 7 -> CrmStatus.NEW
            else -> CrmStatus.NOT_CONTACTED
        }
    }

    fun next(c: Context, key: String): String = rec(c, key)?.optString("n").orEmpty()
    fun lastContact(c: Context, key: String): Long = rec(c, key)?.optLong("l") ?: 0L

    fun comments(c: Context, key: String): List<Pair<Long, String>> {
        val a = rec(c, key)?.optJSONArray("c") ?: return emptyList()
        return (0 until a.length()).mapNotNull { i -> a.optJSONArray(i)?.let { it.optLong(0) to it.optString(1) } }
    }

    fun update(c: Context, key: String, status: CrmStatus?, next: String?, comment: String?, contacted: Boolean = false) {
        val r = recOrNew(c, key)
        status?.let { r.put("s", it.name) }
        next?.let { r.put("n", it) }
        if (!comment.isNullOrBlank()) {
            val a = r.optJSONArray("c") ?: JSONArray().also { r.put("c", it) }
            a.put(JSONArray().put(System.currentTimeMillis()).put(comment.trim()))
        }
        if (contacted) r.put("l", System.currentTimeMillis())
        save(c)
    }

    /** Website user ids already seen; returns the ones that are new since the last check. */
    fun markSeen(c: Context, ids: Collection<String>): List<String> {
        val seen = root(c).getJSONArray("seen")
        val have = (0 until seen.length()).map { seen.optString(it) }.toHashSet()
        val first = have.isEmpty()
        val fresh = ids.filter { it !in have }
        fresh.forEach { seen.put(it) }
        if (fresh.isNotEmpty()) save(c)
        return if (first) emptyList() else fresh
    }

    fun welcomed(c: Context, key: String): Boolean = c.getSharedPreferences("mfs_welcome", Context.MODE_PRIVATE).getBoolean(key, false)
    fun markWelcomed(c: Context, key: String) { c.getSharedPreferences("mfs_welcome", Context.MODE_PRIVATE).edit().putBoolean(key, true).apply() }

    fun backupText(c: Context): String = root(c).toString()
}

/* ---------------- Dates (IST) ---------------- */

object CrmDate {
    private fun fmt() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone(CRM_IST) }
    fun today(): String = fmt().format(Date())
    fun plusDays(n: Int): String = fmt().format(Calendar.getInstance(TimeZone.getTimeZone(CRM_IST)).apply { add(Calendar.DAY_OF_YEAR, n) }.time)
    fun pretty(ymd: String): String = try {
        SimpleDateFormat("dd MMM yyyy", Locale.US).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(ymd)!!)
    } catch (_: Exception) { ymd }
    fun stamp(ms: Long): String = SimpleDateFormat("dd MMM, hh:mm a", Locale.US).apply { timeZone = TimeZone.getTimeZone(CRM_IST) }.format(Date(ms))
    fun daysSince(text: String): Int = try {
        val d = SimpleDateFormat("dd MMM yyyy", Locale.US).parse(text.trim())!!
        ((System.currentTimeMillis() - d.time) / 86_400_000L).toInt()
    } catch (_: Exception) { 9999 }
}

/* ---------------- Data: website sign-ups + phone contacts ---------------- */

object CrmData {
    const val ST_NONE = "Registered – not deployed"
    const val ST_PAPER = "Paper trading only"
    const val ST_LIVE = "LIVE trading"
    const val ST_LIVE_IDLE = "LIVE – paused / exited"

    private val base = MainActivity.ADMIN_BASE
    private val ACTIVE = setOf("Live-Entered", "Active", "Running", "Error-Execution")

    class LoggedOut : Exception("login")

    private fun cookie(): String = CookieManager.getInstance().getCookie(base) ?: throw LoggedOut()

    private fun getText(path: String, json: Boolean): String {
        val c = (URL(base + path).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Cookie", cookie())
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MFSAdmin/1.0")
            if (json) { setRequestProperty("Accept", "application/json"); setRequestProperty("X-Requested-With", "XMLHttpRequest") }
        }
        val code = c.responseCode
        if (code in 300..399 || code == 401 || code == 403 || code == 419) { c.disconnect(); throw LoggedOut() }
        val body = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        return body
    }

    private fun getJson(path: String): JSONObject {
        val b = getText(path, true)
        if (!b.trimStart().startsWith("{")) throw LoggedOut()
        return JSONObject(b)
    }

    fun digits10(s: String): String = s.filter { it.isDigit() }.let { if (it.length >= 10) it.takeLast(10) else "" }

    /** All website sign-ups with where they are stuck. Saved to a cache file for offline use. */
    fun fetchWebsite(c: Context): List<CrmPerson> {
        data class U(val id: String, val name: String, val email: String, val mobile: String, val joined: String)
        val users = LinkedHashMap<String, U>()
        var page = 1
        var last = 1
        do {
            val html = getText("/users?page=$page", false)
            val doc = Jsoup.parse(html)
            if (doc.selectFirst("input[name=password]") != null) throw LoggedOut()
            val rows = doc.select("table tbody tr")
            var added = 0
            for (r in rows) {
                val td = r.select("td")
                if (td.size < 4) continue
                // The user id is in the "View" link (users/detail/<id>); the table no longer has an id column.
                val link = r.select("a[href*=/users/detail/]").firstOrNull()?.attr("href").orEmpty()
                val idFromLink = Regex("/users/detail/(\\d+)").find(link)?.groupValues?.get(1).orEmpty()
                // Old layout: first cell is a number (S.No / id). New layout: first cell is the name.
                val off = if (td[0].text().trim().matches(Regex("\\d+"))) 1 else 0
                if (td.size < off + 4) continue
                val id = idFromLink.ifBlank { td[0].text().trim() }
                if (id.isBlank() || users.containsKey(id)) continue
                val email = td[off + 1].text().trim()
                val name = td[off].text().trim().ifBlank { email.substringBefore('@') }
                users[id] = U(id, name, email, digits10(td[off + 2].text()), td[off + 3].text().trim())
                added++
            }
            doc.select(".pagination a, .pagination span").forEach { a -> a.text().trim().toIntOrNull()?.let { if (it > last) last = it } }
            page++
            if (added == 0) break
        } while (page <= last && page <= 60)

        // Deployments: which users trade live / paper.
        val live = HashMap<String, MutableList<String>>()
        val paper = HashSet<String>()
        for (ex in listOf("LIVE AUTO", "PAPER TRADING")) {
            val q = "execution=" + URLEncoder.encode(ex, "UTF-8") + "&status=&exchange=&template_id=&broker_id=&user_id="
            var p = 1; var lp = 1
            do {
                val d = getJson("/all-deployed/strategies/all?$q&page=$p").optJSONObject("data") ?: break
                val arr = d.optJSONArray("data") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    val uid = s.optJSONObject("user")?.optLong("id")?.toString() ?: continue
                    if (ex == "LIVE AUTO") live.getOrPut(uid) { mutableListOf() } += s.optString("status") else paper += uid
                }
                lp = d.optJSONObject("pagination")?.optInt("last_page", 1) ?: 1
                p++
            } while (p <= lp && p <= 40)
        }

        val list = users.values.map { u ->
            val stage = when {
                live[u.id]?.any { it in ACTIVE } == true -> ST_LIVE
                live.containsKey(u.id) -> ST_LIVE_IDLE
                u.id in paper -> ST_PAPER
                else -> ST_NONE
            }
            CrmPerson("u:${u.id}", u.name.ifBlank { "User ${u.id}" }, u.mobile, u.email, "Website", "🌐 Website sign-up",
                stage, u.joined, CrmDate.daysSince(u.joined), "$base/users/detail/${u.id}?type=deployments")
        }
        saveCache(c, list)
        return list
    }

    private fun cacheFile(c: Context) = File(c.filesDir, "crm_website.json")

    private fun saveCache(c: Context, list: List<CrmPerson>) {
        val a = JSONArray()
        list.forEach { p ->
            a.put(JSONObject().put("k", p.key).put("n", p.name).put("m", p.mobile).put("e", p.email)
                .put("s", p.stage).put("j", p.joined).put("u", p.url))
        }
        try { cacheFile(c).writeText(JSONObject().put("t", System.currentTimeMillis()).put("a", a).toString()) } catch (_: Exception) {}
    }

    fun cachedWebsite(c: Context): List<CrmPerson> = try {
        val a = JSONObject(cacheFile(c).readText()).getJSONArray("a")
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            CrmPerson(o.optString("k"), o.optString("n"), o.optString("m"), o.optString("e"), "Website", "🌐 Website sign-up",
                o.optString("s"), o.optString("j"), CrmDate.daysSince(o.optString("j")), o.optString("u"))
        }
    } catch (_: Exception) { emptyList() }

    /* ----- Phone contacts, grouped by the tags in their names ----- */

    private val GROUPS = listOf(
        "🟢 MFS clients" to Regex("\\bmfs\\b", RegexOption.IGNORE_CASE),
        "🤝 Franchisee / partners" to Regex("franchis|sub ?broker|\\bdsa\\b|\\bap\\b|partner|channel", RegexOption.IGNORE_CASE),
        "💼 AIF / PMS clients" to Regex("\\baif\\b|\\bpms\\b", RegexOption.IGNORE_CASE),
        "🏦 ESOP clients" to Regex("esop", RegexOption.IGNORE_CASE),
        "🔷 Nuvama clients" to Regex("\\bnwm\\b|nuvama|\\bnw\\b|edelweiss|\\bnwil\\b", RegexOption.IGNORE_CASE),
        "🔶 Reliance clients" to Regex("^rel\\b|\\brel clnt\\b|reliance", RegexOption.IGNORE_CASE),
        "🔴 Kotak clients" to Regex("^ks\\b|\\bksec\\b|\\bksl\\b|kotak", RegexOption.IGNORE_CASE),
        "🟣 IIFL clients" to Regex("^ifl?\\b|\\biifl\\b", RegexOption.IGNORE_CASE),
        "🟠 SMC clients" to Regex("\\bsmc\\b", RegexOption.IGNORE_CASE),
        "🟤 ICICI clients" to Regex("icici", RegexOption.IGNORE_CASE),
        "🛡 Insurance" to Regex("insurance|\\blic\\b|life advisor", RegexOption.IGNORE_CASE),
        "👥 Other clients" to Regex("\\bclnt\\b|\\bclient\\b|\\bclint\\b|\\bsme\\b", RegexOption.IGNORE_CASE)
    )
    val GROUP_NAMES = GROUPS.map { it.first }

    fun groupOf(name: String): String? = GROUPS.firstOrNull { it.second.containsMatchIn(name) }?.first

    fun readContacts(c: Context): List<CrmPerson> {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val out = LinkedHashMap<String, CrmPerson>()
        val emails = HashMap<Long, String>()
        try {
            c.contentResolver.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Email.CONTACT_ID, ContactsContract.CommonDataKinds.Email.ADDRESS), null, null, null)?.use { cur ->
                while (cur.moveToNext()) { val id = cur.getLong(0); if (!emails.containsKey(id)) emails[id] = cur.getString(1) ?: "" }
            }
        } catch (_: Exception) {}
        try {
            c.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { cur ->
                while (cur.moveToNext()) {
                    val id = cur.getLong(0)
                    val name = cur.getString(1) ?: continue
                    val m = digits10(cur.getString(2) ?: "")
                    if (m.isBlank()) continue
                    val g = groupOf(name) ?: continue
                    val key = "p:$m"
                    if (!out.containsKey(key)) out[key] = CrmPerson(key, name, m, emails[id].orEmpty(), "Contacts", g)
                }
            }
        } catch (_: Exception) {}
        return out.values.toList()
    }

    /** Website users first; a phone contact with the same mobile is folded into the website user. */
    fun merge(web: List<CrmPerson>, phone: List<CrmPerson>): List<CrmPerson> {
        val webMobiles = web.mapNotNull { it.mobile.ifBlank { null } }.toHashSet()
        return web + phone.filter { it.mobile !in webMobiles }
    }

    /** "Nwm Clnt Ravi Kumar @ashok" -> "Ravi" ; "mallepu swathi" -> "Mallepu" */
    private val TAGS = setOf("nwm", "nw", "clnt", "client", "clint", "rel", "ks", "ksec", "ksl", "ifl", "if", "iifl", "mfs", "aif", "pms",
        "esop", "hdfc", "icici", "bank", "sme", "sec", "absl", "smc", "data", "given", "whatsapp", "no", "new", "vgp", "nwil", "dr.", "mr", "mrs",
        "ms", "sir", "madam", "the", "ltd", "limited", "pvt", "kotak", "reliance", "nuvama", "insurance", "lic", "pf", "ind", "uti", "only", "rh", "rm", "bm")
    fun firstName(full: String): String {
        val w = full.replace(Regex("@\\S*"), " ").replace(Regex("[^\\p{L} ]"), " ").split(" ").filter { it.isNotBlank() }
        val n = w.firstOrNull { it.lowercase() !in TAGS && it.length > 1 } ?: w.firstOrNull() ?: "Sir"
        return n.lowercase().replaceFirstChar { it.uppercase() }
    }
}

/* ---------------- Message templates ---------------- */

object CrmTemplates {
    data class T(val id: String, val title: String, val text: String)

    val DEFAULTS = listOf(
        T("reg", "Sign-up follow-up (EN)",
            "Namaste {name} garu 🙏\nKashi here from PEACEFUL TRADING BY MFS (mallepufinancialsolutions.com).\nThank you for registering. Shall I help you link your broker and start free paper trading with our strategies? Reply here or call 9505 789 689."),
        T("reg_te", "Sign-up follow-up (తెలుగు)",
            "నమస్తే {name} గారు 🙏\nనేను కాశీ, PEACEFUL TRADING BY MFS నుండి.\nమీరు రిజిస్టర్ చేసుకున్నందుకు ధన్యవాదాలు. బ్రోకర్ లింక్ చేసి ఉచిత పేపర్ ట్రేడింగ్ మొదలుపెట్టడానికి నేను సహాయం చేస్తాను. ఇక్కడ రిప్లై చేయండి లేదా 9505 789 689 కి కాల్ చేయండి."),
        T("live", "Paper → Live",
            "Hi {name} garu 🙏\nYour paper trading on PEACEFUL TRADING BY MFS is running. If you want to go live with small capital, I will guide you step by step. Call / WhatsApp 9505 789 689."),
        T("intro", "Old client – introduce MFS",
            "Namaste {name} garu 🙏\nKashi Mallepu here. I have started PEACEFUL TRADING BY MFS – disciplined algo trading with fixed stop-loss and target on every trade.\nSee mallepufinancialsolutions.com. Shall I share the details?"),
        T("intro_te", "Old client – introduce MFS (తెలుగు)",
            "నమస్తే {name} గారు 🙏\nనేను కాశీ మల్లెపు. PEACEFUL TRADING BY MFS మొదలుపెట్టాను – ప్రతి ట్రేడ్‌కి ఫిక్స్‌డ్ స్టాప్-లాస్, టార్గెట్‌తో క్రమశిక్షణ గల ఆల్గో ట్రేడింగ్.\nmallepufinancialsolutions.com చూడండి. వివరాలు పంపమంటారా?"),
        T("community", "Join WhatsApp Community",
            "Hi {name} garu 🙏\nJoin the PEACEFUL TRADING BY MFS WhatsApp Community for morning market updates and after-market strategy results:\n[paste community link]"),
        T("referral", "Referral offer",
            "{name} garu, refer a friend to PEACEFUL TRADING BY MFS 🎁\nYou get ₹500 wallet credit once they open their broker account with Zebu, load their wallet and trade. Limited-period offer.\nDetails: 9505 789 689"),
        T("broker_idle", "Broker added – not trading now",
            "Namaste {name} garu 🙏\nKashi here from PEACEFUL TRADING BY MFS.\nI see you had linked your broker and tried our strategies earlier, but it's not running now. Everything is working fine at our end and the strategies run daily with a fixed stop-loss on every trade.\nShall I help you restart, even with small capital first? Call / WhatsApp 9505 789 689.\n(For education only – please decide with your own financial adviser.)"),
        T("broker_idle_te", "Broker added – not trading now (తెలుగు)",
            "నమస్తే {name} గారు 🙏\nనేను కాశీ, PEACEFUL TRADING BY MFS నుండి.\nమీరు ఇంతకు ముందు బ్రోకర్ లింక్ చేసి మా స్ట్రాటజీలు ప్రయత్నించారు, కానీ ఇప్పుడు రన్ అవడం లేదు. మా వైపు అంతా బాగా పనిచేస్తోంది – ప్రతి ట్రేడ్‌కి ఫిక్స్‌డ్ స్టాప్-లాస్ ఉంటుంది.\nచిన్న క్యాపిటల్‌తో మళ్ళీ మొదలుపెట్టడానికి సహాయం చేయమంటారా? 9505 789 689"),
        T("no_broker", "Signed up – broker not linked",
            "Namaste {name} garu 🙏\nKashi here from PEACEFUL TRADING BY MFS.\nThank you for signing up. Your broker is not linked yet – it takes 2 minutes and I can do it with you on a call. You can start with free paper trading first and watch how the AI algo strategies work, with stop-loss on every trade.\nCall / WhatsApp 9505 789 689."),
        T("ai_algo", "About our AI algo strategies",
            "Namaste {name} garu 🙏\nKashi here from PEACEFUL TRADING BY MFS.\nOur AI algo strategies trade automatically in your own broker account – fixed stop-loss and trailing stop on every trade, no emotions, no screen-watching. You can see every trade and P&L live in our app.\nStart with paper trading for free, then go live with small capital when you're comfortable.\nShall I show you how it works? 9505 789 689\n(For education only – trading has risk; please decide with your own financial adviser.)"),
        T("followup", "General follow-up",
            "Hi {name} garu 🙏 Kashi from PEACEFUL TRADING BY MFS. Just following up – is there anything I can help you with? 9505 789 689")
    )

    private fun prefs(c: Context) = c.getSharedPreferences("crm_templates", Context.MODE_PRIVATE)
    fun text(c: Context, t: T): String = prefs(c).getString(t.id, null) ?: t.text
    fun save(c: Context, id: String, text: String) = prefs(c).edit().putString(id, text).apply()
    fun fill(text: String, p: CrmPerson) = text.replace("{name}", CrmData.firstName(p.name))
}

/* ---------------- WhatsApp / call / email helpers ---------------- */

object CrmContact {
    fun whatsapp(c: Context, mobile: String, text: String): Boolean {
        if (mobile.isBlank()) { Toast.makeText(c, "No mobile number", Toast.LENGTH_SHORT).show(); return false }
        val uri = Uri.parse("https://wa.me/91$mobile?text=" + URLEncoder.encode(text, "UTF-8"))
        for (pkg in listOf("com.whatsapp.w4b", "com.whatsapp", null)) {
            try {
                val i = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (pkg != null) i.setPackage(pkg)
                c.startActivity(i); return true
            } catch (_: Exception) {}
        }
        Toast.makeText(c, "WhatsApp not found", Toast.LENGTH_SHORT).show()
        return false
    }

    fun call(c: Context, mobile: String) {
        if (mobile.isBlank()) return
        try { c.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+91$mobile"))) } catch (_: Exception) {}
    }

    fun email(c: Context, to: List<String>, subject: String, text: String, bcc: Boolean = false) {
        val list = to.filter { it.contains("@") }.toTypedArray()
        if (list.isEmpty()) { Toast.makeText(c, "No email address", Toast.LENGTH_SHORT).show(); return }
        val i = Intent(Intent.ACTION_SEND).setType("message/rfc822")
            .putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)
        if (bcc) i.putExtra(Intent.EXTRA_EMAIL, arrayOf("peacefultradingbymfs@gmail.com")).putExtra(Intent.EXTRA_BCC, list)
        else i.putExtra(Intent.EXTRA_EMAIL, list)
        try { c.startActivity(Intent.createChooser(i, "Send email")) } catch (_: Exception) {}
    }

    fun share(c: Context, text: String) {
        c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share"))
    }
}

/* ======================= The CRM screen ======================= */

class CrmActivity : SimpleScreen() {

    private var all: List<CrmPerson> = emptyList()
    private var groupFilter = "⏰ Today"
    private var statusFilter: CrmStatus? = null
    private var query = ""
    private var shown = 60
    private var syncNote = ""
    private lateinit var listBox: LinearLayout
    private lateinit var header: LinearLayout

    // Group sending (one person at a time, free)
    private var queue: List<CrmPerson> = emptyList()
    private var qIndex = 0
    private var qText = ""
    private var qTitle = ""
    private var qEmail = false
    private var waitingReturn = false

    // Call list: go through today's follow-ups one by one (call, then note what they said, then next)
    private var calls: List<CrmPerson> = emptyList()
    private var cIndex = 0
    private var callWaiting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build("📇 MFS CRM")
        CrmEngine.schedule(this)
        header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(header)
        body.addView(listBox)
        all = CrmData.merge(CrmData.cachedWebsite(this), emptyList())
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_CONTACTS), 71)
        }
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 72)
        }
        intent.getStringExtra("filter")?.let { groupFilter = it }
        render()
        sync()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 71) sync()
    }

    override fun onResume() {
        super.onResume()
        if (waitingReturn) { waitingReturn = false; askSent() }
        else if (callWaiting && cIndex < calls.size) { callWaiting = false; updateDialog(calls[cIndex], "Call") { cIndex++; render() } }
    }

    private fun sync() {
        syncNote = "Syncing website sign-ups…"
        renderHeader()
        io.execute {
            val phone = CrmData.readContacts(this)
            val web = try { CrmData.fetchWebsite(this) } catch (e: CrmData.LoggedOut) { null } catch (e: Exception) { null }
            val webList = web ?: CrmData.cachedWebsite(this)
            val fresh = if (web != null) CrmStore.markSeen(this, web.map { it.key }) else emptyList()
            ui.post {
                all = CrmData.merge(webList, phone)
                syncNote = when {
                    web == null && webList.isEmpty() -> "⚠️ Log in to the admin portal (Dashboard tab) to load website sign-ups."
                    web == null -> "⚠️ Showing saved website list – log in on the Dashboard tab to refresh."
                    fresh.isNotEmpty() -> "🆕 ${fresh.size} new website sign-up(s) since last check."
                    else -> "✅ Up to date · ${webList.size} website sign-ups · ${phone.size} business contacts"
                }
                if (phone.isEmpty() && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
                    syncNote += "\n📵 Allow Contacts permission to include your phone contacts."
                render()
            }
        }
    }

    /* ----- filtering ----- */

    private fun filtered(): List<CrmPerson> {
        val today = CrmDate.today()
        val q = query.trim().lowercase()
        return all.filter { p ->
            val st = CrmStore.status(this, p)
            val next = CrmStore.next(this, p.key)
            val g = when (groupFilter) {
                "⏰ Today" -> (next.isNotBlank() && next <= today) || (st == CrmStatus.NEW)
                "All" -> true
                "🌐 Website – not trading" -> p.notTrading
                "🌐 Website – all" -> p.source == "Website"
                "🟢 Website – LIVE" -> p.source == "Website" && (p.stage == CrmData.ST_LIVE || p.stage == CrmData.ST_LIVE_IDLE)
                "📱 All phone contacts" -> p.source == "Contacts"
                else -> p.group == groupFilter
            }
            val s = when {
                statusFilter != null -> st == statusFilter
                groupFilter == "⏰ Today" -> true
                else -> !st.hidden
            }
            val m = q.isEmpty() || p.name.lowercase().contains(q) || p.mobile.contains(q) || p.email.lowercase().contains(q)
            g && s && m
        }.sortedWith(compareBy<CrmPerson>({
            val n = CrmStore.next(this, it.key); if (n.isBlank()) "9999" else n
        }, { if (it.source == "Website") it.joinedDays else 99999 }, { it.name.lowercase() }))
    }

    /* ----- UI ----- */

    private fun render() { renderHeader(); renderList() }

    private fun chips(items: List<String>, selected: String, onPick: (String) -> Unit): View {
        val g = ChipGroup(this).apply { isSingleLine = true; isSingleSelection = true }
        items.forEach { label ->
            g.addView(Chip(this).apply {
                text = label; isCheckable = true; isChecked = label == selected
                setOnClickListener { onPick(label) }
            })
        }
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(g) }
    }

    private fun renderHeader() {
        header.removeAllViews()
        val today = CrmDate.today()
        val due = all.count { val n = CrmStore.next(this, it.key); n.isNotBlank() && n == today }
        val overdue = all.count { val n = CrmStore.next(this, it.key); n.isNotBlank() && n < today }
        val fresh = all.count { CrmStore.status(this, it) == CrmStatus.NEW }
        val notTrading = all.count { it.notTrading && !CrmStore.status(this, it).hidden }

        val (card, b) = card(R.color.brand)
        b.addView(text("Today: $due due · $overdue overdue · $fresh new", 15f, true, R.color.brand_deep))
        b.addView(text("Website sign-ups not trading yet: $notTrading", 13f, colorId = R.color.ink, top = 2))
        if (syncNote.isNotBlank()) b.addView(text(syncNote, 12f, colorId = R.color.muted, top = 4))
        header.addView(card)

        val search = EditText(this).apply {
            hint = "🔍 Search name, mobile or email"; setSingleLine(); setText(query); setSelection(query.length)
            inputType = InputType.TYPE_CLASS_TEXT
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { query = s?.toString().orEmpty(); shown = 60; renderList() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        header.addView(search)

        val groups = listOf("⏰ Today", "🌐 Website – not trading", "🌐 Website – all", "🟢 Website – LIVE", "All", "📱 All phone contacts") + CrmData.GROUP_NAMES
        header.addView(chips(groups, groupFilter) { groupFilter = it; statusFilter = null; shown = 60; render() })
        val statuses = listOf("Open") + CrmStatus.values().map { it.label }
        header.addView(chips(statuses, statusFilter?.label ?: "Open") { l ->
            statusFilter = CrmStatus.values().firstOrNull { it.label == l }; shown = 60; renderList()
        })

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun small(t: String, click: () -> Unit) = button(t, outlined = true, click = click).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) }; textSize = 12f
        }

        if (calls.isNotEmpty() && cIndex < calls.size) {
            val p = calls[cIndex]
            val (cc, cb) = card(R.color.brand)
            cb.addView(text("📞 Call list · ${cIndex + 1} of ${calls.size}", 14f, true, R.color.brand_deep))
            cb.addView(text(p.name, 17f, true, top = 4))
            cb.addView(text(listOf(p.mobile.takeIf { it.isNotBlank() }?.let { "+91 $it" }, p.group, CrmStore.status(this, p).label).filterNotNull().joinToString(" · "), 12.5f, colorId = R.color.muted, top = 2))
            CrmStore.comments(this, p.key).lastOrNull()?.let { (t, c) -> cb.addView(text("Last note ${CrmDate.stamp(t)}: $c", 12.5f, colorId = R.color.ink, top = 4)) }
            cb.addView(button("📞 Call ${CrmData.firstName(p.name)} now") {
                if (p.mobile.isBlank()) { updateDialog(p, null) { cIndex++; render() }; return@button }
                CrmStore.update(this, p.key, null, null, null, contacted = true)
                callWaiting = true; CrmContact.call(this, p.mobile)
            })
            val cr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            cr.addView(small("💬 WhatsApp") { pickTemplate(p) })
            cr.addView(small("📝 Note") { updateDialog(p, null) { cIndex++; render() } })
            cr.addView(small("⏭ Skip") { cIndex++; render() })
            cr.addView(small("⏹ Stop") { calls = emptyList(); render() })
            cb.addView(cr)
            header.addView(cc)
        } else {
            val dueList = all.filter { val n = CrmStore.next(this, it.key); (n.isNotBlank() && n <= today) && it.mobile.isNotBlank() }
            val start = if (dueList.isNotEmpty()) dueList else filtered().filter { it.mobile.isNotBlank() }.take(30)
            if (start.isNotEmpty()) header.addView(button(
                if (dueList.isNotEmpty()) "▶ Start calling · ${dueList.size} due today" else "▶ Start calling this list (${start.size})"
            ) { calls = start; cIndex = 0; render() })
            if (calls.isNotEmpty() && cIndex >= calls.size) {
                header.addView(text("🎉 Call list finished: ${calls.size} people. Great work!", 13.5f, true, R.color.profit_dark, 6))
            }
        }
        row.addView(small("💬 Message group") { startGroup(false) })
        row.addView(small("✉️ Email group") { startGroup(true) })
        header.addView(row)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(small("📊 Today's results") { startActivity(Intent(this, CrmResultsActivity::class.java)) })
        row2.addView(small("🔄 Sync") { sync() })
        row2.addView(small("💾 Backup") { CrmContact.share(this, "MFS CRM backup ${CrmDate.today()}\n" + CrmStore.backupText(this)) })
        row2.addView(small(if (WelcomeMail.hasKey(this)) "✉️ Auto email ✓" else "✉️ Auto email: set key") {
            val e = EditText(this).apply { hint = "Paste the email key"; setSingleLine(); setPadding(dp(20), dp(12), dp(20), dp(12)) }
            MaterialAlertDialogBuilder(this).setTitle("Automatic welcome emails")
                .setMessage("Paste the key once. Then every new website sign-up gets the welcome email automatically (English, Telugu, Hindi).")
                .setView(e).setPositiveButton("Save") { _, _ -> WelcomeMail.setKey(this, e.text.toString()); render() }
                .setNegativeButton("Cancel", null).show()
        })
        header.addView(row2)

        if (queue.isNotEmpty() && qIndex < queue.size) {
            val (qc, qb) = card(R.color.profit)
            val p = queue[qIndex]
            qb.addView(text("Sending \"$qTitle\" · ${qIndex + 1} of ${queue.size}", 14f, true, R.color.profit_dark))
            qb.addView(text("Next: ${p.name}  ${p.mobile.ifBlank { p.email }}", 13f, top = 4))
            qb.addView(button(if (qEmail) "✉️ Open email for ${CrmData.firstName(p.name)}" else "💬 Open WhatsApp for ${CrmData.firstName(p.name)}") { sendCurrent() })
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            r.addView(small("Skip") { qIndex++; render() })
            r.addView(small("Stop") { queue = emptyList(); render() })
            qb.addView(r)
            header.addView(qc)
        }
    }

    private fun renderList() {
        listBox.removeAllViews()
        val list = filtered()
        listBox.addView(text("${list.size} people", 12.5f, true, R.color.brand, 8))
        if (list.isEmpty()) listBox.addView(text(if (groupFilter == "⏰ Today") "Nothing due today 🎉 Pick a group above to start calling." else "No one here.", 13f, colorId = R.color.muted, top = 6))
        list.take(shown).forEach { listBox.addView(personCard(it)) }
        if (list.size > shown) listBox.addView(button("Show more (${list.size - shown})", outlined = true) { shown += 60; renderList() })
    }

    private fun personCard(p: CrmPerson): View {
        val st = CrmStore.status(this, p)
        val next = CrmStore.next(this, p.key)
        val today = CrmDate.today()
        val stroke = when {
            next.isNotBlank() && next < today -> R.color.loss
            next == today -> R.color.brand
            st == CrmStatus.NEW -> R.color.brand
            else -> R.color.line
        }
        val (card, b) = card(stroke)
        b.addView(text(p.name, 15.5f, true))
        b.addView(text("${p.group}  ·  ${st.label}", 12.5f, colorId = st.color, top = 2))
        if (p.source == "Website") b.addView(text("${p.stage} · joined ${p.joined}", 12f, colorId = if (p.notTrading) R.color.loss_dark else R.color.profit_dark, top = 2))
        val contact = listOf(p.mobile.takeIf { it.isNotBlank() }?.let { "+91 ${it.take(5)} ${it.drop(5)}" }, p.email.ifBlank { null }).filterNotNull().joinToString(" · ")
        if (contact.isNotBlank()) b.addView(text(contact, 12f, colorId = R.color.muted, top = 2))
        if (next.isNotBlank()) b.addView(text((if (next < today) "🔴 Overdue: " else "⏰ Follow-up: ") + CrmDate.pretty(next), 12.5f, true,
            if (next < today) R.color.loss_dark else R.color.brand_dark, 4))
        CrmStore.comments(this, p.key).lastOrNull()?.let { (t, c) -> b.addView(text("📝 ${CrmDate.stamp(t)}: $c", 12f, colorId = R.color.ink, top = 4)) }

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun act(t: String, click: () -> Unit) = button(t, outlined = true, click = click).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3) }; textSize = 12f; minWidth = 0; setPadding(dp(4), 0, dp(4), 0)
        }
        row.addView(act("📞 Call") { CrmContact.call(this, p.mobile); CrmStore.update(this, p.key, null, null, null, contacted = true); updateDialog(p, "Call") })
        row.addView(act("💬 WhatsApp") { pickTemplate(p) })
        row.addView(act("📝 Update") { updateDialog(p, null) })
        b.addView(row)
        if (p.email.isNotBlank() && p.source == "Website") {
            b.addView(button(if (CrmStore.welcomed(this, p.key)) "✉️ Welcome email sent ✓ (send again)" else "✉️ Send welcome email", outlined = true) {
                Welcome.open(this, p.name, p.email); CrmStore.markWelcomed(this, p.key); recreate()
            })
        }
        if (p.url.isNotBlank()) {
            card.isClickable = true
            card.setOnLongClickListener { startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_URL, p.url)); true }
        }
        card.setOnClickListener { historyDialog(p) }
        return card
    }

    private fun historyDialog(p: CrmPerson) {
        val cs = CrmStore.comments(this, p.key)
        val msg = buildString {
            append("${p.group}\n")
            if (p.source == "Website") append("${p.stage}\nJoined ${p.joined}\n")
            if (p.mobile.isNotBlank()) append("Mobile: +91 ${p.mobile}\n")
            if (p.email.isNotBlank()) append("Email: ${p.email}\n")
            append("\nStatus: ${CrmStore.status(this@CrmActivity, p).label}\n")
            CrmStore.next(this@CrmActivity, p.key).takeIf { it.isNotBlank() }?.let { append("Next follow-up: ${CrmDate.pretty(it)}\n") }
            append("\nHistory:\n")
            if (cs.isEmpty()) append("No comments yet.")
            cs.reversed().forEach { (t, c) -> append("• ${CrmDate.stamp(t)} – $c\n") }
        }
        val d = MaterialAlertDialogBuilder(this).setTitle(p.name).setMessage(msg)
            .setPositiveButton("Update") { _, _ -> updateDialog(p, null) }
            .setNegativeButton("Close", null)
        if (p.email.isNotBlank()) d.setNeutralButton("Email") { _, _ -> CrmContact.email(this, listOf(p.email), "PEACEFUL TRADING BY MFS", "Dear ${CrmData.firstName(p.name)} garu,\n\n\n\nRegards,\nKashi Mallepu\nPEACEFUL TRADING BY MFS\n9505 789 689") }
        else if (p.url.isNotBlank()) d.setNeutralButton("Portal") { _, _ -> startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_URL, p.url)) }
        d.show()
    }

    /** Status + next follow-up + comment. */
    private fun updateDialog(p: CrmPerson, via: String?, onDone: (() -> Unit)? = null) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        var status = CrmStore.status(this, p)
        var next = CrmStore.next(this, p.key)

        box.addView(text("Status", 12.5f, true, R.color.brand))
        val sg = ChipGroup(this).apply { isSingleSelection = true }
        CrmStatus.values().forEach { s ->
            sg.addView(Chip(this).apply { text = s.label; isCheckable = true; isChecked = s == status; setOnClickListener { status = s } })
        }
        box.addView(sg)

        box.addView(text("Next follow-up", 12.5f, true, R.color.brand, 8))
        val nextLabel = text(if (next.isBlank()) "None" else CrmDate.pretty(next), 13f, top = 2)
        box.addView(nextLabel)
        val ng = ChipGroup(this)
        listOf("Tomorrow" to 1, "3 days" to 3, "1 week" to 7, "2 weeks" to 14, "1 month" to 30).forEach { (l, d) ->
            ng.addView(Chip(this).apply { text = l; setOnClickListener { next = CrmDate.plusDays(d); nextLabel.text = CrmDate.pretty(next) } })
        }
        ng.addView(Chip(this).apply { text = "📅 Pick"; setOnClickListener {
            val cal = Calendar.getInstance(TimeZone.getTimeZone(CRM_IST))
            DatePickerDialog(this@CrmActivity, { _, y, m, d ->
                next = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d); nextLabel.text = CrmDate.pretty(next)
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        } })
        ng.addView(Chip(this).apply { text = "None"; setOnClickListener { next = ""; nextLabel.text = "None" } })
        box.addView(ng)

        box.addView(text("Comment", 12.5f, true, R.color.brand, 8))
        val comment = EditText(this).apply { hint = if (via != null) "What did they say on the call?" else "Notes"; minLines = 2 }
        box.addView(comment)

        MaterialAlertDialogBuilder(this).setTitle(p.name).setView(box)
            .setPositiveButton("Save") { _, _ ->
                val c = comment.text.toString().let { if (via != null && it.isNotBlank()) "$via: $it" else it }
                if (next.isNotBlank() && status != CrmStatus.CONVERTED && !status.hidden && status == CrmStatus.NEW) status = CrmStatus.FOLLOW_UP
                if (status.hidden || status == CrmStatus.CONVERTED) next = ""
                CrmStore.update(this, p.key, status, next, c)
                if (onDone != null) onDone() else render()
            }
            .setNegativeButton("Cancel") { _, _ -> onDone?.invoke() }.show()
    }

    private fun templateNames() = CrmTemplates.DEFAULTS.map { it.title }.toTypedArray()

    private fun suggested(p: CrmPerson): Int {
        fun idx(id: String) = CrmTemplates.DEFAULTS.indexOfFirst { it.id == id }.coerceAtLeast(0)
        return when {
            p.source == "Website" && p.stage == CrmData.ST_LIVE_IDLE -> idx("broker_idle")
            p.source == "Website" && p.stage == CrmData.ST_PAPER -> idx("live")
            p.source == "Website" && p.stage == CrmData.ST_NONE -> idx("no_broker")
            p.source == "Website" -> idx("reg")
            else -> idx("ai_algo")
        }
    }

    private fun pickTemplate(p: CrmPerson) {
        MaterialAlertDialogBuilder(this).setTitle("WhatsApp ${CrmData.firstName(p.name)}")
            .setSingleChoiceItems(templateNames(), suggested(p)) { d, which ->
                d.dismiss()
                val t = CrmTemplates.DEFAULTS[which]
                editText(t.title, CrmTemplates.fill(CrmTemplates.text(this, t), p)) { msg ->
                    if (CrmContact.whatsapp(this, p.mobile, msg)) {
                        CrmStore.update(this, p.key, if (CrmStore.status(this, p) in setOf(CrmStatus.NEW, CrmStatus.NOT_CONTACTED)) CrmStatus.CONTACTED else null,
                            null, "WhatsApp: ${t.title}", contacted = true)
                        render()
                    }
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun editText(title: String, start: String, onOk: (String) -> Unit) {
        val e = EditText(this).apply { setText(start); minLines = 5; setPadding(dp(20), dp(12), dp(20), dp(12)) }
        MaterialAlertDialogBuilder(this).setTitle(title).setView(e)
            .setPositiveButton("Send") { _, _ -> onOk(e.text.toString()) }
            .setNegativeButton("Cancel", null).show()
    }

    /* ----- Group sending: personalised, one tap per person, free ----- */

    private fun startGroup(email: Boolean) {
        val people = filtered().filter { if (email) it.email.contains("@") else it.mobile.isNotBlank() }
        if (people.isEmpty()) { Toast.makeText(this, "No one with ${if (email) "email" else "mobile"} in this list", Toast.LENGTH_SHORT).show(); return }
        MaterialAlertDialogBuilder(this).setTitle("${if (email) "Email" else "WhatsApp"} ${people.size} people in \"$groupFilter\"")
            .setSingleChoiceItems(templateNames(), if (people.first().source == "Website") 0 else 3) { d, which ->
                d.dismiss()
                val t = CrmTemplates.DEFAULTS[which]
                val e = EditText(this).apply { setText(CrmTemplates.text(this@CrmActivity, t)); minLines = 6; setPadding(dp(20), dp(12), dp(20), dp(12)) }
                MaterialAlertDialogBuilder(this).setTitle("Message ({name} = each person's name)").setView(e)
                    .setPositiveButton(if (email) "Email all at once (BCC)" else "Start one by one") { _, _ ->
                        CrmTemplates.save(this, t.id, e.text.toString())
                        if (email) {
                            CrmContact.email(this, people.map { it.email }, "PEACEFUL TRADING BY MFS", e.text.toString().replace("{name} garu", "Sir/Madam").replace("{name}", "Sir/Madam"), bcc = true)
                            people.forEach { CrmStore.update(this, it.key, null, null, "Group email: ${t.title}", contacted = true) }
                            render()
                        } else {
                            queue = people; qIndex = 0; qText = e.text.toString(); qTitle = t.title; qEmail = false; render(); sendCurrent()
                        }
                    }
                    .apply { if (email) setNeutralButton("Personal, one by one") { _, _ ->
                        CrmTemplates.save(this@CrmActivity, t.id, e.text.toString())
                        queue = people; qIndex = 0; qText = e.text.toString(); qTitle = t.title; qEmail = true; render(); sendCurrent()
                    } }
                    .setNegativeButton("Cancel", null).show()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun sendCurrent() {
        val p = queue.getOrNull(qIndex) ?: return
        val msg = CrmTemplates.fill(qText, p)
        val ok = if (qEmail) { CrmContact.email(this, listOf(p.email), "PEACEFUL TRADING BY MFS", msg); true } else CrmContact.whatsapp(this, p.mobile, msg)
        if (ok) waitingReturn = true else { qIndex++; render() }
    }

    private fun askSent() {
        val p = queue.getOrNull(qIndex) ?: return
        CrmStore.update(this, p.key, if (CrmStore.status(this, p) in setOf(CrmStatus.NEW, CrmStatus.NOT_CONTACTED)) CrmStatus.CONTACTED else null,
            null, (if (qEmail) "Email: " else "WhatsApp: ") + qTitle, contacted = true)
        qIndex++
        if (qIndex >= queue.size) {
            Toast.makeText(this, "Done – ${queue.size} messages", Toast.LENGTH_LONG).show()
            queue = emptyList()
        }
        render()
    }
}

/* ======================= Today's strategy results (after market) ======================= */

class CrmResultsActivity : SimpleScreen() {
    private var execution = "PAPER TRADING"
    private var message = ""
    private var emails: List<String> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build("📊 Today's strategy results")
        load()
    }

    private fun load() {
        body.removeAllViews()
        body.addView(text(getString(R.string.please_wait), 14f))
        io.execute {
            val r = try { Result.success(CrmEngine.results(execution)) } catch (e: Exception) { Result.failure(e) }
            val mails = CrmData.cachedWebsite(this).map { it.email }.filter { it.contains("@") }
            ui.post { emails = mails; render(r) }
        }
    }

    private fun render(r: Result<List<CrmEngine.StratResult>>) {
        body.removeAllViews()
        val tg = ChipGroup(this).apply { isSingleSelection = true }
        listOf("PAPER TRADING" to "📝 Paper trading", "LIVE AUTO" to "🟢 Live").forEach { (k, l) ->
            tg.addView(Chip(this).apply { text = l; isCheckable = true; isChecked = k == execution; setOnClickListener { execution = k; load() } })
        }
        body.addView(tg)
        val list = r.getOrElse {
            body.addView(text(if (it is CrmData.LoggedOut) "Please log in to the admin portal on the Dashboard tab, then come back." else "Could not load: ${it.message}", 14f, colorId = R.color.loss_dark, top = 8))
            body.addView(button("Retry") { load() })
            return
        }
        if (list.isEmpty()) { body.addView(text("No trades today in ${if (execution == "LIVE AUTO") "live" else "paper trading"}.", 14f, colorId = R.color.muted, top = 8)); return }
        message = CrmEngine.resultMessage(list, execution)
        list.forEach { s ->
            val (card, b) = card(if (s.avg >= 0) R.color.profit else R.color.loss)
            b.addView(text(s.name, 14.5f, true))
            b.addView(text("${Fmt.dot(s.avg)} ${Fmt.inr(s.avg)} per deployment · ${s.count} deployment(s) · total ${Fmt.inr(s.total)}", 12.5f,
                colorId = if (s.avg >= 0) R.color.profit_dark else R.color.loss_dark, top = 2))
            body.addView(card)
        }
        body.addView(text("⚠️ For your own review only. SEBI does not allow algo providers to refer to past or expected returns of algorithms in any public or business communication, so do not post these results on WhatsApp, Telegram, YouTube, Instagram or email.", 12.5f, colorId = R.color.loss_dark, top = 10))
        body.addView(text("Internal note", 12.5f, true, R.color.brand, 10))
        val e = EditText(this).apply { setText(message); minLines = 8 }
        body.addView(e)
        body.addView(button("📋 Copy (internal use)", outlined = true) {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MFS results", e.text.toString()))
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
        })
    }

    private fun shareWhatsApp(t: String) {
        for (pkg in listOf("com.whatsapp.w4b", "com.whatsapp")) {
            try { startActivity(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t).setPackage(pkg)); return } catch (_: Exception) {}
        }
        CrmContact.share(this, t)
    }
}

/* ======================= Daily reminders ======================= */

object CrmEngine {
    const val CH_CRM = "crm"
    private const val RC_MORNING = 601
    private const val RC_RESULTS = 602
    private val NUDGES = listOf(603 to (11 to 30), 604 to (14 to 30), 605 to (18 to 0), 606 to (21 to 0))

    data class StratResult(val name: String, val count: Int, val total: Double) { val avg get() = if (count > 0) total / count else 0.0 }

    fun shortTemplate(n: String): String = if (n.contains("|")) Fmt.shortName(n) else n.split("→", "(", " - ", " -", "–").first().trim().ifBlank { n }.take(48)

    /** Today's P&L per strategy template for one execution type. */
    fun results(execution: String): List<StratResult> {
        val base = MainActivity.ADMIN_BASE
        val cookie = CookieManager.getInstance().getCookie(base) ?: throw CrmData.LoggedOut()
        fun get(path: String): JSONObject {
            val c = (URL(base + path).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 15_000; readTimeout = 30_000
                setRequestProperty("Cookie", cookie); setRequestProperty("Accept", "application/json"); setRequestProperty("X-Requested-With", "XMLHttpRequest")
            }
            val code = c.responseCode
            if (code in 300..399 || code == 401 || code == 403 || code == 419) { c.disconnect(); throw CrmData.LoggedOut() }
            val b = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
            c.disconnect()
            if (!b.trimStart().startsWith("{")) throw CrmData.LoggedOut()
            return JSONObject(b)
        }
        val q = "execution=" + URLEncoder.encode(execution, "UTF-8") + "&status=&exchange=&template_id=&broker_id=&user_id="
        val tplOf = HashMap<Long, String>()
        var p = 1; var last = 1
        do {
            val d = get("/all-deployed/strategies/all?$q&page=$p").optJSONObject("data") ?: break
            val arr = d.optJSONArray("data") ?: JSONArray()
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { s -> tplOf[s.optLong("id")] = s.optJSONObject("template")?.optString("name").orEmpty().ifBlank { "Strategy" } }
            last = d.optJSONObject("pagination")?.optInt("last_page", 1) ?: 1
            p++
        } while (p <= last && p <= 40)
        val pnlByStrategy = HashMap<Long, Double>()
        val seen = HashSet<Long>()
        p = 1; last = 1
        do {
            val d = get("/all-deployed/summary/all?$q&page=$p").optJSONObject("data") ?: break
            val cp = d.optJSONArray("combined_position") ?: JSONArray()
            for (i in 0 until cp.length()) {
                val x = cp.optJSONObject(i) ?: continue
                if (!seen.add(x.optLong("id"))) continue
                val sid = x.optLong("strategy_id")
                pnlByStrategy[sid] = (pnlByStrategy[sid] ?: 0.0) + x.optDouble("pnl", 0.0).let { if (it.isNaN()) 0.0 else it }
            }
            last = d.optJSONObject("summary_strategy")?.optInt("last_page", 1) ?: 1
            p++
        } while (p <= last && p <= 40)
        val byTpl = LinkedHashMap<String, MutableList<Double>>()
        pnlByStrategy.forEach { (sid, pnl) -> byTpl.getOrPut(shortTemplate(tplOf[sid] ?: "Strategy")) { mutableListOf() } += pnl }
        return byTpl.map { (n, l) -> StratResult(n, l.size, l.sum()) }.sortedByDescending { it.avg }
    }

    fun resultMessage(list: List<StratResult>, execution: String): String = buildString {
        val kind = if (execution == "LIVE AUTO") "Live" else "Paper trading"
        append("INTERNAL – not for public posting\nToday's strategy results ($kind) – ${CrmDate.pretty(CrmDate.today())}\n\n")
        list.forEachIndexed { i, s -> append("${i + 1}. ${s.name}: ${Fmt.dot(s.avg)} ${Fmt.inr(s.avg)}\n") }
        append("\n(Average per deployment. ")
        append(if (execution == "LIVE AUTO") "Results vary by capital and execution. " else "Paper trading results; live results may differ. ")
        append("Past performance does not guarantee future returns.)\n\n🌐 mallepufinancialsolutions.com\n💬 9505 789 689")
    }

    fun schedule(c: Context) {
        if (!BuildConfig.IS_ADMIN) return
        at(c, RC_MORNING, 9, 0)
        at(c, RC_RESULTS, 15, 45)
        NUDGES.forEach { (rc, t) -> at(c, rc, t.first, t.second) }
    }

    private fun at(c: Context, rc: Int, h: Int, m: Int) {
        val cal = Calendar.getInstance(TimeZone.getTimeZone(CRM_IST)).apply {
            set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 30_000) add(Calendar.DAY_OF_YEAR, 1)
        }
        val pi = PendingIntent.getBroadcast(c, rc, Intent(c, CrmAlarm::class.java).putExtra("rc", rc),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
    }

    fun startJob(c: Context, rc: Int) {
        val extras = android.os.PersistableBundle().apply { putInt("rc", rc) }
        c.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(rc + 100, ComponentName(c, CrmJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setOverrideDeadline(10 * 60_000L).setExtras(extras).build())
    }

    fun run(c: Context, rc: Int) {
        if (rc == RC_MORNING || rc == 605) WalletCheck.adminAlert(c)   // 9 AM and 6 PM: low wallet balances
        when (rc) { RC_MORNING -> morning(c); RC_RESULTS -> afterMarket(c); else -> nudge(c, rc) }
    }

    private fun weekday(): Boolean {
        val d = Calendar.getInstance(TimeZone.getTimeZone(CRM_IST)).get(Calendar.DAY_OF_WEEK)
        return d != Calendar.SATURDAY && d != Calendar.SUNDAY
    }

    /** New website sign-ups since the last check: one alert per client, with a ready welcome email. */
    private fun newSignups(c: Context, web: List<CrmPerson>?): Int {
        if (web == null) return 0
        val fresh = CrmStore.markSeen(c, web.map { it.key })
        val byKey = web.associateBy { it.key }
        WelcomeMail.sync(c, web, fresh.toSet())
        fresh.mapNotNull { byKey[it] }.take(10).forEachIndexed { i, p ->
            val nm = p.name
            val text = "🎉 $nm just joined MFS" + (if (p.mobile.isNotBlank()) " · ${p.mobile}" else "") + (if (p.email.isNotBlank()) "\n${p.email}" else "") +
                "\nTap to send the welcome / congratulations email."
            val auto = p.email.isNotBlank() && WelcomeMail.sent(c, p.key)
            val open = if (p.email.isNotBlank() && !auto) Welcome.intent(nm, p.email) else Intent(c, CrmActivity::class.java)
            if (p.email.isNotBlank()) CrmStore.markWelcomed(c, p.key)
            notify(c, 700 + (p.key.hashCode() and 0xFFF), "🆕 New client onboarded: $nm",
                if (auto) text.replace("Tap to send the welcome / congratulations email.", "✉️ Welcome email sent automatically (English, Telugu, Hindi).") else text, open)
        }
        return fresh.size
    }

    private fun morning(c: Context) {
        val web = try { CrmData.fetchWebsite(c) } catch (_: Exception) { null }
        val fresh = newSignups(c, web)
        val all = CrmData.merge(web ?: CrmData.cachedWebsite(c), CrmData.readContacts(c))
        val today = CrmDate.today()
        val due = all.count { val n = CrmStore.next(c, it.key); n.isNotBlank() && n <= today }
        val notTrading = all.count { it.notTrading && CrmStore.status(c, it) in setOf(CrmStatus.NEW, CrmStatus.NOT_CONTACTED) }
        val lines = mutableListOf<String>()
        if (due > 0) lines += "⏰ $due follow-up(s) due today: " + all.filter { val n = CrmStore.next(c, it.key); n.isNotBlank() && n <= today }.take(5).joinToString(", ") { CrmData.firstName(it.name) }
        if (fresh > 0) lines += "🆕 $fresh new website sign-up(s)"
        if (notTrading > 0) lines += "🌐 $notTrading sign-ups not trading yet – not contacted"
        if (lines.isEmpty()) return
        notify(c, RC_MORNING, "MFS CRM – today's work", lines.joinToString("\n"), Intent(c, CrmActivity::class.java).putExtra("filter", "⏰ Today"))
    }

    /** Through the day: remind about follow-ups still pending today, with the first few names. */
    private fun nudge(c: Context, rc: Int) {
        try { newSignups(c, CrmData.fetchWebsite(c)) } catch (_: Exception) {}
        val all = CrmData.merge(CrmData.cachedWebsite(c), CrmData.readContacts(c))
        val today = CrmDate.today()
        val pending = all.filter { val n = CrmStore.next(c, it.key); n.isNotBlank() && n <= today }
        if (pending.isEmpty()) return
        val names = pending.take(5).joinToString(", ") { CrmData.firstName(it.name) } + if (pending.size > 5) " +${pending.size - 5} more" else ""
        notify(c, rc, "📞 ${pending.size} call(s) still pending today", "$names\nTap to start your call list and update notes.",
            Intent(c, CrmActivity::class.java).putExtra("filter", "⏰ Today"))
    }

    private fun afterMarket(c: Context) {
        if (!weekday()) return
        val r = try { results("PAPER TRADING") } catch (_: Exception) { return }
        if (r.isEmpty()) return
        val best = r.first()
        notify(c, RC_RESULTS, "📊 Today's strategy results (internal)",
            "${r.size} strategies traded today · tap to review (internal only, do not post publicly).",
            Intent(c, CrmResultsActivity::class.java))
    }

    private fun notify(c: Context, id: Int, title: String, text: String, open: Intent) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH_CRM, "CRM reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(c, id, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CH_CRM).setSmallIcon(R.drawable.ic_people).setContentTitle(title).setContentText(text.lines().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true).build()
        try { nm.notify(id, n) } catch (_: SecurityException) {}
    }
}

class CrmAlarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!BuildConfig.IS_ADMIN) return
        CrmEngine.startJob(context, intent.getIntExtra("rc", 601))
        CrmEngine.schedule(context)
    }
}

class CrmJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val rc = params.extras.getInt("rc", 601)
        thread { try { CrmEngine.run(applicationContext, rc) } finally { jobFinished(params, false) } }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}


/** Welcome / congratulations email for a newly onboarded client. Opens the owner's mail app; he presses Send. */
object Welcome {
    fun intent(name: String, email: String): Intent {
        val first = name.trim().split(" ").firstOrNull().orEmpty().ifBlank { "there" }
        val subject = "Welcome to PEACEFUL TRADING BY MFS, $first! 🎉"
        val body = """Dear $first,

Congratulations and a warm welcome to PEACEFUL TRADING BY MFS (mallepufinancialsolutions.com)! Thank you for registering with us.

Your next steps:
1. Log in at mallepufinancialsolutions.com (or our app).
2. Connect your broker in "Broker & Exchanges" and generate today's token.
3. Load your wallet and review each strategy's rules and performance before you subscribe.

Need help? Call or WhatsApp us on 9505 789 689, or reply to this email.

We wish you a peaceful, disciplined trading journey.

Warm regards,
Kashi Mallepu
Founder, PEACEFUL TRADING BY MFS
(mallepufinancialsolutions.com)
📞 9505 789 689 · peacefultradingbymfs@gmail.com

Important: Trading in securities and derivatives involves market risk, including loss of capital. Past performance does not guarantee future returns. This email is for information only and is not investment advice; please speak with a certified professional financial adviser before any investment decision.
Beware of fraud: MFS never asks for your passwords, OTPs or money in a personal account. Contact us only on 9505 789 689 or peacefultradingbymfs@gmail.com."""
        return Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(email) + "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body)))
    }

    fun open(c: Context, name: String, email: String) {
        try { c.startActivity(intent(name, email).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: Exception) { android.widget.Toast.makeText(c, "No email app found", android.widget.Toast.LENGTH_LONG).show() }
    }
}


/**
 * Automatic emails through the MFS email system (Google Apps Script in the owner's account):
 * new website sign-ups get the welcome email at once (English, Telugu, Hindi), and every algo client
 * gets the monthly risk and responsibilities reminder. The first sync only lists existing users (no email).
 */
object WelcomeMail {
    private const val URL = "https://script.google.com/macros/s/AKfycbwzlAgba4t6gS1NBU0bGa9jmz-Xcb-LxKYLTrqXN7V7TxE64gWxgDmFK5X5f31nYflP/exec"
    private fun prefs(c: Context) = c.getSharedPreferences("mfs_welcome_auto", Context.MODE_PRIVATE)
    fun sent(c: Context, key: String) = prefs(c).getBoolean("s_$key", false)
    /** the key is typed once in the admin app (never built into the app file, which could be shared) */
    private fun key(c: Context) = prefs(c).getString("k", "").orEmpty()
    fun hasKey(c: Context) = key(c).length >= 20
    fun setKey(c: Context, k: String) { prefs(c).edit().putString("k", k.trim().filter { it.isLetterOrDigit() || it == '-' || it == '_' }).apply() }

    fun sync(c: Context, web: List<CrmPerson>, fresh: Set<String>) {
        if (!BuildConfig.IS_ADMIN || !hasKey(c)) return
        val first = !prefs(c).getBoolean("listed", false)
        val send = if (first) web else web.filter { it.key in fresh }
        if (send.isEmpty()) return
        val list = org.json.JSONArray()
        send.forEach { p -> list.put(org.json.JSONObject().put("id", p.key).put("name", p.name).put("email", p.email).put("mobile", p.mobile).put("joined", p.joined)) }
        val body = org.json.JSONObject().put("a", "algo").put("k", key(c)).put("quiet", first).put("list", list).toString()
        try {
            val con = (java.net.URL(URL).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 20000; readTimeout = 60000
                setRequestProperty("Content-Type", "text/plain;charset=utf-8")
            }
            con.outputStream.use { it.write(body.toByteArray()) }
            val txt = con.inputStream.bufferedReader().use { it.readText() }
            if (txt.contains("\"ok\":true") || txt.contains("added")) {
                val e = prefs(c).edit().putBoolean("listed", true)
                if (!first) send.filter { it.email.isNotBlank() }.forEach { e.putBoolean("s_${it.key}", true) }
                e.apply()
            }
        } catch (_: Exception) { /* tried again on the next check */ }
    }
}
