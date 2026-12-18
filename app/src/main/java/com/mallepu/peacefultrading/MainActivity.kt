package com.mallepu.peacefultrading

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import org.json.JSONObject
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * The full client portal inside the app, plus a live P&L chip and flash message.
 */
class MainActivity : AppCompatActivity() {

    companion object {
        const val ADMIN_BASE = "https://mallepu-admin.tradetron.tech"
        val BASE = if (BuildConfig.IS_ADMIN) ADMIN_BASE else PnlFetcher.BASE
        const val EXTRA_URL = "open_url"
        const val CONSENT_URL = "https://script.google.com/macros/s/AKfycbycGPDdmtiq6TiHC0WEAecBa-WcZWE-NRG7ThB4izxTNjNdOhPJSJ7dAPwKIgtlxiv5yQ/exec"
        const val WHATSAPP = "https://wa.me/919505789689"
    }

    private lateinit var web: WebView
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var progress: LinearProgressIndicator
    private lateinit var nav: BottomNavigationView
    private lateinit var pnlChip: TextView
    private lateinit var flashCard: MaterialCardView
    private lateinit var flashText: TextView
    private lateinit var offline: View
    private lateinit var tickerBar: View
    private lateinit var tickerLine1: TextView
    private lateinit var tickerLine2: TextView
    private var mobileJs: String? = null
    private var mobileCss: String? = null
    private var perfJs: String? = null
    private var dashJs: String? = null
    private var lowBalJs: String? = null
    @Volatile private var lastSnap: Snapshot? = null
    /** Set by the page: true only when the part being touched is scrolled to the very top. */
    @Volatile private var webAtTop = true

    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var lastPnl: Double? = null
    private var lastOpenCount = -1
    private var shownThisResume = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var navFromCode = false

    private val app get() = application as MfsApp

