package com.mallepu.peacefultrading

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale

/**
 * Market ticker shown under the top bar.
 *  Line 1: NIFTY 50 · BANK NIFTY · SENSEX (from the MFS Google Sheet, Google Finance prices).
 *  Line 2: USD/INR, gold and silver converted to rupees, then the owner's daily updates
 *          (FII/DII, RBI, results...) typed in the "Ticker" tab of the Sheet.
 */
data class Quote(val label: String, val price: Double, val chg: Double?)

data class TickerData(
    val indices: List<Quote>,
    val usdInr: Double,
    val gold10g: Double,
    val silverKg: Double,
    val messages: List<String>,
    val commodities: List<Quote> = emptyList()
) {
    val isEmpty get() = indices.isEmpty() && gold10g == 0.0 && messages.isEmpty()
}

object Ticker {
    private const val OZ = 31.1035

    private val n2: NumberFormat = NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
        minimumFractionDigits = 2; maximumFractionDigits = 2
    }
    private val n0: NumberFormat = NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
        maximumFractionDigits = 0
    }

    fun fetch(): TickerData {
        val indices = mutableListOf<Quote>()
        val messages = mutableListOf<String>()
        try {
            val r = ConsentApi.call(JSONObject().put("action", "ticker"))
            if (r.optBoolean("ok")) {
                val p = r.optJSONArray("prices")
                if (p != null) for (i in 0 until p.length()) {
                    val o = p.getJSONObject(i)
                    val label = o.optString("label")
                    // Only the index rows go on line 1; metals are taken from the live metals feed below.
                    if (label.contains("GOLD", true) || label.contains("SILVER", true) || label.contains("USD", true)) continue
                    indices += Quote(label, o.optDouble("price", 0.0), if (o.isNull("chg")) null else o.optDouble("chg"))
                }
                val m = r.optJSONArray("messages")
                if (m != null) for (i in 0 until m.length()) m.optString(i).takeIf { it.isNotBlank() }?.let { messages += it }
            }
        } catch (_: Exception) { }

        var usd = 0.0; var gold = 0.0; var silver = 0.0
        metal("XAU")?.let { usd = it.optDouble("exchangeRate", 0.0); gold = it.optDouble("price", 0.0) / OZ * 10 }
        metal("XAG")?.let { if (usd == 0.0) usd = it.optDouble("exchangeRate", 0.0); silver = it.optDouble("price", 0.0) / OZ * 1000 }
        // Crude oil and natural gas (international futures, converted to rupees).
        val comm = mutableListOf<Quote>()
        if (usd > 0) {
            yq("CL=F")?.let { (p, c) -> comm += Quote("CRUDE OIL ₹/bbl", p * usd, c) }
            yq("NG=F")?.let { (p, c) -> comm += Quote("NATURAL GAS ₹/mmBtu", p * usd, c) }
            yq("HG=F")?.let { (p, c) -> comm += Quote("COPPER ₹/kg", p * usd / 0.453592, c) }
        }
        return TickerData(indices, usd, gold, silver, messages, comm)
    }

    /** Price and % change of an international futures contract (public delayed data). */
    private fun yq(sym: String): Pair<Double, Double?>? = try {
        val c = (URL("https://query1.finance.yahoo.com/v8/finance/chart/" + java.net.URLEncoder.encode(sym, "UTF-8") + "?interval=1d&range=1d").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 15_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Chrome/124 Mobile")
        }
        val t = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()
        val m = JSONObject(t).getJSONObject("chart").getJSONArray("result").getJSONObject(0).getJSONObject("meta")
        val p = m.optDouble("regularMarketPrice", 0.0)
        val prev = m.optDouble("chartPreviousClose", m.optDouble("previousClose", 0.0))
        if (p > 0) p to (if (prev > 0) (p - prev) / prev * 100 else null) else null
    } catch (_: Exception) { null }

    private fun metal(sym: String): JSONObject? = try {
        val c = (URL("https://api.gold-api.com/price/$sym/INR").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 15_000
        }
        val t = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()
        JSONObject(t).takeIf { it.optDouble("price", 0.0) > 0 }
    } catch (_: Exception) { null }

    /** "NIFTY 50  25,915.90 ▲1.21%   BANK NIFTY ..." with green/red changes. */
    fun line1(d: TickerData, up: Int, down: Int): CharSequence {
        val sb = SpannableStringBuilder()
        d.indices.forEachIndexed { i, q ->
            if (i > 0) sb.append("     ")
            bold(sb, q.label)
            sb.append("  ").append(n2.format(q.price))
            q.chg?.let { c ->
                val s = sb.length
                sb.append(if (c >= 0) "  ▲" else "  ▼").append(String.format(Locale.US, "%.2f%%", kotlin.math.abs(c)))
                sb.setSpan(ForegroundColorSpan(if (c >= 0) up else down), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return sb
    }

    /** "USD/INR ₹93.15 · GOLD ₹1,10,441/10g · SILVER ₹1,33,209/kg · <daily updates>" */
    fun line2(d: TickerData): CharSequence {
        val sb = SpannableStringBuilder()
        fun sep() { if (sb.isNotEmpty()) sb.append("     •     ") }
        if (d.usdInr > 0) { sep(); bold(sb, "USD/INR"); sb.append(" ₹").append(n2.format(d.usdInr)) }
        if (d.gold10g > 0) { sep(); bold(sb, "GOLD"); sb.append(" ₹").append(n0.format(d.gold10g)).append("/10g") }
        if (d.silverKg > 0) { sep(); bold(sb, "SILVER"); sb.append(" ₹").append(n0.format(d.silverKg)).append("/kg") }
        d.commodities.forEach { q ->
            sep(); bold(sb, q.label.substringBefore(" ₹")); sb.append(" ₹").append(n0.format(q.price)).append(q.label.substringAfter("₹", ""))
            q.chg?.let { c -> sb.append(if (c >= 0) " ▲" else " ▼").append(String.format(Locale.US, "%.2f%%", kotlin.math.abs(c))) }
        }
        if (d.gold10g > 0 || d.silverKg > 0 || d.commodities.isNotEmpty()) sb.append("  (intl rates in ₹, excl. duty/GST)")
        d.messages.forEach { sep(); sb.append(it) }
        return sb
    }

    private fun bold(sb: SpannableStringBuilder, t: String) {
        val s = sb.length
        sb.append(t)
        sb.setSpan(StyleSpan(Typeface.BOLD), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
