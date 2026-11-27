package app.linis.cleaner

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView

/** Junk split into 4 groups, each reviewed and cleaned separately. */
class JunkScreen(act: MainActivity) : Screen(act) {
    private val ctx = act
    private val top = TopBar(act, "Junk files") { act.pop() }
    private val col = ctx.vbox().apply { setPadding(ctx.dp(16), ctx.dp(4), ctx.dp(16), ctx.dp(28)) }
    override val view: View

    init {
        val root = ctx.vbox().apply { setBackgroundColor(C.BG) }
        root.addView(top.view, lp(MATCH, WRAP))
        val sv = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(col) }
        root.addView(sv, lp(MATCH, 0, 1f))
        view = root
    }

    override fun onShow() = render()

    private fun render() {
        val r = act.result ?: return
        col.removeAllViews()
        top.sub.text = "${plural(r.junk.size, "item")} • ${fmtSize(r.junkSize)} • clean each group separately"
        col.addView(ctx.text("Your photos, videos and documents are never pre-selected here. Each group has its own Clean button, and you always confirm first.", 13f, 0xFFB7C3E8.toInt()).apply {
            setLineSpacing(0f, 1.25f)
            background = rounded(0xFF1A2040.toInt(), ctx.dpf(16f))
            setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(14), ctx.dp(12))
        }, lp(MATCH, WRAP).apply { bottomMargin = ctx.dp(14) })
        for (k in JunkKind.values()) col.addView(card(k, r.junk.filter { it.junk == k }), lp(MATCH, WRAP).apply { bottomMargin = ctx.dp(12) })
    }

    private fun card(k: JunkKind, items: List<FileItem>): View {
        val c = ctx.card()
        val head = ctx.hbox()
        head.addView(GlyphView(ctx, k.glyph, k.color), lp(ctx.dp(44), ctx.dp(44)))
        val tx = ctx.vbox().apply { setPadding(ctx.dp(14), 0, ctx.dp(8), 0) }
        tx.addView(ctx.text(k.title, 16f, C.TEXT, SANS_BOLD))
        tx.addView(ctx.text(plural(items.size, "item"), 12.5f, C.MUTED).margins(t = ctx.dp(4)))
        head.addView(tx, lp(0, WRAP, 1f))
        head.addView(ctx.text(fmtSize(items.sumOf { it.size }), 16f, k.color, SANS_BOLD))
        c.addView(head, lp(MATCH, WRAP))
        c.addView(ctx.text(k.desc, 13f, C.MUTED).apply { setLineSpacing(0f, 1.25f) }, lp(MATCH, WRAP).apply { topMargin = ctx.dp(12) })

        val toClean = items.filter { it.preselect && (k == JunkKind.THUMBS || k == JunkKind.EMPTY || it.cat !in ListScreen.PROTECTED) }
        val btns = ctx.hbox()
        val review = smallBtn("Review", C.ACCENT, 0x1F2EE6A8) { act.push(ListScreen.junk(act, k)) }
        val clean = smallBtn(if (toClean.isEmpty()) "Nothing to clean" else "Clean ${plural(toClean.size, "item")}",
            0xFFFFFFFF.toInt(), 0, danger = true) {
            act.confirmDelete(toClean, null) { render() }
        }
        if (toClean.isEmpty()) { clean.alpha = 0.4f; clean.isEnabled = false }
        if (items.isEmpty()) { review.alpha = 0.4f; review.isEnabled = false }
        btns.addView(review, lp(0, WRAP, 1f).apply { rightMargin = ctx.dp(10) })
        btns.addView(clean, lp(0, WRAP, 1f))
        c.addView(btns, lp(MATCH, WRAP).apply { topMargin = ctx.dp(14) })
        return c
    }

    private fun smallBtn(label: String, color: Int, bg: Int, danger: Boolean = false, onTap: () -> Unit) =
        ctx.text(label, 14f, color, SANS_BOLD).apply {
            gravity = Gravity.CENTER
            background = if (danger) ripple(gradient(ctx.dpf(14f), 0xFFFF6B6B.toInt(), C.DANGER), ctx.dpf(14f))
                         else ripple(rounded(bg, ctx.dpf(14f)), ctx.dpf(14f))
            setPadding(ctx.dp(8), ctx.dp(12), ctx.dp(8), ctx.dp(12))
            isClickable = true
            setOnClickListener { onTap() }
            pressable()
        }
}