    private val fileChooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
        fileCallback = null
    }

    /** Broker login window: when it comes back to the MFS site, show that page here (token saved). */
    private val brokerLogin = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val back = r.data?.getStringExtra(BrokerLoginActivity.RESULT_URL)
        if (!back.isNullOrBlank()) web.loadUrl(back) else web.reload()
    }

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        PnlService.start(this)
    }

    private val poll = object : Runnable {
        override fun run() {
            refreshPnl()
            ui.postDelayed(this, if (Market.isOpen()) 30_000L else 5 * 60_000L)
        }
    }

    private val tickerPoll = object : Runnable {
        override fun run() {
            refreshTicker()
            ui.postDelayed(this, if (Market.isOpen()) 60_000L else 10 * 60_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        web = findViewById(R.id.web)
        swipe = findViewById(R.id.swipe)
        progress = findViewById(R.id.progress)
        nav = findViewById(R.id.bottomNav)
        pnlChip = findViewById(R.id.pnlChip)
        flashCard = findViewById(R.id.flashCard)
        flashText = findViewById(R.id.flashText)
        offline = findViewById(R.id.offlineView)
        tickerBar = findViewById(R.id.tickerBar)
        tickerLine1 = findViewById(R.id.tickerLine1)
        tickerLine2 = findViewById(R.id.tickerLine2)
        mobileJs = try { assets.open("mobile.js").bufferedReader().use { it.readText() } } catch (e: Exception) { null }
        web.addJavascriptInterface(ChartBridge(), "MFSApp")
        dashJs = try { assets.open("dashchart.js").bufferedReader().use { it.readText() } } catch (e: Exception) { null }
        lowBalJs = try { assets.open("lowbal.js").bufferedReader().use { it.readText() } } catch (e: Exception) { null }
        perfJs = try { assets.open("perf.js").bufferedReader().use { it.readText() } } catch (e: Exception) { null }
        mobileCss = try { assets.open("mfs-mobile.css").bufferedReader().use { it.readText() } } catch (e: Exception) { null }

        findViewById<View>(R.id.btnRetry).setOnClickListener { offline.visibility = View.GONE; web.reload() }
        findViewById<View>(R.id.btnSettings).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        pnlChip.setOnClickListener { go("$BASE/dashboard") }
        if (BuildConfig.IS_ADMIN) { nav.menu.clear(); nav.inflateMenu(R.menu.bottom_nav_admin); CrmEngine.schedule(this); AdminWatchService.start(this) }
        flashCard.setOnClickListener { hideFlash() }

        setupWeb()
        setupNav()

        swipe.setColorSchemeResources(R.color.brand)
        swipe.setOnChildScrollUpCallback { _, _ -> web.scrollY > 0 || !webAtTop || web.canScrollVertically(-1) }
        swipe.setOnRefreshListener { web.reload(); refreshPnl() }
        // Pull-to-refresh is off: the portal scrolls inside its own panels, so a scroll-up was read as "pull" and reloaded the page.
        swipe.isEnabled = false
        findViewById<View>(R.id.btnReload).setOnClickListener { progress.visibility = View.VISIBLE; web.reload(); refreshPnl() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else moveTaskToBack(true)
            }
        })

        val startUrl = intent.getStringExtra(EXTRA_URL) ?: "$BASE/dashboard"
        if (savedInstanceState != null) web.restoreState(savedInstanceState) else go(startUrl)
        if (!BuildConfig.IS_ADMIN) {
            askNotificationsThenStart()
            recheckConsent()
            if (!Lang.chosen(this)) ui.postDelayed({ if (!isFinishing) Lang.choose(this, firstTime = true) }, 600)
        } else {
            ReferralEngine.schedule(this)
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** If the terms changed (new version) or acceptance is missing, ask again before using the portal. */
    private fun recheckConsent() {
        if (!Prefs.consentOk(this)) { openConsent(); return }
        val email = Prefs.consentEmail(this); val mobile = Prefs.consentMobile(this)
        io.execute {
            val r = ConsentApi.call(org.json.JSONObject().put("action", "status").put("email", email).put("mobile", mobile))
            if (r.optBoolean("ok") && !r.optBoolean("accepted")) ui.post { Prefs.clearConsent(this); openConsent() }
        }
    }

    private fun openConsent() {
        startActivity(Intent(this, ConsentActivity::class.java))
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_URL)?.let { go(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        if (!app.unlocked) {
            startActivity(Intent(this, LockActivity::class.java).putExtra("relock", true))
            return
        }
        web.onResume()
        shownThisResume = false
        try { WalletCheck.ownerPopup(this) } catch (_: Exception) {}
        ui.removeCallbacks(poll)
        if (!BuildConfig.IS_ADMIN) ui.post(poll)
        ui.removeCallbacks(tickerPoll)
        if (Prefs.ticker(this)) ui.post(tickerPoll) else tickerBar.visibility = View.GONE
        injectMobile()
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(poll)
        ui.removeCallbacks(tickerPoll)
        web.onPause()
        CookieManager.getInstance().flush()
    }

    /* ---------------- Web portal ---------------- */

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWeb() {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            setSupportZoom(false)
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = true
            userAgentString = "$userAgentString MFSApp/1.0"
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val url = req.url
                val scheme = url.scheme ?: return false
                if (!BuildConfig.IS_ADMIN && url.path?.startsWith("/referral") == true &&
                    getSharedPreferences("mfs_prefs", MODE_PRIVATE).getBoolean("ref_hidden", false)
                ) {
                    startActivity(Intent(this@MainActivity, ReferralsActivity::class.java)); return true
                }
                if (scheme == "http" || scheme == "https") {
                    // Broker login / token generation and other outside pages: open full-screen with zoom.
                    if (!BrokerLoginActivity.isPortal(url.host) && req.isForMainFrame) {
                        brokerLogin.launch(Intent(this@MainActivity, BrokerLoginActivity::class.java).putExtra(BrokerLoginActivity.EXTRA_URL, url.toString()))
                        return true
                    }
                    return false
                }
                return openExternal(url)
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                progress.visibility = View.VISIBLE
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                injectMobile()
            }

            override fun onPageFinished(view: WebView, url: String) {
                progress.visibility = View.GONE
                swipe.isRefreshing = false
                CookieManager.getInstance().flush()
                syncNav(url)
                injectMobile()
                if (url.contains("/dashboard") && !BuildConfig.IS_ADMIN) refreshPnl()
            }

            override fun onReceivedError(view: WebView, req: WebResourceRequest, err: WebResourceError) {
                if (req.isForMainFrame) {
                    offline.visibility = View.VISIBLE
                    swipe.isRefreshing = false
                }
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                progress.setProgressCompat(p, true)
                if (p >= 100) progress.visibility = View.GONE
            }

            override fun onShowFileChooser(
                view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = cb
                return try {
                    fileChooser.launch(params.createIntent()); true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null; false
                }
            }
        }
        web.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val name = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val req = DownloadManager.Request(Uri.parse(url))
                    .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url) ?: "")
                    .addRequestHeader("User-Agent", userAgent)
                    .setMimeType(mimeType)
                    .setTitle(name)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                getSystemService(DownloadManager::class.java).enqueue(req)
                Toast.makeText(this, getString(R.string.downloading, name), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                openExternal(Uri.parse(url))
            }
        }
    }

    /** Lets the positions list open a native chart when the instrument name is tapped. */
    inner class ChartBridge {
        @android.webkit.JavascriptInterface
        fun atTop(v: Boolean) { webAtTop = v }

        @android.webkit.JavascriptInterface
        fun chart(text: String?) {
            val t = (text ?: "").substringBefore("IV:").trim().take(80)
            if (!t.matches(Regex("[A-Za-z0-9 _.\\-]{3,80}"))) return
            ui.post { ChartActivity.open(this@MainActivity, t.replace(Regex("\\s+"), "_")) }
        }

        /** Data for the small in-box chart: today's premium line, entry, LTP and the index line. */
        @android.webkit.JavascriptInterface
        fun chartData(id: String?, ins: String?) {
            val rid = (id ?: "").takeIf { it.matches(Regex("[a-z0-9]{3,40}")) } ?: return
            val instrument = (ins ?: "").takeIf { it.matches(Regex("[A-Za-z0-9 _.\\-]{3,80}")) } ?: return
            io.execute {
                val o = JSONObject().put("ins", instrument)
                try {
                    val legs = ArrayList<JSONObject>()
                    lastSnap?.raw?.optJSONArray("combined_position")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { if (TickStore.key(it.optString("Instrument")) == TickStore.key(instrument)) legs += it } }
                    val entry = legs.firstOrNull { it.optString("condition_type").equals("Entry", true) } ?: legs.firstOrNull()
                    o.put("entry", entry?.optDouble("entry_price", entry.optDouble("price", 0.0)) ?: 0.0)
                    o.put("ltp", legs.maxByOrNull { it.optString("entry_date") }?.optDouble("ltp", 0.0) ?: 0.0)
                    o.put("pnl", legs.sumOf { it.optDouble("pnl", 0.0).let { v -> if (v.isNaN()) 0.0 else v } })
                    val ticks = TickStore.get(instrument).map { it.second }
                    val step = maxOf(1, ticks.size / 120)
                    o.put("prem", org.json.JSONArray(ticks.filterIndexed { i, _ -> i % step == 0 || i == ticks.size - 1 }))
                    val (sym, name) = ChartData.underlyingSymbol(instrument)
                    o.put("idxName", name)
                    o.put("idx", org.json.JSONArray(ChartData.candles(sym, "5m", "1d").map { it.c }))
                } catch (_: Exception) { }
                ui.post { web.evaluateJavascript("window.__mfsChartCb&&window.__mfsChartCb(${JSONObject.quote(rid)},$o)", null) }
            }
        }

        @android.webkit.JavascriptInterface
        fun builder() {
            ui.post { startActivity(Intent(this@MainActivity, StrategyBuilderActivity::class.java)) }
        }

        @android.webkit.JavascriptInterface
        fun myStrategies() {
            ui.post { go(MyProfile.myStrategiesUrl(this@MainActivity)) }
        }
    }

    /** Phone-friendly layout for the portal (cards instead of wide tables, folded banner). */
    private fun injectMobile() {
        val js = mobileJs ?: return
        val url = web.url ?: return
        if (!url.contains("mallepufinancialsolutions.com") && !url.contains("mallepu-admin.tradetron.tech")) return
        val css = if (Prefs.cards(this)) (mobileCss ?: "") else ""
        web.evaluateJavascript("window.__mfsCards=${Prefs.cards(this)};window.__mfsCss=${JSONObject.quote(css)};$js", null)
        // Strategy performance panel + badges while the client is choosing strategies.
        if (!BuildConfig.IS_ADMIN && url.contains("/strategies")) perfJs?.let {
            web.evaluateJavascript("window.__mfsLang=${JSONObject.quote(Lang.current())};$it", null)
        }
        if (!BuildConfig.IS_ADMIN && url.contains("/dashboard")) injectDashCharts()
        // Low wallet balance bar + once-a-day popup (same script the website loads).
        if (!BuildConfig.IS_ADMIN) lowBalJs?.let { web.evaluateJavascript("window.__mfsLang=${JSONObject.quote(Lang.current())};$it", null) }
        webAtTop = true
    }

    /** Small "📈 Chart" button inside each running strategy box on the Dashboard (data from today's positions). */
    private fun injectDashCharts() {
        val js = dashJs ?: return
        val raw = lastSnap?.raw ?: return
        val names = HashMap<Long, String>()
        val ss = raw.optJSONArray("summary_strategy")
        for (i in 0 until (ss?.length() ?: 0)) ss?.optJSONObject(i)?.let { names[it.optLong("id")] = it.optString("template_name").trim().lowercase() }
        val map = JSONObject()
        val cp = raw.optJSONArray("combined_position")
        for (i in 0 until (cp?.length() ?: 0)) {
            val p = cp?.optJSONObject(i) ?: continue
            val n = names[p.optLong("strategy_id")]?.takeIf { it.length >= 4 } ?: continue
            val arr = map.optJSONArray(n) ?: org.json.JSONArray().also { map.put(n, it) }
            val ins = p.optString("Instrument")
            if (ins.isNotBlank() && (0 until arr.length()).none { arr.optString(it) == ins }) arr.put(ins)
        }
        web.evaluateJavascript("window.__mfsLang=${JSONObject.quote(Lang.current())};window.__mfsPos=$map;$js", null)
    }

    private fun openExternal(uri: Uri): Boolean = try {
        startActivity(Intent(Intent.ACTION_VIEW, uri)); true
    } catch (e: Exception) {
        false
    }

    private fun go(url: String) {
        offline.visibility = View.GONE
        web.loadUrl(url)
    }

    /* ---------------- Bottom menu ---------------- */

    private fun setupNav() {
        nav.setOnItemSelectedListener { item ->
            if (navFromCode) return@setOnItemSelectedListener true
            when (item.itemId) {
                R.id.nav_admin_home -> go("$BASE/dashboard")
                R.id.nav_admin_today -> { startActivity(Intent(this, AdminTodayActivity::class.java)); return@setOnItemSelectedListener false }
                R.id.nav_admin_crm -> { startActivity(Intent(this, CrmActivity::class.java)); return@setOnItemSelectedListener false }
                R.id.nav_admin_users -> { startActivity(Intent(this, AdminClientsActivity::class.java)); return@setOnItemSelectedListener false }
                R.id.nav_home -> go("$BASE/dashboard")
                R.id.nav_strategies -> go("$BASE/strategies")
                R.id.nav_brokers -> go("$BASE/broker-and-exchanges")
                R.id.nav_positions -> { openPositions(); return@setOnItemSelectedListener false }
                R.id.nav_referrals -> { startActivity(Intent(this, ReferralsActivity::class.java)); return@setOnItemSelectedListener false }
                R.id.nav_more -> { showMore(); return@setOnItemSelectedListener false }
            }
            true
        }
        nav.setOnItemReselectedListener { item ->
            when (item.itemId) {
                R.id.nav_more -> showMore()
                R.id.nav_admin_today -> startActivity(Intent(this, AdminTodayActivity::class.java))
                R.id.nav_admin_users -> startActivity(Intent(this, AdminClientsActivity::class.java))
                R.id.nav_admin_crm -> startActivity(Intent(this, CrmActivity::class.java))
                R.id.nav_referrals -> startActivity(Intent(this, ReferralsActivity::class.java))
                R.id.nav_positions -> openPositions()
                else -> web.reload()
            }
        }
    }

    private fun syncNav(url: String) {
        if (BuildConfig.IS_ADMIN) {
            val aid = when {
                url.contains("/dashboard") -> R.id.nav_admin_home
                else -> return
            }
            if (nav.selectedItemId != aid) { navFromCode = true; nav.selectedItemId = aid; navFromCode = false }
            return
        }
        val id = when {
            url.contains("/dashboard") -> R.id.nav_home
            url.contains("/strategies") -> R.id.nav_strategies
            url.contains("/broker-and-exchanges") -> R.id.nav_brokers
            url.contains("/referral") -> R.id.nav_referrals
            else -> return
        }
        if (nav.menu.findItem(id) == null) return
        if (nav.selectedItemId != id) {
            navFromCode = true; nav.selectedItemId = id; navFromCode = false
        }
    }

    private fun showMore() {
        if (BuildConfig.IS_ADMIN) { showAdminMore(); return }
        val settings = { startActivity(Intent(this, SettingsActivity::class.java)) }
        MoreSheet.show(
            this, getString(R.string.app_name),
            listOf(
                MoreSheet.Featured("📊", getString(R.string.more_positions), getString(R.string.more_positions_sub), "#08263A", "#FFFFFF") { openPositions() },
                MoreSheet.Featured("💼", getString(R.string.t_mf), getString(R.string.t_mf_sub), "#137333", "#FFFFFF") { startActivity(Intent(this, MutualFundsActivity::class.java)) },
                MoreSheet.Featured("🌐", getString(R.string.lang_menu), getString(R.string.more_lang_sub), "#E6F4EA", "#0E3B53") { Lang.choose(this) },
                MoreSheet.Featured("📈", getString(R.string.more_builder), getString(R.string.more_builder_sub), "#0E3B53", "#FFFFFF") { startActivity(Intent(this, StrategyBuilderActivity::class.java)) },
                MoreSheet.Featured("📁", getString(R.string.more_mystrat), getString(R.string.more_mystrat_sub), "#E6F4EA", "#0E3B53") { go(MyProfile.myStrategiesUrl(this)) },
                MoreSheet.Featured("📜", getString(R.string.more_terms), getString(R.string.more_terms_sub), "#137333", "#FFFFFF") { go(CONSENT_URL) },
                MoreSheet.Featured("💬", getString(R.string.more_help), getString(R.string.more_help_sub), "#E6F4EA", "#0E3B53") { helpSheet() }
            ),
            listOf(
                getString(R.string.sec_account) to listOf(
                    MoreSheet.Tile("📈", getString(R.string.t_perf), "#0F9D58") { openExternal(Uri.parse("https://01peacefultrading.github.io/mfs-app/performance.html")) },
                    MoreSheet.Tile("💰", getString(R.string.t_wallet), "#1E8E3E") { go("$BASE/wallet") },
                    MoreSheet.Tile("📋", getString(R.string.t_subs), "#2B8FBF") { go("$BASE/subscriptions/active") },
                    MoreSheet.Tile("📊", getString(R.string.t_reports), "#7B61FF") { go("$BASE/reports") },
                    MoreSheet.Tile("🧾", getString(R.string.t_invoices), "#E37400") { go("$BASE/invoices") },
                    MoreSheet.Tile("👤", getString(R.string.t_profile), "#0E3B53") { go("$BASE/profile") },
                    MoreSheet.Tile("🎁", getString(R.string.t_referrals), "#D93025") { startActivity(Intent(this, ReferralsActivity::class.java)) },
                    MoreSheet.Tile("🔗", getString(R.string.t_broker), "#2B8FBF") { go("$BASE/broker-and-exchanges") },
                    MoreSheet.Tile("🛠", getString(R.string.t_builder), "#5F7383") { go("$BASE/wizard/create") }
                ),
                getString(R.string.sec_app) to listOf(
                    MoreSheet.Tile("🌐", getString(R.string.lang_menu), "#137333") { Lang.choose(this) },
                    MoreSheet.Tile("📞", getString(R.string.t_contact), "#137333") { go("$BASE/contact") },
                    MoreSheet.Tile("✉️", getString(R.string.t_feedback), "#E37400") { mailFeedback() },
                    MoreSheet.Tile("⚙️", getString(R.string.t_settings), "#5F7383") { settings() },
                    MoreSheet.Tile("🔒", getString(R.string.t_lock), "#0E3B53") { app.unlocked = false; startActivity(Intent(this, LockActivity::class.java).putExtra("relock", true)) },
                    MoreSheet.Tile("📤", getString(R.string.t_share), "#1E8E3E") { shareApp() },
                    MoreSheet.Tile("🛡", getString(R.string.t_privacy), "#5F7383") { openExternal(Uri.parse("https://01peacefultrading.github.io/mfs-app/privacy.html")) },
                    MoreSheet.Tile("🗑", getString(R.string.t_delete), "#D93025") { openExternal(Uri.parse("https://01peacefultrading.github.io/mfs-app/delete-account.html")) }
                )
            )
        )
    }

    private fun helpSheet() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setTitle(R.string.more_help)
            .setMessage(R.string.help_msg)
            .setPositiveButton("WhatsApp") { _, _ -> openExternal(Uri.parse(WHATSAPP)) }
            .setNeutralButton(R.string.email) { _, _ -> mailFeedback() }
            .setNegativeButton(R.string.close, null).show()
    }

    private fun mailFeedback() {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:peacefultradingbymfs@gmail.com"))
            .putExtra(Intent.EXTRA_SUBJECT, "MFS app feedback / suggestion")
        try { startActivity(i) } catch (_: Exception) { openExternal(Uri.parse("mailto:peacefultradingbymfs@gmail.com")) }
    }

    private fun shareApp() {
        val t = "PEACEFUL TRADING BY MFS — Android app:\nhttps://github.com/01PEACEFULTRADING/mfs-app/releases/latest/download/MFS-Peaceful-Trading.apk"
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Share app"))
    }

    private fun showAdminMore() {
        val p = { path: String -> { go(BASE + path) } }
        MoreSheet.show(
            this, getString(R.string.app_name),
            listOf(
                MoreSheet.Featured("📇", "CRM – follow-ups & messages", "Website sign-ups + client contacts · WhatsApp · reminders", "#137333", "#FFFFFF") { startActivity(Intent(this, CrmActivity::class.java)) },
                MoreSheet.Featured("💼", "Mutual funds back office", "All clients · AUM · SIP · reports · messages", "#0E3B53", "#FFFFFF") { openExternal(Uri.parse("https://01peacefultrading.github.io/mfs-app/mf-admin/")) },
                MoreSheet.Featured("📊", "Today's strategy results", "After market · internal review only", "#E6F4EA", "#0E3B53") { startActivity(Intent(this, CrmResultsActivity::class.java)) },
                MoreSheet.Featured("📋", "Client strategies (all created)", "Every client's strategy · status · validity · fees · code", "#0E3B53", "#FFFFFF") { startActivity(Intent(this, AdminStrategyFeesActivity::class.java)) },
                MoreSheet.Featured("📈", "Today's Trading", "Open positions first, closed below", "#08263A", "#FFFFFF") { startActivity(Intent(this, AdminTodayActivity::class.java)) },
                MoreSheet.Featured("🎁", "Referral rewards (auto)", "Daily 10 AM check · ₹ credits", "#E6F4EA", "#0E3B53") { startActivity(Intent(this, AdminReferralsActivity::class.java)) }
            ),
            listOf(
                "Reports" to listOf(
                    MoreSheet.Tile("⚠️", "Errors (client-wise)", "#D93025") { startActivity(Intent(this, AdminTodayActivity::class.java)) },
                    MoreSheet.Tile("💰", "Wallets (Tradetron + clients)", "#E37400") { startActivity(Intent(this, LowBalanceActivity::class.java)) },
                    MoreSheet.Tile("📈", "Strategy Performance", "#0F9D58") { openExternal(Uri.parse("https://01peacefultrading.github.io/mfs-app/performance.html")) },
                    MoreSheet.Tile("🗃", "All Deployed", "#2B8FBF", p("/all-deployed/list")),
                    MoreSheet.Tile("📌", "Open Positions", "#D93025", p("/reports/open/positions")),
                    MoreSheet.Tile("🔁", "Trades", "#2B8FBF", p("/reports/trades")),
                    MoreSheet.Tile("💹", "User PNLs", "#1E8E3E", p("/reports/user/pnl")),
                    MoreSheet.Tile("📈", "Template PNLs", "#7B61FF", p("/reports/template/pnl")),
                    MoreSheet.Tile("🏦", "Broker Report", "#0E3B53", p("/reports/broker/trades")),
                    MoreSheet.Tile("🟢", "Active Users", "#137333", p("/reports/active/users")),
                    MoreSheet.Tile("📊", "Usage", "#E37400", p("/reports/user/usage")),
                    MoreSheet.Tile("🎁", "Referrals", "#D93025", p("/referrals"))
                ),
                "Manage" to listOf(
                    MoreSheet.Tile("📢", "Alert Banner", "#E37400", p("/alert-banner")),
                    MoreSheet.Tile("🧩", "Strategies", "#2B8FBF", p("/templates/active")),
                    MoreSheet.Tile("🗂", "Subscriptions", "#7B61FF", p("/subscriptions")),
                    MoreSheet.Tile("🏷", "Coupons", "#1E8E3E", p("/coupon")),
                    MoreSheet.Tile("🧾", "Invoices", "#E37400", p("/invoices/list")),
                    MoreSheet.Tile("💼", "Profit Sharing", "#0E3B53", p("/profit-sharing/invoiceable/users")),
                    MoreSheet.Tile("⚠️", "Error Monitor", "#D93025", p("/error/monitor")),
                    MoreSheet.Tile("🌐", "IP Monitor", "#5F7383", p("/ip/monitor")),
                    MoreSheet.Tile("👮", "Admins", "#0E3B53", p("/management/list")),
                    MoreSheet.Tile("📈", "Indicator Builder", "#2B8FBF") { startActivity(Intent(this, StrategyBuilderActivity::class.java)) },
                    MoreSheet.Tile("💬", "WhatsApp", "#137333") { openExternal(Uri.parse(WHATSAPP)) },
                    MoreSheet.Tile("⚙️", "Settings", "#5F7383") { startActivity(Intent(this, SettingsActivity::class.java)) }
                )
            )
        )
    }

    /* ---------------- Market ticker ---------------- */

    private fun refreshTicker() {
        io.execute {
            val d = Ticker.fetch()
            ui.post { showTicker(d) }
        }
    }

    private fun showTicker(d: TickerData) {
        if (!Prefs.ticker(this) || d.isEmpty) { tickerBar.visibility = View.GONE; return }
        tickerBar.visibility = View.VISIBLE
        val l1 = Ticker.line1(d, ContextCompat.getColor(this, R.color.ticker_up), ContextCompat.getColor(this, R.color.ticker_down))
        val l2 = Ticker.line2(d)
        if (tickerLine1.text.toString() != l1.toString()) tickerLine1.text = l1
        if (tickerLine2.text.toString() != l2.toString()) tickerLine2.text = l2
        tickerLine1.visibility = if (l1.isEmpty()) View.GONE else View.VISIBLE
        tickerLine2.visibility = if (l2.isEmpty()) View.GONE else View.VISIBLE
        // Marquee runs only on "selected" views; the second line scrolls continuously.
        tickerLine1.isSelected = true
        tickerLine2.isSelected = true
    }

    /* ---------------- Live P&L chip + flash ---------------- */

    private fun refreshPnl() {
        io.execute {
            val s = PnlFetcher.fetch()
            ui.post { showPnl(s) }
        }
    }

    private fun showPnl(s: Snapshot) {
        if (!s.ok) {
            if (s.loggedOut) pnlChip.visibility = View.GONE
            return
        }
        pnlChip.visibility = View.VISIBLE
        val firstSnap = lastSnap == null
        lastSnap = s
        if (firstSnap && web.url?.contains("/dashboard") == true) injectDashCharts()
        val pctTxt = if (s.capital > 0) String.format(java.util.Locale.US, " (%s%.2f%%)", if (s.pnl >= 0) "+" else "", s.pnl / s.capital * 100) else ""
        pnlChip.text = getString(R.string.pos_pnl) + " ${Fmt.inr(s.pnl)}$pctTxt" + (if (s.capital > 0) " · " + getString(R.string.pos_capital, Fmt.inr(s.capital)) else "")
        ErrorPopup.maybeShow(this, s.errors)
        val up = s.pnl >= 0
        pnlChip.setBackgroundResource(if (up) R.drawable.chip_profit else R.drawable.chip_loss)
        pnlChip.setTextColor(ContextCompat.getColor(this, if (up) R.color.profit_dark else R.color.loss_dark))

        val prev = lastPnl
        // Pop-up only when the app opens and when a position is entered or exited (not on every price tick),
        // so the screen stays calm while monitoring. The live P&L is always on the chip at the top.
        val changed = lastOpenCount >= 0 && s.open.size != lastOpenCount
        if (Prefs.flash(this) && (!shownThisResume || changed)) {
            val extra = when {
                lastOpenCount >= 0 && s.open.size > lastOpenCount -> "  ·  " + getString(R.string.flash_new)
                lastOpenCount >= 0 && s.open.size < lastOpenCount -> "  ·  " + getString(R.string.flash_exit)
                s.open.isNotEmpty() -> "  ·  " + getString(R.string.flash_open, s.open.size)
                else -> ""
            }
            flash("${Fmt.dot(s.pnl)} " + getString(R.string.flash_today, Fmt.inr(s.pnl) + pctTxt) + (if (s.capital > 0) " · " + getString(R.string.pos_capital, Fmt.inr(s.capital)) else "") + extra, up)
            shownThisResume = true
        }
        lastPnl = s.pnl
        lastOpenCount = s.open.size
    }

    private val hideRunnable = Runnable { hideFlash() }

    private fun flash(text: String, up: Boolean) {
        flashText.text = text
        flashCard.setCardBackgroundColor(ContextCompat.getColor(this, if (up) R.color.profit_bg else R.color.loss_bg))
        flashText.setTextColor(ContextCompat.getColor(this, if (up) R.color.profit_dark else R.color.loss_dark))
        flashCard.strokeColor = ContextCompat.getColor(this, if (up) R.color.profit else R.color.loss)
        if (flashCard.visibility != View.VISIBLE) {
            flashCard.translationY = -200f
            flashCard.alpha = 0f
            flashCard.visibility = View.VISIBLE
            flashCard.animate().translationY(0f).alpha(1f).setDuration(280).start()
        }
        ui.removeCallbacks(hideRunnable)
        ui.postDelayed(hideRunnable, 5_000)
    }

    private fun hideFlash() {
        flashCard.animate().translationY(-200f).alpha(0f).setDuration(220)
            .withEndAction { flashCard.visibility = View.GONE }.start()
    }

    /* ---------------- Background alerts ---------------- */

    private fun askNotificationsThenStart() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            PnlService.start(this)
        }
    }
}
