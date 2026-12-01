package com.mallepu.peacefultrading

import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Admin only: clients in order of importance.
 *  1. LIVE clients actively trading (errors first, then those who traded today, then by P&L)
 *  2. LIVE clients paused / blocked / exited
 *  3. Paper-trading-only clients
 * Serial numbers run straight through that order. Tap a client to open their page in the portal.
 */
class AdminClientsActivity : SimpleScreen() {

    data class Client(
        val id: Long, val name: String, val email: String, val url: String,
        val live: MutableList<String> = mutableListOf(), val paper: MutableList<String> = mutableListOf(),
        var pnlToday: Double = 0.0, var tradedToday: Boolean = false, var capital: Double = 0.0
    ) {
        val activeLive get() = live.any { it in ACTIVE }
        val error get() = live.any { it.startsWith("Error", true) }
    }

    companion object {
        val ACTIVE = setOf("Live-Entered", "Active", "Running", "Error-Execution")
    }

    private val base = MainActivity.ADMIN_BASE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build("Clients")
        load()
    }

    private fun load() {
        body.removeAllViews()
        body.addView(text(getString(R.string.please_wait), 14f))
        io.execute {
            val r = try { Result.success(fetch()) } catch (e: Exception) { Result.failure(e) }
            ui.post { render(r) }
        }
    }

    private fun get(path: String): JSONObject {
        val cookie = CookieManager.getInstance().getCookie(base) ?: throw IllegalStateException("login")
        val c = (URL(base + path).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Cookie", cookie)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Requested-With", "XMLHttpRequest")
        }
        val code = c.responseCode
        val body = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code in 300..399 || !body.trimStart().startsWith("{")) throw IllegalStateException("login")
        return JSONObject(body)
    }

    private fun fetch(): List<Client> {
        val clients = LinkedHashMap<Long, Client>()
        for (ex in listOf("LIVE AUTO", "PAPER TRADING")) {
            val q = "execution=" + URLEncoder.encode(ex, "UTF-8") + "&status=&exchange=&template_id=&broker_id=&user_id="
            var page = 1; var last = 1
            do {
                val d = get("/all-deployed/strategies/all?$q&page=$page").optJSONObject("data") ?: break
                val arr = d.optJSONArray("data") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    val u = s.optJSONObject("user") ?: continue
                    val id = u.optLong("id")
                    val c = clients.getOrPut(id) {
                        Client(id, u.optString("name").ifBlank { "Client $id" }, u.optString("email"),
                            "$base/users/detail/$id?type=deployments")
                    }
                    val st = s.optString("status")
                    if (ex == "LIVE AUTO") { c.live += st; c.capital += s.optDouble("capital", 0.0) } else c.paper += st
                }
                last = d.optJSONObject("pagination")?.optInt("last_page", 1) ?: 1
                page++
            } while (page <= last && page <= 40)
        }
        // Today's live trades and P&L per client.
        val stratUser = HashMap<Long, Long>()
        run {
            val q = "execution=LIVE%20AUTO&status=&exchange=&template_id=&broker_id=&user_id="
            var page = 1; var last = 1
            do {
                val d = get("/all-deployed/summary/all?$q&page=$page").optJSONObject("data") ?: break
                val ss = d.optJSONObject("summary_strategy")
                val sd = ss?.optJSONArray("data") ?: JSONArray()
                for (i in 0 until sd.length()) sd.optJSONObject(i)?.let { stratUser[it.optLong("id")] = it.optLong("subscriber_id") }
                val cp = d.optJSONArray("combined_position") ?: JSONArray()
                for (i in 0 until cp.length()) {
                    val p = cp.optJSONObject(i) ?: continue
                    val uid = stratUser[p.optLong("strategy_id")] ?: continue
                    clients[uid]?.let { it.tradedToday = true; it.pnlToday += p.optDouble("pnl", 0.0) }
                }
                last = ss?.optInt("last_page", 1) ?: 1
                page++
            } while (page <= last && page <= 40)
        }
        return clients.values.toList()
    }

    private fun render(r: Result<List<Client>>) {
        body.removeAllViews()
        body.addView(button("All sign-ups (portal Users page)", outlined = true) { open("$base/users") })
        val list = r.getOrElse {
            body.addView(text(if (it.message == "login") "Please log in to the admin portal on the Dashboard tab, then come back."
            else "Could not load: ${it.message}", 14f, colorId = R.color.loss_dark, top = 10))
            body.addView(button("Retry") { load() })
            return
        }
        val active = list.filter { it.live.isNotEmpty() && it.activeLive }
            .sortedWith(compareByDescending<Client> { it.error }.thenByDescending { it.tradedToday }.thenByDescending { it.pnlToday })
        val liveIdle = list.filter { it.live.isNotEmpty() && !it.activeLive }.sortedBy { it.name.lowercase() }
        val paperOnly = list.filter { it.live.isEmpty() }.sortedBy { it.name.lowercase() }

        var n = 0
        fun section(title: String, items: List<Client>) {
            body.addView(text("$title (${items.size})", 13f, true, R.color.brand, 16))
            if (items.isEmpty()) body.addView(text("None", 12.5f, colorId = R.color.muted, top = 4))
            items.forEach { c ->
                n++
                val (card, b) = card(when {
                    c.error -> R.color.loss
                    c.tradedToday -> R.color.profit
                    else -> R.color.line
                })
                b.addView(text("#$n   ${c.name}", 15.5f, true))
                if (c.email.isNotBlank()) b.addView(text(c.email, 12f, colorId = R.color.muted, top = 2))
                val live = c.live.groupingBy { it }.eachCount().entries.joinToString(" · ") { "${it.key} ${it.value}" }
                if (c.live.isNotEmpty()) b.addView(text("LIVE: $live", 12.5f, colorId = if (c.error) R.color.loss_dark else R.color.ink, top = 4))
                if (c.paper.isNotEmpty()) b.addView(text("Paper: ${c.paper.size} strategies", 12f, colorId = R.color.muted, top = 2))
                if (c.tradedToday) b.addView(text("Traded today · P&L ${Fmt.inr(c.pnlToday)}", 13f, true,
                    if (c.pnlToday >= 0) R.color.profit_dark else R.color.loss_dark, 4))
                card.isClickable = true
                card.setOnClickListener { open(c.url) }
                body.addView(card)
            }
        }
        section("🟢 LIVE – active clients", active)
        section("⏸ LIVE – paused / blocked / exited", liveIdle)
        section("📝 Paper trading only", paperOnly)
    }

    private fun open(url: String) {
        startActivity(Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_URL, url)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }
}
