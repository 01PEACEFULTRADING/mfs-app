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
 * Admin only: every client strategy that traded today.
 * Strategies with open positions are listed first, closed ones below.
 * Read-only: tapping a card opens that client's deployments page in the admin portal,
 * where the owner decides what to do.
 */
class AdminTodayActivity : AppCompatActivity() {

    data class Leg(val raw: String, val instrument: String, val netQty: Double, val entry: Double, val ltp: Double, val pnl: Double, val lastTime: String)
    data class Row(
        val strategyId: Long, val user: String, val email: String, val strategy: String, val status: String,
        val execution: String, val pnl: Double, val legs: List<Leg>, val profileUrl: String, val capital: Double = 0.0
    ) {
        val open get() = legs.any { abs(it.netQty) > 0.0001 }
        val isError get() = status.contains("Error", true)
    }
    /** One client with all of their strategies (NIFTY, BANK NIFTY, SENSEX…) in one card. */
    data class ClientGroup(val key: String, val user: String, val email: String, val rows: List<Row>) {
        val pnl get() = rows.sumOf { it.pnl }
        val capital get() = rows.sumOf { it.capital }
        val open get() = rows.any { it.open }
        val errors get() = rows.filter { it.isError }
    }
    data class Result(val ok: Boolean, val rows: List<Row> = emptyList(), val loggedOut: Boolean = false, val error: String = "",
                      val errorRows: List<Row> = emptyList())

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

