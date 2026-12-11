package com.vincelayte.kidshield.ui

import com.vincelayte.kidshield.BuildConfig
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.vincelayte.kidshield.data.Device
import com.vincelayte.kidshield.data.PinManager

/** Tiny programmatic form builder: plain framework views keep the APK small. */
class Form(val activity: Activity, val root: LinearLayout) {
    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    private fun <T : View> add(v: T, topMargin: Int = 8): T {
        root.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { this.topMargin = dp(topMargin) })
        return v
    }

    fun title(text: CharSequence) = add(TextView(activity).apply {
        this.text = text; textSize = 24f; setTypeface(typeface, Typeface.BOLD); setTextColor(INK)
    }, 4)

    fun heading(text: CharSequence) = add(TextView(activity).apply {
        this.text = text; textSize = 17f; setTypeface(typeface, Typeface.BOLD); setTextColor(INK)
    }, 22)

    fun text(text: CharSequence, color: Int = BODY, size: Float = 15f) = add(TextView(activity).apply {
        this.text = text; textSize = size; setTextColor(color); setLineSpacing(0f, 1.15f)
    })

    fun status(ok: Boolean, text: CharSequence) = text((if (ok) "✔ " else "✘ ") + text, if (ok) GOOD else BAD)

    fun button(text: CharSequence, enabled: Boolean = true, onClick: () -> Unit) = add(Button(activity).apply {
        this.text = text; isAllCaps = false; isEnabled = enabled; setOnClickListener { onClick() }
    })

    fun edit(hint: String, value: String = "", multiline: Boolean = false, pin: Boolean = false) = add(EditText(activity).apply {
        this.hint = hint
        setText(value)
        inputType = when {
            pin -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_VARIATION_URI
            else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        if (multiline) { minLines = 3; maxLines = 10; gravity = Gravity.TOP or Gravity.START }
        if (pin) { filters = arrayOf(android.text.InputFilter.LengthFilter(6)) }
    })

    fun row(vararg buttons: Pair<String, () -> Unit>) {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        for ((label, action) in buttons) {
            row.addView(Button(activity).apply { text = label; isAllCaps = false; setOnClickListener { action() } },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        add(row)
    }

    companion object {
        val INK = Color.rgb(0x1C, 0x1B, 0x1F)
        val BODY = Color.rgb(0x44, 0x47, 0x4E)
        val GOOD = Color.rgb(0x1E, 0x6B, 0x52)
        val BAD = Color.rgb(0xB3, 0x26, 0x1E)
        val MUTED = Color.rgb(0x74, 0x77, 0x7F)
    }
}

/** Replaces the activity's content with a scrolling form, padded for system bars and keyboard. */
fun Activity.setForm(build: Form.() -> Unit) {
    val previousScroll = (findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0) as? ScrollView)?.scrollY ?: 0
    val density = resources.displayMetrics.density
    val pad = (20 * density).toInt()
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(pad, pad, pad, pad * 2)
    }
    Form(this, column).build()
    val scroll = ScrollView(this).apply {
        setBackgroundColor(Color.WHITE)
        addView(column)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            v.setPadding(i.left, i.top, i.right, i.bottom)
            WindowInsets.CONSUMED
        }
    } else {
        scroll.fitsSystemWindows = true
    }
    setContentView(scroll)
    if (previousScroll > 0) scroll.post { scroll.scrollTo(0, previousScroll) }
}

/** Runs [work] on a background thread and delivers the result on the UI thread. */
fun <T> Activity.runAsync(work: () -> T, then: (T) -> Unit) {
    Thread {
        val result = work()
        runOnUiThread { if (!isFinishing && !isDestroyed) then(result) }
    }.start()
}

/** Parent unlock session: expires after a few idle minutes. */
object Session {
    private const val IDLE_MS = 3 * 60_000L
    @Volatile private var lastActive = 0L

    fun unlock() { lastActive = Device.elapsed() }
    fun lock() { lastActive = 0L }
    fun isUnlocked() = lastActive > 0 && Device.elapsed() - lastActive < IDLE_MS
    fun touch() { if (isUnlocked()) lastActive = Device.elapsed() }
}

/**
 * Base for PIN-protected screens: FLAG_SECURE in release builds (no screenshots / recents thumbnail) and a
 * PIN prompt whenever the session has expired.
 */
abstract class ParentActivity : Activity() {
    protected open val requiresPin: Boolean get() = PinManager.hasPin()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Release builds only, so debug builds can be screenshotted for docs.
        if (!BuildConfig.DEBUG) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onResume() {
        super.onResume()
        if (requiresPin && !Session.isUnlocked()) {
            startActivity(PinActivity.verifyIntent(this, javaClass))
            finish()
            return
        }
        Session.touch()
        render()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        Session.touch()
    }

    abstract fun render()

    protected fun open(cls: Class<*>) = startActivity(Intent(this, cls))
}
