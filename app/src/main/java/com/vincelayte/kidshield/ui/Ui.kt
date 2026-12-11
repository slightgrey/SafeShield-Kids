package com.vincelayte.kidshield.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import com.vincelayte.kidshield.BuildConfig
import com.vincelayte.kidshield.R
import com.vincelayte.kidshield.data.Device
import com.vincelayte.kidshield.data.PinManager

/**
 * Sets a font weight that works on OEM fonts too. HyperOS's system font (MiSans) is a variable font that
 * ignores bold styles and Typeface weights, so the weight goes through the font's 'wght' axis; fonts without
 * that axis get a typeface weight, plus synthetic bold before API 28.
 */
fun TextView.weight(weight: Int) {
    typeface = if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, weight, false)
    else if (weight >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    val variable = fontVariationSettings == null && setFontVariationSettings("'wght' $weight")
    paint.isFakeBoldText = !variable && Build.VERSION.SDK_INT < 28 && weight >= 600
}

/** Status colour of a line, pill or card. */
enum class Tone { OK, WARN, BAD }

enum class ButtonStyle { PRIMARY, TONAL, DANGER, TEXT }

/** Colours from res/values(-night)/colors.xml, so light and dark mode follow the phone. */
class Palette(c: Context) {
    val bg = c.getColor(R.color.ks_bg)
    val surface = c.getColor(R.color.ks_surface)
    val ink = c.getColor(R.color.ks_ink)
    val body = c.getColor(R.color.ks_body)
    val muted = c.getColor(R.color.ks_muted)
    val outline = c.getColor(R.color.ks_outline)
    val primary = c.getColor(R.color.ks_primary)
    val onPrimary = c.getColor(R.color.ks_on_primary)
    val tonal = c.getColor(R.color.ks_tonal)
    val onTonal = c.getColor(R.color.ks_on_tonal)
    val header = c.getColor(R.color.ks_header)
    val onHeader = c.getColor(R.color.ks_on_header)
    val headerMuted = c.getColor(R.color.ks_header_muted)
    private val good = c.getColor(R.color.ks_good)
    private val goodBg = c.getColor(R.color.ks_good_bg)
    private val warn = c.getColor(R.color.ks_warn)
    private val warnBg = c.getColor(R.color.ks_warn_bg)
    private val bad = c.getColor(R.color.ks_bad)
    private val badBg = c.getColor(R.color.ks_bad_bg)
    val night = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun fg(t: Tone) = when (t) { Tone.OK -> good; Tone.WARN -> warn; Tone.BAD -> bad }
    fun bg(t: Tone) = when (t) { Tone.OK -> goodBg; Tone.WARN -> warnBg; Tone.BAD -> badBg }
}

/**
 * Tiny programmatic UI kit: a green header, cards, stat tiles, status rows and pill buttons, built from
 * plain framework views (no extra libraries, so the APK stays small).
 */
