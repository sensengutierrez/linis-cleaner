package app.linis.cleaner

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Shared top bar: back button, title, subtitle, optional right-side action. */
class TopBar(act: MainActivity, title: String, onBack: () -> Unit) {
    val view: LinearLayout = act.hbox().apply { setPadding(act.dp(8), act.dp(10), act.dp(16), act.dp(8)) }
    val title: TextView = act.text(title, 20f, C.TEXT, SANS_BOLD).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }
    val sub: TextView = act.text("", 13f, C.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.START }
    init {
        val back = GlyphView(act, "back", C.TEXT).apply {
            bgAlpha = 0
            background = ripple(rounded(0, act.dpf(20f)), act.dpf(20f))
            isClickable = true
            setOnClickListener { onBack() }
            contentDescription = "Back"
        }
        view.addView(back, lp(act.dp(44), act.dp(44)))
        val tt = act.vbox().apply { setPadding(act.dp(6), 0, 0, 0) }
        tt.addView(this.title, lp(MATCH, WRAP))
        tt.addView(sub, lp(MATCH, WRAP).apply { topMargin = act.dp(4) })
        view.addView(tt, lp(0, WRAP, 1f))
    }
    fun addAction(v: View) { view.addView(v) }
}
