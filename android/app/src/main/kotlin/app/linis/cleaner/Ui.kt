package app.linis.cleaner

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

object C {
    const val BG = 0xFF0E1120.toInt()
    const val SURFACE = 0xFF171B2E.toInt()
    const val SURFACE2 = 0xFF20253D.toInt()
    const val STROKE = 0xFF262C47.toInt()
    const val TEXT = 0xFFF2F4FF.toInt()
    const val MUTED = 0xFF8C93B5.toInt()
    const val ACCENT = 0xFF2EE6A8.toInt()
    const val ACCENT2 = 0xFF3B82F6.toInt()
    const val DANGER = 0xFFFF5C7A.toInt()
    const val WARN = 0xFFFFB547.toInt()
    const val TRACK = 0xFF262C47.toInt()
}

val SANS: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
val SANS_MED: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
val SANS_BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD)

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeW: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(color); setCornerRadius(radius)
        if (strokeW > 0) setStroke(strokeW, stroke)
    }

fun gradient(radius: Float, vararg colors: Int): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply { setCornerRadius(radius) }

fun ripple(content: Drawable, radius: Float): Drawable {
    val mask = rounded(Color.WHITE, radius)
    return RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, mask)
}

fun Context.text(s: CharSequence, sizeSp: Float, color: Int = C.TEXT, face: Typeface = SANS): TextView =
    TextView(this).apply {
        text = s; textSize = sizeSp; setTextColor(color); typeface = face
        includeFontPadding = false
    }

fun Context.vbox(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
fun Context.hbox(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; setGravity(Gravity.CENTER_VERTICAL)
}

fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(w, h, weight)

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun View.margins(l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): View {
    val p = layoutParams as? ViewGroup.MarginLayoutParams ?: LinearLayout.LayoutParams(WRAP, WRAP)
    p.setMargins(l, t, r, b); layoutParams = p; return this
}

/** Soft "press" scale effect for a friendlier feel. */
fun View.pressable(): View {
    setOnTouchListener { v, e ->
        when (e.action) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
        }
        false
    }
    return this
}

fun Context.card(): LinearLayout = vbox().apply {
    background = Theme.surface(this@card, dpf(22f))
    Theme.decorate(this, dpf(22f))
    setPadding(dp(18), dp(18), dp(18), dp(18))
}

fun Context.primaryButton(label: String): TextView = text(label, 16f, 0xFF06131A.toInt(), SANS_BOLD).apply {
    gravity = Gravity.CENTER
    background = ripple(gradient(dpf(18f), C.ACCENT, 0xFF22C4E0.toInt()), dpf(18f))
    setPadding(dp(16), dp(17), dp(16), dp(17))
    isClickable = true; isFocusable = true
    elevation = dpf(4f)
    pressable()
}

fun Context.dangerButton(label: String): TextView = text(label, 16f, Color.WHITE, SANS_BOLD).apply {
    gravity = Gravity.CENTER
    background = ripple(gradient(dpf(18f), 0xFFFF6B6B.toInt(), C.DANGER), dpf(18f))
    setPadding(dp(16), dp(17), dp(16), dp(17))
    isClickable = true; isFocusable = true
    pressable()
}

fun Context.chip(label: String, color: Int): TextView = text(label, 12f, color, SANS_MED).apply {
    background = rounded((color and 0x00FFFFFF) or 0x22000000, dpf(20f))
    setPadding(dp(10), dp(5), dp(10), dp(5))
}

fun fmtSize(bytes: Long): String {
    if (bytes < 1000) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var v = bytes / 1000.0
    var i = 0
    while (v >= 1000 && i < units.size - 1) { v /= 1000; i++ }
    return if (v >= 100) String.format("%.0f %s", v, units[i]) else String.format("%.1f %s", v, units[i])
}

fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

/** Ease-out curve (own implementation; the platform class doesn't resolve against this SDK jar). */
class Decel(private val factor: Float = 1f) : android.animation.TimeInterpolator {
    override fun getInterpolation(t: Float): Float =
        if (factor == 1f) 1f - (1f - t) * (1f - t) else (1.0 - Math.pow(1.0 - t, 2.0 * factor)).toFloat()
}

fun Context.secondaryButton(label: String): TextView = text(label, 16f, C.ACCENT, SANS_BOLD).apply {
    gravity = Gravity.CENTER
    background = ripple(rounded(0x1F2EE6A8, dpf(18f), 0x552EE6A8, dp(1)), dpf(18f))
    setPadding(dp(12), dp(17), dp(12), dp(17))
    isClickable = true; isFocusable = true
    pressable()
}
