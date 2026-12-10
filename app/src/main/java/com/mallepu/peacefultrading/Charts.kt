package com.mallepu.peacefultrading

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.widget.LinearLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/* ======================= Price recorder (option premium history) ======================= */

/**
 * Remembers each position's last traded price through the day (the app's background
 * P&L check records it every 30 s while a position is open), so the chart can draw
 * the option's own price line, not only from the moment the chart is opened.
 */
object TickStore {
    private val mem = HashMap<String, MutableList<Pair<Long, Double>>>()
    @Volatile var dir: File? = null
    private fun day() = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(Date())

    fun key(instrument: String) = instrument.uppercase(Locale.US).replace(Regex("[^A-Z0-9]+"), "_").trim('_')

    @Synchronized
    fun add(instrument: String, ltp: Double, t: Long = System.currentTimeMillis()) {
        if (ltp <= 0 || ltp.isNaN()) return
        val k = key(instrument)
        val list = load(k)
        if (list.isNotEmpty() && t - list.last().first < 4_000) return
        list += t to ltp
        if (list.size > 3000) list.subList(0, list.size - 3000).clear()
        try { dir?.let { File(it, "ticks_${day()}_$k.txt").appendText("$t,$ltp\n") } } catch (_: Exception) { }
    }

    @Synchronized
    fun get(instrument: String): List<Pair<Long, Double>> = ArrayList(load(key(instrument)))

    private fun load(k: String): MutableList<Pair<Long, Double>> = mem.getOrPut("${day()}_$k") {
        val out = mutableListOf<Pair<Long, Double>>()
        try {
            dir?.let { d ->
                d.listFiles { f -> f.name.startsWith("ticks_") && !f.name.startsWith("ticks_${day()}") }?.forEach { it.delete() }
                File(d, "ticks_${day()}_$k.txt").takeIf { it.exists() }?.forEachLine { line ->
                    val p = line.split(','); if (p.size == 2) out += p[0].toLong() to p[1].toDouble()
                }
            }
        } catch (_: Exception) { }
        out
    }
}

/* ======================= Chart data ======================= */

data class Candle(val t: Long, val o: Double, val h: Double, val l: Double, val c: Double, val v: Double = 0.0)
data class Mark(val t: Long, val price: Double, val buy: Boolean, val label: String, val color: Int? = null)