class Form(
    val activity: Activity,
    val root: LinearLayout,
    private val headerHost: LinearLayout?,
    val p: Palette,
) {
    fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()
    private fun dpf(v: Float) = v * activity.resources.displayMetrics.density

    private fun <T : View> add(v: T, top: Int = 10): T {
        root.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = if (root.childCount == 0) 0 else dp(top) })
        return v
    }

    private fun rounded(color: Int, radiusDp: Float, strokeColor: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dpf(radiusDp)
        if (strokeColor != null) setStroke(dp(1), strokeColor)
    }

    private fun ripple(content: Drawable?, radiusDp: Float, rippleColor: Int = 0x33000000): Drawable =
        RippleDrawable(ColorStateList.valueOf(rippleColor), content, rounded(0xFFFFFFFF.toInt(), radiusDp))

    private fun label(text: CharSequence, size: Float, color: Int, weight: Int = 400) = TextView(activity).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        setLineSpacing(0f, 1.15f)
        if (weight != 400) this.weight(weight)
    }

    // ---- Header ------------------------------------------------------------------------------

    /**
     * Green band at the top of the screen: icon (or back arrow), title, optional subtitle, status pill and
     * step progress. Only one per screen.
     */
    fun header(
        title: String,
        subtitle: CharSequence? = null,
        status: Pair<Tone, String>? = null,
        progress: Pair<Int, Int>? = null,
        onBack: (() -> Unit)? = null,
    ) {
        val host = headerHost ?: return
        val band = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(p.header)
                val r = dpf(28f)
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
            }
            setPadding(dp(20), dp(14), dp(20), dp(24))
        }
        val top = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (onBack != null) {
            top.addView(TextView(activity).apply {
                text = "←"
                textSize = 24f
                setTextColor(p.onHeader)
                gravity = Gravity.CENTER
                background = ripple(null, 24f, 0x40FFFFFF)
                setOnClickListener { onBack() }
                contentDescription = "Back"
            }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = -dp(10) })
        } else {
            top.addView(ImageView(activity).apply {
                setImageResource(R.drawable.ic_stat_shield)
                imageTintList = ColorStateList.valueOf(p.onHeader)
            }, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(10) })
        }
        top.addView(label(title, 23f, p.onHeader, weight = 700))
        band.addView(top)
        if (subtitle != null) {
            band.addView(label(subtitle, 14f, p.headerMuted), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        }
        if (status != null) band.addView(pill(status.first, status.second), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
        if (progress != null) {
            val (current, total) = progress
            val bar = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (i in 0 until total) {
                bar.addView(View(activity).apply {
                    background = rounded(if (i <= current) p.onHeader else 0x40FFFFFF, 2f)
                }, LinearLayout.LayoutParams(0, dp(4), 1f).apply { if (i > 0) marginStart = dp(4) })
            }
            band.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(16) })
        }
        host.addView(band)
    }

    /** Status pill for the green header (same colours in light and dark mode). */
    private fun pill(tone: Tone, text: String): View {
        val (bg, fg, dot) = when (tone) {
            Tone.OK -> Triple(0x33FFFFFF, 0xFFFFFFFF.toInt(), 0xFF8EF0C3.toInt())
            Tone.WARN -> Triple(0xFFFFE9C7.toInt(), 0xFF5C3800.toInt(), 0xFFE09B2D.toInt())
            Tone.BAD -> Triple(0xFFFFDAD6.toInt(), 0xFF8C1D18.toInt(), 0xFFD93025.toInt())
        }
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(bg, 999f)
            setPadding(dp(12), dp(7), dp(14), dp(7))
            addView(View(activity).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(dot) } },
                LinearLayout.LayoutParams(dp(9), dp(9)).apply { marginEnd = dp(8) })
            addView(label(text, 14f, fg, weight = 600))
        }
    }

    // ---- Containers --------------------------------------------------------------------------

    /** A rounded card; [tone] tints it for warnings. */
    fun card(tone: Tone? = null, build: Form.() -> Unit): LinearLayout {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = if (tone != null) rounded(p.bg(tone), 22f) else rounded(p.surface, 22f, if (p.night) null else p.outline)
            setPadding(dp(18), dp(16), dp(18), dp(18))
        }
        Form(activity, box, null, p).build()
        return add(box, top = 12)
    }

    /** Row of number tiles, e.g. "1,284 / Blocked today". */
    fun stats(vararg tiles: Pair<String, String>) {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        tiles.forEachIndexed { i, (value, caption) ->
            val tile = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(p.surface, 22f, if (p.night) null else p.outline)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                addView(label(value, 30f, p.primary, weight = 700))
                addView(label(caption, 13f, p.muted))
            }
            row.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                .apply { if (i > 0) marginStart = dp(12) })
        }
        add(row, top = 12)
    }

    /** Small grey caption above a group of cards. */
    fun section(text: String) = add(label(text.uppercase(), 12f, p.muted, weight = 600).apply {
        letterSpacing = 0.08f
        setPadding(dp(4), 0, 0, 0)
    }, top = 22)

    // ---- Text --------------------------------------------------------------------------------

    fun title(text: CharSequence) = add(label(text, 20f, p.ink, weight = 700), top = 4)

    fun heading(text: CharSequence) = add(label(text, 16f, p.ink, weight = 600), top = 18)

    fun text(text: CharSequence) = add(label(text, 15f, p.body))

    fun note(text: CharSequence) = add(label(text, 13f, p.muted), top = 8)

    /** Coloured message line; hidden while its text is empty (e.g. a PIN error shown later). */
    fun alert(text: CharSequence, tone: Tone = Tone.BAD) = add(label(text, 14f, p.fg(tone), weight = 500)).apply {
        visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
        })
    }

    fun divider() = add(View(activity).apply { setBackgroundColor(p.outline) }, top = 16).also {
        it.layoutParams.height = dp(1)
    }

    /** "✓ Device admin" style line with a coloured round badge. */
    fun status(ok: Boolean, text: CharSequence) = status(if (ok) Tone.OK else Tone.BAD, text)

    fun status(tone: Tone, text: CharSequence): View {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(activity).apply {
            this.text = when (tone) { Tone.OK -> "✓"; Tone.WARN -> "!"; Tone.BAD -> "✕" }
            textSize = 12f
            weight(700)
            gravity = Gravity.CENTER
            setTextColor(p.fg(tone))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(p.bg(tone)) }
        }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(12) })
        row.addView(label(text, 15f, p.ink), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return add(row)
    }

    // ---- Controls ----------------------------------------------------------------------------

    private fun makeButton(text: CharSequence, style: ButtonStyle, enabled: Boolean, onClick: () -> Unit) = Button(activity).apply {
        this.text = text
        isAllCaps = false
        textSize = 15f
        weight(600)
        stateListAnimator = null
        elevation = 0f
        minHeight = dp(50); minimumHeight = dp(50)
        setPadding(dp(18), dp(10), dp(18), dp(10))
        val (bg, fg) = when (style) {
            ButtonStyle.PRIMARY -> p.primary to p.onPrimary
            ButtonStyle.TONAL -> p.tonal to p.onTonal
            ButtonStyle.DANGER -> p.bg(Tone.BAD) to p.fg(Tone.BAD)
            ButtonStyle.TEXT -> null to p.primary
        }
        background = ripple(bg?.let { rounded(it, 25f) }, 25f)
        setTextColor(fg)
        isEnabled = enabled
        alpha = if (enabled) 1f else 0.5f
        setOnClickListener { onClick() }
    }

    fun button(text: CharSequence, enabled: Boolean = true, style: ButtonStyle = ButtonStyle.TONAL, onClick: () -> Unit) =
        add(makeButton(text, style, enabled, onClick), top = 12)

    /** Buttons side by side, equal width. [styles] defaults to all tonal. */
    fun row(vararg buttons: Pair<String, () -> Unit>, styles: List<ButtonStyle> = emptyList()) {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.forEachIndexed { i, (text, action) ->
            row.addView(makeButton(text, styles.getOrElse(i) { ButtonStyle.TONAL }, true, action),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = dp(10) })
        }
        add(row, top = 12)
    }

    fun edit(hint: String, value: String = "", multiline: Boolean = false, pin: Boolean = false) = add(EditText(activity).apply {
        this.hint = hint
        setText(value)
        setTextColor(p.ink)
        setHintTextColor(p.muted)
        textSize = 16f
        background = rounded(if (p.night) p.bg else p.surface, 14f, p.outline)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        inputType = when {
            pin -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_VARIATION_URI
            else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        if (multiline) { minLines = 3; maxLines = 10; gravity = Gravity.TOP or Gravity.START }
        if (pin) {
            // The blinking cursor would cut through the centred "PIN" hint; show it once typing starts.
            isCursorVisible = false
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) { isCursorVisible = !s.isNullOrEmpty() }
            })
            filters = arrayOf(android.text.InputFilter.LengthFilter(6))
            textSize = 24f
            letterSpacing = 0.5f
            gravity = Gravity.CENTER
        }
    }, top = 12)

    /** Single-choice list (radio buttons). */
    fun choice(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
        val group = RadioGroup(activity)
        val tint = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(p.primary, p.muted))
        labels.forEachIndexed { i, text ->
            group.addView(RadioButton(activity).apply {
                id = 100 + i
                this.text = text
                textSize = 15f
                setTextColor(p.ink)
                buttonTintList = tint
                isChecked = i == selected
                setPadding(dp(6), dp(10), 0, dp(10))
            })
        }
        group.setOnCheckedChangeListener { _, id -> onSelect(id - 100) }
        add(group, top = 6)
    }
}

