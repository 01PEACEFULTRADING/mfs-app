package com.mallepu.peacefultrading

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Indicator and price-action library for the "Create with chart indicators" screen.
 * Every rule gives, for each candle:
 *   state = +1 bullish / -1 bearish / 0 neutral   (used when it confirms another rule)
 *   trig  = +1 buy signal / -1 sell signal / 0      (used when it is the main signal)
 * plus lines to draw on the price chart or in the lower (oscillator) panel.
 */
object Indicators {

    data class Param(val key: String, val label: String, val def: Double, val min: Double, val max: Double)
    data class Ind(val id: String, val name: String, val cat: String, val params: List<Param> = emptyList(), val help: String = "")
    data class Line(val name: String, val color: Int, val pts: List<Pair<Long, Double>>, val osc: Boolean = false, val dashed: Boolean = false)
    data class Res(val state: IntArray, val trig: IntArray, val lines: List<Line> = emptyList(), val marks: List<Mark> = emptyList(), val oscRefs: List<Double> = emptyList())

    private fun p(k: String, l: String, d: Double, mn: Double, mx: Double) = Param(k, l, d, mn, mx)

    val ALL = listOf(
        // Trend
        Ind("ema_x", "EMA crossover", "Trend", listOf(p("fast", "Fast EMA", 9.0, 2.0, 100.0), p("slow", "Slow EMA", 21.0, 3.0, 300.0)), "Buy when fast EMA crosses above slow EMA; sell when it crosses below."),
        Ind("sma_x", "SMA crossover", "Trend", listOf(p("fast", "Fast SMA", 20.0, 2.0, 100.0), p("slow", "Slow SMA", 50.0, 3.0, 300.0)), "Simple moving averages crossing."),
        Ind("price_ema", "Price vs EMA", "Trend", listOf(p("len", "EMA length", 50.0, 2.0, 300.0)), "Buy when price closes above the EMA; sell when it closes below."),
        Ind("supertrend", "Supertrend", "Trend", listOf(p("len", "ATR length", 10.0, 2.0, 50.0), p("mult", "Multiplier", 3.0, 0.5, 10.0)), "Trend flips green (buy) or red (sell)."),
        Ind("psar", "Parabolic SAR", "Trend", listOf(p("step", "Step", 0.02, 0.005, 0.1), p("maxs", "Max", 0.2, 0.05, 0.5)), "Dots flip below price (buy) or above price (sell)."),
        Ind("adx", "ADX + DI", "Trend", listOf(p("len", "Length", 14.0, 5.0, 50.0), p("lvl", "Strong trend above", 25.0, 10.0, 50.0)), "+DI crosses above −DI with ADX above the level (buy), and the reverse (sell)."),
        Ind("ichimoku", "Ichimoku (Tenkan/Kijun)", "Trend", listOf(p("t", "Tenkan", 9.0, 3.0, 50.0), p("k", "Kijun", 26.0, 5.0, 100.0)), "Tenkan crosses Kijun."),
        Ind("vwap", "VWAP", "Trend", emptyList(), "Price crosses the day's VWAP (indices have no volume, so equal weights are used)."),
        Ind("donchian", "Donchian breakout", "Trend", listOf(p("len", "Channel length", 20.0, 5.0, 100.0)), "Close breaks the highest high (buy) / lowest low (sell) of the last N candles."),
        // Momentum
        Ind("rsi", "RSI", "Momentum", listOf(p("len", "Length", 14.0, 2.0, 50.0), p("lo", "Oversold", 30.0, 5.0, 50.0), p("hi", "Overbought", 70.0, 50.0, 95.0)), "RSI crosses up from oversold (buy) or down from overbought (sell)."),
        Ind("rsi50", "RSI 50 cross", "Momentum", listOf(p("len", "Length", 14.0, 2.0, 50.0)), "RSI crosses above 50 (buy) or below 50 (sell)."),
        Ind("macd", "MACD", "Momentum", listOf(p("f", "Fast", 12.0, 2.0, 50.0), p("s", "Slow", 26.0, 5.0, 100.0), p("sig", "Signal", 9.0, 2.0, 50.0)), "MACD line crosses its signal line."),
        Ind("stoch", "Stochastic", "Momentum", listOf(p("k", "%K", 14.0, 3.0, 50.0), p("d", "%D", 3.0, 1.0, 10.0), p("lo", "Oversold", 20.0, 5.0, 40.0), p("hi", "Overbought", 80.0, 60.0, 95.0)), "%K crosses %D in the oversold zone (buy) or overbought zone (sell)."),
        Ind("cci", "CCI", "Momentum", listOf(p("len", "Length", 20.0, 5.0, 50.0), p("lvl", "Level", 100.0, 50.0, 300.0)), "CCI crosses above +level (buy) or below −level (sell)."),
        Ind("willr", "Williams %R", "Momentum", listOf(p("len", "Length", 14.0, 5.0, 50.0)), "%R crosses up through −80 (buy) or down through −20 (sell)."),
        // Volatility
        Ind("bb_break", "Bollinger breakout", "Volatility", listOf(p("len", "Length", 20.0, 5.0, 100.0), p("dev", "Std dev", 2.0, 1.0, 4.0)), "Close above the upper band (buy) or below the lower band (sell)."),
        Ind("bb_rev", "Bollinger reversal", "Volatility", listOf(p("len", "Length", 20.0, 5.0, 100.0), p("dev", "Std dev", 2.0, 1.0, 4.0)), "Close comes back inside from below the lower band (buy) or above the upper band (sell)."),
        Ind("keltner", "Keltner / ATR breakout", "Volatility", listOf(p("len", "EMA length", 20.0, 5.0, 100.0), p("mult", "ATR ×", 1.5, 0.5, 5.0)), "Close beyond EMA ± ATR × multiplier."),
        // Price action
        Ind("structure", "HH / HL / LH / LL structure", "Price action", listOf(p("sw", "Swing strength (bars each side)", 3.0, 1.0, 10.0)), "Marks swing highs/lows as HH, HL, LH, LL. Buy when price breaks the last swing high after a Higher Low; sell when it breaks the last swing low after a Lower High."),
        Ind("swing_break", "Swing high / low break", "Price action", listOf(p("sw", "Swing strength", 3.0, 1.0, 10.0)), "Close breaks the latest swing high (buy) or swing low (sell)."),
        Ind("doji", "Doji + confirmation", "Price action", listOf(p("body", "Max body % of range", 10.0, 2.0, 30.0)), "A doji, then the next candle closes above the doji high (buy) or below its low (sell)."),
        Ind("hammer", "Hammer / Shooting star", "Price action", emptyList(), "Long lower wick (hammer, buy) or long upper wick (shooting star, sell)."),
        Ind("engulf", "Engulfing candle", "Price action", emptyList(), "Bullish engulfing (buy) / bearish engulfing (sell)."),
        Ind("star", "Morning / Evening star", "Price action", emptyList(), "Three-candle reversal patterns."),
        Ind("inside", "Inside bar breakout", "Price action", emptyList(), "After an inside bar, close above the mother bar high (buy) or below its low (sell)."),
        Ind("orb", "Opening range breakout (5 / 15 / 30 min…)", "Price action", listOf(p("min", "Opening range minutes", 15.0, 1.0, 120.0)), "Break of the first N minutes' high (buy) or low (sell). Use 5 for the first 5-minute candle."),
        Ind("pdhl", "Previous day high / low break", "Price action", emptyList(), "Close above yesterday's high (buy) or below yesterday's low (sell)."),
        Ind("cpr", "CPR / Pivot break", "Price action", emptyList(), "Close above the day's top CPR (buy) or below the bottom CPR (sell)."),
        Ind("pdoc", "Previous day open / close range", "Price action", emptyList(), "Close above the higher of yesterday's open and close (buy) or below the lower (sell)."),
        Ind("pdc", "Previous day close cross", "Price action", emptyList(), "Price crosses yesterday's closing price: above = buy, below = sell."),
        Ind("nday_hl", "Last N days high / low breakout", "Price action", listOf(p("days", "Days", 5.0, 1.0, 30.0)), "Close above the highest high (buy) or below the lowest low (sell) of the last N days."),
        Ind("nday_oc", "Last N days opening / closing range", "Price action", listOf(p("days", "Days", 5.0, 1.0, 30.0)), "The range made by the last N days' opening and closing prices; close above = buy, below = sell."),
        Ind("day_hl", "Today's high / low break (highest / lowest price)", "Price action", listOf(p("min", "Start after minutes", 15.0, 0.0, 240.0)), "After the first N minutes, a new high of the day = buy; a new low of the day = sell."),
        Ind("ol_day", "Open = Low / Open = High (day)", "Price action", listOf(p("min", "Check after minutes", 15.0, 0.0, 240.0), p("tol", "Tolerance %", 0.05, 0.0, 2.0)), "Day's open is still the day's low and price above it = buy; open is the day's high and price below it = sell."),
        Ind("ol_bar", "Open = Low / Open = High (candle)", "Price action", listOf(p("tol", "Tolerance %", 0.02, 0.0, 2.0)), "A candle opening at its low and closing green = buy; opening at its high and closing red = sell. Choose 5 min, 15 min or 1 hour."),
        Ind("fvg", "Fair Value Gap (FVG)", "Price action", listOf(p("gap", "Minimum gap %", 0.05, 0.0, 5.0)), "Bullish FVG (candle 3 low above candle 1 high) = buy; bearish FVG (candle 3 high below candle 1 low) = sell."),
        Ind("atp", "ATP — day's average price", "Trend", emptyList(), "Price crosses the day's average traded price (average of every candle so far today). For volume-weighted ATP use VWAP."),
        // Volume
        Ind("vol_spike", "Volume spike", "Volume", listOf(p("len", "Average of last N candles", 20.0, 5.0, 100.0), p("mult", "Times the average", 2.0, 1.0, 10.0)), "Volume is N× its average: green candle = buy, red candle = sell. Indices have no volume, so the preview can't show it on index charts; live, futures volume is used."),
        Ind("vol_avg", "Volume above average (filter)", "Volume", listOf(p("len", "Average of last N candles", 20.0, 5.0, 100.0)), "Only trade when volume is above its average."),
        Ind("obv", "OBV trend", "Volume", listOf(p("len", "OBV EMA length", 20.0, 5.0, 100.0)), "On-Balance Volume crosses above its EMA (buy) or below (sell).")
    )