object ChartData {
    private fun http(url: String, cookieBase: String? = null): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = cookieBase == null
            connectTimeout = 15_000; readTimeout = 20_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
            setRequestProperty("Accept", "application/json")
            if (cookieBase != null) {
                CookieManager.getInstance().getCookie(cookieBase)?.let { setRequestProperty("Cookie", it) }
                setRequestProperty("X-Requested-With", "XMLHttpRequest")
            }
        }
        val code = c.responseCode
        if (code in 300..399) { c.disconnect(); throw IllegalStateException("login") }
        val b = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        return b
    }

    /** "OPTIDX_NIFTY_29DEC2026_PE_26000" -> underlying index/stock symbol for the market-data feed. */
    fun underlyingSymbol(instrument: String): Pair<String, String> {
        val t = TickStore.key(instrument).split('_')
        val u = if (t.size > 1 && t[0].startsWith("OPT") || t.size > 1 && t[0].startsWith("FUT")) t[1] else t[0]
        return when (u) {
            "NIFTY" -> "^NSEI" to "NIFTY 50"
            "BANKNIFTY" -> "^NSEBANK" to "BANK NIFTY"
            "SENSEX" -> "^BSESN" to "SENSEX"
            "FINNIFTY" -> "NIFTY_FIN_SERVICE.NS" to "FIN NIFTY"
            "MIDCPNIFTY" -> "NIFTY_MID_SELECT.NS" to "MIDCAP NIFTY"
            "BANKEX" -> "BSE-BANK.BO" to "BANKEX"
            "GOLD", "GOLDM", "GOLDMINI", "GOLDPETAL", "GOLDGUINEA" -> "GC=F" to "GOLD (intl, USD)"
            "SILVER", "SILVERM", "SILVERMIC", "SILVERMINI" -> "SI=F" to "SILVER (intl, USD)"
            "CRUDEOIL", "CRUDEOILM" -> "CL=F" to "CRUDE OIL (intl, USD)"
            "NATURALGAS", "NATGASMINI", "NATURALGASM" -> "NG=F" to "NATURAL GAS (intl, USD)"
            "COPPER" -> "HG=F" to "COPPER (intl, USD)"
            "USDINR" -> "USDINR=X" to "USD/INR"
            "EURINR" -> "EURINR=X" to "EUR/INR"
            "GBPINR" -> "GBPINR=X" to "GBP/INR"
            "JPYINR" -> "JPYINR=X" to "JPY/INR"
            else -> "$u.NS" to u
        }
    }

    /** Today's 1-minute candles of the underlying (delayed public market data). */
    fun candles(symbol: String, interval: String = "1m", range: String = "1d"): List<Candle> {
        val j = JSONObject(http("https://query1.finance.yahoo.com/v8/finance/chart/" + URLEncoder.encode(symbol, "UTF-8") + "?interval=$interval&range=$range"))
        val r = j.optJSONObject("chart")?.optJSONArray("result")?.optJSONObject(0) ?: return emptyList()
        val ts = r.optJSONArray("timestamp") ?: return emptyList()
        val q = r.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0) ?: return emptyList()
        val o = q.optJSONArray("open"); val h = q.optJSONArray("high"); val l = q.optJSONArray("low"); val c = q.optJSONArray("close"); val vol = q.optJSONArray("volume")
        val out = ArrayList<Candle>()
        for (i in 0 until ts.length()) {
            val cc = c?.optDouble(i, Double.NaN) ?: Double.NaN
            if (cc.isNaN()) continue
            out += Candle(ts.getLong(i) * 1000, o!!.optDouble(i, cc), h!!.optDouble(i, cc), l!!.optDouble(i, cc), cc, vol?.optDouble(i, 0.0)?.takeIf { !it.isNaN() } ?: 0.0)
        }
        return out
    }

    fun group(c: List<Candle>, minutes: Int): List<Candle> {
        if (minutes <= 1) return c
        val step = minutes * 60_000L
        return c.groupBy { it.t / step }.map { (k, g) -> Candle(k * step, g.first().o, g.maxOf { it.h }, g.minOf { it.l }, g.last().c, g.sumOf { it.v }) }
    }

    /** Candles for the strategy builder preview: a few days of the chosen timeframe. */
    fun candlesTf(symbol: String, tfMin: Int): List<Candle> = when (tfMin) {
        1 -> candles(symbol, "1m", "2d")
        3 -> group(candles(symbol, "1m", "5d"), 3)
        5 -> candles(symbol, "5m", "5d")
        15 -> candles(symbol, "15m", "1mo")
        30 -> candles(symbol, "30m", "1mo")
        60 -> candles(symbol, "60m", "3mo")
        else -> candles(symbol, "1d", "1y")
    }

    /** Today's legs of this instrument: from the client's own dashboard, or (admin) from all clients. */
    fun legs(admin: Boolean, instrument: String, strategyId: Long): List<JSONObject> {
        val key = TickStore.key(instrument)
        val all = ArrayList<JSONObject>()
        if (!admin) {
            val d = JSONObject(http("${PnlFetcher.BASE}/end-points/deployed/summary", PnlFetcher.BASE)).optJSONObject("data")
            val cp = d?.optJSONArray("combined_position") ?: JSONArray()
            for (i in 0 until cp.length()) cp.optJSONObject(i)?.let { all += it }
        } else {
            var page = 1; var last = 1
            do {
                val d = JSONObject(http("${MainActivity.ADMIN_BASE}/all-deployed/summary/all?execution=&status=&exchange=&template_id=&broker_id=&user_id=&page=$page", MainActivity.ADMIN_BASE)).optJSONObject("data") ?: break
                val cp = d.optJSONArray("combined_position") ?: JSONArray()
                for (i in 0 until cp.length()) cp.optJSONObject(i)?.let { all += it }
                last = d.optJSONObject("summary_strategy")?.optInt("last_page", 1) ?: 1
                page++
            } while (page <= last && page <= 40)
        }
        return all.filter { TickStore.key(it.optString("Instrument")) == key && (strategyId <= 0 || it.optLong("strategy_id") == strategyId) }
            .sortedBy { it.optString("entry_date") }
    }

    fun time(iso: String): Long = try {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(iso.take(19))!!.time
    } catch (_: Exception) { 0L }
}

