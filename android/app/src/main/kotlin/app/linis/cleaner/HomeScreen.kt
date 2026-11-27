package app.linis.cleaner

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class HomeScreen(act: MainActivity) : Screen(act) {
    private val ctx = act
    private val ring = RingView(ctx)
    private val usedText = ctx.text("", 15f, C.TEXT, SANS_BOLD)
    private val freeText = ctx.text("", 15f, C.TEXT, SANS_BOLD)
    private val permCard: LinearLayout
    private val scanBtn = ctx.primaryButton("Scan storage")
    private val statusText = ctx.text("", 13f, C.MUTED).apply { gravity = Gravity.CENTER }
    private val results = ctx.vbox()
    private val updateCard = ctx.card().apply {
        background = gradient(ctx.dpf(22f), 0xFF1A2550.toInt(), 0xFF163A3A.toInt())
        visibility = View.GONE
    }
    private val updTitle = ctx.text("", 16f, C.TEXT, SANS_BOLD)
    private val updBody = ctx.text("", 13f, 0xFFB7C3E8.toInt()).apply { setLineSpacing(0f, 1.25f); maxLines = 4 }
    private val updBtn = ctx.primaryButton("Update now")
    private val footer = ctx.text("", 12.5f, C.MUTED).apply { gravity = Gravity.CENTER }
    private val browseCard = ctx.card().apply { setPadding(ctx.dp(6), ctx.dp(6), ctx.dp(6), ctx.dp(6)) }
    private var lastSegKey = ""

    override val view: View

    init {
        val col = ctx.vbox().apply { setPadding(ctx.dp(20), ctx.dp(18), ctx.dp(20), ctx.dp(32)) }

        // Header
        val head = ctx.hbox()
        val titles = ctx.vbox()
        titles.addView(ctx.text("Linis", 30f, C.TEXT, SANS_BOLD))
        titles.addView(ctx.text("Keep your phone light and fast", 14f, C.MUTED).margins(t = ctx.dp(4)))
        head.addView(titles, lp(0, WRAP, 1f))
        head.addView(GlyphView(ctx, "gear", C.ACCENT).apply {
            contentDescription = "Settings"
            isClickable = true
            setOnClickListener { act.push(SettingsScreen(act)) }
            pressable()
        }, lp(ctx.dp(46), ctx.dp(46)))
        col.addView(head, lp(MATCH, WRAP))

        // Update card (hidden until a newer release exists)
        val uh = ctx.hbox()
        uh.addView(GlyphView(ctx, "big", C.ACCENT), lp(ctx.dp(40), ctx.dp(40)))
        uh.addView(updTitle.margins(l = ctx.dp(12)), lp(0, WRAP, 1f).apply { leftMargin = ctx.dp(12) })
        updateCard.addView(uh, lp(MATCH, WRAP))
        updateCard.addView(updBody, lp(MATCH, WRAP).apply { topMargin = ctx.dp(10) })
        updBtn.setOnClickListener { act.startUpdate() }
        updateCard.addView(updBtn, lp(MATCH, WRAP).apply { topMargin = ctx.dp(14) })
        col.addView(updateCard, lp(MATCH, WRAP).apply { topMargin = ctx.dp(18) })

        // Storage ring card
        val ringCard = ctx.card().apply { setGravity(Gravity.CENTER_HORIZONTAL); setPadding(ctx.dp(18), ctx.dp(24), ctx.dp(18), ctx.dp(20)) }
        ringCard.addView(ring, lp(ctx.dp(210), ctx.dp(210)))
        val legend = ctx.hbox().apply { setPadding(0, ctx.dp(20), 0, 0) }
        legend.addView(stat("Used", usedText, C.ACCENT2), lp(0, WRAP, 1f))
        legend.addView(View(ctx).apply { setBackgroundColor(C.STROKE) }, lp(ctx.dp(1), ctx.dp(36)))
        legend.addView(stat("Free", freeText, C.ACCENT), lp(0, WRAP, 1f))
        ringCard.addView(legend, lp(MATCH, WRAP))
        col.addView(ringCard, lp(MATCH, WRAP).apply { topMargin = ctx.dp(20) })

        // Permission card
        permCard = ctx.card().apply {
            background = rounded(0xFF1D2140.toInt(), ctx.dpf(22f), 0xFF34407A.toInt(), ctx.dp(1))
            val row = ctx.hbox()
            row.addView(GlyphView(ctx, "folder", C.WARN), lp(ctx.dp(42), ctx.dp(42)))
            val tx = ctx.vbox().apply { setPadding(ctx.dp(14), 0, 0, 0) }
            tx.addView(ctx.text("Allow file access", 16f, C.TEXT, SANS_BOLD))
            tx.addView(ctx.text("Linis needs to see your files to find junk and duplicates. Nothing gets deleted unless you confirm.", 13f, C.MUTED)
                .apply { setLineSpacing(0f, 1.25f) }.margins(t = ctx.dp(5)))
            row.addView(tx, lp(0, WRAP, 1f))
            addView(row)
            val b = ctx.text("Allow access", 15f, C.WARN, SANS_BOLD).apply {
                gravity = Gravity.CENTER
                background = ripple(rounded(0x22FFB547, ctx.dpf(14f)), ctx.dpf(14f))
                setPadding(0, ctx.dp(13), 0, ctx.dp(13))
                setOnClickListener { act.requestAccess() }
            }
            addView(b, lp(MATCH, WRAP).apply { topMargin = ctx.dp(14) })
        }
        col.addView(permCard, lp(MATCH, WRAP).apply { topMargin = ctx.dp(16) })

        scanBtn.setOnClickListener { if (act.scanning) act.stopScan() else act.startScan() }
        col.addView(scanBtn, lp(MATCH, WRAP).apply { topMargin = ctx.dp(20) })
        col.addView(statusText, lp(MATCH, WRAP).apply { topMargin = ctx.dp(12) })
        browseCard.addView(actionRow("folder", C.WARN, "Browse & organize files", "Open folders, move photos, videos and documents", -1) {
            act.push(BrowserScreen(act, act.storageRoot()))
        })
        col.addView(browseCard, lp(MATCH, WRAP).apply { topMargin = ctx.dp(18) })
        col.addView(results, lp(MATCH, WRAP))
        footer.setPadding(0, ctx.dp(14), 0, ctx.dp(6))
        footer.setOnClickListener { act.checkUpdates(manual = true) }
        col.addView(footer, lp(MATCH, WRAP).apply { topMargin = ctx.dp(18) })

        view = ScrollView(ctx).apply {
            isFillViewport = true; isVerticalScrollBarEnabled = false
            addView(col)
        }
    }

    private fun stat(label: String, value: TextView, dot: Int): View {
        val v = ctx.vbox().apply { setGravity(Gravity.CENTER_HORIZONTAL) }
        val l = ctx.hbox()
        l.addView(View(ctx).apply { background = rounded(dot, ctx.dpf(4f)) }, lp(ctx.dp(8), ctx.dp(8)))
        l.addView(ctx.text(label, 13f, C.MUTED).margins(l = ctx.dp(6)))
        v.addView(l); v.addView(value.margins(t = ctx.dp(6)))
        return v
    }

    override fun onShow() = render()

    fun render() {
        val (total, free) = act.storageTotals()
        val used = (total - free).coerceAtLeast(0)
        usedText.text = fmtSize(used)
        freeText.text = fmtSize(free)
        val pct = if (total > 0) (used * 100 / total).toInt() else 0
        ring.centerTop = "$pct%"
        ring.centerBottom = "of ${fmtSize(total)} used"

        val r = act.result
        val segs = ArrayList<RingView.Seg>()
        if (r != null && total > 0) {
            var known = 0L
            for (c in Cat.values()) {
                val s = r.catSize[c.ordinal]; known += s
                if (s > 0) segs.add(RingView.Seg(s / total.toFloat(), c.color))
            }
            val rest = (used - known).coerceAtLeast(0)
            segs.add(RingView.Seg(rest / total.toFloat(), 0xFF4A5276.toInt()))
        } else if (total > 0) segs.add(RingView.Seg(used / total.toFloat(), C.ACCENT2))
        val key = segs.joinToString { "%.4f".format(it.fraction) }
        if (key != lastSegKey) { lastSegKey = key; ring.setSegments(segs) } else ring.invalidate()

        permCard.visibility = if (act.hasAccess()) View.GONE else View.VISIBLE
        browseCard.visibility = if (act.hasAccess() && !act.scanning) View.VISIBLE else View.GONE
        renderProgress()
        renderResults(r, used)
        renderUpdate()
    }

    fun renderUpdate() {
        val v = try { app.linis.cleaner.data.Updater.installedName(ctx) } catch (e: Exception) { "?" }
        footer.text = if (act.checkingUpdate) "Linis v$v • checking for updates…" else "Linis v$v • Tap to check for updates"
        val u = act.update
        if (u == null) { updateCard.visibility = View.GONE; return }
        updateCard.visibility = View.VISIBLE
        updTitle.text = "Update available: ${u.title}"
        val st = act.updateStatus
        updBody.text = st ?: (u.notes.trim().ifEmpty { "A new version of Linis is ready." } + "\n\nSize: ${fmtSize(u.apkSize)}")
        updBtn.text = if (act.updating) "Updating…" else "Update now"
        updBtn.alpha = if (act.updating) 0.5f else 1f
        updBtn.isEnabled = !act.updating
    }

    fun renderProgress() {
        ring.spinning = act.scanning
        if (act.scanning) {
            scanBtn.text = "Stop scan"
            scanBtn.background = ripple(rounded(C.SURFACE2, ctx.dpf(18f), C.STROKE, ctx.dp(1)), ctx.dpf(18f))
            scanBtn.setTextColor(C.TEXT)
            val p = act.progress
            val pctTxt = if (p != null && p.fraction >= 0) " ${(p.fraction * 100).toInt()}%" else ""
            statusText.text = if (p != null) "${p.phase}…$pctTxt\n${p.detail}" else "Scanning…"
            statusText.setLineSpacing(0f, 1.3f)
            statusText.visibility = View.VISIBLE
        } else {
            val r = act.result
            scanBtn.text = if (r == null) "Scan storage" else "Scan again"
            scanBtn.background = ripple(gradient(ctx.dpf(18f), C.ACCENT, 0xFF22C4E0.toInt()), ctx.dpf(18f))
            scanBtn.setTextColor(0xFF06131A.toInt())
            if (r == null) {
                statusText.text = "Finds junk, duplicate and large files in seconds"
            } else {
                statusText.text = "Scanned ${r.files.size} files in ${"%.1f".format(r.durationMs / 1000.0)}s"
            }
        }
    }

    private fun renderResults(r: ScanResult?, used: Long) {
        results.removeAllViews()
        if (r == null || act.scanning) return
        val reclaim = r.junkSize + r.dupWasted
        val sumCard = ctx.card().apply {
            background = gradient(ctx.dpf(22f), 0xFF163A3A.toInt(), 0xFF1A2550.toInt())
        }
        sumCard.addView(ctx.text("You can free up", 14f, 0xFFB8F5E0.toInt(), SANS_MED))
        sumCard.addView(ctx.text(fmtSize(reclaim), 34f, C.TEXT, SANS_BOLD).margins(t = ctx.dp(6)))
        sumCard.addView(ctx.text("from junk and duplicate files. Review each list, then tap delete.", 13f, 0xFFB7C3E8.toInt())
            .apply { setLineSpacing(0f, 1.25f) }.margins(t = ctx.dp(6)))
        results.addView(sumCard, lp(MATCH, WRAP).apply { topMargin = ctx.dp(22) })

        results.addView(section("Clean up"))
        val actions = ctx.card().apply { setPadding(ctx.dp(6), ctx.dp(6), ctx.dp(6), ctx.dp(6)) }
        actions.addView(actionRow("junk", C.WARN, "Junk files", "4 groups • temp & logs, thumbnails, old APKs, empty", r.junkSize) {
            act.push(JunkScreen(act))
        })
        actions.addView(divider())
        actions.addView(actionRow("copy", C.ACCENT, "Duplicate files", "${plural(r.dups.size, "group")} • ${plural(r.dups.sumOf { it.items.size - 1 }, "extra copy", "extra copies")}", r.dupWasted) {
            act.push(ListScreen.duplicates(act))
        })
        actions.addView(divider())
        actions.addView(actionRow("big", C.ACCENT2, "Large files", "${plural(r.large.size, "file")} over 50 MB", r.largeSize) {
            act.push(ListScreen.large(act))
        })
        results.addView(actions, lp(MATCH, WRAP))

        results.addView(section("What's using space"))
        val cats = ctx.card().apply { setPadding(ctx.dp(6), ctx.dp(6), ctx.dp(6), ctx.dp(6)) }
        val maxSize = (Cat.values().maxOf { r.catSize[it.ordinal] }).coerceAtLeast(1)
        Cat.values().sortedByDescending { r.catSize[it.ordinal] }.forEachIndexed { i, c ->
            if (i > 0) cats.addView(divider())
            cats.addView(catRow(c, r.catCount[c.ordinal], r.catSize[c.ordinal], r.catSize[c.ordinal] / maxSize.toFloat()))
        }
        results.addView(cats, lp(MATCH, WRAP))
    }

    private fun section(t: String) = ctx.text(t, 17f, C.TEXT, SANS_BOLD).apply {
        layoutParams = lp(MATCH, WRAP).apply { topMargin = ctx.dp(26); bottomMargin = ctx.dp(12); leftMargin = ctx.dp(4) }
    }

    private fun divider() = View(ctx).apply {
        setBackgroundColor(C.STROKE)
        layoutParams = lp(MATCH, ctx.dp(1)).apply { leftMargin = ctx.dp(68); rightMargin = ctx.dp(12) }
    }

    private fun actionRow(glyph: String, color: Int, title: String, sub: String, size: Long, onTap: () -> Unit): View {
        val row = ctx.hbox().apply {
            setPadding(ctx.dp(12), ctx.dp(14), ctx.dp(8), ctx.dp(14))
            background = ripple(rounded(0, ctx.dpf(16f)), ctx.dpf(16f))
            isClickable = true
            setOnClickListener { onTap() }
        }
        row.addView(GlyphView(ctx, glyph, color), lp(ctx.dp(44), ctx.dp(44)))
        val tx = ctx.vbox().apply { setPadding(ctx.dp(14), 0, ctx.dp(8), 0) }
        tx.addView(ctx.text(title, 16f, C.TEXT, SANS_MED))
        tx.addView(ctx.text(sub, 12.5f, C.MUTED).apply { maxLines = 2 }.margins(t = ctx.dp(4)))
        row.addView(tx, lp(0, WRAP, 1f))
        if (size >= 0) row.addView(ctx.text(fmtSize(size), 15f, color, SANS_BOLD))
        row.addView(GlyphView(ctx, "chev", C.MUTED).apply { bgAlpha = 0 }, lp(ctx.dp(24), ctx.dp(24)))
        return row
    }

    private fun catRow(c: Cat, count: Int, size: Long, frac: Float): View {
        val row = ctx.hbox().apply {
            setPadding(ctx.dp(12), ctx.dp(12), ctx.dp(12), ctx.dp(12))
            background = ripple(rounded(0, ctx.dpf(16f)), ctx.dpf(16f))
            isClickable = true
            setOnClickListener { if (count > 0) act.push(ListScreen.category(act, c)) }
        }
        row.addView(GlyphView(ctx, glyphFor(c), c.color), lp(ctx.dp(40), ctx.dp(40)))
        val tx = ctx.vbox().apply { setPadding(ctx.dp(14), 0, ctx.dp(12), 0) }
        val top = ctx.hbox()
        top.addView(ctx.text(c.label, 15f, C.TEXT, SANS_MED), lp(0, WRAP, 1f))
        top.addView(ctx.text(fmtSize(size), 14f, C.TEXT, SANS_BOLD))
        tx.addView(top, lp(MATCH, WRAP))
        tx.addView(BarView(ctx, c.color, frac), lp(MATCH, ctx.dp(6)).apply { topMargin = ctx.dp(8) })
        tx.addView(ctx.text(plural(count, "file"), 12f, C.MUTED).margins(t = ctx.dp(6)))
        row.addView(tx, lp(0, WRAP, 1f))
        return row
    }
}
