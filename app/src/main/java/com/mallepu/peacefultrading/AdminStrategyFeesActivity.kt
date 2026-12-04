package com.mallepu.peacefultrading

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * MFS ADMIN app only. Every client strategy request (from the app and website builder):
 * status, strategy link, fee paid-until, and a one-tap fee debit from the client's wallet.
 * Fees are taken only from the client's own added money (Razorpay top-ups), never from
 * bonus / referral credit, and each debit is confirmed by the admin before it is made.
 */
class AdminStrategyFeesActivity : SimpleScreen() {
    private val ist = TimeZone.getTimeZone("Asia/Kolkata")
    private var createFee = 975
    private var marketFee = 975
    private var trialDays = 1
    private var statuses = listOf("NEW", "BUILDING", "PAPER TESTING", "READY", "LIVE", "PAUSED - FEE DUE", "TERMINATED")

    data class Wallet(val uid: String, val balance: Double, val main: Double, val refs: List<String>)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build("📋 Client strategies & fees")
        load()
    }

    private fun load() {
        body.removeAllViews()
        body.addView(text(getString(R.string.please_wait), 13f, colorId = R.color.muted))
        io.execute {
            val r = ConsentApi.call(JSONObject().put("action", "stratAdmin").put("key", ReferralEngine.KEY))
            ui.post { show(r) }
        }
    }

    private fun show(r: JSONObject) {
        body.removeAllViews()
        if (!r.optBoolean("ok")) {
            body.addView(text("Could not load requests: ${r.optString("error", "check internet")}", 14f, colorId = R.color.loss))
            body.addView(button("Try again") { load() }); return
        }
        createFee = r.optInt("createFee", createFee); marketFee = r.optInt("marketFee", marketFee); trialDays = r.optInt("trialDays", trialDays)
        r.optJSONArray("statuses")?.let { a -> statuses = (0 until a.length()).map { a.getString(it) } }
        val list = r.optJSONArray("list")
        val n = list?.length() ?: 0
        body.addView(text("Current fees (edit in the Sheet → Builder Settings): creation ₹$createFee / strategy / month, marketplace ₹$marketFee / month, free while building and paper trading — fee starts at go-live.\n" +
            "Fees are taken only from money the client added (Razorpay), not bonus/referral credit. You confirm every debit.", 12.5f, colorId = R.color.muted))
        body.addView(button("↻ Refresh", outlined = true) { load() })
        if (n == 0) { body.addView(text("No strategy requests yet.", 14f, true, top = 12)); return }
        val today = day(Date())
        for (i in 0 until n) {
            val o = list!!.getJSONObject(i)
            val due = dueText(o, today)
            val (c, b) = card(if (due.second) R.color.loss else R.color.line)
            b.addView(text(o.optString("strategy"), 15f, true, R.color.brand_deep))
            b.addView(text("${o.optString("name")} · ${o.optString("email")} · ${o.optString("mobile")}", 12.5f, colorId = R.color.muted, top = 2))
            b.addView(text("Status: ${o.optString("status")}   ·   ${o.optString("plan")}   ·   ID ${o.optString("rid")}", 13f, true, top = 4))
            b.addView(text("Requested ${o.optString("date")}" + (if (o.optString("paidUntil").isNotBlank()) "   ·   Paid until ${o.optString("paidUntil")}" else ""), 12.5f, top = 2))
            b.addView(text(due.first, 12.5f, true, if (due.second) R.color.loss else R.color.profit_dark, top = 2))
            b.addView(text("${o.optString("instrument")} · ${o.optString("timeframe")}\nMain: ${o.optString("main")}" +
                (if (o.optString("confirms").isNotBlank()) "\nConfirm: ${o.optString("confirms")}" else "") + "\n${o.optString("setup")}", 11.5f, colorId = R.color.muted, top = 4))
            if (o.optString("notes").isNotBlank()) b.addView(text("Client notes: ${o.optString("notes")}", 12f, colorId = R.color.ink, top = 4))
            if (o.optString("setup").contains("PYTHON CODE REQUESTED")) b.addView(text("🐍 Client asked for Python code" + (if (o.optString("code").isBlank()) " — not added yet" else " — added"), 12.5f, true, R.color.brand, top = 4))
            if (o.optBoolean("archived") && o.optString("status") != "DELETED BY CLIENT") b.addView(text("🗄 Archived by the client (hidden from their main list)", 12f, colorId = R.color.muted, top = 2))
            if (o.optString("feeLog").isNotBlank()) b.addView(text("Fee log:\n${o.optString("feeLog")}", 11.5f, colorId = R.color.ink, top = 4))
            b.addView(button("💳 Take monthly fee from wallet (₹${amount(o)})") { checkFee(o) })
            b.addView(button("✏️ Change status", outlined = true) {
                MaterialAlertDialogBuilder(this).setTitle("Status for ${o.optString("strategy")}")
                    .setItems(statuses.toTypedArray()) { _, k -> update(o.optString("rid"), JSONObject().put("status", statuses[k])) }.show()
            })
            b.addView(button(if (o.optString("link").isBlank()) "🔗 Add strategy link (client sees it in My Strategies)" else "🔗 Change strategy link", outlined = true) {
                val e = EditText(this).apply { inputType = InputType.TYPE_TEXT_VARIATION_URI; setText(o.optString("link")); hint = "https://mallepufinancialsolutions.com/…" }
                MaterialAlertDialogBuilder(this).setTitle("Strategy link").setView(e)
                    .setPositiveButton("Save") { _, _ ->
                        val v = e.text.toString().trim()
                        if (v.isNotEmpty() && !v.startsWith("https://")) { toast("The link must start with https://"); return@setPositiveButton }
                        update(o.optString("rid"), JSONObject().put("link", v))
                    }.setNegativeButton("Cancel", null).show()
            })
            if (o.optString("link").startsWith("https://")) b.addView(button("👁 Open strategy", outlined = true) { openUrl(o.optString("link")) })
            val cfee = o.optString("codeFee").replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0
            if (cfee > 0) b.addView(button("💳 Take one-time coding fee (₹$cfee)") { takeCodeFee(o, cfee) })
            b.addView(button(if (o.optString("code").isBlank()) "🐍 Add Python code / notes for this client" else "🐍 Edit Python code / notes (client sees it)", outlined = true) { codeDialog(o) })
            b.addView(button("📒 Open client's wallet ledger", outlined = true) {
                busy("Finding client…") { val uid = findUser(o.optString("email")); ui.post { if (uid == null) notFound(o) else openUrl("${MainActivity.ADMIN_BASE}/users/detail/$uid?type=ledger") } }
            })
            body.addView(c)
        }
    }

    private fun codeDialog(o: JSONObject) {
        val box = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(dp(18), dp(6), dp(18), 0) }
        val code = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setText(o.optString("code")); hint = "Paste the Python code or notes here"; minLines = 6; maxLines = 14
            typeface = android.graphics.Typeface.MONOSPACE; textSize = 12f
        }
        val fee = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText(o.optString("codeFee")); hint = "Coding fee ₹ (optional, shown to client)" }
        box.addView(code); box.addView(fee)
        MaterialAlertDialogBuilder(this).setTitle("Code for ${o.optString("strategy")}").setView(box)
            .setPositiveButton("Save") { _, _ -> update(o.optString("rid"), JSONObject().put("code", code.text.toString()).put("codeFee", fee.text.toString().trim())
                .put("feeLog", "Code/notes " + (if (code.text.isBlank()) "removed" else "added") + (if (fee.text.isNotBlank()) " (coding fee ₹${fee.text.toString().trim()})" else ""))) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun takeCodeFee(o: JSONObject, fee: Int) {
        busy("Checking the client's wallet…") {
            val uid = findUser(o.optString("email"))
            if (uid == null) { ui.post { notFound(o) }; return@busy }
            val w = wallet(uid)
            ui.post {
                val tag = "[${o.optString("rid")} CODE]"
                val ref = "Custom Python coding fee - ${o.optString("strategy").take(40)} $tag"
                when {
                    w.refs.any { it.contains(tag) } -> MaterialAlertDialogBuilder(this).setTitle("Already taken").setMessage("The coding fee for this strategy is already in the client's wallet ledger.").setPositiveButton("OK", null).show()
                    w.main + 0.001 < fee -> MaterialAlertDialogBuilder(this).setTitle("Not enough added money").setMessage("Money the client added: ₹${fmt(w.main)}. They need to add ₹${fmt(fee - w.main)} more (bonus/referral credit can't be used).").setPositiveButton("OK", null).show()
                    else -> MaterialAlertDialogBuilder(this).setTitle("Take ₹$fee coding fee?")
                        .setMessage("Client: ${o.optString("name")} (user ${w.uid})\nMoney the client added: ₹${fmt(w.main)}\n\nShows in their wallet as:\n\"$ref\"\n\nNon-refundable once paid.")
                        .setPositiveButton("Debit ₹$fee") { _, _ ->
                            busy("Debiting…") {
                                val ok = debit(w.uid, fee, ref)
                                ConsentApi.call(JSONObject().put("action", "stratUpdate").put("key", ReferralEngine.KEY).put("rid", o.optString("rid"))
                                    .put("feeLog", if (ok) "Coding fee ₹$fee debited from wallet" else "Coding fee debit FAILED or unconfirmed — check the ledger"))
                                ui.post { toast(if (ok) "Coding fee ₹$fee taken ✅" else "Could not confirm the debit — check the ledger"); load() }
                            }
                        }.setNegativeButton("Cancel", null).show()
                }
            }
        }
    }

    /* ---------------- fees ---------------- */

    private fun amount(o: JSONObject) = createFee + if (o.optString("plan").contains("market", true)) marketFee else 0

    private fun parseDay(s: String): Date? = try { SimpleDateFormat("dd-MMM-yyyy", Locale.US).apply { timeZone = ist }.parse(s) } catch (_: Exception) { null }
    private fun day(d: Date) = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = ist }.format(d)
    private fun nice(d: Date) = SimpleDateFormat("dd MMM yy", Locale.US).apply { timeZone = ist }.format(d)

    private fun dueText(o: JSONObject, today: String): Pair<String, Boolean> {
        val st = o.optString("status")
        if (st == "TERMINATED") return "Terminated — no fee" to false
        if (st == "DELETED BY CLIENT") return "🗑 Deleted by the client — stop it on the platform if deployed" to true
        val paid = parseDay(o.optString("paidUntil"))
        if (paid != null) return if (day(paid) >= today) (if (st == "LIVE REQUESTED") "🚀 Client asked to go live again — valid until ${nice(paid)}" to true else "✅ Valid until ${nice(paid)} (fee paid)" to false) else "⚠️ Validity expired ${nice(paid)} — fee due; pause the strategy until paid" to true
        return when (st) {
            "LIVE REQUESTED" -> "🚀 Client asked to go live — take the first monthly fee, then switch it live on the platform" to true
            "LIVE", "PAUSED - FEE DUE" -> "⚠️ Live without a paid fee — take the fee or pause it" to true
            else -> "No MFS fee yet — building / paper trading (platform charge ₹100/day per strategy at 1x applies when deployed)" to false
        }
    }

    private fun checkFee(o: JSONObject) {
        busy("Checking the client's wallet…") {
            val uid = findUser(o.optString("email"))
            if (uid == null) { ui.post { notFound(o) }; return@busy }
            val w = wallet(uid)
            ui.post { confirmFee(o, w) }
        }
    }

    private fun confirmFee(o: JSONObject, w: Wallet) {
        val now = Date()
        val paid = parseDay(o.optString("paidUntil"))
        val start = if (paid != null && paid.after(now)) Calendar.getInstance(ist).apply { time = paid; add(Calendar.DAY_OF_MONTH, 1) }.time else now
        val end = Calendar.getInstance(ist).apply { time = start; add(Calendar.MONTH, 1); add(Calendar.DAY_OF_MONTH, -1) }.time
        val tag = "[${o.optString("rid")} ${day(start)}]"
        val market = o.optString("plan").contains("market", true)
        val total = amount(o)
        val name = o.optString("strategy").take(40)
        val period = "${nice(start)} to ${nice(end)}"
        val parts = mutableListOf("Strategy creation fee - $name - $period $tag" to createFee)
        if (market) parts += "Marketplace promotion fee - $name - $period $tag" to marketFee
        if (w.refs.any { it.contains(tag) }) {
            MaterialAlertDialogBuilder(this).setTitle("Already taken").setMessage("The fee for $period is already in this client's wallet ledger.").setPositiveButton("OK", null).show(); return
        }
        val msg = "Client: ${o.optString("name")} (user ${w.uid})\nWallet balance: ₹${fmt(w.balance)}\nMoney the client added (usable for fees): ₹${fmt(w.main)}\n\n" +
            parts.joinToString("\n") { "• ₹${it.second}  ${it.first.substringBefore(" - ")}" } + "\nTotal: ₹$total for $period\n\nIt shows in the client's wallet as:\n" + parts.joinToString("\n") { "\"${it.first}\"" }
        if (w.main + 0.001 < total) {
            MaterialAlertDialogBuilder(this).setTitle("Not enough added money")
                .setMessage(msg + "\n\nThe client needs to add ₹${fmt(total - w.main)} to the wallet (Razorpay) first. Bonus/referral credit can't be used for this fee.")
                .setPositiveButton("Mark PAUSED - FEE DUE") { _, _ -> update(o.optString("rid"), JSONObject().put("status", "PAUSED - FEE DUE").put("feeLog", "Fee due ₹$total — not enough added money (₹${fmt(w.main)})")) }
                .setNegativeButton("Close", null).show()
            return
        }
        MaterialAlertDialogBuilder(this).setTitle("Take ₹$total from the wallet?").setMessage(msg + "\n\nFees are non-refundable once paid.")
            .setPositiveButton("Debit ₹$total") { _, _ ->
                busy("Debiting…") {
                    val ok = parts.all { debit(w.uid, it.second, it.first) }
                    val upd = JSONObject().put("feeLog", (if (ok) "Debited ₹$total from wallet for $period" else "Debit FAILED or unconfirmed for $period — check the ledger"))
                    if (ok) {
                        upd.put("paidUntil", SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = ist }.format(end))
                        if (o.optString("status") in listOf("PAUSED - FEE DUE", "LIVE REQUESTED")) upd.put("status", "LIVE")
                    }
                    ConsentApi.call(upd.put("action", "stratUpdate").put("key", ReferralEngine.KEY).put("rid", o.optString("rid")))
                    ui.post {
                        MaterialAlertDialogBuilder(this).setTitle(if (ok) "Fee taken ✅" else "Please check")
                            .setMessage(if (ok) "₹$total debited. Valid until ${nice(end)}.\n\nNow switch the strategy live on the platform for this client (status is set to LIVE here)." else "The debit could not be confirmed in the ledger. Open the client's wallet ledger to check before trying again.")
                            .setPositiveButton("OK") { _, _ -> load() }.show()
                    }
                }
            }.setNegativeButton("Cancel", null).show()
    }

    /* ---------------- admin portal ---------------- */

    private fun cf(h: String): String = try {
        val k = h.substring(0, 2).toInt(16)
        (2 until h.length step 2).map { (h.substring(it, it + 2).toInt(16) xor k).toChar() }.joinToString("")
    } catch (_: Exception) { "" }

    /** Admin user id for a client email (scans the Users list; remembered on this phone). */
    private fun findUser(email: String): String? {
        val e = email.trim().lowercase()
        if (e.isBlank()) return null
        val prefs = getSharedPreferences("mfs_user_ids", MODE_PRIVATE)
        prefs.getString(e, null)?.let { return it }
        var p = 1
        val seen = HashSet<String>()
        while (p <= 60) {
            val d = ReferralEngine.page("/users?page=$p")
            var added = 0
            for (tr in d.select("table tbody tr")) {
                val id = ReferralEngine.txt(tr.child(0))
                if (!id.matches(Regex("\\d+")) || !seen.add(id)) continue
                added++
                val mail = tr.selectFirst("[data-cfemail]")?.attr("data-cfemail")?.let { cf(it) }
                    ?: Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+").find(ReferralEngine.txt(tr))?.value ?: continue
                prefs.edit().putString(mail.lowercase(), id).apply()
                if (mail.equals(e, true)) return id
            }
            if (added == 0 || d.select(".pagination a[href*=page=${p + 1}]").isEmpty()) break
            p++
        }
        return null
    }

    private fun num(s: String) = s.replace(Regex("[^0-9.\\-]"), "").toDoubleOrNull() ?: 0.0

    private fun wallet(uid: String): Wallet {
        val rows = ArrayList<List<String>>()
        val seen = HashSet<String>()
        var p = 1
        while (p <= 40) {
            val d = ReferralEngine.page("/users/detail/$uid?type=ledger&page=$p")
            var added = 0
            d.select("table tbody tr").forEach { tr ->
                val c = tr.children().map { ReferralEngine.txt(it) }
                if (c.size >= 7 && c[0].matches(Regex("\\d+")) && seen.add(c[0])) { rows += c; added++ }
            }
            if (added == 0 || d.select(".pagination a[href*=page=${p + 1}]").isEmpty()) break
            p++
        }
        var added = 0.0; var bonus = 0.0; var fees = 0.0; var other = 0.0
        rows.forEach { c ->
            val cr = num(c[4]); val dr = num(c[5])
            if (cr > 0) { if (c[1].contains("funds added", true) || c[1].contains("razorpay", true)) added += cr else bonus += cr }
            if (dr > 0) { if (Regex("Strategy creation fee|Marketplace promotion fee|Custom Python coding fee", RegexOption.IGNORE_CASE).containsMatchIn(c[3])) fees += dr else other += dr }
        }
        val balance = rows.firstOrNull()?.let { num(it[6]) } ?: 0.0
        // Platform charges use bonus credit first; MFS fees may only use the client's own added money.
        val main = (added - fees - maxOf(0.0, other - bonus)).coerceIn(0.0, maxOf(0.0, balance))
        return Wallet(uid, balance, main, rows.map { it[3] })
    }

    private fun debit(uid: String, amount: Int, reference: String): Boolean {
        val d = ReferralEngine.page("/users/detail/$uid?type=ledger")
        val form = d.selectFirst("form[action*=add/balance/$uid]") ?: return false
        val token = form.selectFirst("input[name=_token]")?.attr("value").orEmpty()
        val body = listOf("_token" to token, "reference" to reference, "type" to "debit", "amount" to amount.toString())
            .joinToString("&") { URLEncoder.encode(it.first, "UTF-8") + "=" + URLEncoder.encode(it.second, "UTF-8") }
        val c = ReferralEngine.open("/users/add/balance/$uid").apply {
            requestMethod = "POST"; doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Referer", "${MainActivity.ADMIN_BASE}/users/detail/$uid?type=ledger")
        }
        c.outputStream.use { it.write(body.toByteArray()) }
        c.responseCode
        c.disconnect()
        val tag = reference.substringAfterLast("[")
        return ReferralEngine.page("/users/detail/$uid?type=ledger").select("table tbody tr").any { tr ->
            val cells = tr.children().map { ReferralEngine.txt(it) }
            cells.size >= 6 && cells[3].contains(tag) && cells[3].startsWith(reference.substringBefore(" - ")) && num(cells[5]) > 0
        }
    }

    /* ---------------- helpers ---------------- */

    private fun update(rid: String, fields: JSONObject) {
        busy("Saving…") {
            val r = ConsentApi.call(fields.put("action", "stratUpdate").put("key", ReferralEngine.KEY).put("rid", rid))
            ui.post { if (r.optBoolean("ok")) load() else toast("Could not save: ${r.optString("error")}") }
        }
    }

    private fun busy(msg: String, work: () -> Unit) {
        val d = MaterialAlertDialogBuilder(this).setMessage(msg).setCancelable(false).show()
        io.execute {
            try { work() }
            catch (e: ReferralEngine.LoggedOut) { ui.post { toast("Admin login expired — please log in to the admin portal in this app and try again.") } }
            catch (e: Exception) { ui.post { toast("Error: ${e.message}") } }
            finally { ui.post { d.dismiss() } }
        }
    }

    private fun notFound(o: JSONObject) {
        MaterialAlertDialogBuilder(this).setTitle("Client not found")
            .setMessage("No admin portal user has the email ${o.optString("email")}. Check the email in the Sheet (Strategy Requests tab) — it must match the client's registered email.")
            .setPositiveButton("OK", null).show()
    }

    private fun openUrl(u: String) {
        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_URL, u)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    private fun toast(t: String) = android.widget.Toast.makeText(this, t, android.widget.Toast.LENGTH_LONG).show()
    private fun fmt(v: Double) = if (v % 1.0 == 0.0) String.format(Locale.US, "%,.0f", v) else String.format(Locale.US, "%,.2f", v)
}