/* ======================= Chart view ======================= */

class MiniChart @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    var candles: List<Candle> = emptyList()
    var line: List<Pair<Long, Double>> = emptyList()
    var marks: List<Mark> = emptyList()
    var refLines: List<Pair<Double, String>> = emptyList()
    var overlays: List<Indicators.Line> = emptyList()
    var title = ""
    private var touchX = -1f
    private val d = resources.displayMetrics.density
    private val up = Color.parseColor("#1E8E3E"); private val dn = Color.parseColor("#D93025")
    private val grid = Paint().apply { color = Color.parseColor("#EEF3F6"); strokeWidth = d }
    private val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5F7383"); textSize = 10 * d }
    private val ttl = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0E3B53"); textSize = 12 * d; isFakeBoldText = true }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ln = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2B8FBF"); strokeWidth = 2 * d; style = Paint.Style.STROKE }
    private val ref = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.2f * d; style = Paint.Style.STROKE; pathEffect = DashPathEffect(floatArrayOf(8 * d, 6 * d), 0f) }
    private val cross = Paint().apply { color = Color.parseColor("#9AA9B4"); strokeWidth = d }
    private val tip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0E3B53") }
    private val tipTx = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 11 * d }
    private val hm = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> { touchX = e.x; parent?.requestDisallowInterceptTouchEvent(true); invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { touchX = -1f; invalidate() }
        }
        return true
    }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val left = 6 * d; val right = w - 58 * d; val top = 24 * d; val bottom = h - 18 * d
        cv.drawText(title, left, 15 * d, ttl)
        val times = candles.map { it.t } + line.map { it.first } + marks.map { it.t } + overlays.flatMap { o -> o.pts.map { it.first } }
        val prices = candles.flatMap { listOf(it.h, it.l) } + line.map { it.second } + marks.map { it.price } + refLines.map { it.first } +
            overlays.flatMap { o -> o.pts.map { it.second } }.filter { !it.isNaN() && !it.isInfinite() }
        if (times.isEmpty() || prices.isEmpty()) {
            cv.drawText("Chart appears after the first price updates…", left, h / 2, axis); return
        }
        var t0 = times.min(); var t1 = times.max(); if (t1 - t0 < 60_000) { t0 -= 300_000; t1 += 300_000 }
        var p0 = prices.min(); var p1 = prices.max(); val pad = max((p1 - p0) * 0.08, p1 * 0.0008); p0 -= pad; p1 += pad
        fun x(t: Long) = left + (right - left) * ((t - t0).toFloat() / (t1 - t0).toFloat())
        fun y(p: Double) = (bottom - (bottom - top) * ((p - p0) / (p1 - p0))).toFloat()

        for (i in 0..4) {
            val p = p0 + (p1 - p0) * i / 4; val yy = y(p)
            cv.drawLine(left, yy, right, yy, grid)
            cv.drawText(fmt(p), right + 4 * d, yy + 4 * d, axis)
        }
        for (i in 0..3) {
            val t = t0 + (t1 - t0) * i / 3
            val s = hm.format(Date(t)); val xx = x(t)
            cv.drawText(s, min(max(left, xx - axis.measureText(s) / 2), right - axis.measureText(s)), h - 4 * d, axis)
        }
        refLines.forEach { (p, label) ->
            ref.color = Color.parseColor("#E37400"); val yy = y(p)
            cv.drawLine(left, yy, right, yy, ref)
            cv.drawText(label, left + 2 * d, yy - 3 * d, axis)
        }
        if (candles.isNotEmpty()) {
            val cw = max(1.5f * d, (right - left) / max(candles.size, 1) * 0.7f)
            candles.forEach { k ->
                body.color = if (k.c >= k.o) up else dn
                val xx = x(k.t)
                cv.drawLine(xx, y(k.h), xx, y(k.l), body.apply { strokeWidth = max(1f, d * 0.8f) })
                val yt = y(max(k.o, k.c)); val yb = y(min(k.o, k.c))
                cv.drawRect(xx - cw / 2, yt, xx + cw / 2, max(yb, yt + d), body)
            }
        }
        overlays.forEach { o ->
            if (o.pts.size < 2) return@forEach
            val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = o.color; strokeWidth = 1.6f * d; style = Paint.Style.STROKE
                if (o.dashed) pathEffect = DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
            }
            val path = Path(); var started = false; var lastT = 0L
            o.pts.forEach { (t, p) ->
                // break the line across day gaps
                if (!started || t - lastT > 6 * 3600_000L) { path.moveTo(x(t), y(p)); started = true } else path.lineTo(x(t), y(p))
                lastT = t
            }
            cv.drawPath(path, pp)
        }
        if (line.size >= 2) {
            val path = Path(); line.forEachIndexed { i, (t, p) -> if (i == 0) path.moveTo(x(t), y(p)) else path.lineTo(x(t), y(p)) }
            cv.drawPath(path, ln)
        } else if (line.size == 1) cv.drawCircle(x(line[0].first), y(line[0].second), 3 * d, ln)
        marks.forEach { m ->
            body.color = m.color ?: (if (m.buy) up else dn)
            val xx = x(m.t); val yy = y(m.price); val s = 7 * d
            val tri = Path().apply {
                if (m.buy) { moveTo(xx, yy + 2 * d); lineTo(xx - s, yy + s * 1.6f); lineTo(xx + s, yy + s * 1.6f) }
                else { moveTo(xx, yy - 2 * d); lineTo(xx - s, yy - s * 1.6f); lineTo(xx + s, yy - s * 1.6f) }
                close()
            }
            cv.drawPath(tri, body)
            cv.drawText(m.label, xx + s + 2 * d, if (m.buy) yy + s * 1.6f else yy - s, axis)
        }
        if (touchX in left..right) {
            cv.drawLine(touchX, top, touchX, bottom, cross)
            val t = t0 + ((touchX - left) / (right - left) * (t1 - t0)).toLong()
            val txt = if (candles.isNotEmpty()) {
                val k = candles.minBy { abs(it.t - t) }
                "${hm.format(Date(k.t))}  O ${fmt(k.o)}  H ${fmt(k.h)}  L ${fmt(k.l)}  C ${fmt(k.c)}"
            } else if (line.isNotEmpty()) {
                val p = line.minBy { abs(it.first - t) }; "${hm.format(Date(p.first))}  ₹ ${fmt(p.second)}"
            } else ""
            if (txt.isNotEmpty()) {
                val tw = tipTx.measureText(txt) + 12 * d
                val tx = min(max(left, touchX - tw / 2), w - tw)
                cv.drawRoundRect(tx, top - 2 * d, tx + tw, top + 18 * d, 6 * d, 6 * d, tip)
                cv.drawText(txt, tx + 6 * d, top + 12 * d, tipTx)
            }
        }
    }

    private fun fmt(p: Double) = if (p >= 1000) String.format(Locale.US, "%.0f", p) else String.format(Locale.US, "%.2f", p)
}