            val rows = build(info, positions.values.toList())
            val withPos = rows.map { it.strategyId }.toSet()
            val errorOnly = info.values.filter { it.optString("status").contains("Error", true) && it.optLong("id") !in withPos }.map { s ->
                Row(s.optLong("id"), s.optJSONObject("user")?.optString("name").orEmpty().ifBlank { "Client" },
                    s.optJSONObject("user")?.optString("email").orEmpty(),
                    Fmt.shortName(s.optJSONObject("template")?.optString("name").orEmpty().ifBlank { "Strategy #${s.optLong("id")}" }),
                    s.optString("status"), s.optString("deployment_type"), 0.0, emptyList(),
                    s.optString("profile_url").ifBlank { "$base/all-deployed/list" }, capitalOf(s))
            }
            Result(true, rows, errorRows = errorOnly)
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
                s?.optString("profile_url").orEmpty().ifBlank { "$base/all-deployed/list" },
                capitalOf(s)
            )
        }
        return rows.sortedWith(compareByDescending<Row> { it.open }.thenBy { it.pnl })
    }

    /** Capital of one deployment: the portal's capital field, else the "CAPITAL50K" style tag in the strategy name. */
    private fun capitalOf(s: JSONObject?): Double {
        if (s == null) return 0.0
        val c = s.optDouble("capital", 0.0).let { if (it.isNaN()) 0.0 else it }
        if (c > 0) return c
        val name = s.optJSONObject("template")?.optString("name").orEmpty()
        val m = Regex("CAPITAL\\s*([0-9.]+)\\s*(K|L|LAKH|LAC|CR)?", RegexOption.IGNORE_CASE).find(name) ?: return 0.0
        val n = m.groupValues[1].toDoubleOrNull() ?: return 0.0
        return n * when (m.groupValues[2].uppercase()) { "K" -> 1_000.0; "L", "LAKH", "LAC" -> 1_00_000.0; "CR" -> 1_00_00_000.0; else -> 1.0 }
    }

    private fun pct(pnl: Double, capital: Double): String =
        if (capital <= 0) "" else String.format(Locale.US, "%s%.2f%%", if (pnl >= 0) "+" else "", pnl / capital * 100)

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
        val all = r.rows + r.errorRows
        val groups = all.groupBy { it.email.ifBlank { it.user }.lowercase() }
            .map { (k, rs) -> ClientGroup(k, rs.first().user, rs.first().email, rs.sortedWith(compareByDescending<Row> { it.isError }.thenByDescending { it.open })) }
        val errorGroups = groups.filter { it.errors.isNotEmpty() }
        val openGroups = groups.filter { it.errors.isEmpty() && it.open }
        val closedGroups = groups.filter { it.errors.isEmpty() && !it.open && it.rows.any { r2 -> r2.legs.isNotEmpty() } }
        val total = r.rows.sumOf { it.pnl }
        val cap = r.rows.sumOf { it.capital }
        val upd = SimpleDateFormat("hh:mm:ss a", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(Date())
        summary.text = "Today's P&L: ${Fmt.inr(total)}" + (if (cap > 0) "  (${pct(total, cap)} on capital ${Fmt.inr(cap)})" else "") +
            "\n${errorGroups.size} with errors · ${openGroups.size} open · ${closedGroups.size} closed clients · Updated $upd"
        summary.setTextColor(color(if (total >= 0) R.color.profit_dark else R.color.loss_dark))

        if (groups.isEmpty()) { list.addView(note("No trades today for this view.")); return }
        if (errorGroups.isNotEmpty()) {
            list.addView(header("⚠️  ERRORS – CHECK NOW (${errorGroups.size})"))
            errorGroups.sortedBy { it.user.lowercase() }.forEach { list.addView(clientCard(it)) }
        }
        list.addView(header("🟢  OPEN POSITIONS (${openGroups.size} clients)"))
        if (openGroups.isEmpty()) list.addView(note("No open positions right now."))
        openGroups.sortedBy { it.pnl }.forEach { list.addView(clientCard(it)) }
        list.addView(header("✅  CLOSED TODAY (${closedGroups.size} clients)"))
        if (closedGroups.isEmpty()) list.addView(note("Nothing closed yet today."))
        closedGroups.sortedBy { it.pnl }.forEach { list.addView(clientCard(it)) }
    }

    /** One card per client: name, total P&L, capital and %, then each strategy below it. */
    private fun clientCard(g: ClientGroup): View {
        val err = g.errors.isNotEmpty()
        val card = MaterialCardView(this).apply {
            radius = dp(14).toFloat(); cardElevation = 0f; strokeWidth = dp(if (err) 2 else 1)
            strokeColor = color(when { err -> R.color.loss; g.open -> R.color.brand_light; else -> R.color.line })
            setCardBackgroundColor(color(R.color.white))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)) }
        card.addView(box)
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        names.addView(TextView(this).apply { text = (if (err) "⚠️ " else "👤 ") + g.user; textSize = 16.5f; setTypeface(typeface, Typeface.BOLD); setTextColor(color(if (err) R.color.loss_dark else R.color.ink)) })
        names.addView(TextView(this).apply {
            text = listOf(g.email, "${g.rows.size} strateg" + (if (g.rows.size == 1) "y" else "ies")).filter { it.isNotBlank() }.joinToString("  ·  ")
            textSize = 12f; setTextColor(color(R.color.muted))
        })
        top.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        right.addView(TextView(this).apply {
            text = Fmt.inr(g.pnl); textSize = 16f; setTypeface(typeface, Typeface.BOLD); gravity = Gravity.END
            setTextColor(color(if (g.pnl >= 0) R.color.profit_dark else R.color.loss_dark))
        })
        if (g.capital > 0) right.addView(TextView(this).apply {
            text = "${pct(g.pnl, g.capital)} of ${Fmt.inr(g.capital)}"; textSize = 12f; gravity = Gravity.END
            setTextColor(color(if (g.pnl >= 0) R.color.profit_dark else R.color.loss_dark))
        })
        top.addView(right)
        box.addView(top)
        g.rows.forEach { box.addView(strategyBlock(it)) }
        return card
    }

    private fun strategyBlock(r: Row): View {
        val blk = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(10), dp(10), dp(8))
            setBackgroundColor(color(if (r.isError) R.color.loss_bg else R.color.surface))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            isClickable = true
            setOnClickListener {
                startActivity(Intent(this@AdminTodayActivity, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_URL, r.profileUrl)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = r.strategy + (if (r.execution.isNotBlank()) "  ·  " + (if (r.execution.startsWith("LIVE")) "LIVE" else "PAPER") else "")
            textSize = 13.5f; setTypeface(typeface, Typeface.BOLD); setTextColor(color(R.color.brand_deep))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(TextView(this).apply {
            text = Fmt.inr(r.pnl) + (if (r.capital > 0) "  " + pct(r.pnl, r.capital) else "")
            textSize = 13f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(if (r.pnl >= 0) R.color.profit_dark else R.color.loss_dark))
        })
        blk.addView(head)
        val meta = listOf(r.status.let { if (r.isError) "⚠️ $it" else it }, if (r.capital > 0) "Capital ${Fmt.inr(r.capital)}" else "").filter { it.isNotBlank() }
        if (meta.isNotEmpty()) blk.addView(TextView(this).apply {
            text = meta.joinToString("  ·  "); textSize = 12f
            setTextColor(color(if (r.isError) R.color.loss_dark else R.color.muted)); setPadding(0, dp(2), 0, dp(2))
        })
        if (r.legs.isEmpty() && r.isError) blk.addView(TextView(this).apply { text = "No trade today. Tap to open and fix in the portal ›"; textSize = 12f; setTextColor(color(R.color.loss_dark)) })
        r.legs.sortedByDescending { abs(it.netQty) > 0.0001 }.forEach { l ->
            val isOpen = abs(l.netQty) > 0.0001
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(6), dp(8), dp(6))
                setBackgroundColor(color(if (isOpen) R.color.profit_bg else R.color.white))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) }
            }
            row.addView(TextView(this).apply {
                text = (if (isOpen) "● OPEN  " else "○ closed  ") + l.instrument
                textSize = 12.5f; setTypeface(typeface, Typeface.BOLD); setTextColor(color(if (isOpen) R.color.ink else R.color.muted))
            })
            val qty = if (isOpen) (if (l.netQty > 0) "BUY " else "SELL ") + fmtQty(abs(l.netQty)) else "Qty 0"
            row.addView(TextView(this).apply {
                text = "$qty · Entry ${num(l.entry)} · LTP ${num(l.ltp)}" + (if (l.lastTime.isNotBlank()) " · ${l.lastTime}" else "")
                textSize = 11.5f; setTextColor(color(R.color.muted))
            })
            val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            bottom.addView(TextView(this).apply {
                text = "P&L ${Fmt.inr(l.pnl)}"; textSize = 12f
                setTextColor(color(if (l.pnl >= 0) R.color.profit_dark else R.color.loss_dark))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            bottom.addView(TextView(this).apply {
                text = "📈 Chart"; textSize = 12.5f; setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(R.color.brand)); setPadding(dp(10), dp(4), dp(4), dp(4))
                setOnClickListener { ChartActivity.open(this@AdminTodayActivity, l.raw, true, r.strategyId, "${r.user} · ${r.strategy}") }
            })
            row.addView(bottom)
            blk.addView(row)
        }
        return blk
    }

    private fun header(t: String) = TextView(this).apply {
        text = t; textSize = 13f; setTypeface(typeface, Typeface.BOLD); letterSpacing = 0.05f
        setTextColor(color(R.color.brand)); setPadding(dp(4), dp(16), dp(4), dp(8))
    }

    private fun note(t: String) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(color(R.color.muted)); setPadding(dp(4), dp(2), dp(4), dp(8))
    }

    private fun num(v: Double) = String.format(Locale.US, "%.2f", v)
    private fun fmtQty(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.2f", v)
    private fun color(id: Int) = ContextCompat.getColor(this, id)
    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}