/** The parts of a form screen that stay in place between renders (see [setForm]). */
private class FormShell(val statusStrip: View, val scroll: ScrollView)

/**
 * Shows a scrolling screen: optional green header, then a padded column. Pads for system bars and the
 * keyboard; the status-bar strip takes the header colour.
 *
 * The first call builds the screen. Later calls (re-renders) only swap the scroll view's content, so the
 * status-bar strip keeps its height and the scroll position is kept: rebuilding the whole screen made it
 * jump for a frame (the "flicker" when the dashboard refreshed).
 */
fun Activity.setForm(build: Form.() -> Unit) {
    val p = Palette(this)
    val density = resources.displayMetrics.density
    val headerHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val pad = (16 * density).toInt()
        setPadding(pad, (18 * density).toInt(), pad, (36 * density).toInt())
    }
    Form(this, column, headerHost, p).build()
    val hasHeader = headerHost.childCount > 0
    if (!hasHeader) column.setPadding(column.paddingLeft, (20 * density).toInt(), column.paddingRight, column.paddingBottom)

    val content = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(headerHost)
        addView(column)
    }

    // Only once the window has its decor view: before that, Window.getInsetsController() throws on Android 17.
    fun applyBarAppearance() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        window.decorView.windowInsetsController?.setSystemBarsAppearance(
            (if (hasHeader || p.night) 0 else WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS) or
                (if (p.night) 0 else WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS),
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
        )
    }

    val existing = findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)?.tag as? FormShell
    if (existing != null) {
        // Re-render: ScrollView keeps its scrollY across the swap and clamps it at the next layout.
        existing.statusStrip.setBackgroundColor(if (hasHeader) p.header else p.bg)
        existing.scroll.removeAllViews()
        existing.scroll.addView(content)
        applyBarAppearance()
        return
    }

    val scroll = ScrollView(this).apply {
        setBackgroundColor(p.bg)
        isFillViewport = true
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(content)
    }
    val statusStrip = View(this).apply { setBackgroundColor(if (hasHeader) p.header else p.bg) }
    val screen = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(p.bg)
        addView(statusStrip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        tag = FormShell(statusStrip, scroll)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        screen.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            val ime = insets.getInsets(WindowInsets.Type.ime())
            statusStrip.layoutParams.height = bars.top
            v.setPadding(bars.left, 0, bars.right, maxOf(bars.bottom, ime.bottom))
            statusStrip.requestLayout()
            WindowInsets.CONSUMED
        }
    } else {
        screen.fitsSystemWindows = true
    }
    window.setBackgroundDrawable(ColorDrawable(p.bg))
    setContentView(screen)
    applyBarAppearance()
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
        // Release builds only, so debug/screenshot builds can be captured for docs.
        if (!BuildConfig.DEBUG && !BuildConfig.SCREENSHOTS) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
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