    fun byId(id: String) = ALL.first { it.id == id }

    /* ---------------- maths ---------------- */

    private fun ema(x: DoubleArray, n: Int): DoubleArray {
        val o = DoubleArray(x.size) { Double.NaN }; if (x.isEmpty()) return o
        val k = 2.0 / (n + 1); var e = x[0]
        for (i in x.indices) { e = if (i == 0) x[0] else x[i] * k + e * (1 - k); o[i] = if (i >= n - 1) e else Double.NaN }
        return o
    }
    private fun sma(x: DoubleArray, n: Int): DoubleArray {
        val o = DoubleArray(x.size) { Double.NaN }; var s = 0.0
        for (i in x.indices) { s += x[i]; if (i >= n) s -= x[i - n]; if (i >= n - 1) o[i] = s / n }
        return o
    }
    private fun stdev(x: DoubleArray, n: Int, m: DoubleArray): DoubleArray {
        val o = DoubleArray(x.size) { Double.NaN }
        for (i in n - 1 until x.size) { var s = 0.0; for (j in i - n + 1..i) s += (x[j] - m[i]) * (x[j] - m[i]); o[i] = Math.sqrt(s / n) }
        return o
    }
    private fun rma(x: DoubleArray, n: Int): DoubleArray {
        val o = DoubleArray(x.size) { Double.NaN }; var r = Double.NaN; var s = 0.0
        for (i in x.indices) {
            if (i < n) { s += x[i]; if (i == n - 1) { r = s / n; o[i] = r } } else { r = (r * (n - 1) + x[i]) / n; o[i] = r }
        }
        return o
    }
    private fun tr(c: List<Candle>) = DoubleArray(c.size) { i -> if (i == 0) c[0].h - c[0].l else max(c[i].h - c[i].l, max(abs(c[i].h - c[i - 1].c), abs(c[i].l - c[i - 1].c))) }
    private fun highest(c: List<Candle>, i: Int, n: Int) = (max(0, i - n + 1)..i).maxOf { c[it].h }
    private fun lowest(c: List<Candle>, i: Int, n: Int) = (max(0, i - n + 1)..i).minOf { c[it].l }
    private fun cross(a: DoubleArray, b: DoubleArray, i: Int): Int {
        if (i < 1 || a[i].isNaN() || b[i].isNaN() || a[i - 1].isNaN() || b[i - 1].isNaN()) return 0
        return if (a[i - 1] <= b[i - 1] && a[i] > b[i]) 1 else if (a[i - 1] >= b[i - 1] && a[i] < b[i]) -1 else 0
    }
    private fun crossLvl(a: DoubleArray, lvl: Double, i: Int): Int {
        if (i < 1 || a[i].isNaN() || a[i - 1].isNaN()) return 0
        return if (a[i - 1] <= lvl && a[i] > lvl) 1 else if (a[i - 1] >= lvl && a[i] < lvl) -1 else 0
    }
    private fun pts(c: List<Candle>, v: DoubleArray) = c.indices.filter { !v[it].isNaN() }.map { c[it].t to v[it] }
    private fun dayOf(t: Long): Int = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).run { timeInMillis = t; get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR) }
    private fun minuteOfDay(t: Long): Int = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).run { timeInMillis = t; get(Calendar.HOUR_OF_DAY) * 60 + get(Calendar.MINUTE) }

    private val GREEN = 0xFF1E8E3E.toInt(); private val RED = 0xFFD93025.toInt(); private val BLUE = 0xFF2B8FBF.toInt()
    private val ORANGE = 0xFFE37400.toInt(); private val PURPLE = 0xFF7B61FF.toInt(); private val GREY = 0xFF9AA9B4.toInt()

    /* ---------------- evaluation ---------------- */

    fun eval(id: String, c: List<Candle>, pr: Map<String, Double>): Res {
        val n = c.size
        val st = IntArray(n); val tg = IntArray(n)
        val close = DoubleArray(n) { c[it].c }
        fun P(k: String) = pr[k] ?: byId(id).params.first { it.key == k }.def
        fun I(k: String) = max(1, P(k).toInt())
        val lines = ArrayList<Line>(); val marks = ArrayList<Mark>(); var refs = emptyList<Double>()
        when (id) {
            "ema_x", "sma_x" -> {
                val f = if (id == "ema_x") ema(close, I("fast")) else sma(close, I("fast"))
                val s = if (id == "ema_x") ema(close, I("slow")) else sma(close, I("slow"))
                for (i in 0 until n) { st[i] = if (f[i].isNaN() || s[i].isNaN()) 0 else if (f[i] > s[i]) 1 else -1; tg[i] = cross(f, s, i) }
                lines += Line("Fast", BLUE, pts(c, f)); lines += Line("Slow", ORANGE, pts(c, s))
            }
            "price_ema" -> {
                val e = ema(close, I("len"))
                for (i in 0 until n) { st[i] = if (e[i].isNaN()) 0 else if (close[i] > e[i]) 1 else -1; tg[i] = cross(close, e, i) }
                lines += Line("EMA", ORANGE, pts(c, e))
            }
            "supertrend" -> {
                val atr = rma(tr(c), I("len")); val m = P("mult")
                val up = DoubleArray(n) { Double.NaN }; val dn = DoubleArray(n) { Double.NaN }; var dir = 1
                val line = DoubleArray(n) { Double.NaN }
                for (i in 0 until n) {
                    if (atr[i].isNaN()) continue
                    val hl2 = (c[i].h + c[i].l) / 2
                    var u = hl2 - m * atr[i]; var d = hl2 + m * atr[i]
                    if (i > 0 && !up[i - 1].isNaN()) { if (c[i - 1].c > up[i - 1]) u = max(u, up[i - 1]); if (c[i - 1].c < dn[i - 1]) d = min(d, dn[i - 1]) }
                    up[i] = u; dn[i] = d
                    val prev = dir
                    if (i > 0 && !dn[i - 1].isNaN()) dir = if (dir == -1 && c[i].c > dn[i - 1]) 1 else if (dir == 1 && c[i].c < up[i - 1]) -1 else dir
                    line[i] = if (dir == 1) u else d
                    st[i] = dir; tg[i] = if (dir != prev) dir else 0
                }
                lines += Line("Supertrend", PURPLE, pts(c, line))
            }
            "psar" -> {
                val step = P("step"); val mx = P("maxs")
                if (n > 2) {
                    var bull = c[1].c >= c[0].c; var sar = if (bull) c[0].l else c[0].h; var ep = if (bull) c[1].h else c[1].l; var af = step
                    val line = DoubleArray(n) { Double.NaN }
                    for (i in 2 until n) {
                        sar += af * (ep - sar)
                        val prevBull = bull
                        if (bull) { sar = min(sar, min(c[i - 1].l, c[i - 2].l)); if (c[i].l < sar) { bull = false; sar = ep; ep = c[i].l; af = step } else if (c[i].h > ep) { ep = c[i].h; af = min(af + step, mx) } }
                        else { sar = max(sar, max(c[i - 1].h, c[i - 2].h)); if (c[i].h > sar) { bull = true; sar = ep; ep = c[i].h; af = step } else if (c[i].l < ep) { ep = c[i].l; af = min(af + step, mx) } }
                        line[i] = sar; st[i] = if (bull) 1 else -1; tg[i] = if (bull != prevBull) st[i] else 0
                    }
                    lines += Line("SAR", GREY, pts(c, line), dashed = true)
                }
            }
            "adx" -> {
                val len = I("len"); val lvl = P("lvl")
                val pdm = DoubleArray(n); val mdm = DoubleArray(n)
                for (i in 1 until n) { val u = c[i].h - c[i - 1].h; val d = c[i - 1].l - c[i].l; pdm[i] = if (u > d && u > 0) u else 0.0; mdm[i] = if (d > u && d > 0) d else 0.0 }
                val atr = rma(tr(c), len); val pdi = DoubleArray(n); val mdi = DoubleArray(n)
                val sp = rma(pdm, len); val sm = rma(mdm, len)
                for (i in 0 until n) { pdi[i] = if (atr[i] > 0) 100 * sp[i] / atr[i] else Double.NaN; mdi[i] = if (atr[i] > 0) 100 * sm[i] / atr[i] else Double.NaN }
                val dx = DoubleArray(n) { i -> if (pdi[i].isNaN() || mdi[i].isNaN() || pdi[i] + mdi[i] == 0.0) 0.0 else 100 * abs(pdi[i] - mdi[i]) / (pdi[i] + mdi[i]) }
                val adx = rma(dx, len)
                for (i in 0 until n) {
                    val strong = !adx[i].isNaN() && adx[i] >= lvl
                    st[i] = if (!strong || pdi[i].isNaN()) 0 else if (pdi[i] > mdi[i]) 1 else -1
                    val x = cross(pdi, mdi, i); tg[i] = if (strong) x else 0
                }
                lines += Line("ADX", PURPLE, pts(c, adx), osc = true); lines += Line("+DI", GREEN, pts(c, pdi), osc = true); lines += Line("−DI", RED, pts(c, mdi), osc = true)
                refs = listOf(lvl)
            }
            "ichimoku" -> {
                val t = DoubleArray(n) { i -> if (i < I("t") - 1) Double.NaN else (highest(c, i, I("t")) + lowest(c, i, I("t"))) / 2 }
                val k = DoubleArray(n) { i -> if (i < I("k") - 1) Double.NaN else (highest(c, i, I("k")) + lowest(c, i, I("k"))) / 2 }
                for (i in 0 until n) { st[i] = if (t[i].isNaN() || k[i].isNaN()) 0 else if (t[i] > k[i]) 1 else -1; tg[i] = cross(t, k, i) }
                lines += Line("Tenkan", BLUE, pts(c, t)); lines += Line("Kijun", RED, pts(c, k))
            }
            "vwap" -> {
                val v = DoubleArray(n); var day = -1; var pv = 0.0; var vol = 0.0
                for (i in 0 until n) {
                    val d = dayOf(c[i].t); if (d != day) { day = d; pv = 0.0; vol = 0.0 }
                    val w = if (c[i].v > 0) c[i].v else 1.0; pv += (c[i].h + c[i].l + c[i].c) / 3 * w; vol += w; v[i] = pv / vol
                    st[i] = if (close[i] > v[i]) 1 else -1
                    tg[i] = if (i > 0 && dayOf(c[i - 1].t) == d) cross(close, v, i) else 0
                }
                lines += Line("VWAP", ORANGE, pts(c, v))
            }
            "donchian" -> {
                val len = I("len"); val hi = DoubleArray(n) { Double.NaN }; val lo = DoubleArray(n) { Double.NaN }
                for (i in len until n) { hi[i] = highest(c, i - 1, len); lo[i] = lowest(c, i - 1, len)
                    tg[i] = if (close[i] > hi[i]) 1 else if (close[i] < lo[i]) -1 else 0
                    st[i] = if (close[i] > (hi[i] + lo[i]) / 2) 1 else -1 }
                lines += Line("Upper", GREEN, pts(c, hi), dashed = true); lines += Line("Lower", RED, pts(c, lo), dashed = true)
            }
            "rsi", "rsi50" -> {
                val len = I("len"); val g = DoubleArray(n); val l = DoubleArray(n)
                for (i in 1 until n) { val d = close[i] - close[i - 1]; g[i] = max(d, 0.0); l[i] = max(-d, 0.0) }
                val ag = rma(g, len); val al = rma(l, len)
                val r = DoubleArray(n) { i -> if (ag[i].isNaN()) Double.NaN else if (al[i] == 0.0) 100.0 else 100 - 100 / (1 + ag[i] / al[i]) }
                if (id == "rsi") {
                    val lo = P("lo"); val hi = P("hi")
                    for (i in 0 until n) { st[i] = if (r[i].isNaN()) 0 else if (r[i] > 50) 1 else -1
                        tg[i] = if (crossLvl(r, lo, i) == 1) 1 else if (crossLvl(r, hi, i) == -1) -1 else 0 }
                    refs = listOf(lo, hi)
                } else {
                    for (i in 0 until n) { st[i] = if (r[i].isNaN()) 0 else if (r[i] > 50) 1 else -1; tg[i] = crossLvl(r, 50.0, i) }
                    refs = listOf(50.0)
                }
                lines += Line("RSI", PURPLE, pts(c, r), osc = true)
            }
            "macd" -> {
                val f = ema(close, I("f")); val s = ema(close, I("s"))
                val m = DoubleArray(n) { if (f[it].isNaN() || s[it].isNaN()) Double.NaN else f[it] - s[it] }
                val firstOk = m.indexOfFirst { !it.isNaN() }
                val sig = DoubleArray(n) { Double.NaN }
                if (firstOk >= 0) { val e = ema(m.copyOfRange(firstOk, n), I("sig")); for (i in e.indices) sig[firstOk + i] = e[i] }
                for (i in 0 until n) { st[i] = if (m[i].isNaN() || sig[i].isNaN()) 0 else if (m[i] > sig[i]) 1 else -1; tg[i] = cross(m, sig, i) }
                lines += Line("MACD", BLUE, pts(c, m), osc = true); lines += Line("Signal", ORANGE, pts(c, sig), osc = true); refs = listOf(0.0)
            }
            "stoch" -> {
                val k = DoubleArray(n) { i -> if (i < I("k") - 1) Double.NaN else { val hh = highest(c, i, I("k")); val ll = lowest(c, i, I("k")); if (hh == ll) 50.0 else 100 * (close[i] - ll) / (hh - ll) } }
                val d = sma(k.map { if (it.isNaN()) 50.0 else it }.toDoubleArray(), I("d"))
                val lo = P("lo"); val hi = P("hi")
                for (i in 0 until n) { st[i] = if (k[i].isNaN() || d[i].isNaN()) 0 else if (k[i] > d[i]) 1 else -1
                    val x = cross(k, d, i); tg[i] = if (x == 1 && k[i] < lo + 10) 1 else if (x == -1 && k[i] > hi - 10) -1 else 0 }
                lines += Line("%K", BLUE, pts(c, k), osc = true); lines += Line("%D", ORANGE, pts(c, d), osc = true); refs = listOf(lo, hi)
            }
            "cci" -> {
                val len = I("len"); val tp = DoubleArray(n) { (c[it].h + c[it].l + c[it].c) / 3 }; val m = sma(tp, len)
                val cc = DoubleArray(n) { i -> if (m[i].isNaN()) Double.NaN else { var md = 0.0; for (j in i - len + 1..i) md += abs(tp[j] - m[i]); md /= len; if (md == 0.0) 0.0 else (tp[i] - m[i]) / (0.015 * md) } }
                val lvl = P("lvl")
                for (i in 0 until n) { st[i] = if (cc[i].isNaN()) 0 else if (cc[i] > 0) 1 else -1
                    tg[i] = if (crossLvl(cc, lvl, i) == 1) 1 else if (crossLvl(cc, -lvl, i) == -1) -1 else 0 }
                lines += Line("CCI", PURPLE, pts(c, cc), osc = true); refs = listOf(-lvl, lvl)
            }
            "willr" -> {
                val len = I("len")
                val w = DoubleArray(n) { i -> if (i < len - 1) Double.NaN else { val hh = highest(c, i, len); val ll = lowest(c, i, len); if (hh == ll) -50.0 else -100 * (hh - close[i]) / (hh - ll) } }
                for (i in 0 until n) { st[i] = if (w[i].isNaN()) 0 else if (w[i] > -50) 1 else -1
                    tg[i] = if (crossLvl(w, -80.0, i) == 1) 1 else if (crossLvl(w, -20.0, i) == -1) -1 else 0 }
                lines += Line("%R", PURPLE, pts(c, w), osc = true); refs = listOf(-80.0, -20.0)
            }
            "bb_break", "bb_rev" -> {
                val m = sma(close, I("len")); val sd = stdev(close, I("len"), m); val k = P("dev")
                val up = DoubleArray(n) { m[it] + k * sd[it] }; val lo = DoubleArray(n) { m[it] - k * sd[it] }
                for (i in 0 until n) {
                    if (up[i].isNaN()) continue
                    st[i] = if (close[i] > m[i]) 1 else -1
                    tg[i] = if (id == "bb_break") cross(close, up, i).let { if (it == 1) 1 else 0 } + cross(close, lo, i).let { if (it == -1) -1 else 0 }
                    else cross(close, lo, i).let { if (it == 1) 1 else 0 } + cross(close, up, i).let { if (it == -1) -1 else 0 }
                }
                lines += Line("Upper", GREY, pts(c, up), dashed = true); lines += Line("Middle", ORANGE, pts(c, m)); lines += Line("Lower", GREY, pts(c, lo), dashed = true)
            }
            "keltner" -> {
                val m = ema(close, I("len")); val atr = rma(tr(c), I("len")); val k = P("mult")
                val up = DoubleArray(n) { m[it] + k * atr[it] }; val lo = DoubleArray(n) { m[it] - k * atr[it] }
                for (i in 0 until n) { if (up[i].isNaN()) continue; st[i] = if (close[i] > m[i]) 1 else -1
                    tg[i] = cross(close, up, i).let { if (it == 1) 1 else 0 } + cross(close, lo, i).let { if (it == -1) -1 else 0 } }
                lines += Line("Upper", GREY, pts(c, up), dashed = true); lines += Line("EMA", ORANGE, pts(c, m)); lines += Line("Lower", GREY, pts(c, lo), dashed = true)
            }
            "structure", "swing_break" -> {
                val sw = I("sw")
                var lastHigh = Double.NaN; var lastLow = Double.NaN; var prevHigh = Double.NaN; var prevLow = Double.NaN
                var lastLowWasHL = false; var lastHighWasLH = false; var trend = 0
                for (i in 0 until n) {
                    // a swing at bar j = i - sw is confirmed at bar i
                    val j = i - sw
                    if (j >= sw) {
                        val isH = (j - sw..j + sw).all { c[it].h <= c[j].h }; val isL = (j - sw..j + sw).all { c[it].l >= c[j].l }
                        if (isH) { prevHigh = lastHigh; lastHigh = c[j].h
                            val lab = if (prevHigh.isNaN()) "H" else if (lastHigh > prevHigh) "HH" else "LH"
                            lastHighWasLH = lab == "LH"; if (id == "structure") marks += Mark(c[j].t, c[j].h, false, lab, if (lab == "HH") GREEN else RED) }
                        if (isL) { prevLow = lastLow; lastLow = c[j].l
                            val lab = if (prevLow.isNaN()) "L" else if (lastLow > prevLow) "HL" else "LL"
                            lastLowWasHL = lab == "HL"; if (id == "structure") marks += Mark(c[j].t, c[j].l, true, lab, if (lab == "HL") GREEN else RED) }
                    }
                    if (!lastHigh.isNaN() && i > 0 && c[i - 1].c <= lastHigh && c[i].c > lastHigh) {
                        if (id == "swing_break" || lastLowWasHL) tg[i] = 1
                        trend = 1
                    } else if (!lastLow.isNaN() && i > 0 && c[i - 1].c >= lastLow && c[i].c < lastLow) {
                        if (id == "swing_break" || lastHighWasLH) tg[i] = -1
                        trend = -1
                    }
                    st[i] = trend
                }
            }
            "doji" -> {
                val bodyPct = P("body") / 100
                for (i in 1 until n) {
                    val d = c[i - 1]; val rng = d.h - d.l
                    val isDoji = rng > 0 && abs(d.c - d.o) <= bodyPct * rng
                    if (isDoji) { if (c[i].c > d.h) tg[i] = 1 else if (c[i].c < d.l) tg[i] = -1 }
                    if (isDoji && i - 1 >= 0 && tg[i] != 0) marks += Mark(d.t, if (tg[i] == 1) d.l else d.h, tg[i] == 1, "Doji")
                    st[i] = if (c[i].c >= c[i].o) 1 else -1
                }
            }
            "hammer" -> for (i in 0 until n) {
                val k = c[i]; val rng = k.h - k.l; if (rng <= 0) continue
                val body = abs(k.c - k.o); val lw = min(k.o, k.c) - k.l; val uw = k.h - max(k.o, k.c)
                if (lw >= 2 * body && uw <= 0.3 * rng && body > 0.05 * rng) tg[i] = 1
                if (uw >= 2 * body && lw <= 0.3 * rng && body > 0.05 * rng) tg[i] = -1
                st[i] = tg[i]
            }
            "engulf" -> for (i in 1 until n) {
                val a = c[i - 1]; val b = c[i]
                if (a.c < a.o && b.c > b.o && b.c >= a.o && b.o <= a.c) tg[i] = 1
                if (a.c > a.o && b.c < b.o && b.c <= a.o && b.o >= a.c) tg[i] = -1
                st[i] = if (b.c >= b.o) 1 else -1
            }
            "star" -> for (i in 2 until n) {
                val a = c[i - 2]; val b = c[i - 1]; val d = c[i]
                val small = abs(b.c - b.o) <= 0.3 * abs(a.c - a.o)
                if (a.c < a.o && small && d.c > d.o && d.c > (a.o + a.c) / 2) tg[i] = 1
                if (a.c > a.o && small && d.c < d.o && d.c < (a.o + a.c) / 2) tg[i] = -1
                st[i] = if (d.c >= d.o) 1 else -1
            }
            "inside" -> for (i in 2 until n) {
                val m = c[i - 2]; val ib = c[i - 1]
                if (ib.h <= m.h && ib.l >= m.l) { if (c[i].c > m.h) tg[i] = 1 else if (c[i].c < m.l) tg[i] = -1 }
                st[i] = if (c[i].c >= c[i].o) 1 else -1
            }
            "orb", "pdhl", "cpr" -> {
                val byDay = c.indices.groupBy { dayOf(c[it].t) }
                val days = byDay.keys.sorted()
                val hiL = DoubleArray(n) { Double.NaN }; val loL = DoubleArray(n) { Double.NaN }
                days.forEachIndexed { di, d ->
                    val idx = byDay[d]!!
                    var hi = Double.NaN; var lo = Double.NaN
                    when (id) {
                        "orb" -> { val start = minuteOfDay(c[idx.first()].t); val inRange = idx.filter { minuteOfDay(c[it].t) < start + I("min") }
                            if (inRange.isNotEmpty() && inRange.size < idx.size) { hi = inRange.maxOf { c[it].h }; lo = inRange.minOf { c[it].l } } }
                        else -> if (di > 0) { val prev = byDay[days[di - 1]]!!; val ph = prev.maxOf { c[it].h }; val pl = prev.minOf { c[it].l }; val pc = c[prev.last()].c
                            if (id == "pdhl") { hi = ph; lo = pl } else { val piv = (ph + pl + pc) / 3; val bc = (ph + pl) / 2; val tc = 2 * piv - bc; hi = max(tc, bc); lo = min(tc, bc) } }
                    }
                    var fired = 0
                    idx.forEach { i ->
                        if (hi.isNaN()) return@forEach
                        if (id == "orb" && minuteOfDay(c[i].t) < minuteOfDay(c[idx.first()].t) + I("min")) return@forEach
                        hiL[i] = hi; loL[i] = lo
                        st[i] = if (c[i].c > hi) 1 else if (c[i].c < lo) -1 else 0
                        if (fired != 1 && c[i].c > hi) { tg[i] = 1; fired = 1 } else if (fired != -1 && c[i].c < lo) { tg[i] = -1; fired = -1 }
                    }
                }
                lines += Line(if (id == "cpr") "Top CPR" else "High", GREEN, pts(c, hiL), dashed = true)
                lines += Line(if (id == "cpr") "Bottom CPR" else "Low", RED, pts(c, loL), dashed = true)
            }
            "atp" -> {
                val av = DoubleArray(n) { Double.NaN }; var day = -1; var sm = 0.0; var k = 0
                for (i in 0 until n) {
                    val d = dayOf(c[i].t); if (d != day) { day = d; sm = 0.0; k = 0 }
                    sm += (c[i].h + c[i].l + c[i].c) / 3; k++; av[i] = sm / k
                    st[i] = if (close[i] > av[i]) 1 else -1
                    tg[i] = if (i > 0 && dayOf(c[i - 1].t) == d) cross(close, av, i) else 0
                }
                lines += Line("ATP", ORANGE, pts(c, av))
            }
            "fvg" -> {
                val gp = P("gap") / 100
                for (i in 2 until n) {
                    if (c[i].l - c[i - 2].h > c[i].c * gp && c[i].c > c[i].o) tg[i] = 1
                    else if (c[i - 2].l - c[i].h > c[i].c * gp && c[i].c < c[i].o) tg[i] = -1
                    st[i] = if (c[i].c >= c[i].o) 1 else -1
                }
            }
            "ol_bar" -> {
                val tl = P("tol") / 100
                for (i in 0 until n) {
                    if (c[i].h - c[i].l <= 0) continue
                    if (c[i].o - c[i].l <= c[i].o * tl && c[i].c > c[i].o) tg[i] = 1
                    else if (c[i].h - c[i].o <= c[i].o * tl && c[i].c < c[i].o) tg[i] = -1
                    st[i] = tg[i]
                }
            }
            "pdoc", "pdc", "nday_hl", "nday_oc", "day_hl", "ol_day" -> {
                val byDay = c.indices.groupBy { dayOf(c[it].t) }
                val days = byDay.keys.sorted()
                data class D(val o: Double, val c: Double, val h: Double, val l: Double)
                val dd = days.map { d -> val ix = byDay[d]!!; D(c[ix.first()].o, c[ix.last()].c, ix.maxOf { c[it].h }, ix.minOf { c[it].l }) }
                val hiL = DoubleArray(n) { Double.NaN }; val loL = DoubleArray(n) { Double.NaN }; val opL = DoubleArray(n) { Double.NaN }
                val nd = if (id == "nday_hl" || id == "nday_oc") I("days") else 1
                days.forEachIndexed { di, d ->
                    val idx = byDay[d]!!
                    var hi = Double.NaN; var lo = Double.NaN; var fired = 0
                    if (id == "pdoc" && di > 0) { hi = max(dd[di - 1].o, dd[di - 1].c); lo = min(dd[di - 1].o, dd[di - 1].c) }
                    if (id == "pdc" && di > 0) { hi = dd[di - 1].c; lo = dd[di - 1].c }
                    if ((id == "nday_hl" || id == "nday_oc") && di >= nd) {
                        val pv = dd.subList(di - nd, di)
                        if (id == "nday_hl") { hi = pv.maxOf { it.h }; lo = pv.minOf { it.l } }
                        else { hi = pv.maxOf { max(it.o, it.c) }; lo = pv.minOf { min(it.o, it.c) } }
                    }
                    val s0 = minuteOfDay(c[idx.first()].t); val wait = if (id == "day_hl" || id == "ol_day") P("min").toInt() else 0
                    var dh = -1e18; var dl = 1e18; val dO = c[idx.first()].o
                    idx.forEachIndexed { j, x ->
                        if (id == "day_hl" || id == "ol_day") {
                            val ready = j > 0 && minuteOfDay(c[x].t) >= s0 + wait
                            if (id == "ol_day") {
                                val tl = P("tol") / 100 * dO; val lw = min(dl, c[x].l); val hg = max(dh, c[x].h)
                                opL[x] = dO
                                st[x] = if (dO - lw <= tl) 1 else if (hg - dO <= tl) -1 else 0
                                if (ready && fired == 0) { if (dO - lw <= tl && c[x].c > dO) { tg[x] = 1; fired = 1 } else if (hg - dO <= tl && c[x].c < dO) { tg[x] = -1; fired = -1 } }
                                dh = hg; dl = lw
                                return@forEachIndexed
                            }
                            if (ready) { hi = dh; lo = dl }
                            dh = max(dh, c[x].h); dl = min(dl, c[x].l)
                            if (!ready) return@forEachIndexed
                        }
                        if (hi.isNaN()) return@forEachIndexed
                        hiL[x] = hi; loL[x] = lo
                        st[x] = if (c[x].c > hi) 1 else if (c[x].c < lo) -1 else 0
                        if (fired != 1 && c[x].c > hi) { tg[x] = 1; fired = 1 } else if (fired != -1 && c[x].c < lo) { tg[x] = -1; fired = -1 }
                    }
                }
                if (id == "ol_day") lines += Line("Day open", ORANGE, pts(c, opL), dashed = true)
                else { lines += Line("High", GREEN, pts(c, hiL), dashed = true); lines += Line("Low", RED, pts(c, loL), dashed = true) }
            }
        }
        if (id == "vol_spike" || id == "vol_avg") {
            val vv = DoubleArray(n) { c[it].v }; val va = sma(vv, I("len"))
            for (i in 0 until n) {
                if (va[i].isNaN() || va[i] <= 0) continue
                val dir = if (c[i].c >= c[i].o) 1 else -1
                if (id == "vol_spike") { if (vv[i] >= P("mult") * va[i]) tg[i] = dir; st[i] = if (vv[i] >= va[i]) dir else 0 }
                else st[i] = if (vv[i] > va[i]) dir else 0
            }
            lines += Line("Volume", GREY, pts(c, vv), osc = true); lines += Line("Avg", ORANGE, pts(c, va), osc = true)
        } else if (id == "obv") {
            val ob = DoubleArray(n)
            for (i in 1 until n) ob[i] = ob[i - 1] + if (c[i].c > c[i - 1].c) c[i].v else if (c[i].c < c[i - 1].c) -c[i].v else 0.0
            val oe = ema(ob, I("len"))
            for (i in 0 until n) { st[i] = if (oe[i].isNaN()) 0 else if (ob[i] > oe[i]) 1 else -1; tg[i] = cross(ob, oe, i) }
            lines += Line("OBV", BLUE, pts(c, ob), osc = true); lines += Line("OBV EMA", ORANGE, pts(c, oe), osc = true)
        }
        return Res(st, tg, lines, marks, refs)
    }
}
