package com.mallepu.peacefultrading

import android.content.Intent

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

    data class Pick(val id: String, val params: MutableMap<String, Double> = mutableMapOf(), var tf: Int = 0)

    private val instruments = mutableListOf(
        "NIFTY 50" to "OPTIDX_NIFTY", "BANK NIFTY" to "OPTIDX_BANKNIFTY", "SENSEX" to "OPTIDX_SENSEX",
        "FIN NIFTY" to "OPTIDX_FINNIFTY", "MIDCAP NIFTY" to "OPTIDX_MIDCPNIFTY",
        "GOLD (MCX)" to "FUTCOM_GOLD", "SILVER (MCX)" to "FUTCOM_SILVER", "CRUDE OIL (MCX)" to "FUTCOM_CRUDEOIL", "NATURAL GAS (MCX)" to "FUTCOM_NATURALGAS",
        "COPPER (MCX)" to "FUTCOM_COPPER", "USD/INR" to "FUTCUR_USDINR", "EUR/INR" to "FUTCUR_EURINR", "GBP/INR" to "FUTCUR_GBPINR", "JPY/INR" to "FUTCUR_JPYINR"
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
    private var email = ""
    private var capital = 0.0
    private var orderValue = 0.0
    private var strikeVal = 0.0
    private var tslMove = 10.0
    private var tslBy = 5.0
    private var reentries = 2
    private var tslAll = "Yes"
    private var notes = ""
    private var python = false
    private var codeFee = 0
    private var market = false
    private var agreed = false
    private var createFee = 975
    private var marketFee = 975
    private var trialDays = 1
    private var feeTerms = "All fees are non-refundable once paid."
    private val tfCandles = HashMap<String, List<Candle>>()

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
        email = getSharedPreferences("mfs_prefs", MODE_PRIVATE).getString("builder_email", "") ?: ""
        if (email.isBlank()) email = Prefs.consentEmail(this)
        if (!BuildConfig.IS_ADMIN) io.execute {
            val me = MyProfile.fetch()
            if (me != null) ui.post {
                if (clientName.isBlank()) clientName = me.name
                if (phone.isBlank()) phone = me.mobile
                if (email.isBlank()) email = me.email
                save(); renderForm()
            }
        }
        body.addView(button("📁 My Strategies — only you can see them", outlined = true) { openMyStrategies() })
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
        io.execute {
            val r = ConsentApi.call(JSONObject().put("action", "builderConfig"))
            if (r.optBoolean("ok")) ui.post {
                createFee = r.optInt("createFee", createFee); marketFee = r.optInt("marketFee", marketFee)
                trialDays = r.optInt("trialDays", trialDays); codeFee = r.optInt("codeFee", 0); feeTerms = r.optString("terms", feeTerms).ifBlank { feeTerms }
                renderForm()
            }
        }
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
            addView(row("Instrument", instruments[inst].first) {
                choose("Instrument", instruments.map { it.first } + "🔎 Any NSE stock…") { k ->
                    if (k == instruments.size) {
                        textInput("NSE stock symbol (e.g. RELIANCE, TCS, SBIN)", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) { v ->
                            val sym = v.uppercase(Locale.US).replace(Regex("[^A-Z0-9&-]"), "").take(20)
                            if (sym.isNotEmpty()) {
                                var ix = instruments.indexOfFirst { it.second == "OPTSTK_$sym" }
                                if (ix < 0) { instruments += sym to "OPTSTK_$sym"; ix = instruments.size - 1 }
                                inst = ix; loadCandles(); renderForm()
                            }
                        }
                    } else { inst = k; loadCandles(); renderForm() }
                }
            })
            addView(row("Candle timeframe", tfs.first { it.first == tf }.second) { choose("Timeframe", tfs.map { it.second }) { tf = tfs[it].first; loadCandles(); renderForm() } })
        }
        section("2. Main signal (when to enter)").apply {
            addView(row("Signal", Indicators.byId(main.id).name) { chooseIndicator { main = Pick(it); renderForm(); redraw() } })
            addView(text(Indicators.byId(main.id).help, 12f, colorId = R.color.muted, top = 2))
            paramRows(this, main)
        }
        section("3. Confirm with more indicators (optional)").apply {
            addView(text("Add as many as you like (EMA, RSI, ADX, MACD, Volume…). Each can use its own timeframe, e.g. main signal on 5 min, EMA 50 trend on 15 min, RSI on 1 hour.", 12f, colorId = R.color.muted, top = 2))
            confirms.forEachIndexed { i, p ->
                if (p.tf == 0) p.tf = tf
                addView(row("Indicator ${i + 1}", Indicators.byId(p.id).name) {
                    MaterialAlertDialogBuilder(this@StrategyBuilderActivity).setTitle(Indicators.byId(p.id).name)
                        .setItems(arrayOf("Change", "Remove")) { _, w -> if (w == 0) chooseIndicator { confirms[i] = Pick(it, tf = p.tf); renderForm(); redraw() } else { confirms.removeAt(i); renderForm(); redraw() } }.show()
                })
                addView(row("  • Timeframe", tfs.first { it.first == p.tf }.second) { choose("Timeframe", tfs.map { it.second }) { k -> p.tf = tfs[k].first; renderForm(); loadTf(p.tf) } })
                paramRows(this, p)
            }
            addView(button("+ Add indicator", outlined = true) { chooseIndicator { confirms += Pick(it, tf = tf); renderForm(); redraw() } })
        }
        val code = instruments[inst].second
        val fut = code.startsWith("FUT")
        val fx = code.startsWith("FUTCUR")
        val stk = code.startsWith("OPTSTK")
        section("4. Trade setup").apply {
            val buyOpts = when { stk -> listOf("Buy CE", "Sell PE", "Buy shares (cash)", "Buy Futures"); fx -> listOf("Buy Futures", "Buy CE", "Sell PE"); fut -> listOf("Buy Futures"); else -> listOf("Buy CE", "Sell PE") }
            val sellOpts = when { stk -> listOf("Buy PE", "Sell CE", "Sell shares (intraday)", "Sell Futures"); fx -> listOf("Sell Futures", "Buy PE", "Sell CE"); fut -> listOf("Sell Futures"); else -> listOf("Buy PE", "Sell CE") }
            if (onBuy !in buyOpts) onBuy = buyOpts[0]; if (onSell !in sellOpts + "No trade") onSell = sellOpts[0]
            addView(row("On BUY signal", onBuy) { choose("On BUY signal", buyOpts) { onBuy = buyOpts[it]; renderForm() } })
            addView(row("On SELL signal", onSell) { choose("On SELL signal", sellOpts + "No trade") { onSell = (sellOpts + "No trade")[it]; renderForm() } })
            if (usesOptions()) {
                addView(row("Strike selection", strike + if (strike.contains("closest")) " ${fmt(strikeVal)}" else "") {
                    val o = listOf("ITM 3", "ITM 2", "ITM 1", "ATM", "OTM 1", "OTM 2", "OTM 3", "Premium closest to ₹", "Delta closest to")
                    choose("Strike selection", o) { k -> strike = o[k]; if (strike.contains("closest")) number(if (k == 7) "Premium ₹" else "Delta", if (strikeVal > 0) strikeVal else if (k == 7) 100.0 else 0.5, 0.01, 100000.0) { strikeVal = it; renderForm() } else renderForm() }
                })
                addView(row("Expiry", expiry) { val o = listOf("Weekly", "Next weekly", "Monthly"); choose("Expiry", o) { expiry = o[it]; renderForm() } })
            }
            addView(row("Invested capital (₹)", if (capital > 0) fmt(capital) else "Tap to enter") { number("Invested capital ₹", capital, 0.0, 1e9) { capital = it; renderForm() } })
            addView(row("Order value per trade (₹, optional)", if (orderValue > 0) fmt(orderValue) else "Tap to enter") { number("Order value per trade ₹", orderValue, 0.0, 1e9) { orderValue = it; renderForm() } })
            addView(row("Lots / quantity (at 1x)", lots.toString()) { number("Lots / quantity", lots.toDouble(), 1.0, 500.0) { lots = it.toInt(); renderForm() } })
            addView(row("Stop-loss (% of entry price)", fmt(slPct)) { number("Stop-loss %", slPct, 1.0, 100.0) { slPct = it; renderForm() } })
            addView(row("Target (% of entry price)", fmt(tgtPct)) { number("Target %", tgtPct, 1.0, 500.0) { tgtPct = it; renderForm() } })
            addView(row("Trailing stop-loss (TSL)", trail) { val o = listOf("Yes", "No"); choose("Trailing stop-loss", o) { trail = o[it]; renderForm() } })
            if (trail == "Yes") {
                addView(row("  • TSL: every move of %", fmt(tslMove)) { number("Every move of %", tslMove, 0.1, 500.0) { tslMove = it; renderForm() } })
                addView(row("  • …trail the SL by %", fmt(tslBy)) { number("Trail SL by %", tslBy, 0.1, 500.0) { tslBy = it; renderForm() } })
                addView(row("  • TSL on every order and re-entry", tslAll) { val o = listOf("Yes", "No"); choose("TSL on every order", o) { tslAll = o[it]; renderForm() } })
            }
            addView(row("Re-entries per day (continued orders)", reentries.toString()) { number("Re-entries per day", reentries.toDouble(), 0.0, 50.0) { reentries = it.toInt(); renderForm() } })
            addView(row("Max trades per day", maxTrades.toString()) { number("Max trades per day", maxTrades.toDouble(), 1.0, 20.0) { maxTrades = it.toInt(); renderForm() } })
            addView(row("Start entries at", start) { time("Start", start) { start = it; renderForm() } })
            addView(row("No new entries after", stop) { time("Stop", stop) { stop = it; renderForm() } })
            addView(row("Square off all at", squareOff) { time("Square off", squareOff) { squareOff = it; renderForm() } })
        }
        section("5. Plan & fees").apply {
            addView(row("Plan", if (market) "Private + marketplace" else "Private (only me)") {
                choose("Plan", listOf("Private (only me)", "Private + promote on the MFS marketplace")) { market = it == 1; renderForm() }
            })
            val total = createFee + if (market) marketFee else 0
            addView(text("Strategy creation: ₹$createFee per strategy per month" + (if (market) "\nMarketplace promotion: ₹$marketFee per month" else "") +
                "\nTotal: ₹$total per month — only when you go live\n✅ Creating it is FREE and there is no MFS strategy fee while you paper trade. Watch it run; when you are happy tap 🚀 Go live in My Strategies and the monthly fee starts then.\nNote: Algo platform utilization charges of ₹100 per day per strategy (at 1x) apply while it is deployed — in paper trading and live.", 13f, true, top = 6))
            addView(text(feeTerms, 11.5f, colorId = R.color.muted, top = 6))
            addView(text("You will be asked to agree to these terms in a short pop-up before your request is sent.", 12f, true, R.color.brand_deep, top = 6))
        }
        section("6. Your details").apply {
            addView(row("Your name (strategy will carry it)", clientName.ifBlank { "Tap to enter" }) { textInput("Your name", clientName) { clientName = it.trim(); save(); renderForm() } })
            addView(row("Mobile / WhatsApp", phone.ifBlank { "Tap to enter" }) { textInput("Mobile / WhatsApp", phone, InputType.TYPE_CLASS_PHONE) { phone = it.trim(); save(); renderForm() } })
            addView(row("Registered email", email.ifBlank { "Tap to enter" }) { textInput("Registered email", email, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS) { email = it.trim(); save(); renderForm() } })
            addView(row("Notes for MFS (optional)", notes.ifBlank { "Tap to add" }.take(40)) { textInput("Notes for MFS (special rules, questions)", notes, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) { notes = it.trim(); renderForm() } })
            addView(com.google.android.material.checkbox.MaterialCheckBox(this@StrategyBuilderActivity).apply {
                text = "Also write this strategy in Python code for me (one-time coding fee" + (if (codeFee > 0) ": ₹$codeFee" else ", price on request") + "; the code is added to My Strategies)"
                isChecked = python; setOnCheckedChangeListener { _, b -> python = b }
            })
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

    private fun save() = getSharedPreferences("mfs_prefs", MODE_PRIVATE).edit().putString("builder_name", clientName).putString("builder_phone", phone).putString("builder_email", email).apply()

    private fun usesOptions(): Boolean {
        val c = instruments[inst].second
        return !c.startsWith("FUTCOM") && (listOf(onBuy, onSell).any { it.contains("CE") || it.contains("PE") } || !c.startsWith("FUT"))
    }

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
            .setPositiveButton("OK") { _, _ -> done(e.text.toString().take(if (title.startsWith("Notes")) 1500 else 120)) }.setNegativeButton("Cancel", null).show()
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
            ui.post { if (t == tf) { candles = c; tfCandles.clear(); confirms.map { it.tf }.distinct().forEach { loadTf(it) }; redraw() } }
        }
    }

    private fun loadTf(t: Int) {
        val key = "$inst-$t"
        if (t == tf || tfCandles.containsKey(key)) { redraw(); return }
        val sym = ChartData.underlyingSymbol(instruments[inst].second + "_X").first
        io.execute {
            val c = try { ChartData.candlesTf(sym, t) } catch (_: Exception) { emptyList() }
            ui.post { tfCandles[key] = c; redraw() }
        }
    }

    /** Confirmation state at each chart candle, using only completed candles of its own timeframe (no look-ahead). */
    private fun stateOn(p: Pick, c: List<Candle>): IntArray? {
        if (p.tf == 0 || p.tf == tf) return Indicators.eval(p.id, c, p.params).state
        val src = tfCandles["$inst-${p.tf}"] ?: return null
        if (src.size < 10) return null
        val r = Indicators.eval(p.id, src, p.params)
        val out = IntArray(c.size); var j = -1
        val span = p.tf * 60_000L; val cs = tf * 60_000L
        for (i in c.indices) {
            val end = c[i].t + cs
            while (j + 1 < src.size && src[j + 1].t + span <= end) j++
            out[i] = if (j >= 0) r.state[j] else 0
        }
        return out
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
        var waiting = 0
        val sameTf = confirms.filter { it.tf == 0 || it.tf == tf }.map { Indicators.eval(it.id, c, it.params) }
        val states = confirms.mapNotNull { p -> stateOn(p, c).also { if (it == null) waiting++ } }
        val marks = ArrayList<Mark>(m.marks)
        var buys = 0; var sells = 0; var good = 0; var total = 0
        val look = 5
        for (i in c.indices) {
            val b = m.trig[i] == 1 && states.all { it[i] == 1 }
            val s = m.trig[i] == -1 && states.all { it[i] == -1 } && onSell != "No trade"
            if (b || s) {
                if (b) buys++ else sells++
                marks += Mark(c[i].t, if (b) c[i].l else c[i].h, b, if (b) "BUY" else "SELL")
                if (i + look < c.size) { total++; val mv = c[i + look].c - c[i].c; if ((b && mv > 0) || (s && mv < 0)) good++ }
            }
        }
        val all = listOf(m) + sameTf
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
        stats.text = "On this chart${if (confirms.isNotEmpty()) " (+${confirms.size} confirmations)" else ""}: $buys BUY and $sells SELL signals." + (if (waiting > 0) " Loading other timeframes…" else "") +
            (if (total > 0) "  Price moved the signal's way $good of $total times after $look candles (rough idea only)." else "")
    }

    /* ---------------- request ---------------- */

    private fun termsPopup() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        box.addView(text(feeTerms, 12.5f))
        val cb = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
            text = "I have read and agree to these terms. Fees are non-refundable once paid, and charges may increase later."
        }
        box.addView(cb)
        val d = MaterialAlertDialogBuilder(this).setTitle("📜 Before you send — strategy terms")
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setPositiveButton("Agree & continue", null).setNegativeButton("Cancel", null).show()
        d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if (!cb.isChecked) { cb.error = "Please tick to agree"; return@setOnClickListener }
            d.dismiss(); agreed = true; submit()
        }
    }

    private fun openMyStrategies() {
        startActivity(Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_URL, MyProfile.myStrategiesUrl(this))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    private fun pickText(p: Pick): String {
        val ind = Indicators.byId(p.id)
        val ps = ind.params.joinToString(", ") { "${it.label} ${fmt(p.params[it.key] ?: it.def)}" }
        return ind.name + (if (ps.isNotBlank()) " ($ps)" else "") + (if (p.tf > 0) " on " + tfs.first { it.first == p.tf }.second else "")
    }

    private fun submit() {
        if (!agreed) { termsPopup(); return }
        if (clientName.length < 2) { textInput("Your name", clientName) { clientName = it.trim(); save(); renderForm(); if (clientName.length >= 2) submit() }; return }
        if (!email.contains("@")) { textInput("Registered email", email, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS) { email = it.trim(); save(); renderForm(); if (email.contains("@")) submit() }; return }
        val setup = buildString {
            append("On BUY signal: $onBuy; on SELL signal: $onSell")
            if (usesOptions()) append("; strike $strike" + (if (strike.contains("closest")) " ${fmt(strikeVal)}" else "") + "; expiry $expiry")
            if (capital > 0) append("; capital ₹${fmt(capital)}")
            if (orderValue > 0) append("; order value ₹${fmt(orderValue)} per trade")
            append("; lots/qty $lots; SL ${fmt(slPct)}%; target ${fmt(tgtPct)}%; trail SL $trail")
            if (trail == "Yes") append(" (every ${fmt(tslMove)}% move trail by ${fmt(tslBy)}%; on every order: $tslAll)")
            append("; re-entries/day $reentries; max $maxTrades trades/day; entries $start–$stop; square off $squareOff")
            if (python) append("; PYTHON CODE REQUESTED")
        }
        val summary = "Instrument: ${instruments[inst].first}\nTimeframe: ${tfs.first { it.first == tf }.second}\nMain signal: ${pickText(main)}\n" +
            (if (confirms.isEmpty()) "" else "Confirm with: ${confirms.joinToString(" + ") { pickText(it) }}\n") + "Trade: $setup"
        MaterialAlertDialogBuilder(this).setTitle("Send this request?")
            .setMessage("${strategyName()}\n\n$summary")
            .setPositiveButton("Send") { _, _ ->
                val agreedNow = agreed
                agreed = false
                val body = JSONObject().put("action", "stratRequest")
                    .put("name", clientName).put("phone", phone).put("email", email.ifBlank { Prefs.consentEmail(this) }).put("notes", notes)
                    .put("strategyName", strategyName()).put("instrument", instruments[inst].first)
                    .put("timeframe", tfs.first { it.first == tf }.second).put("main", pickText(main))
                    .put("confirms", JSONArray(confirms.map { pickText(it) })).put("setup", setup)
                    .put("plan", if (market) "Private + marketplace" else "Private")
                    .put("fees", "Creation ₹$createFee/month" + (if (market) " + marketplace ₹$marketFee/month" else "") + "; first $trialDays trading day(s) free")
                    .put("agreed", agreedNow)
                stats.text = "Sending…"
                io.execute {
                    val r = ConsentApi.call(body)
                    ui.post {
                        MaterialAlertDialogBuilder(this).setTitle(if (r.optBoolean("ok")) "Request sent ✅" else "Could not send")
                            .setMessage(if (r.optBoolean("ok")) "Request ID: ${r.optString("rid", "-")}\n\nMFS will create \"${strategyName()}\" for you and let you know on WhatsApp. Track it under 📁 My Strategies (only you can see it). Paper trade it first, then use it live." else "Please check your internet and try again, or WhatsApp us on 9505 789 689.")
                            .setPositiveButton("OK", null).show()
                        redraw()
                    }
                }
            }.setNegativeButton("Edit", null).show()
    }
}