/* ======================= Chart screen ======================= */

/**
 * Opened by tapping a position (client app: the instrument name in the positions list;
 * admin app: "📈 Chart" on Today's Trading). Shows the index/stock candles with the
 * buy/sell points, and the option's own price line with the entry price.
 */
class ChartActivity : SimpleScreen() {
    companion object {
        fun open(c: Context, instrument: String, admin: Boolean = BuildConfig.IS_ADMIN, strategyId: Long = 0, who: String = "", index: Boolean = false) {
            c.startActivity(Intent(c, ChartActivity::class.java)
                .putExtra("ins", instrument).putExtra("admin", admin).putExtra("sid", strategyId).putExtra("who", who).putExtra("index", index))
        }
    }

    private lateinit var ins: String
    private var admin = false
    private var sid = 0L
    private var tf = 1
    private var indexOnly = false
    private var candles: List<Candle> = emptyList()
    private var legs: List<JSONObject> = emptyList()
    private lateinit var head: android.widget.TextView
    private lateinit var info: android.widget.TextView
    private lateinit var under: MiniChart
    private lateinit var opt: MiniChart
    private var lastCandles = 0L
    private val poll = object : Runnable {
        override fun run() { refresh(); ui.postDelayed(this, if (Market.isOpen()) 10_000L else 120_000L) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ins = intent.getStringExtra("ins").orEmpty()
        admin = intent.getBooleanExtra("admin", false)
        sid = intent.getLongExtra("sid", 0)
        indexOnly = intent.getBooleanExtra("index", false)
        val pretty = if (indexOnly) ChartData.underlyingSymbol(ins).second else ins.replace('_', ' ').removePrefix("OPTIDX ").removePrefix("OPTSTK ").trim()
        build("📈 $pretty")
        intent.getStringExtra("who")?.takeIf { it.isNotBlank() }?.let { body.addView(text(it, 13f, true, R.color.muted)) }
        head = text("", 15f, true); body.addView(head)
        info = text(getString(R.string.please_wait), 12.5f, colorId = R.color.muted, top = 2); body.addView(info)

        val toggle = MaterialButtonToggleGroup(this).apply { isSingleSelection = true; isSelectionRequired = true; setPadding(0, dp(10), 0, dp(4)) }
        listOf(1, 3, 5, 15).forEach { m ->
            val b = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
            b.id = View.generateViewId(); b.text = "${m}m"; b.tag = m
            toggle.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
            if (m == 1) toggle.check(b.id)
        }
        toggle.addOnButtonCheckedListener { g, id, checked -> if (checked) { tf = g.findViewById<View>(id).tag as Int; draw() } }
        body.addView(toggle, LinearLayout.LayoutParams(-1, -2))

        val (c1, b1) = card()
        under = MiniChart(this); b1.addView(under, LinearLayout.LayoutParams(-1, dp(280)))
        body.addView(c1)
        val (c2, b2) = card()
        opt = MiniChart(this); b2.addView(opt, LinearLayout.LayoutParams(-1, dp(220)))
        if (!indexOnly) body.addView(c2)
        body.addView(text(getString(if (indexOnly) R.string.chart_index_note else R.string.chart_note), 11.5f, colorId = R.color.muted, top = 6))
    }

    override fun onResume() { super.onResume(); ui.removeCallbacks(poll); ui.post(poll) }
    override fun onPause() { super.onPause(); ui.removeCallbacks(poll) }

    private fun refresh() {
        io.execute {
            val (sym, _) = ChartData.underlyingSymbol(ins)
            val now = System.currentTimeMillis()
            val newCandles = if (now - lastCandles > 50_000 || candles.isEmpty()) try { ChartData.candles(sym).also { lastCandles = now } } catch (_: Exception) { null } else null
            val newLegs = if (indexOnly) emptyList() else try { ChartData.legs(admin, ins, sid) } catch (e: Exception) { null }
            ui.post {
                newCandles?.let { candles = it }
                newLegs?.let { l -> legs = l; l.lastOrNull()?.optDouble("ltp", 0.0)?.let { if (it > 0) TickStore.add(ins, it) } }
                if (indexOnly) info.text = getString(R.string.chart_index_info)
                else if (newLegs == null && legs.isEmpty()) info.text = if (admin) "Log in to the admin portal (Dashboard tab) to see order points." else getString(R.string.chart_login)
                draw()
            }
        }
    }

    private fun draw() {
        val (usym, uname) = ChartData.underlyingSymbol(ins)
        val net = legs.sumOf { val q = abs(it.optDouble("quantity", 0.0)); if (it.optString("txn_type").equals("S", true)) -q else q }
        val pnl = legs.sumOf { it.optDouble("pnl", 0.0) }
        val ltp = legs.lastOrNull()?.optDouble("ltp", 0.0) ?: 0.0
        val entry = legs.firstOrNull { it.optString("condition_type").equals("Entry", true) } ?: legs.firstOrNull()
        val entryPrice = entry?.optDouble("entry_price", entry.optDouble("price", 0.0)) ?: 0.0
        if (legs.isNotEmpty()) {
            head.text = (if (abs(net) > 1e-9) getString(R.string.pos_open) + (if (net > 0) " · BUY " else " · SELL ") + abs(net).toLong() else getString(R.string.pos_closed)) + "   ·   " + getString(R.string.pos_pnl) + " ${Fmt.inr(pnl)}"
            head.setTextColor(color(if (pnl >= 0) R.color.profit_dark else R.color.loss_dark))
            info.text = getString(R.string.pos_entry) + " ₹ ${"%.2f".format(entryPrice)}   ·   " + getString(R.string.pos_ltp) + " ₹ ${"%.2f".format(ltp)}   ·   " + getString(R.string.chart_orders, legs.size)
        }
        val marksU = legs.mapNotNull { l ->
            val t = ChartData.time(l.optString("entry_date")); val up = l.optDouble("underlying_price", 0.0)
            if (t > 0 && up > 0) Mark(t, up, !l.optString("txn_type").equals("S", true), if (l.optString("condition_type").equals("Exit", true)) "Exit" else "Entry") else null
        }
        under.title = getString(R.string.chart_candles, uname, tf.toString())
        if (indexOnly && candles.isNotEmpty()) {
            val f = candles.first().o; val l = candles.last().c; val ch = l - f
            head.text = String.format(java.util.Locale.US, "%.2f   %s%.2f (%s%.2f%%)", l, if (ch >= 0) "▲ +" else "▼ ", ch, if (ch >= 0) "+" else "", ch / f * 100)
            head.setTextColor(color(if (ch >= 0) R.color.profit_dark else R.color.loss_dark))
        }
        under.candles = ChartData.group(candles, tf)
        // Commodity charts are international (USD) prices: rupee order points would not line up, so they show only on the option/futures line.
        under.marks = if (usym.endsWith("=F")) emptyList() else marksU
        under.refLines = emptyList()
        under.invalidate()

        val ticks = TickStore.get(ins)
        val marksO = legs.mapNotNull { l ->
            val t = ChartData.time(l.optString("entry_date")); val p = l.optDouble("price", 0.0)
            if (t > 0 && p > 0) Mark(t, p, !l.optString("txn_type").equals("S", true), "₹" + "%.1f".format(p)) else null
        }
        opt.title = getString(R.string.chart_option_title)
        opt.line = ticks
        opt.marks = marksO
        opt.refLines = if (entryPrice > 0) listOf(entryPrice to "Entry ₹ ${"%.2f".format(entryPrice)}") else emptyList()
        opt.invalidate()
    }
}
