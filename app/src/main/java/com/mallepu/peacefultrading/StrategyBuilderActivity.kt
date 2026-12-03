package com.mallepu.peacefultrading

import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * "Create with chart indicators": the client picks an instrument, timeframe, a main signal
 * (indicator or price-action pattern), optional confirmations and the trade setup, sees the
 * signals drawn on the chart, then sends the request. MFS builds the strategy in the client's
 * name and the client deploys it with their connected broker as usual.
 */
class StrategyBuilderActivity : SimpleScreen() {

    data class Pick(val id: String, val params: MutableMap<String, Double> = mutableMapOf())

    private val instruments = listOf(
        "NIFTY 50" to "OPTIDX_NIFTY", "BANK NIFTY" to "OPTIDX_BANKNIFTY", "SENSEX" to "OPTIDX_SENSEX",
        "FIN NIFTY" to "OPTIDX_FINNIFTY", "MIDCAP NIFTY" to "OPTIDX_MIDCPNIFTY",
        "GOLD (MCX)" to "FUTCOM_GOLD", "SILVER (MCX)" to "FUTCOM_SILVER", "CRUDE OIL (MCX)" to "FUTCOM_CRUDEOIL", "NATURAL GAS (MCX)" to "FUTCOM_NATURALGAS"
    )
    private val tfs = listOf(1 to "1 min", 3 to "3 min", 5 to "5 min", 15 to "15 min", 30 to "30 min", 60 to "1 hour", 1440 to "1 day")

    private var inst = 0
    private var tf = 5
    private var main = Pick("ema_x")
    private val confirms = mutableListOf<Pick>()
    private var onBuy = "Buy CE"
    private var onSell = "Buy PE"
    private var strike = "ATM"
    private var expiry = "Weekly"
    private var lots = 1
    private var slPct = 30.0
    private var tgtPct = 60.0
    private var trail = "Yes"
    private var start = "09:20"
    private var stop = "15:00"
    private var squareOff = "15:15"
    private var maxTrades = 3
    private var clientName = ""
    private var phone = ""

    private var candles: List<Candle> = emptyList()
    private lateinit var chart: MiniChart
    private lateinit var osc: MiniChart
    private lateinit var stats: TextView
    private lateinit var form: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build("📈 Create with chart indicators")
        clientName = getSharedPreferences("mfs_prefs", MODE_PRIVATE).getString("builder_name", "") ?: ""
        phone = getSharedPreferences("mfs_prefs", MODE_PRIVATE).getString("builder_phone", "") ?: ""
        body.addView(text("Choose what your strategy should look for on the chart. You'll see the signals on the chart before you send it. MFS then creates the strategy in your name, and you deploy it with your connected broker as usual.", 12.5f, colorId = R.color.muted))

        val (cc, cb) = card(R.color.brand_light)
        chart = MiniChart(this); cb.addView(chart, LinearLayout.LayoutParams(-1, dp(300)))
        osc = MiniChart(this); cb.addView(osc, LinearLayout.LayoutParams(-1, dp(130)))
        stats = text(getString(R.string.please_wait), 12.5f, true, top = 6); cb.addView(stats)
        body.addView(cc)

