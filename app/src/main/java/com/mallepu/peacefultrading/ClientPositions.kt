package com.mallepu.peacefultrading

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/* ======================= Error pop-up ======================= */

/**
 * Shows a pop-up when a strategy is in an error state, with the error text and
 * OK / Fix now / WhatsApp help. Once the client taps OK, the same errors are not
 * shown again today; a new or different error pops up again.
 */
object ErrorPopup {
    private var showing = false

    private fun day() = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(Date())
    private fun sig(errs: List<StratError>) = day() + "|" + errs.map { "${it.id}:${it.message}" }.sorted().joinToString("|")

    fun maybeShow(a: Activity, errs: List<StratError>, force: Boolean = false) {
        if (errs.isEmpty() || showing || a.isFinishing) return
        val p = a.getSharedPreferences("mfs_prefs", Context.MODE_PRIVATE)
        val s = sig(errs)
        if (!force && p.getString("err_ack", "") == s) return
        val list = errs.take(4).joinToString("\n\n") { "• ${Fmt.shortName(it.strategy)}\n   ${it.message}" } +
            (if (errs.size > 4) "\n\n" + a.getString(R.string.err_more, errs.size - 4) else "")
        showing = true
        MaterialAlertDialogBuilder(a)
            .setTitle(R.string.err_title)
            .setMessage(a.getString(R.string.err_intro) + "\n\n" + list + "\n\n" + a.getString(R.string.err_help))
            .setCancelable(false)
            .setPositiveButton(R.string.err_ok) { _, _ -> p.edit().putString("err_ack", s).apply() }
            .setNeutralButton(R.string.err_fix) { _, _ ->
                p.edit().putString("err_ack", s).apply()
                a.startActivity(Intent(a, MainActivity::class.java).putExtra(MainActivity.EXTRA_URL, "${PnlFetcher.BASE}/strategies")
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
            .setNegativeButton(R.string.err_whatsapp) { _, _ ->
                p.edit().putString("err_ack", s).apply()
                val msg = "Hello MFS, my strategy shows an error:\n" + errs.joinToString("\n") { "${it.strategy}: ${it.message}" }
                try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MainActivity.WHATSAPP + "?text=" + Uri.encode(msg)))) } catch (_: Exception) {}
            }
            .setOnDismissListener { showing = false }
            .show()
    }
}

/* ======================= Positions & Charts (client) ======================= */

/**
 * Client screen: live BANK NIFTY and NIFTY 50 charts on top, then any errors,
 * then today's positions with a premium chart button on every position.
 */
class ClientTodayActivity : SimpleScreen() {
    private data class Leg(val raw: String, val net: Double, val entry: Double, val ltp: Double, val pnl: Double)
    private data class Strat(val id: Long, val name: String, val capital: Double, val pnl: Double, val legs: List<Leg>) {
        val open get() = legs.any { abs(it.net) > 1e-9 }
    }

