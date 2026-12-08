package com.mallepu.peacefultrading

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Admin only: the Live Monitor (main screen of the admin app).
 * Deployments that need attention (error / exit pending / blocked) come first with the reason and a fix,
 * then strategies with open positions, then closed ones.
 * Actions (Exit, Pause, Resume, Clear Errors & Retry) are done with Tradetron's own buttons:
 * "Manage" opens that deployment in the admin portal. The app never places or cancels orders by itself.
 */
class AdminTodayActivity : AppCompatActivity() {

    data class Leg(val raw: String, val instrument: String, val netQty: Double, val entry: Double, val ltp: Double, val pnl: Double, val lastTime: String)
    data class Row(
        val strategyId: Long, val user: String, val email: String, val strategy: String, val status: String,
        val execution: String, val pnl: Double, val legs: List<Leg>, val profileUrl: String, val phone: String = ""
    ) {
        val open get() = legs.any { abs(it.netQty) > 0.0001 }
    }
    data class Result(
        val ok: Boolean, val rows: List<Row> = emptyList(), val loggedOut: Boolean = false, val error: String = "",
        val attention: List<Issue> = emptyList(), val phones: Map<Long, String> = emptyMap()
    )

    private val base = MainActivity.ADMIN_BASE
    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var list: LinearLayout
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var summary: TextView
    private var execution = "LIVE AUTO"
    private var loading = false

