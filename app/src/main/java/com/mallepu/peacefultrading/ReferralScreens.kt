package com.mallepu.peacefultrading

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONObject
import java.util.concurrent.Executors

/** Small helpers shared by the two referral screens. */
abstract class SimpleScreen : AppCompatActivity() {
    protected val ui = Handler(Looper.getMainLooper())
    protected val io = Executors.newSingleThreadExecutor()
    protected lateinit var body: LinearLayout

    protected fun build(title: String) {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(color(R.color.surface)) }
        root.addView(MaterialToolbar(this).apply {
            this.title = title
            setTitleTextColor(color(R.color.white))
            setBackgroundColor(color(R.color.brand_deep))
            setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            navigationIcon?.setTint(color(R.color.white))
            setNavigationOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, dp(56)))
        val scroll = ScrollView(this)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(32)) }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (!(application as MfsApp).unlocked) startActivity(Intent(this, LockActivity::class.java).putExtra("relock", true))
    }

    protected fun text(t: CharSequence, size: Float = 14f, bold: Boolean = false, colorId: Int = R.color.ink, top: Int = 0) =
        TextView(this).apply {
            text = t; textSize = size; setTextColor(color(colorId)); setPadding(0, dp(top), 0, 0)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    protected fun card(stroke: Int = R.color.line): Pair<MaterialCardView, LinearLayout> {
        val c = MaterialCardView(this).apply {
            radius = dp(14).toFloat(); cardElevation = 0f; strokeWidth = dp(1); strokeColor = color(stroke)
            setCardBackgroundColor(color(R.color.white))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)) }
        c.addView(box)
        return c to box
    }

    protected fun button(t: String, outlined: Boolean = false, click: () -> Unit) =
        (if (outlined) MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle) else MaterialButton(this)).apply {
            text = t; isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
            setOnClickListener { click() }
        }

    protected fun step(ok: Boolean, label: String) = text((if (ok) "✅  " else "⏳  ") + label, 13f, colorId = if (ok) R.color.profit_dark else R.color.muted, top = 2)

    protected fun color(id: Int) = ContextCompat.getColor(this, id)
    protected fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}

/* ======================= Admin: automatic referral rewards ======================= */