    private lateinit var status: TextView
    private lateinit var idxBox: LinearLayout
    private lateinit var list: LinearLayout
    private val idxCharts = HashMap<String, MiniChart>()
    private val idxHead = HashMap<String, TextView>()
    private var lastIdx = 0L
    private val poll = object : Runnable {
        override fun run() { refresh(); ui.postDelayed(this, if (Market.isOpen()) 15_000L else 120_000L) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build("📈 " + getString(R.string.pos_title))
        status = text(getString(R.string.pos_loading), 12.5f, colorId = R.color.muted); body.addView(status)

        body.addView(text(getString(R.string.pos_index_hdr), 15f, true, R.color.brand_deep, top = 10))
        body.addView(text(getString(R.string.pos_tap_index), 11.5f, colorId = R.color.muted))
        idxBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, 0) }
        body.addView(idxBox)
        listOf("BANKNIFTY" to "BANK NIFTY", "NIFTY" to "NIFTY 50").forEach { (code, name) ->
            val (c, b) = card()
            val h = text(name, 14f, true, R.color.brand_deep); b.addView(h); idxHead[code] = h
            val ch = MiniChart(this); ch.title = "$name · 5m"
            b.addView(ch, LinearLayout.LayoutParams(-1, dp(170)))
            c.setOnClickListener { ChartActivity.open(this, code, index = true) }
            ch.setOnLongClickListener { ChartActivity.open(this, code, index = true); true }
            b.addView(text("🔍 " + getString(R.string.pos_open_full), 12.5f, true, R.color.brand, top = 4).apply {
                setOnClickListener { ChartActivity.open(this@ClientTodayActivity, code, index = true) }
            })
            idxCharts[code] = ch
            idxBox.addView(c)
        }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(list)
    }

    override fun onResume() { super.onResume(); ui.removeCallbacks(poll); ui.post(poll) }
    override fun onPause() { super.onPause(); ui.removeCallbacks(poll) }

    private fun refresh() {
        io.execute {
            val now = System.currentTimeMillis()
            val idx = if (now - lastIdx > 50_000) {
                val m = HashMap<String, List<Candle>>()
                listOf("BANKNIFTY" to "^NSEBANK", "NIFTY" to "^NSEI").forEach { (k, sym) ->
                    try { m[k] = ChartData.candles(sym, "5m", "1d").ifEmpty { ChartData.candles(sym, "5m", "5d").takeLast(75) } } catch (_: Exception) {}
                }
                lastIdx = now; m
            } else null
            val s = PnlFetcher.fetch()
            ui.post { idx?.let { showIndex(it) }; show(s) }
        }
    }

    private fun showIndex(m: Map<String, List<Candle>>) {
        m.forEach { (k, cs) ->
            val ch = idxCharts[k] ?: return@forEach
            ch.candles = cs; ch.invalidate()
            if (cs.isNotEmpty()) {
                val first = cs.first().o; val last = cs.last().c; val chg = last - first
                val name = if (k == "NIFTY") "NIFTY 50" else "BANK NIFTY"
                idxHead[k]?.text = String.format(Locale.US, "%s   %.2f   %s%.2f (%s%.2f%%)", name, last, if (chg >= 0) "▲ +" else "▼ ", chg, if (chg >= 0) "+" else "", chg / first * 100)
                idxHead[k]?.setTextColor(color(if (chg >= 0) R.color.profit_dark else R.color.loss_dark))
            }
        }
    }

    private fun show(s: Snapshot) {
        list.removeAllViews()
        if (!s.ok) {
            status.text = if (s.loggedOut) getString(R.string.pos_login) else getString(R.string.try_again)
            if (s.loggedOut) list.addView(button(getString(R.string.nav_home)) {
                startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_URL, "${PnlFetcher.BASE}/dashboard")); finish()
            })
            return
        }
        val upd = SimpleDateFormat("hh:mm:ss a", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(Date())
        val pct = if (s.capital > 0) String.format(Locale.US, " (%s%.2f%%)", if (s.pnl >= 0) "+" else "", s.pnl / s.capital * 100) else ""
        status.text = getString(R.string.pos_pnl) + " " + Fmt.inr(s.pnl) + pct + "   ·   " + getString(R.string.pos_updated, upd)
        status.setTextColor(color(if (s.pnl >= 0) R.color.profit_dark else R.color.loss_dark))

        if (s.errors.isNotEmpty()) {
            list.addView(text(getString(R.string.pos_errors_hdr, s.errors.size), 15f, true, R.color.loss_dark, top = 12))
            s.errors.forEach { e ->
                val (c, b) = card(R.color.loss)
                c.setCardBackgroundColor(color(R.color.loss_bg))
                b.addView(text("⚠️ " + Fmt.shortName(e.strategy), 14f, true, R.color.loss_dark))
                b.addView(text(e.message, 13f, colorId = R.color.loss_dark, top = 2))
                b.addView(text(getString(R.string.err_help), 12f, colorId = R.color.muted, top = 6))
                b.addView(button(getString(R.string.err_fix)) {
                    startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_URL, "${PnlFetcher.BASE}/strategies")); finish()
                })
                list.addView(c)
            }
            ErrorPopup.maybeShow(this, s.errors)
        }

        val strats = strats(s.raw)
        val open = strats.filter { it.open }
        val closed = strats.filter { !it.open && it.legs.isNotEmpty() }
        if (open.isEmpty() && closed.isEmpty()) {
            list.addView(text(getString(R.string.pos_none), 13f, colorId = R.color.muted, top = 14))
            return
        }
        if (open.isNotEmpty()) {
            list.addView(text(getString(R.string.pos_open_hdr, open.size), 15f, true, R.color.brand_deep, top = 14))
            open.forEach { list.addView(stratCard(it)) }
        }
        if (closed.isNotEmpty()) {
            list.addView(text(getString(R.string.pos_closed_hdr, closed.size), 15f, true, R.color.brand_deep, top = 14))
            closed.forEach { list.addView(stratCard(it)) }
        }
    }

    private fun strats(d: JSONObject?): List<Strat> {
        if (d == null) return emptyList()
        val ss = d.optJSONArray("summary_strategy") ?: JSONArray()
        val info = HashMap<Long, JSONObject>()
        for (i in 0 until ss.length()) ss.optJSONObject(i)?.let { info[it.optLong("id")] = it }
        val cp = d.optJSONArray("combined_position") ?: JSONArray()
        val by = LinkedHashMap<Long, MutableList<JSONObject>>()
        for (i in 0 until cp.length()) cp.optJSONObject(i)?.let { by.getOrPut(it.optLong("strategy_id")) { mutableListOf() }.add(it) }
        return by.map { (sid, ps) ->
            val legs = ps.groupBy { it.optString("Instrument") }.map { (ins, l) ->
                val net = l.sumOf { p -> val q = abs(p.optDouble("quantity", 0.0)); if (p.optString("txn_type").equals("S", true)) -q else q }
                val entry = l.firstOrNull { it.optString("condition_type").equals("Entry", true) } ?: l.first()
                val latest = l.maxByOrNull { it.optString("entry_date") } ?: l.first()
                Leg(ins, net, entry.optDouble("entry_price", entry.optDouble("price", 0.0)), latest.optDouble("ltp", 0.0), l.sumOf { it.optDouble("pnl", 0.0).let { v -> if (v.isNaN()) 0.0 else v } })
            }
            val s = info[sid]
            Strat(sid, s?.optString("template_name").orEmpty().ifBlank { ps.first().optString("deployment", "Strategy") },
                s?.optDouble("capital", 0.0)?.takeIf { !it.isNaN() } ?: 0.0, legs.sumOf { it.pnl }, legs)
        }.sortedWith(compareByDescending<Strat> { it.open }.thenBy { it.name })
    }

    private fun stratCard(st: Strat): View {
        val (c, b) = card(if (st.open) R.color.brand else R.color.line)
        val up = st.pnl >= 0
        b.addView(text(Fmt.shortName(st.name), 14.5f, true, R.color.brand_deep))
        val pct = if (st.capital > 0) String.format(Locale.US, " (%s%.2f%%)", if (up) "+" else "", st.pnl / st.capital * 100) else ""
        b.addView(text((if (st.open) "🟢 " + getString(R.string.pos_open) else "✅ " + getString(R.string.pos_closed)) +
            "   ·   " + getString(R.string.pos_pnl) + " " + Fmt.inr(st.pnl) + pct +
            (if (st.capital > 0) "   ·   " + getString(R.string.pos_capital, Fmt.inr(st.capital)) else ""), 13f, true, if (up) R.color.profit_dark else R.color.loss_dark, top = 2))
        st.legs.forEach { l ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(2)) }
            row.addView(View(this).apply { setBackgroundColor(color(R.color.line)) }, LinearLayout.LayoutParams(-1, dp(1)))
            val pretty = l.raw.replace('_', ' ').removePrefix("OPTIDX ").removePrefix("OPTSTK ").removePrefix("FUTIDX ").trim()
            row.addView(text(pretty, 13.5f, true, top = 6))
            val q = if (abs(l.net) > 1e-9) (if (l.net > 0) "BUY " else "SELL ") + abs(l.net).toLong() else getString(R.string.pos_closed)
            row.addView(text(String.format(Locale.US, "%s %s   ·   %s ₹%.2f   ·   %s ₹%.2f   ·   %s %s",
                getString(R.string.pos_qty), q, getString(R.string.pos_entry), l.entry, getString(R.string.pos_ltp), l.ltp, getString(R.string.pos_pnl), Fmt.inr(l.pnl)),
                12.5f, colorId = if (l.pnl >= 0) R.color.profit_dark else R.color.loss_dark, top = 2))
            row.addView(button(getString(R.string.pos_premium_chart), outlined = true) { ChartActivity.open(this, l.raw, false, st.id, Fmt.shortName(st.name)) })
            b.addView(row)
        }
        return c
    }
}

/** Small helper so other screens can open the positions screen. */
fun Context.openPositions() = startActivity(Intent(this, ClientTodayActivity::class.java))

