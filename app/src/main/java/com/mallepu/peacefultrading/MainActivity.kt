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

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        PnlService.start(this)
        AdminWatchService.start(this)
    }

    /** Issue keys already shown as a pop-up in this session, so the same pop-up does not repeat every 30 s. */
    private var shownIssueKeys: Set<String> = emptySet()

    private val adminIssuePoll = object : Runnable {
        override fun run() {
            showIssues(ErrorWatch.active(this@MainActivity), false)
            ui.postDelayed(this, 15_000L)
        }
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
        mobileCss = try { assets.open("mfs-mobile.css").bufferedReader().use { it.readText() } } catch (e: Exception) { null }

        findViewById<View>(R.id.btnRetry).setOnClickListener { offline.visibility = View.GONE; web.reload() }
        findViewById<View>(R.id.btnSettings).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        pnlChip.setOnClickListener { go("$BASE/dashboard") }
        if (BuildConfig.IS_ADMIN) { nav.menu.clear(); nav.inflateMenu(R.menu.bottom_nav_admin); CrmEngine.schedule(this) }
        flashCard.setOnClickListener { hideFlash() }

        setupWeb()
        setupNav()

        swipe.setColorSchemeResources(R.color.brand)
        swipe.setOnChildScrollUpCallback { _, _ -> web.scrollY > 0 }
        swipe.setOnRefreshListener { web.reload(); refreshPnl() }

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
        } else {
            ReferralEngine.schedule(this)
            AdminWatchService.start(this)
            // The admin app opens on the Live Monitor (positions, errors, actions); Dashboard stays one tap back.
            if (savedInstanceState == null && intent.getStringExtra(EXTRA_URL) == null) {
                startActivity(Intent(this, AdminTodayActivity::class.java))
            }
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
        // Every time the app is opened, show any order that still needs attention again.
        shownIssueKeys = emptySet()
        io.execute {
            val r = if (BuildConfig.IS_ADMIN) ErrorWatch.fetchAdmin() else ErrorWatch.fetchClient()
            val list = r.issues ?: return@execute
            if (BuildConfig.IS_ADMIN) ErrorWatch.update(this, list)
            ui.post { showIssues(list, false) }
        }
        ui.removeCallbacks(poll)
        if (!BuildConfig.IS_ADMIN) ui.post(poll)
        ui.removeCallbacks(adminIssuePoll)
        if (BuildConfig.IS_ADMIN) ui.post(adminIssuePoll)
        ui.removeCallbacks(tickerPoll)
        if (Prefs.ticker(this)) ui.post(tickerPoll) else tickerBar.visibility = View.GONE
        injectMobile()
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(poll)
        ui.removeCallbacks(adminIssuePoll)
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
                if (scheme == "http" || scheme == "https") return false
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
        fun chart(text: String?) {
            val t = (text ?: "").substringBefore("IV:").trim().take(80)
            if (!t.matches(Regex("[A-Za-z0-9 _.\\-]{3,80}"))) return
            ui.post { ChartActivity.open(this@MainActivity, t.replace(Regex("\\s+"), "_")) }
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
                R.id.nav_admin_deployed -> go("$BASE/all-deployed/list")
                R.id.nav_admin_users -> { startActivity(Intent(this, AdminClientsActivity::class.java)); return@setOnItemSelectedListener false }
                R.id.nav_home -> go("$BASE/dashboard")
                R.id.nav_strategies -> go("$BASE/strategies")
                R.id.nav_brokers -> go("$BASE/broker-and-exchanges")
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
                R.id.nav_referrals -> startActivity(Intent(this, ReferralsActivity::class.java))
                else -> web.reload()
            }
        }
    }

    private fun syncNav(url: String) {
        if (BuildConfig.IS_ADMIN) {
            val aid = when {
                url.contains("/dashboard") -> R.id.nav_admin_home
                url.contains("/all-deployed") -> R.id.nav_admin_deployed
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
                MoreSheet.Featured("📈", "Create with chart indicators", "EMA, RSI, Supertrend, HH/HL, Doji & more", "#08263A", "#FFFFFF") { startActivity(Intent(this, StrategyBuilderActivity::class.java)) },
                MoreSheet.Featured("📁", "My Strategies", "Only you can see them · paper trade first", "#E6F4EA", "#0E3B53") { go(MyProfile.myStrategiesUrl(this)) },
                MoreSheet.Featured("📜", "Terms & Conditions", "Read & accept in English / తెలుగు / हिंदी", "#137333", "#FFFFFF") { go(CONSENT_URL) },
                MoreSheet.Featured("💬", "Help, feedback & suggestions", "WhatsApp 9505 789 689 · peacefultradingbymfs@gmail.com", "#E6F4EA", "#0E3B53") { helpSheet() }
            ),
            listOf(
                "My account" to listOf(
                    MoreSheet.Tile("💰", "Wallet", "#1E8E3E") { go("$BASE/wallet") },
                    MoreSheet.Tile("📋", "Subscriptions", "#2B8FBF") { go("$BASE/subscriptions/active") },
                    MoreSheet.Tile("📊", "Reports", "#7B61FF") { go("$BASE/reports") },
                    MoreSheet.Tile("🧾", "Invoices", "#E37400") { go("$BASE/invoices") },
                    MoreSheet.Tile("👤", "Profile", "#0E3B53") { go("$BASE/profile") },
                    MoreSheet.Tile("🎁", "Referrals", "#D93025") { startActivity(Intent(this, ReferralsActivity::class.java)) },
                    MoreSheet.Tile("🔗", "Broker", "#2B8FBF") { go("$BASE/broker-and-exchanges") },
                    MoreSheet.Tile("🛠", "Strategy Builder", "#5F7383") { go("$BASE/wizard/create") }
                ),
                "App" to listOf(
                    MoreSheet.Tile("📞", "Contact Us", "#137333") { go("$BASE/contact") },
                    MoreSheet.Tile("✉️", "Feedback", "#E37400") { mailFeedback() },
                    MoreSheet.Tile("⚙️", "App Settings", "#5F7383") { settings() },
                    MoreSheet.Tile("🔒", "Lock now", "#0E3B53") { app.unlocked = false; startActivity(Intent(this, LockActivity::class.java).putExtra("relock", true)) },
                    MoreSheet.Tile("📤", "Share App", "#1E8E3E") { shareApp() }
                )
            )
        )
    }

    private fun helpSheet() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setTitle("Help, feedback & suggestions")
            .setMessage("We're happy to help.\n\n💬 WhatsApp / call: 9505 789 689\n✉️ Email: peacefultradingbymfs@gmail.com\n\nSend us any feedback or suggestions to make PEACEFUL TRADING BY MFS better.")
            .setPositiveButton("WhatsApp") { _, _ -> openExternal(Uri.parse(WHATSAPP)) }
            .setNeutralButton("Email") { _, _ -> mailFeedback() }
            .setNegativeButton("Close", null).show()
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
                MoreSheet.Featured("⚠️", "Live order errors", "Error · exit pending · blocked · checked every 30 s", "#D93025", "#FFFFFF") { checkIssuesNow() },
                MoreSheet.Featured("📇", "CRM – follow-ups & messages", "Website sign-ups + client contacts · WhatsApp · reminders", "#137333", "#FFFFFF") { startActivity(Intent(this, CrmActivity::class.java)) },
                MoreSheet.Featured("📊", "Today's strategy results", "After market · internal review only", "#E6F4EA", "#0E3B53") { startActivity(Intent(this, CrmResultsActivity::class.java)) },
                MoreSheet.Featured("📋", "Client strategies (all created)", "Every client's strategy · status · validity · fees · code", "#0E3B53", "#FFFFFF") { startActivity(Intent(this, AdminStrategyFeesActivity::class.java)) },
                MoreSheet.Featured("📈", "Live Monitor", "Errors first · open positions · closed · manage", "#08263A", "#FFFFFF") { startActivity(Intent(this, AdminTodayActivity::class.java)) },
                MoreSheet.Featured("🎁", "Referral rewards (auto)", "Daily 10 AM check · ₹ credits", "#E6F4EA", "#0E3B53") { startActivity(Intent(this, AdminReferralsActivity::class.java)) }
            ),
            listOf(
                "Reports" to listOf(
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
        pnlChip.text = "P&L ${Fmt.inr(s.pnl)}"
        val up = s.pnl >= 0
        pnlChip.setBackgroundResource(if (up) R.drawable.chip_profit else R.drawable.chip_loss)
        pnlChip.setTextColor(ContextCompat.getColor(this, if (up) R.color.profit_dark else R.color.loss_dark))

        val prev = lastPnl
        // Pop-up only when the app opens and when a position is entered or exited (not on every price tick),
        // so the screen stays calm while monitoring. The live P&L is always on the chip at the top.
        val changed = lastOpenCount >= 0 && s.open.size != lastOpenCount
        if (Prefs.flash(this) && (!shownThisResume || changed)) {
            val extra = when {
                lastOpenCount >= 0 && s.open.size > lastOpenCount -> "  ·  📈 New entry"
                lastOpenCount >= 0 && s.open.size < lastOpenCount -> "  ·  ✅ Exit done"
                s.open.isNotEmpty() -> "  ·  ${s.open.size} open"
                else -> ""
            }
            flash("${Fmt.dot(s.pnl)} Today's P&L: ${Fmt.inr(s.pnl)}$extra", up)
            shownThisResume = true
        }
        lastPnl = s.pnl
        lastOpenCount = s.open.size
        showIssues(s.issues, false)
    }

    /* ---------------- Order-error pop-up (client + admin) ---------------- */

    /** Admin: fresh check now, then show the result even if nothing is wrong. */
    private fun checkIssuesNow() {
        Toast.makeText(this, "Checking live client orders…", Toast.LENGTH_SHORT).show()
        io.execute {
            val r = ErrorWatch.fetchAdmin()
            ui.post {
                when {
                    r.loggedOut -> Toast.makeText(this, "Please log in to the admin portal again", Toast.LENGTH_LONG).show()
                    r.issues == null -> Toast.makeText(this, "Could not check right now. Try again.", Toast.LENGTH_LONG).show()
                    else -> { ErrorWatch.update(this, r.issues); showIssues(r.issues, true) }
                }
            }
        }
    }

    private fun showIssues(issues: List<Issue>, always: Boolean) {
        val keys = issues.map { it.key }.toSet()
        if (!always && (keys.isEmpty() || keys == shownIssueKeys)) { if (keys.isEmpty()) shownIssueKeys = emptySet(); return }
        shownIssueKeys = keys
        if (isFinishing || isDestroyed) return
        if (issues.isEmpty()) {
            MaterialAlertDialogBuilder(this).setTitle("✅ All live client orders OK")
                .setMessage("No deployment is in error, exit pending or blocked right now.")
                .setPositiveButton("OK", null).show()
            return
        }
        if (!BuildConfig.IS_ADMIN) {
            val i = issues.first()
            MaterialAlertDialogBuilder(this)
                .setTitle("⚠️ Order needs attention")
                .setMessage(issues.joinToString("\n\n") { ErrorWatch.clientText(it) })
                .setPositiveButton("View on dashboard") { _, _ -> go(i.url) }
                .setNeutralButton("WhatsApp MFS") { _, _ -> openExternal(Uri.parse(WHATSAPP)) }
                .setNegativeButton("Close", null)
                .show()
            return
        }
        val msg = issues.joinToString("\n\n") {
            "• ${it.client} – ${it.strategy}\n" +
                "   Status: ${it.status}" + (if (it.at.isNotBlank()) "  ·  ${it.at}" else "") + "\n" +
                "   Why: " + it.reason.ifBlank { ErrorWatch.meaning(it.status) } + "\n" +
                "   Fix: ${ErrorWatch.hint(it.reason)}"
        } +
            "\n\n" + ErrorWatch.ADMIN_GUIDE
        val names = issues.map { "${it.client} · ${it.strategy}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("⚠️ ${issues.size} live deployment(s) need attention")
            .setMessage(msg)
            .setPositiveButton(if (issues.size == 1) "Open in portal" else "Choose client") { _, _ ->
                if (issues.size == 1) go(issues[0].url)
                else MaterialAlertDialogBuilder(this).setTitle("Open which deployment?")
                    .setItems(names) { _, w -> go(issues[w].url) }.show()
            }
            .setNeutralButton("Error Monitor") { _, _ -> go("$BASE/error/monitor") }
            .setNegativeButton("Close", null)
            .show()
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