class AdminReferralsActivity : SimpleScreen() {
    private val sheetUrl = "https://docs.google.com/spreadsheets/d/1yHHc9C0San2I543soI9VkJ6Dh4NLhQOOMgVxUdNsO4w/edit"
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build("Referral rewards (auto)")
        showLast(getString(R.string.please_wait))
        loadOffer()
    }

    private var amount = 500

    private fun loadOffer() {
        io.execute {
            val cfg = ConsentApi.call(JSONObject().put("action", "refConfig").put("key", ReferralEngine.KEY))
            if (cfg.optInt("amount") > 0) amount = cfg.optInt("amount")
            ui.post {
                if (cfg.optBoolean("ok")) ReferralEngine.schedule(this, cfg.optString("checkTime", "10:00"))
                showLast(offerLine(cfg))
            }
        }
    }

    private fun offerLine(cfg: JSONObject): String = if (!cfg.optBoolean("ok")) "Could not read the offer settings."
    else buildString {
        append(if (cfg.optBoolean("active")) "🟢 Offer ON" else "🔴 Offer OFF")
        append("  ·  ₹").append(cfg.optInt("amount")).append(" per referred client\n")
        append("From ").append(cfg.optString("start").ifBlank { "now" })
        append(" to ").append(cfg.optString("end").ifBlank { "no end date" })
        append("  ·  Broker: ").append(cfg.optString("broker"))
        append("\nDaily check at ").append(cfg.optString("checkTime", "10:00")).append(" IST")
        val cap = cfg.optInt("dailyCap"); append("  ·  Daily limit: ").append(if (cap > 0) "₹ ${cap * cfg.optInt("amount")} ($cap)" else "none")
    }

    private var offerText = ""

    private fun showLast(offer: String) {
        if (offer != getString(R.string.please_wait)) offerText = offer
        body.removeAllViews()
        val (oc, ob) = card(R.color.brand_light)
        ob.addView(text("Offer settings", 15f, true))
        ob.addView(text(offerText.ifBlank { offer }, 13f, colorId = R.color.muted, top = 4))
        ob.addView(text("Change amount, dates, broker, limits or hide a referrer's list in the \"Referral Offer\" tab of the Google Sheet.", 12f, colorId = R.color.muted, top = 6))
        ob.addView(button("Edit offer in Google Sheet", outlined = true) { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(sheetUrl))) })
        body.addView(oc)

        body.addView(button("Check now (no credit)", outlined = true) { run(dry = true) })
        body.addView(button("Run reward check now") {
            MaterialAlertDialogBuilder(this)
                .setTitle("Run reward check now?")
                .setMessage("Every referred client who has a Zebu broker connected, loaded wallet money and traded live will get the referrer credited once, as set in the Sheet.")
                .setPositiveButton("Run now") { _, _ -> run(dry = false) }
                .setNegativeButton("Cancel", null).show()
        })

        body.addView(button("➕ Map a client to a referrer") { mapDialog() })
        body.addView(text("For a client who joined without the referral link but was suggested by an existing client. Mapped clients get the same automatic checks and reward.", 12f, colorId = R.color.muted, top = 2))

        val last = ReferralEngine.last(this)
        val man = ReferralEngine.manual(this)
        // ---- By referrer: each client with the people they brought ----
        val groups = LinkedHashMap<String, MutableList<ReferralEngine.Item>>()
        last?.items?.forEach { groups.getOrPut(it.rid + "|" + it.rname) { mutableListOf() } += it }
        man.forEach { m -> if (last?.items?.none { it.uid == m.uid } != false) groups.getOrPut(m.rid + "|" + m.rname) { mutableListOf() } += ReferralEngine.Item(m.rid, m.rname, "", m.uid, m.uname, "mapped " + m.added, note = "Mapped by admin — checked at the next run") }
        if (groups.isNotEmpty()) {
            body.addView(text("👥 Referrals by client (${groups.size})", 16f, true, R.color.brand_deep, 16))
            groups.forEach { (k, list) ->
                val rid = k.substringBefore('|'); val rname = k.substringAfter('|')
                val (c, b) = card(R.color.brand_light)
                val got = list.count { it.reward.startsWith("CREDITED") }
                b.addView(text("$rname  ($rid)", 15f, true))
                b.addView(text("${list.size} referral(s) · $got rewarded", 12.5f, colorId = R.color.muted, top = 2))
                list.forEach { i ->
                    val mark = if (i.reward.startsWith("CREDITED")) "✅" else if (i.eligible) "🟢" else "⏳"
                    val mapped = man.any { it.uid == i.uid }
                    b.addView(text("$mark  ${i.uname} (${i.uid})" + (if (mapped) " · mapped" else "") + "\n     " + i.reward.ifBlank { "Not checked yet" }, 13f, top = 6))
                    if (mapped) b.addView(button("Remove mapping for ${i.uname}", outlined = true) {
                        MaterialAlertDialogBuilder(this).setTitle("Remove mapping?").setMessage("${i.uname} will no longer be counted under $rname. Rewards already credited stay in the ledger.")
                            .setPositiveButton("Remove") { _, _ -> ReferralEngine.removeManual(this, i.uid); showLast(offerText) }.setNegativeButton("Cancel", null).show()
                    })
                }
                b.addView(button("🎁 Give bonus to $rname now", outlined = true) { bonusDialog(rid, rname, list) })
                body.addView(c)
            }
        }

        body.addView(text(if (last == null) "No check has run yet." else "Last check: ${last.at}\n${last.message}", 13f, true, if (last?.ok == false) R.color.loss_dark else R.color.ink, 14))
        last?.items?.sortedBy { if (it.reward.startsWith("CHECK")) 0 else if (it.reward.startsWith("Eligible")) 1 else if (it.reward.startsWith("Waiting")) 2 else 3 }?.forEach { i ->
            val (c, b) = card(if (i.reward.startsWith("CHECK")) R.color.loss else if (i.eligible) R.color.profit else R.color.line)
            b.addView(text(i.uname + "  (" + i.uid + ")", 15f, true))
            b.addView(text("Referred by ${i.rname} (${i.rid})  ·  signed up ${i.signup}", 12f, colorId = R.color.muted, top = 2))
            b.addView(step(i.zebu, "Zebu broker connected"))
            b.addView(step(i.wallet, "Wallet loaded"))
            b.addView(step(i.traded, "Traded live"))
            b.addView(text("Reward: " + i.reward, 13f, true, if (i.reward.startsWith("CREDITED")) R.color.profit_dark else if (i.reward.startsWith("CHECK")) R.color.loss_dark else R.color.ink, 6))
            if (i.note.isNotBlank()) b.addView(text(i.note, 12f, colorId = R.color.muted, top = 2))
            if (i.reward.startsWith("CHECK")) {
                b.addView(button("Open referrer's ledger", outlined = true) {
                    startActivity(Intent(this, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_URL, "${MainActivity.ADMIN_BASE}/users/detail/${i.rid}?type=ledger")
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                })
                b.addView(button("I checked it — allow automatic check again", outlined = true) {
                    ReferralEngine.clearUncertain(this, i.uid); showLast(offerText)
                })
            }
            body.addView(c)
        }
    }

    private fun field(hint: String) = com.google.android.material.textfield.TextInputEditText(this).apply { this.hint = hint; setSingleLine() }

    private fun mapDialog() {
        val box = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val who = field("New client: email or user ID"); val by = field("Referred by (existing client): email or user ID"); val note = field("Note (optional, e.g. suggested our site)")
        box.addView(who); box.addView(by); box.addView(note)
        MaterialAlertDialogBuilder(this).setTitle("Map a client to a referrer").setView(box)
            .setPositiveButton("Find & map") { _, _ ->
                val q1 = who.text.toString(); val q2 = by.text.toString(); val n = note.text.toString().trim()
                body.addView(text("Finding both clients…", 13f, true, R.color.brand, 10), 0)
                io.execute {
                    val res = try { Pair(ReferralEngine.findClient(q1), ReferralEngine.findClient(q2)) } catch (e: Exception) { null }
                    ui.post {
                        val a = res?.first; val r = res?.second
                        when {
                            res == null -> { toast("Admin login needed: open the Dashboard tab, log in, then try again."); showLast(offerText) }
                            a == null -> { toast("New client not found: $q1"); showLast(offerText) }
                            r == null -> { toast("Referrer not found: $q2"); showLast(offerText) }
                            a.first == r.first -> { toast("A client can't refer themselves."); showLast(offerText) }
                            else -> MaterialAlertDialogBuilder(this).setTitle("Confirm mapping")
                                .setMessage("${a.second} (${a.first}, ${a.third})\nwill be counted as referred by\n${r.second} (${r.first}, ${r.third}).\n\nWhen ${a.second} has Zebu connected, wallet loaded and a live trade, ${r.second} gets the referral reward automatically, with ${a.second}'s name in the ledger note.")
                                .setPositiveButton("Map") { _, _ -> ReferralEngine.addManual(this, ReferralEngine.Manual(r.first, r.second, a.first, a.second, n, ReferralEngine.today())); toast("Mapped ✓"); showLast(offerText) }
                                .setNegativeButton("Cancel") { _, _ -> showLast(offerText) }.show()
                        }
                    }
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun bonusDialog(rid: String, rname: String, list: List<ReferralEngine.Item>) {
        val box = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val amt = field("Amount (₹)").apply { setText(amount.toString()); inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        val forWho = field("For which client (name shown in the ledger)").apply { setText(list.firstOrNull { !it.reward.startsWith("CREDITED") }?.uname ?: "") }
        box.addView(amt); box.addView(forWho)
        MaterialAlertDialogBuilder(this).setTitle("Give bonus to $rname").setView(box)
            .setPositiveButton("Continue") { _, _ ->
                val a = amt.text.toString().toIntOrNull() ?: 0; val nm = forWho.text.toString().trim()
                if (a <= 0 || nm.isBlank()) { toast("Enter an amount and the client's name."); return@setPositiveButton }
                val uid = list.firstOrNull { it.uname.equals(nm, true) }?.uid.orEmpty()
                MaterialAlertDialogBuilder(this).setTitle("Credit ₹$a to $rname?")
                    .setMessage("₹$a will be added to $rname's wallet ($rid) now, with the note \"referral bonus for $nm\". $rname can see it in their wallet ledger. This can't be undone from the app.")
                    .setPositiveButton("Credit ₹$a") { _, _ ->
                        body.addView(text("Crediting…", 13f, true, R.color.brand, 10), 0)
                        io.execute {
                            val ok = try { ReferralEngine.bonus(rid, a, nm, uid) } catch (e: Exception) { false }
                            ui.post { toast(if (ok) "₹$a credited to $rname ✓" else "Not confirmed — please check $rname's ledger before trying again."); showLast(offerText) }
                        }
                    }.setNegativeButton("Cancel", null).show()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun toast(m: String) = android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_LONG).show()

    private fun run(dry: Boolean) {
        if (busy) return
        busy = true
        body.addView(text(if (dry) "Checking all referrals…" else "Running reward check…", 13f, true, R.color.brand, 10), 3)
        io.execute {
            ReferralEngine.run(applicationContext, dry)
            ui.post { busy = false; showLast(offerText) }
        }
    }
}

/* ======================= Client: my referrals ======================= */

class ReferralsActivity : SimpleScreen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build("My Referrals")
        body.addView(text(getString(R.string.please_wait), 14f))
        val email = Prefs.consentEmail(this)
        io.execute {
            val r = ConsentApi.call(JSONObject().put("action", "refMine").put("email", email))
            ui.post { render(r) }
        }
    }

    private fun render(r: JSONObject) {
        body.removeAllViews()
        val hidden = r.optBoolean("hidden")
        getSharedPreferences("mfs_prefs", MODE_PRIVATE).edit().putBoolean("ref_hidden", hidden).apply()

        if (r.optBoolean("active") && r.optString("offerText").isNotBlank()) {
            val (c, b) = card(R.color.brand_light)
            b.addView(text("🎁  Referral offer", 15f, true))
            b.addView(text(r.optString("offerText"), 13f, colorId = R.color.muted, top = 4))
            body.addView(c)
        }

        if (hidden) {
            val (c, b) = card()
            b.addView(text("Your referral rewards are active ✅", 15f, true))
            b.addView(text("Rewards for your referrals are added to your wallet automatically. For details, please contact us.", 13f, colorId = R.color.muted, top = 4))
            b.addView(button("WhatsApp us", outlined = true) { open(Uri.parse(MainActivity.WHATSAPP)) })
            body.addView(c)
            return
        }

        body.addView(button("Share my referral link") {
            startActivity(Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_URL, "${MainActivity.BASE}/referral")
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        })

        val items = r.optJSONArray("items")
        val n = items?.length() ?: 0
        body.addView(text(if (n == 0) "No referrals yet. Share your link — your friends appear here after they sign up (updated every morning)."
        else "People you referred ($n)" + (r.optString("updated").takeIf { it.isNotBlank() }?.let { "  ·  updated $it" } ?: ""), 13f, true, top = 14))
        for (k in 0 until n) {
            val o = items!!.getJSONObject(k)
            val rewarded = o.optString("reward").startsWith("CREDITED")
            val (c, b) = card(if (rewarded) R.color.profit else R.color.line)
            b.addView(text(o.optString("name"), 15f, true))
            b.addView(text("Signed up " + o.optString("signup"), 12f, colorId = R.color.muted, top = 2))
            b.addView(step(o.optBoolean("zebu"), "Account with Zebu connected"))
            b.addView(step(o.optBoolean("wallet"), "Wallet funds added"))
            b.addView(step(o.optBoolean("traded"), "Started trading"))
            b.addView(text(if (rewarded) "🎉 Reward added to your wallet" else "Reward after all 3 steps", 13f, true,
                if (rewarded) R.color.profit_dark else R.color.muted, 6))
            body.addView(c)
        }
    }

    private fun open(u: Uri) = try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) { }
}
