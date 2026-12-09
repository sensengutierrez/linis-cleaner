package app.linis.cleaner

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch

/** Look & feel: background, box style, animated border. */
class SettingsScreen(act: MainActivity) : Screen(act) {
    private val ctx = act
    private val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false }
    override val view: View

    init {
        val root = ctx.vbox()
        val top = TopBar(act, "Settings") { act.pop() }
        top.sub.text = "Look & feel, sharing, apps"
        root.addView(top.view, lp(MATCH, WRAP))
        val col = ctx.vbox().apply { setPadding(ctx.dp(16), ctx.dp(4), ctx.dp(16), ctx.dp(32)) }
        scroll.addView(col)
        root.addView(scroll, lp(MATCH, 0, 1f))
        view = root

        // ---- Background ----
        col.addView(section("Background"))
        val bgCard = ctx.card().apply { setPadding(ctx.dp(12), ctx.dp(14), ctx.dp(12), ctx.dp(14)) }
        val strip = ctx.hbox().apply { setPadding(ctx.dp(4), 0, ctx.dp(4), 0) }
        for (b in Theme.Bg.values()) strip.addView(swatch(b))
        bgCard.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(strip) }, lp(MATCH, WRAP))

        if (Theme.bg == Theme.Bg.PHOTO) {
            val dimRow = ctx.hbox().apply { setPadding(ctx.dp(4), ctx.dp(16), ctx.dp(4), 0) }
            val dimLabel = ctx.text("Darken photo ${Theme.dim}%", 14f, C.TEXT, SANS_MED)
            dimRow.addView(dimLabel, lp(0, WRAP, 1f))
            dimRow.addView(ctx.text("Change photo", 14f, C.ACCENT, SANS_BOLD).apply {
                setPadding(ctx.dp(10), ctx.dp(6), ctx.dp(4), ctx.dp(6))
                setOnClickListener { act.pickBackgroundPhoto() }
            })
            bgCard.addView(dimRow, lp(MATCH, WRAP))
            val seek = SeekBar(ctx).apply {
                max = 85; progress = Theme.dim
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {
                        Theme.dim = p; dimLabel.text = "Darken photo $p%"; act.bgView.invalidate()
                    }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) { Theme.save(ctx) }
                })
            }
            bgCard.addView(seek, lp(MATCH, WRAP).apply { topMargin = ctx.dp(6) })
            bgCard.addView(ctx.text("Tip: more darkening keeps text easy to read.", 12f, C.MUTED).margins(l = ctx.dp(4), t = ctx.dp(4)))
        }
        col.addView(bgCard, lp(MATCH, WRAP))

        // ---- Box style ----
        col.addView(section("Box style"))
        for (b in Theme.Box.values()) col.addView(boxRow(b), lp(MATCH, WRAP).apply { bottomMargin = ctx.dp(10) })

        // ---- Border ----
        col.addView(section("Animation"))
        val bc = ctx.card()
        val row = ctx.hbox()
        val tx = ctx.vbox()
        tx.addView(ctx.text("Animated rainbow border", 16f, C.TEXT, SANS_BOLD))
        tx.addView(ctx.text("A glowing colour edge that keeps moving around the boxes.", 13f, C.MUTED)
            .apply { setLineSpacing(0f, 1.2f) }.margins(t = ctx.dp(5)))
        row.addView(tx, lp(0, WRAP, 1f))
        val sw = Switch(ctx).apply {
            isChecked = Theme.border
            setOnCheckedChangeListener { _, on -> Theme.border = on; act.main.postDelayed({ act.applyTheme() }, 180) }
        }
        row.addView(sw, lp(WRAP, WRAP).apply { leftMargin = ctx.dp(10) })
        bc.addView(row, lp(MATCH, WRAP))
        col.addView(bc, lp(MATCH, WRAP))

        // ---- Share ----
        col.addView(section("Share Linis"))
        val share = ctx.card().apply { setGravity(Gravity.CENTER_HORIZONTAL) }
        share.addView(ctx.text("Scan to download the latest version", 14f, C.TEXT, SANS_MED).apply { gravity = Gravity.CENTER }, lp(MATCH, WRAP))
        share.addView(QrView(ctx), lp(ctx.dp(220), ctx.dp(220)).apply { topMargin = ctx.dp(14) })
        share.addView(ctx.text(QrData.URL.removePrefix("https://"), 12f, C.MUTED).apply {
            gravity = Gravity.CENTER; setTextIsSelectable(true)
        }, lp(MATCH, WRAP).apply { topMargin = ctx.dp(12) })
        val shareBtns = ctx.hbox()
        val copy = ctx.secondaryButton("Copy link").apply {
            setOnClickListener {
                val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Linis download link", QrData.URL))
                act.toast("Link copied")
            }
        }
        val send = ctx.primaryButton("Share").apply {
            setOnClickListener {
                val msg = "Linis Cleaner: fast storage cleaner for Android. Download the APK: ${QrData.URL}"
                val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_TEXT, msg)
                act.startActivity(android.content.Intent.createChooser(i, "Share Linis"))
            }
        }
        shareBtns.addView(copy, lp(0, WRAP, 1f).apply { rightMargin = ctx.dp(10) })
        shareBtns.addView(send, lp(0, WRAP, 1f))
        share.addView(shareBtns, lp(MATCH, WRAP).apply { topMargin = ctx.dp(14) })
        share.addView(ctx.text("Your friend opens the link, downloads the APK and allows \"Install unknown apps\". After that, Linis updates itself.", 12f, C.MUTED)
            .apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f) }, lp(MATCH, WRAP).apply { topMargin = ctx.dp(12) })
        col.addView(share, lp(MATCH, WRAP))

        // ---- Our apps ----
        col.addView(section("Our apps"))
        for (app in OurApps.list) col.addView(appRow(app), lp(MATCH, WRAP).apply { bottomMargin = ctx.dp(10) })

        col.addView(ctx.text("Reset to default look", 14f, C.MUTED, SANS_MED).apply {
            gravity = Gravity.CENTER
            setPadding(0, ctx.dp(22), 0, ctx.dp(8))
            setOnClickListener {
                Theme.bg = Theme.Bg.MIDNIGHT; Theme.box = Theme.Box.SOLID; Theme.border = false; Theme.dim = 45
                act.applyTheme()
            }
        }, lp(MATCH, WRAP))
    }

    fun scrollY() = scroll.scrollY
    fun restoreScroll(y: Int) { scroll.post { scroll.scrollTo(0, y) } }

    private fun section(t: String) = ctx.text(t, 17f, C.TEXT, SANS_BOLD).apply {
        layoutParams = lp(MATCH, WRAP).apply { topMargin = ctx.dp(20); bottomMargin = ctx.dp(10); leftMargin = ctx.dp(4) }
    }

    private fun swatch(b: Theme.Bg): View {
        val selected = Theme.bg == b
        val box = ctx.vbox().apply { setGravity(Gravity.CENTER_HORIZONTAL); setPadding(ctx.dp(5), 0, ctx.dp(5), 0) }
        val frame = FrameLayout(ctx).apply {
            background = rounded(0xFF0E1120.toInt(), ctx.dpf(14f))
            clipToOutline = true
        }
        val hasPhoto = Theme.photoFile(ctx).exists()
        if (b != Theme.Bg.PHOTO || hasPhoto) frame.addView(BgView(ctx, b), FrameLayout.LayoutParams(MATCH, MATCH))
        if (b == Theme.Bg.PHOTO) {
            val plus = GlyphView(ctx, "plus", C.TEXT).apply { bgAlpha = 0x40 }
            frame.addView(plus, FrameLayout.LayoutParams(ctx.dp(34), ctx.dp(34), Gravity.CENTER))
        }
        if (selected) frame.foreground = rounded(0, ctx.dpf(14f), C.ACCENT, ctx.dp(3))
        else frame.foreground = rounded(0, ctx.dpf(14f), 0x33FFFFFF, ctx.dp(1))
        box.addView(frame, lp(ctx.dp(68), ctx.dp(112)))
        box.addView(ctx.text(b.label, 12.5f, if (selected) C.ACCENT else C.MUTED, if (selected) SANS_BOLD else SANS_MED).margins(t = ctx.dp(8)))
        box.setOnClickListener {
            if (b == Theme.Bg.PHOTO) act.pickBackgroundPhoto()
            else { Theme.bg = b; act.applyTheme() }
        }
        return box
    }

    private fun boxRow(b: Theme.Box): View {
        val selected = Theme.box == b
        val row = ctx.hbox().apply {
            setPadding(ctx.dp(16), ctx.dp(16), ctx.dp(16), ctx.dp(16))
            background = ripple(Theme.surface(ctx, ctx.dpf(18f), style = b), ctx.dpf(18f))
            isClickable = true
            setOnClickListener { if (!selected) { Theme.box = b; act.applyTheme() } }
        }
        val tx = ctx.vbox()
        tx.addView(ctx.text(b.label, 16f, C.TEXT, SANS_BOLD))
        tx.addView(ctx.text(b.desc, 13f, if (b == Theme.Box.FROSTED) 0xFFE6EAFF.toInt() else C.MUTED).margins(t = ctx.dp(4)))
        row.addView(tx, lp(0, WRAP, 1f))
        row.addView(CheckDot(ctx).apply { checked = selected }, lp(ctx.dp(26), ctx.dp(26)))
        return row
    }

    private fun appRow(app: OurApps.App): View {
        val row = ctx.hbox().apply {
            setGravity(Gravity.CENTER_VERTICAL)
            setPadding(ctx.dp(14), ctx.dp(14), ctx.dp(14), ctx.dp(14))
            background = Theme.surface(ctx, ctx.dpf(18f))
        }
        val logo = android.widget.ImageView(ctx).apply {
            setImageResource(app.icon)
            background = rounded(0xFF0E1120.toInt(), ctx.dpf(14f)); clipToOutline = true
        }
        row.addView(logo, lp(ctx.dp(52), ctx.dp(52)))
        val tx = ctx.vbox()
        tx.addView(ctx.text(app.name, 16f, C.TEXT, SANS_BOLD))
        tx.addView(ctx.text(app.desc, 13f, C.MUTED).apply { setLineSpacing(0f, 1.15f) }.margins(t = ctx.dp(3)))
        row.addView(tx, lp(0, WRAP, 1f).apply { leftMargin = ctx.dp(14); rightMargin = ctx.dp(10) })
        val dl = ctx.primaryButton("Download").apply {
            textSize = 14f
            setPadding(ctx.dp(16), ctx.dp(10), ctx.dp(16), ctx.dp(10))
            setOnClickListener { OurApps.download(act, app) }
        }
        row.addView(dl, lp(WRAP, WRAP))
        return row
    }
}
