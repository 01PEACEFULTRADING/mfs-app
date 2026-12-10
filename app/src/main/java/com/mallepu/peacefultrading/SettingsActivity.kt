package com.mallepu.peacefultrading

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

/** Client-only settings: each client can turn the alerts off if they prefer. */
class SettingsActivity : AppCompatActivity() {

    private val lockOptions = intArrayOf(0, 1, 3, 5, 15)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        findViewById<MaterialToolbar>(R.id.settingsToolbar).setNavigationOnClickListener { finish() }

        bind(R.id.swFlash, Prefs.flash(this)) { Prefs.setFlash(this, it) }
        bind(R.id.swLive, Prefs.liveNotif(this)) { Prefs.setLiveNotif(this, it); restartService() }
        bind(R.id.swTrades, Prefs.tradeAlerts(this)) { Prefs.setTradeAlerts(this, it); restartService() }
        bind(R.id.swTicker, Prefs.ticker(this)) { Prefs.setTicker(this, it) }
        bind(R.id.swCards, Prefs.cards(this)) { Prefs.setCards(this, it) }
        bind(R.id.swBio, Prefs.biometric(this)) { Prefs.setBiometric(this, it) }

        val lockValue = findViewById<TextView>(R.id.lockValue)
        lockValue.text = lockLabel(Prefs.lockMinutes(this))
        findViewById<View>(R.id.rowLock).setOnClickListener {
            val labels = lockOptions.map { lockLabel(it) }.toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.auto_lock)
                .setSingleChoiceItems(labels, lockOptions.indexOf(Prefs.lockMinutes(this)).coerceAtLeast(0)) { d, i ->
                    Prefs.setLockMinutes(this, lockOptions[i]); lockValue.text = labels[i]; d.dismiss()
                }
                .show()
        }
        findViewById<View>(R.id.rowPin).setOnClickListener {
            startActivity(Intent(this, LockActivity::class.java).putExtra("change_pin", true))
        }
        findViewById<TextView>(R.id.langValue).text = Lang.ALL.first { it.code == Lang.current() }.let { "${it.native} · ${it.english}" }
        findViewById<View>(R.id.rowLang).setOnClickListener { Lang.choose(this) }
        findViewById<TextView>(R.id.versionText).text = getString(R.string.version_text, BuildConfig.VERSION_NAME)
    }

    private fun bind(id: Int, value: Boolean, onChange: (Boolean) -> Unit) {
        val sw = findViewById<MaterialSwitch>(id)
        sw.isChecked = value
        sw.setOnCheckedChangeListener { _, v -> onChange(v) }
    }

    private fun restartService() {
        if (Prefs.liveNotif(this) || Prefs.tradeAlerts(this)) PnlService.start(this) else PnlService.stop(this)
    }

    private fun lockLabel(m: Int) = when (m) {
        0 -> getString(R.string.lock_immediately)
        1 -> getString(R.string.lock_1)
        else -> getString(R.string.lock_n, m)
    }
}
