package com.mallepu.peacefultrading

import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Fingerprint / face unlock with a 4-digit PIN backup.
 * First launch: client creates the PIN, then can turn on fingerprint.
 */
class LockActivity : AppCompatActivity() {

    private enum class Mode { UNLOCK, CREATE, CONFIRM, CHANGE_OLD }

    private var mode = Mode.UNLOCK
    private var entered = StringBuilder()
    private var firstPin = ""
    private var relock = false
    private var changePin = false
    private var wrongTries = 0

    private lateinit var title: TextView
    private lateinit var subtitle: TextView
    private lateinit var dots: List<ImageView>
    private lateinit var bioBtn: MaterialButton

    private val app get() = application as MfsApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_lock)
        relock = intent.getBooleanExtra("relock", false)
        changePin = intent.getBooleanExtra("change_pin", false)

        title = findViewById(R.id.lockTitle)
        subtitle = findViewById(R.id.lockSubtitle)
        dots = listOf(R.id.dot1, R.id.dot2, R.id.dot3, R.id.dot4).map { findViewById(it) }
        bioBtn = findViewById(R.id.btnBiometric)

        val keys = mapOf(
            R.id.k0 to "0", R.id.k1 to "1", R.id.k2 to "2", R.id.k3 to "3", R.id.k4 to "4",
            R.id.k5 to "5", R.id.k6 to "6", R.id.k7 to "7", R.id.k8 to "8", R.id.k9 to "9"
        )
        keys.forEach { (id, d) -> findViewById<View>(id).setOnClickListener { v -> v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); digit(d) } }
        findViewById<View>(R.id.kDel).setOnClickListener {
            if (entered.isNotEmpty()) entered.deleteCharAt(entered.length - 1); renderDots()
        }
        bioBtn.setOnClickListener { showBiometric() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (changePin) finish() else moveTaskToBack(true)
            }
        })

        mode = when {
            changePin -> Mode.CHANGE_OLD
            !Prefs.hasPin(this) -> Mode.CREATE
            else -> Mode.UNLOCK
        }
        renderMode()

        if (mode == Mode.UNLOCK && app.unlocked && !relock) {
            openMain(); return
        }
        if (mode == Mode.UNLOCK && canUseBiometric() && Prefs.biometric(this)) {
            bioBtn.post { showBiometric() }
        }
    }

    private fun renderMode() {
        entered.clear(); renderDots()
        when (mode) {
            Mode.UNLOCK -> { title.text = getString(R.string.welcome_back); subtitle.text = getString(R.string.enter_pin) }
            Mode.CREATE -> { title.text = getString(R.string.create_pin_title); subtitle.text = getString(R.string.create_pin_sub) }
            Mode.CONFIRM -> { title.text = getString(R.string.confirm_pin_title); subtitle.text = getString(R.string.confirm_pin_sub) }
            Mode.CHANGE_OLD -> { title.text = getString(R.string.change_pin); subtitle.text = getString(R.string.enter_current_pin) }
        }
        bioBtn.visibility = if (mode == Mode.UNLOCK && canUseBiometric() && Prefs.biometric(this)) View.VISIBLE else View.INVISIBLE
    }

    private fun renderDots() {
        dots.forEachIndexed { i, d ->
            d.setImageResource(if (i < entered.length) R.drawable.dot_filled else R.drawable.dot_empty)
        }
    }

    private fun digit(d: String) {
        if (entered.length >= 4) return
        entered.append(d); renderDots()
        if (entered.length == 4) dots[3].postDelayed({ complete(entered.toString()) }, 120)
    }

    private fun complete(pin: String) {
        when (mode) {
            Mode.UNLOCK -> if (Prefs.checkPin(this, pin)) unlocked() else wrong()
            Mode.CHANGE_OLD -> if (Prefs.checkPin(this, pin)) { mode = Mode.CREATE; renderMode() } else wrong()
            Mode.CREATE -> { firstPin = pin; mode = Mode.CONFIRM; renderMode() }
            Mode.CONFIRM -> if (pin == firstPin) {
                Prefs.setPin(this, pin)
                if (changePin) {
                    subtitle.text = getString(R.string.pin_changed); dots[0].postDelayed({ finish() }, 600)
                } else if (canUseBiometric()) {
                    MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.enable_bio_title)
                        .setMessage(R.string.enable_bio_msg)
                        .setPositiveButton(R.string.enable) { _, _ -> Prefs.setBiometric(this, true); unlocked() }
                        .setNegativeButton(R.string.not_now) { _, _ -> Prefs.setBiometric(this, false); unlocked() }
                        .setCancelable(false)
                        .show()
                } else {
                    Prefs.setBiometric(this, false); unlocked()
                }
            } else {
                subtitle.text = getString(R.string.pin_mismatch)
                shake(); mode = Mode.CREATE; entered.clear(); renderDots()
                title.text = getString(R.string.create_pin_title)
            }
        }
    }

    private fun wrong() {
        wrongTries++
        shake()
        subtitle.text = if (wrongTries >= 5) getString(R.string.forgot_pin_hint) else getString(R.string.wrong_pin)
        subtitle.setTextColor(ContextCompat.getColor(this, R.color.loss))
        entered.clear(); renderDots()
    }

    private fun shake() {
        findViewById<View>(R.id.dotsRow).startAnimation(AnimationUtils.loadAnimation(this, R.anim.shake))
        window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    private fun canUseBiometric(): Boolean =
        BiometricManager.from(this).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS

    private fun showBiometric() {
        if (!canUseBiometric()) return
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked()
                }
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.app_name))
            .setSubtitle(getString(R.string.bio_subtitle))
            .setNegativeButtonText(getString(R.string.use_pin))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }

    private fun unlocked() {
        app.unlocked = true
        if (relock) finish() else openMain()
    }

    private fun openMain() {
        val next = if (BuildConfig.IS_ADMIN || Prefs.consentOk(this)) MainActivity::class.java else ConsentActivity::class.java
        val i = Intent(this, next).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        // An error alert can ask to open a specific page (for example the client's deployment).
        intent.getStringExtra(MainActivity.EXTRA_URL)?.let { i.putExtra(MainActivity.EXTRA_URL, it) }
        startActivity(i)
        finish()
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }
}
