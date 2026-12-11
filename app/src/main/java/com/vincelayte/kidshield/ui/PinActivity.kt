package com.vincelayte.kidshield.ui

import com.vincelayte.kidshield.BuildConfig
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import com.vincelayte.kidshield.data.PinManager

/** Create, verify or change the parent PIN (FR-18 step 1, FR-21). */
class PinActivity : Activity() {
    companion object {
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_NEXT = "next"
        private const val MODE_VERIFY = 0
        private const val MODE_CREATE = 1
        private const val MODE_CHANGE = 2
        private val ALLOWED_NEXT = setOf(
            DashboardActivity::class.java.name, SetupActivity::class.java.name, SettingsActivity::class.java.name,
            AboutActivity::class.java.name,
        )

        fun verifyIntent(context: Context, next: Class<*>) = Intent(context, PinActivity::class.java)
            .putExtra(EXTRA_MODE, MODE_VERIFY).putExtra(EXTRA_NEXT, next.name)

        fun createIntent(context: Context) = Intent(context, PinActivity::class.java).putExtra(EXTRA_MODE, MODE_CREATE)
        fun changeIntent(context: Context) = Intent(context, PinActivity::class.java).putExtra(EXTRA_MODE, MODE_CHANGE)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var mode = MODE_VERIFY
    private lateinit var message: TextView
    private lateinit var submit: Button
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Release builds only, so debug/screenshot builds can be captured for docs.
        if (!BuildConfig.DEBUG && !BuildConfig.SCREENSHOTS) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        mode = intent.getIntExtra(EXTRA_MODE, MODE_VERIFY)
        if (mode == MODE_VERIFY && !PinManager.hasPin()) mode = MODE_CREATE
        when (mode) {
            MODE_CREATE -> buildCreate()
            MODE_CHANGE -> buildChange()
            else -> buildVerify()
        }
    }

    private fun buildVerify() = setForm {
        header("SafeShield Kids", subtitle = "Parents only")
        card {
            title("Enter your PIN")
            text("Enter the parent PIN to manage SafeShield Kids.")
            val pin = edit("PIN", pin = true)
            submit = button("Unlock", style = ButtonStyle.PRIMARY) { check(pin) }
            message = alert("")
            pin.requestFocus()
        }
        updateLockout()
    }

    private fun buildCreate() = setForm {
        header("SafeShield Kids", subtitle = "Parents only")
        card {
            title("Create a parent PIN")
            text("4 to 6 digits. You'll need it every time you open SafeShield Kids. Don't share it with your child.")
            val pin = edit("New PIN", pin = true)
            val confirm = edit("Repeat PIN", pin = true)
            submit = button("Save PIN", style = ButtonStyle.PRIMARY) { save(pin, confirm, null) }
            message = alert("")
            pin.requestFocus()
        }
    }

    private fun buildChange() = setForm {
        header("Change PIN", onBack = { finish() })
        card {
            val current = edit("Current PIN", pin = true)
            val pin = edit("New PIN", pin = true)
            val confirm = edit("Repeat new PIN", pin = true)
            submit = button("Change PIN", style = ButtonStyle.PRIMARY) { save(pin, confirm, current) }
            message = alert("")
            current.requestFocus()
        }
        updateLockout()
    }

    private fun check(field: EditText) {
        if (busy) return
        busy = true
        val pin = field.text.toString()
        runAsync({ PinManager.verify(this, pin) }) { result ->
            busy = false
            field.setText("")
            when (result) {
                PinManager.Result.Ok -> {
                    Session.unlock()
                    val next = intent.getStringExtra(EXTRA_NEXT)?.takeIf { it in ALLOWED_NEXT }
                        ?: DashboardActivity::class.java.name
                    startActivity(Intent().setClassName(this, next))
                    finish()
                }
                is PinManager.Result.Wrong -> message.text = "Wrong PIN. ${result.triesLeft} tries left."
                is PinManager.Result.Locked -> updateLockout()
            }
        }
    }

    private fun save(pin: EditText, confirm: EditText, current: EditText?) {
        if (busy) return
        val p = pin.text.toString()
        if (!PinManager.isValidFormat(p)) { message.text = "The PIN must be 4 to 6 digits."; return }
        if (p != confirm.text.toString()) { message.text = "The two PINs don't match."; return }
        busy = true
        val cur = current?.text?.toString()
        runAsync({
            if (cur != null) {
                val r = PinManager.verify(this, cur)
                if (r != PinManager.Result.Ok) return@runAsync r
            }
            PinManager.setPin(p)
            PinManager.Result.Ok
        }) { result ->
            busy = false
            when (result) {
                PinManager.Result.Ok -> {
                    Session.unlock()
                    setResult(RESULT_OK)
                    finish()
                }
                is PinManager.Result.Wrong -> { current?.setText(""); message.text = "Current PIN is wrong. ${result.triesLeft} tries left." }
                is PinManager.Result.Locked -> updateLockout()
            }
        }
    }

    private fun updateLockout() {
        handler.removeCallbacksAndMessages(null)
        val left = PinManager.lockedSeconds(this)
        if (left > 0) {
            submit.isEnabled = false; submit.alpha = 0.5f
            message.text = "Too many wrong tries. Try again in ${left / 60}:${"%02d".format(left % 60)}."
            handler.postDelayed({ updateLockout() }, 1000)
        } else {
            submit.isEnabled = true; submit.alpha = 1f
            if (message.text.startsWith("Too many")) message.text = ""
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