        form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(form)
        renderForm()
        loadCandles()
    }

    /* ---------------- form ---------------- */

    private fun row(label: String, value: String, click: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(10), 0, dp(10))
        isClickable = true
        setOnClickListener { click() }
        addView(TextView(context).apply { text = label; textSize = 13.5f; setTextColor(color(R.color.muted)) }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(TextView(context).apply { text = "$value  ›"; textSize = 14f; setTextColor(color(R.color.brand_deep)); setTypeface(typeface, android.graphics.Typeface.BOLD) })
    }

    private fun section(title: String): LinearLayout {
        val (c, b) = card()
        b.addView(text(title, 14.5f, true))
        form.addView(c)
        return b
    }

    private fun renderForm() {
        form.removeAllViews()
        section("1. Chart").apply {
            addView(row("Instrument", instruments[inst].first) { choose("Instrument", instruments.map { it.first }) { inst = it; loadCandles(); renderForm() } })
            addView(row("Candle timeframe", tfs.first { it.first == tf }.second) { choose("Timeframe", tfs.map { it.second }) { tf = tfs[it].first; loadCandles(); renderForm() } })
        }
        section("2. Main signal (when to enter)").apply {
            addView(row("Signal", Indicators.byId(main.id).name) { chooseIndicator { main = Pick(it); renderForm(); redraw() } })
            addView(text(Indicators.byId(main.id).help, 12f, colorId = R.color.muted, top = 2))
            paramRows(this, main)
        }
        section("3. Confirm with (optional, max 2)").apply {
            if (confirms.isEmpty()) addView(text("No confirmation. The main signal alone decides the entry.", 12f, colorId = R.color.muted, top = 4))
            confirms.forEachIndexed { i, p ->
                addView(row("Confirmation ${i + 1}", Indicators.byId(p.id).name) {
                    MaterialAlertDialogBuilder(this@StrategyBuilderActivity).setTitle(Indicators.byId(p.id).name)
                        .setItems(arrayOf("Change", "Remove")) { _, w -> if (w == 0) chooseIndicator { confirms[i] = Pick(it); renderForm(); redraw() } else { confirms.removeAt(i); renderForm(); redraw() } }.show()
                })
                paramRows(this, p)
            }
            if (confirms.size < 2) addView(button("+ Add confirmation", outlined = true) { chooseIndicator { confirms += Pick(it); renderForm(); redraw() } })
        }
        val fut = instruments[inst].second.startsWith("FUT")
        section("4. Trade setup").apply {
            val buyOpts = if (fut) listOf("Buy Futures") else listOf("Buy CE", "Sell PE")
            val sellOpts = if (fut) listOf("Sell Futures") else listOf("Buy PE", "Sell CE")
            if (onBuy !in buyOpts) onBuy = buyOpts[0]; if (onSell !in sellOpts) onSell = sellOpts[0]
            addView(row("On BUY signal", onBuy) { choose("On BUY signal", buyOpts) { onBuy = buyOpts[it]; renderForm() } })
            addView(row("On SELL signal", onSell) { choose("On SELL signal", sellOpts + "No trade") { onSell = (sellOpts + "No trade")[it]; renderForm() } })
            if (!fut) {
                addView(row("Strike", strike) { val o = listOf("ITM 1", "ATM", "OTM 1", "OTM 2"); choose("Strike", o) { strike = o[it]; renderForm() } })
                addView(row("Expiry", expiry) { val o = listOf("Weekly", "Next weekly", "Monthly"); choose("Expiry", o) { expiry = o[it]; renderForm() } })
            }
            addView(row("Lots (at 1x)", lots.toString()) { number("Lots", lots.toDouble(), 1.0, 50.0) { lots = it.toInt(); renderForm() } })
            addView(row("Stop-loss (% of entry price)", fmt(slPct)) { number("Stop-loss %", slPct, 1.0, 100.0) { slPct = it; renderForm() } })
            addView(row("Target (% of entry price)", fmt(tgtPct)) { number("Target %", tgtPct, 1.0, 500.0) { tgtPct = it; renderForm() } })
            addView(row("Trail stop-loss", trail) { val o = listOf("Yes", "No"); choose("Trail stop-loss", o) { trail = o[it]; renderForm() } })
            addView(row("Max trades per day", maxTrades.toString()) { number("Max trades per day", maxTrades.toDouble(), 1.0, 20.0) { maxTrades = it.toInt(); renderForm() } })
            addView(row("Start entries at", start) { time("Start", start) { start = it; renderForm() } })
            addView(row("No new entries after", stop) { time("Stop", stop) { stop = it; renderForm() } })
            addView(row("Square off all at", squareOff) { time("Square off", squareOff) { squareOff = it; renderForm() } })
        }
        section("5. Your details").apply {
            addView(row("Your name (strategy will carry it)", clientName.ifBlank { "Tap to enter" }) { textInput("Your name", clientName) { clientName = it.trim(); save(); renderForm() } })
            addView(row("Mobile / WhatsApp", phone.ifBlank { "Tap to enter" }) { textInput("Mobile / WhatsApp", phone, InputType.TYPE_CLASS_PHONE) { phone = it.trim(); save(); renderForm() } })
            addView(text("Strategy name: ${strategyName()}", 12.5f, true, R.color.brand, 6))
        }
        form.addView(button("Request my strategy") { submit() })
        form.addView(text("The chart is for checking the idea and uses public, slightly delayed prices. It is not a backtest and past signals do not promise future results. Trading options involves risk of loss.", 11.5f, colorId = R.color.muted, top = 8))
    }

    private fun paramRows(parent: LinearLayout, p: Pick) {
        Indicators.byId(p.id).params.forEach { prm ->
            val v = p.params[prm.key] ?: prm.def
            parent.addView(row("  • ${prm.label}", fmt(v)) { number(prm.label, v, prm.min, prm.max) { p.params[prm.key] = it; renderForm(); redraw() } })
        }
    }

    private fun strategyName(): String {
        val who = clientName.ifBlank { "YOUR NAME" }.uppercase(Locale.US)
        return "$who - MFS ${Indicators.byId(main.id).name.uppercase(Locale.US)} ${instruments[inst].first.substringBefore(" (")} ${tfs.first { it.first == tf }.second.uppercase(Locale.US)}"
    }

    private fun save() = getSharedPreferences("mfs_prefs", MODE_PRIVATE).edit().putString("builder_name", clientName).putString("builder_phone", phone).apply()

    /* ---------------- pickers ---------------- */

    private fun choose(title: String, items: List<String>, done: (Int) -> Unit) {
        MaterialAlertDialogBuilder(this).setTitle(title).setItems(items.toTypedArray()) { _, i -> done(i) }.show()
    }

    private fun chooseIndicator(done: (String) -> Unit) {
        val list = Indicators.ALL
        val labels = list.map { "${it.cat}  ·  ${it.name}" }.toTypedArray()
        MaterialAlertDialogBuilder(this).setTitle("Choose indicator / pattern").setItems(labels) { _, i -> done(list[i].id) }.show()
    }

    private fun number(title: String, cur: Double, min: Double, max: Double, done: (Double) -> Unit) {
        val e = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(fmt(cur)); setSelectAllOnFocus(true); setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        MaterialAlertDialogBuilder(this).setTitle("$title (${fmt(min)} – ${fmt(max)})").setView(e)
            .setPositiveButton("OK") { _, _ -> e.text.toString().toDoubleOrNull()?.let { done(it.coerceIn(min, max)) } }
            .setNegativeButton("Cancel", null).show()
    }

    private fun textInput(title: String, cur: String, type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS, done: (String) -> Unit) {
        val e = EditText(this).apply { inputType = type; setText(cur); setPadding(dp(20), dp(12), dp(20), dp(12)) }
        MaterialAlertDialogBuilder(this).setTitle(title).setView(e)
            .setPositiveButton("OK") { _, _ -> done(e.text.toString().take(60)) }.setNegativeButton("Cancel", null).show()
    }

    private fun time(title: String, cur: String, done: (String) -> Unit) {
        val (h, m) = cur.split(":").map { it.toInt() }
        android.app.TimePickerDialog(this, { _, hh, mm -> done(String.format(Locale.US, "%02d:%02d", hh, mm)) }, h, m, true).apply { setTitle(title) }.show()
    }

    private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

    /* ---------------- chart ---------------- */

    private fun loadCandles() {
        stats.text = getString(R.string.please_wait)
        val sym = ChartData.underlyingSymbol(instruments[inst].second + "_X").first
        val t = tf
        io.execute {
            val c = try { ChartData.candlesTf(sym, t) } catch (_: Exception) { emptyList() }
            ui.post { if (t == tf) { candles = c; redraw() } }
        }
    }

    private fun redraw() {
        if (candles.size < 30) {
            chart.candles = candles; chart.overlays = emptyList(); chart.marks = emptyList(); chart.invalidate()
            osc.overlays = emptyList(); osc.invalidate()
            stats.text = if (candles.isEmpty()) "Chart data not available right now. You can still send the request." else "Not enough candles for this timeframe yet."
            return
        }
        val c = candles.takeLast(400)
        val m = Indicators.eval(main.id, c, main.params)
        val fs = confirms.map { Indicators.eval(it.id, c, it.params) }
        val marks = ArrayList<Mark>(m.marks)
        var buys = 0; var sells = 0; var good = 0; var total = 0
        val look = 5
        for (i in c.indices) {
            val b = m.trig[i] == 1 && fs.all { it.state[i] == 1 }
            val s = m.trig[i] == -1 && fs.all { it.state[i] == -1 } && onSell != "No trade"
            if (b || s) {
                if (b) buys++ else sells++
                marks += Mark(c[i].t, if (b) c[i].l else c[i].h, b, if (b) "BUY" else "SELL")
                if (i + look < c.size) { total++; val mv = c[i + look].c - c[i].c; if ((b && mv > 0) || (s && mv < 0)) good++ }
            }
        }
        val all = listOf(m) + fs
        chart.title = "${instruments[inst].first.substringBefore(" (")} · ${tfs.first { it.first == tf }.second}"
        chart.candles = c
        chart.overlays = all.flatMap { r -> r.lines.filter { !it.osc } }
        chart.marks = marks
        chart.invalidate()
        val oscLines = all.flatMap { r -> r.lines.filter { it.osc } }
        osc.visibility = if (oscLines.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        osc.title = oscLines.joinToString(" · ") { it.name }
        osc.overlays = oscLines
        osc.refLines = all.flatMap { it.oscRefs }.map { it to fmt(it) }
        osc.invalidate()
        stats.text = "On this chart: $buys BUY and $sells SELL signals." +
            (if (total > 0) "  Price moved the signal's way $good of $total times after $look candles (rough idea only)." else "")
    }

    /* ---------------- request ---------------- */

    private fun pickText(p: Pick): String {
        val ind = Indicators.byId(p.id)
        val ps = ind.params.joinToString(", ") { "${it.label} ${fmt(p.params[it.key] ?: it.def)}" }
        return ind.name + if (ps.isNotBlank()) " ($ps)" else ""
    }

    private fun submit() {
        if (clientName.length < 2) { textInput("Your name", clientName) { clientName = it.trim(); save(); renderForm(); if (clientName.length >= 2) submit() }; return }
        val fut = instruments[inst].second.startsWith("FUT")
        val setup = buildString {
            append("On BUY signal: $onBuy; on SELL signal: $onSell")
            if (!fut) append("; strike $strike; expiry $expiry")
            append("; lots $lots; SL ${fmt(slPct)}%; target ${fmt(tgtPct)}%; trail SL $trail; max $maxTrades trades/day; entries $start–$stop; square off $squareOff")
        }
        val summary = "Instrument: ${instruments[inst].first}\nTimeframe: ${tfs.first { it.first == tf }.second}\nMain signal: ${pickText(main)}\n" +
            (if (confirms.isEmpty()) "" else "Confirm with: ${confirms.joinToString(" + ") { pickText(it) }}\n") + "Trade: $setup"
        MaterialAlertDialogBuilder(this).setTitle("Send this request?")
            .setMessage("${strategyName()}\n\n$summary")
            .setPositiveButton("Send") { _, _ ->
                val body = JSONObject().put("action", "stratRequest")
                    .put("name", clientName).put("phone", phone).put("email", Prefs.consentEmail(this))
                    .put("strategyName", strategyName()).put("instrument", instruments[inst].first)
                    .put("timeframe", tfs.first { it.first == tf }.second).put("main", pickText(main))
                    .put("confirms", JSONArray(confirms.map { pickText(it) })).put("setup", setup)
                stats.text = "Sending…"
                io.execute {
                    val r = ConsentApi.call(body)
                    ui.post {
                        MaterialAlertDialogBuilder(this).setTitle(if (r.optBoolean("ok")) "Request sent ✅" else "Could not send")
                            .setMessage(if (r.optBoolean("ok")) "MFS will create \"${strategyName()}\" for you and let you know on WhatsApp. Then open Strategies, deploy it and choose your broker." else "Please check your internet and try again, or WhatsApp us on 9505 789 689.")
                            .setPositiveButton("OK", null).show()
                        redraw()
                    }
                }
            }.setNegativeButton("Edit", null).show()
    }
}