    private val poll = object : Runnable {
        override fun run() {
            load()
            ui.postDelayed(this, if (Market.isOpen()) 20_000L else 3 * 60_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(color(R.color.surface)) }

        val bar = MaterialToolbar(this).apply {
            title = getString(R.string.today_title)
            setTitleTextColor(color(R.color.white))
            setBackgroundColor(color(R.color.brand_deep))
            setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            navigationIcon?.setTint(color(R.color.white))
            setNavigationOnClickListener { finish() }
        }
        root.addView(bar, LinearLayout.LayoutParams(-1, dp(56)))

        val toggle = MaterialButtonToggleGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            setPadding(dp(12), dp(10), dp(12), dp(4))
        }
        val modes = listOf("LIVE AUTO" to "Live", "PAPER TRADING" to "Paper", "" to "All")
        modes.forEachIndexed { i, (_, label) ->
            val b = com.google.android.material.button.MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
            b.id = View.generateViewId(); b.text = label; b.tag = i
            toggle.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
            if (i == 0) toggle.check(b.id)
        }
        toggle.addOnButtonCheckedListener { g, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            execution = modes[(g.findViewById<View>(id).tag as Int)].first
            list.removeAllViews(); summary.text = getString(R.string.please_wait); load()
        }
        root.addView(toggle, LinearLayout.LayoutParams(-1, -2))

        summary = TextView(this).apply {
            setPadding(dp(16), dp(6), dp(16), dp(6))
            setTextColor(color(R.color.ink)); textSize = 14f
            text = getString(R.string.please_wait)
        }
        root.addView(summary)

        swipe = SwipeRefreshLayout(this)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(24)) }
        scroll.addView(list)
        swipe.addView(scroll)
        swipe.setColorSchemeResources(R.color.brand)
        swipe.setOnRefreshListener { load() }
        root.addView(swipe, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (!(application as MfsApp).unlocked) {
            startActivity(Intent(this, LockActivity::class.java).putExtra("relock", true)); return
        }
        ui.removeCallbacks(poll); ui.post(poll)
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(poll)
    }

    private fun load() {
        if (loading) return
        loading = true
        val ex = execution
        io.execute {
            val r = fetch(ex)
            ui.post {
                loading = false
                swipe.isRefreshing = false
                if (ex == execution) render(r)
            }
        }
    }

    /* ---------------- Data ---------------- */

    private fun get(path: String): JSONObject? {
        val cookie = CookieManager.getInstance().getCookie(base) ?: throw LoggedOut()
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

    private class LoggedOut : Exception()

    private fun fetch(ex: String): Result {
        return try {
            val q = "execution=" + URLEncoder.encode(ex, "UTF-8") + "&status=&exchange=&template_id=&broker_id=&user_id="
            // Strategy details (client name, strategy name, status), all pages.
            val info = HashMap<Long, JSONObject>()
            var page = 1
            var last = 1
            do {
                val j = get("/all-deployed/strategies/all?$q&page=$page") ?: break
                val d = j.optJSONObject("data") ?: break
                val arr = d.optJSONArray("data") ?: JSONArray()
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { info[it.optLong("id")] = it }
                last = d.optJSONObject("pagination")?.optInt("last_page", 1) ?: 1
                page++
            } while (page <= last && page <= 40)

            // Today's positions for all clients (merged across pages, de-duplicated).
            val positions = LinkedHashMap<Long, JSONObject>()
            page = 1; last = 1
            do {
                val j = get("/all-deployed/summary/all?$q&page=$page") ?: break
                val d = j.optJSONObject("data") ?: break
                val cp = d.optJSONArray("combined_position") ?: JSONArray()
                for (i in 0 until cp.length()) cp.optJSONObject(i)?.let { positions[it.optLong("id")] = it }
                last = d.optJSONObject("summary_strategy")?.optInt("last_page", 1) ?: 1
                page++
            } while (page <= last && page <= 40)

            // Deployments that need attention (error / exit pending / blocked), even with no position today,
            // with the reason read from each one's notification log.
            val attention = info.values.filter { ErrorWatch.isProblem(it.optString("status")) }.map { s ->
                val sid = s.optLong("id")
                val u = s.optJSONObject("user"); val t = s.optJSONObject("template")
                val (why, at) = ErrorWatch.fetchReason(base, sid)
                Issue(
                    sid, u?.optString("name").orEmpty().ifBlank { "Client" }, u?.optString("email").orEmpty(),
                    Fmt.shortName(t?.optString("name").orEmpty().ifBlank { "Strategy #$sid" }), s.optString("status"),
                    s.optString("profile_url").ifBlank { "$base/all-deployed/list" }, why, at
                )
            }
            val phones = info.mapValues { (_, s) -> phoneOf(s.optJSONObject("user")) }.filterValues { it.isNotBlank() }
            Result(true, build(info, positions.values.toList()), attention = attention, phones = phones)
        } catch (e: LoggedOut) {
            Result(false, loggedOut = true)
        } catch (e: Exception) {
            Result(false, error = e.message ?: "Network error")
        }
    }

    private fun build(info: Map<Long, JSONObject>, positions: List<JSONObject>): List<Row> {
        val byStrategy = positions.groupBy { it.optLong("strategy_id") }
        val rows = ArrayList<Row>()
        for ((sid, ps) in byStrategy) {
            val s = info[sid]
            val legsMap = LinkedHashMap<String, MutableList<JSONObject>>()
            ps.forEach { legsMap.getOrPut(it.optString("Instrument")) { mutableListOf() }.add(it) }
            val legs = legsMap.map { (ins, list) ->
                val net = list.sumOf { p -> signedQty(p) }
                val entryRow = list.firstOrNull { it.optString("condition_type").equals("Entry", true) } ?: list.first()
                val latest = list.maxByOrNull { it.optString("entry_date") } ?: list.first()
                TickStore.add(ins, latest.optDouble("ltp", 0.0))
                Leg(
                    ins, pretty(ins), net, entryRow.optDouble("entry_price", entryRow.optDouble("price", 0.0)),
                    latest.optDouble("ltp", 0.0), list.sumOf { it.optDouble("pnl", 0.0) }, time(latest.optString("entry_date"))
                )
            }
            val user = s?.optJSONObject("user")
            val tpl = s?.optJSONObject("template")
            rows += Row(
                sid,
                user?.optString("name").orEmpty().ifBlank { "Client" },
                user?.optString("email").orEmpty(),
                Fmt.shortName(tpl?.optString("name").orEmpty().ifBlank { "Strategy #$sid" }),
                s?.optString("status").orEmpty(),
                (s?.optString("deployment_type") ?: ps.first().optString("deployment")).orEmpty(),
                legs.sumOf { it.pnl },
                legs,
                s?.optString("profile_url").orEmpty().ifBlank { "$base/all-deployed/list" }
            )
        }
        return rows.sortedWith(compareByDescending<Row> { it.open }.thenBy { it.pnl })
    }

    /** Quantity with sign: buys positive, sells negative (works whether the feed signs it or not). */
    private fun signedQty(p: JSONObject): Double {
        val q = abs(p.optDouble("quantity", 0.0))
        return if (p.optString("txn_type").equals("S", true)) -q else q
    }

    private fun pretty(ins: String) = ins.replace('_', ' ').removePrefix("OPTIDX ").removePrefix("OPTSTK ").removePrefix("FUTIDX ").trim()

    private fun time(iso: String): String = try {
        val inF = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val d: Date = inF.parse(iso.take(19))!!
        SimpleDateFormat("hh:mm a", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(d)
    } catch (_: Exception) { "" }

    /* ---------------- UI ---------------- */

    private fun render(r: Result) {
        list.removeAllViews()
        if (!r.ok) {
            summary.text = if (r.loggedOut) "Please log in to the admin portal on the Dashboard tab, then come back here."
            else "Could not load: ${r.error}. Pull down to retry."
            return
        }
        val open = r.rows.filter { it.open }
        val closed = r.rows.filter { !it.open }
        val total = r.rows.sumOf { it.pnl }
        val upd = SimpleDateFormat("hh:mm:ss a", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(Date())
        summary.text = "Today's P&L: ${Fmt.inr(total)}   ·   ${open.size} open · ${closed.size} closed\nUpdated $upd (auto-refresh)"
        summary.setTextColor(color(if (total >= 0) R.color.profit_dark else R.color.loss_dark))

        if (r.attention.isNotEmpty()) {
            list.addView(header("⚠️  NEEDS ATTENTION (${r.attention.size})"))
            r.attention.forEach { list.addView(attentionCard(it, r.phones[it.sid].orEmpty())) }
        } else if (execution != "PAPER TRADING") {
            list.addView(okBanner())
        }
        if (r.rows.isEmpty()) {
            list.addView(note("No trades today for this view."))
            return
        }
        list.addView(header("🟢  OPEN POSITIONS (${open.size})"))
        if (open.isEmpty()) list.addView(note("No open positions right now."))
        open.forEach { list.addView(card(it, r.phones[it.strategyId].orEmpty())) }
        list.addView(header("✅  CLOSED TODAY (${closed.size})"))
        if (closed.isEmpty()) list.addView(note("Nothing closed yet today."))
        closed.forEach { list.addView(card(it, r.phones[it.strategyId].orEmpty())) }
    }

    private fun header(t: String) = TextView(this).apply {
        text = t; textSize = 13f; setTypeface(typeface, Typeface.BOLD); letterSpacing = 0.05f
        setTextColor(color(R.color.brand)); setPadding(dp(4), dp(16), dp(4), dp(8))
    }

    private fun note(t: String) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(color(R.color.muted)); setPadding(dp(4), dp(2), dp(4), dp(8))
    }

    private fun card(r: Row, phone: String = ""): View {
        val card = MaterialCardView(this).apply {
            radius = dp(14).toFloat(); cardElevation = 0f; strokeWidth = dp(1)
            strokeColor = color(if (r.open) R.color.brand_light else R.color.line)
            setCardBackgroundColor(color(R.color.white))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            isClickable = true
            setOnClickListener { openPortal(r.profileUrl) }
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)) }
        card.addView(box)

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        names.addView(TextView(this).apply { text = r.user; textSize = 15.5f; setTypeface(typeface, Typeface.BOLD); setTextColor(color(R.color.ink)) })
        names.addView(TextView(this).apply {
            text = r.strategy + (if (r.execution.isNotBlank()) "  ·  " + (if (r.execution.startsWith("LIVE")) "LIVE" else "PAPER") else "")
            textSize = 12.5f; setTextColor(color(R.color.muted))
        })
        top.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(TextView(this).apply {
            text = Fmt.inr(r.pnl); textSize = 15f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(if (r.pnl >= 0) R.color.profit_dark else R.color.loss_dark))
        })
        box.addView(top)

        if (r.status.isNotBlank() || r.email.isNotBlank()) box.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
            if (r.status.isNotBlank()) addView(statusChip(r.status))
            if (r.email.isNotBlank()) addView(TextView(this@AdminTodayActivity).apply {
                text = r.email; textSize = 12f; setTextColor(color(R.color.muted)); setPadding(dp(8), 0, 0, 0)
            })
        })

        r.legs.sortedByDescending { abs(it.netQty) > 0.0001 }.forEach { l ->
            val isOpen = abs(l.netQty) > 0.0001
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
                setBackgroundColor(color(if (isOpen) R.color.profit_bg else R.color.surface))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
            }
            row.addView(TextView(this).apply {
                text = (if (isOpen) "● OPEN  " else "○ closed  ") + l.instrument
                textSize = 13f; setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(if (isOpen) R.color.ink else R.color.muted))
            })
            val qty = if (isOpen) (if (l.netQty > 0) "BUY " else "SELL ") + fmtQty(abs(l.netQty)) else "Qty 0"
            row.addView(TextView(this).apply {
                text = "$qty   ·   Entry ${num(l.entry)}   ·   LTP ${num(l.ltp)}" + (if (l.lastTime.isNotBlank()) "   ·   ${l.lastTime}" else "")
                textSize = 12f; setTextColor(color(R.color.muted))
            })
            val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            bottom.addView(TextView(this).apply {
                text = "P&L ${Fmt.inr(l.pnl)}"; textSize = 12.5f
                setTextColor(color(if (l.pnl >= 0) R.color.profit_dark else R.color.loss_dark))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            bottom.addView(TextView(this).apply {
                text = "📈 Chart"; textSize = 13f; setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(R.color.brand)); setPadding(dp(10), dp(4), dp(4), dp(4))
                setOnClickListener { ChartActivity.open(this@AdminTodayActivity, l.raw, true, r.strategyId, "${r.user} · ${r.strategy}") }
            })
            row.addView(bottom)
            box.addView(row)
        }
        box.addView(actionRow(r.profileUrl, phone, r.user))
        return card
    }

    /* ---------------- Monitor: attention cards and actions ---------------- */

    /** Opens the deployment in the admin portal, where Tradetron's own Exit / Pause / Resume / Clear Errors & Retry buttons are. */
    private fun openPortal(url: String) {
        startActivity(Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_URL, url)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    private fun phoneOf(u: JSONObject?): String {
        if (u == null) return ""
        for (k in listOf("mobile", "phone", "mobile_no", "phone_no", "contact_no", "contact", "mobile_number", "phone_number")) {
            val v = u.optString(k).filter { it.isDigit() }
            if (v.length >= 10) return v.takeLast(10)
        }
        return ""
    }

    private fun pillButton(label: String, bg: String, fg: String, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 13f; setTypeface(typeface, Typeface.BOLD)
        setTextColor(android.graphics.Color.parseColor(fg)); gravity = Gravity.CENTER
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(18).toFloat(); setColor(android.graphics.Color.parseColor(bg))
        }
        isClickable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8); topMargin = dp(8) }
    }

    /** Manage (Exit · Pause · Resume · Retry in the portal) + WhatsApp client when a number is on file. */
    private fun actionRow(url: String, phone: String, client: String): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(pillButton("⚙ Manage · Exit / Pause / Retry", "#08263A", "#FFFFFF") { openPortal(url) })
        if (phone.isNotBlank()) row.addView(pillButton("💬 WhatsApp", "#E6F4EA", "#137333") {
            val msg = android.net.Uri.encode("Hi $client, this is MFS (Peaceful Trading). About your strategy today: ")
            try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/91$phone?text=$msg"))) } catch (_: Exception) { }
        })
        return android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    private fun attentionCard(i: Issue, phone: String): View {
        val card = MaterialCardView(this).apply {
            radius = dp(14).toFloat(); cardElevation = 0f; strokeWidth = dp(2)
            strokeColor = android.graphics.Color.parseColor("#D93025")
            setCardBackgroundColor(android.graphics.Color.parseColor("#FFF5F4"))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)) }
        card.addView(box)
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        names.addView(TextView(this).apply { text = i.client; textSize = 15.5f; setTypeface(typeface, Typeface.BOLD); setTextColor(color(R.color.ink)) })
        names.addView(TextView(this).apply { text = i.strategy; textSize = 12.5f; setTextColor(color(R.color.muted)) })
        top.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(statusChip(i.status))
        box.addView(top)
        fun line(label: String, value: String, bold: Boolean = false) = box.addView(TextView(this).apply {
            text = "$label  $value"; textSize = 13f; setTextColor(color(R.color.ink)); setPadding(0, dp(6), 0, 0)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        })
        if (i.at.isNotBlank()) line("🕒", i.at)
        line("❓ Why:", i.reason.ifBlank { ErrorWatch.meaning(i.status) }, true)
        line("🛠 Fix:", ErrorWatch.hint(i.reason))
        box.addView(actionRow(i.url, phone, i.client))
        return card
    }

    private fun okBanner() = TextView(this).apply {
        text = "✅  All live client deployments are OK — no error, exit pending or blocked."
        textSize = 13f; setTypeface(typeface, Typeface.BOLD)
        setTextColor(android.graphics.Color.parseColor("#137333"))
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(12).toFloat(); setColor(android.graphics.Color.parseColor("#E6F4EA"))
        }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(4) }
    }

    private fun num(v: Double) = String.format(Locale.US, "%.2f", v)
    private fun fmtQty(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.2f", v)
    private fun color(id: Int) = ContextCompat.getColor(this, id)
    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    /** Running / Active / Paused / Error … as a coloured pill, so problems stand out. */
    private fun statusChip(status: String): TextView {
        val k = status.lowercase().replace('_', '-').replace(' ', '-')
        val (label, bg, fg) = when {
            k.contains("error") || k.contains("blocked") -> Triple("⚠ $status", "#D93025", "#FFFFFF")
            k.contains("exit-pending") -> Triple("⚠ $status", "#FCE8E6", "#C5221F")
            k.contains("live-entered") || k.contains("tranching") -> Triple("● Running", "#E6F4EA", "#137333")
            k.contains("active") -> Triple("● Active", "#E8F0FE", "#174EA6")
            k.contains("pause") -> Triple("❚❚ Paused", "#FEF7E0", "#B06000")
            k.contains("exited") || k.contains("closed") -> Triple("✓ Closed", "#F1F3F4", "#5F6368")
            else -> Triple(status, "#F1F3F4", "#5F6368")
        }
        return TextView(this).apply {
            text = label; textSize = 12f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(android.graphics.Color.parseColor(fg))
            setPadding(dp(10), dp(3), dp(10), dp(3))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(12).toFloat(); setColor(android.graphics.Color.parseColor(bg))
            }
        }
    }
}
