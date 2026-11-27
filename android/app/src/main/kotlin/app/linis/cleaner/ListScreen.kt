package app.linis.cleaner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.media.ThumbnailUtils
import android.provider.MediaStore
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

sealed class Row {
    class Header(val title: String, val sub: String, val group: DupGroup) : Row()
    class Item(val item: FileItem, val group: DupGroup?, val first: Boolean) : Row()
    /** Collapsible folder header: shows where files come from (e.g. WhatsApp). */
    class Folder(val dir: String, val label: String, val sub: String, val items: List<Item>, val expanded: Boolean) : Row()
}

object Thumbs {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 10).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val pool = Executors.newFixedThreadPool(3)

    fun bind(act: MainActivity, item: FileItem, g: GlyphView) {
        g.tag = item.path
        g.bitmap = cache.get(item.path)
        if (g.bitmap != null || item.isDir) return
        if (item.cat != Cat.IMAGES && item.cat != Cat.VIDEOS && item.cat != Cat.APKS) return
        pool.execute {
            if (g.tag != item.path) return@execute
            val b = try { make(act, item) } catch (e: Throwable) { null } ?: return@execute
            cache.put(item.path, b)
            act.main.post { if (g.tag == item.path) g.bitmap = b }
        }
    }

    private fun make(act: MainActivity, item: FileItem): Bitmap? = when (item.cat) {
        Cat.IMAGES -> {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(item.path, o)
            var s = 1
            while (o.outWidth / (s * 2) >= 120 && o.outHeight / (s * 2) >= 120) s *= 2
            BitmapFactory.decodeFile(item.path, BitmapFactory.Options().apply { inSampleSize = s })
        }
        Cat.VIDEOS -> ThumbnailUtils.createVideoThumbnail(item.path, MediaStore.Images.Thumbnails.MINI_KIND)
        Cat.APKS -> {
            val pm = act.packageManager
            val info = pm.getPackageArchiveInfo(item.path, 0)
            val ai = info?.applicationInfo
            if (ai == null) null else {
                ai.sourceDir = item.path; ai.publicSourceDir = item.path
                val d = ai.loadIcon(pm)
                if (d is BitmapDrawable) d.bitmap else {
                    val bmp = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
                    d.setBounds(0, 0, 144, 144); d.draw(Canvas(bmp)); bmp
                }
            }
        }
        else -> null
    }
}

class ListScreen(
    act: MainActivity,
    private val title: String,
    private val note: String?,
    private val rows: MutableList<Row>,
    private val emptyText: String,
    private val allowMove: Boolean = false,
    private val isJunk: Boolean = false,
) : Screen(act) {
    private val moveBtn = act.secondaryButton("Move to folder")
    private val ctx = act
    private val subText = ctx.text("", 13f, C.MUTED)
    private val selAll = ctx.text("Select all", 14f, C.ACCENT, SANS_MED)
    private val delBtn = ctx.dangerButton("Delete")
    private val list = ListView(ctx)
    private val empty = ctx.vbox()
    private val adapter = Adapter()
    private val display = ArrayList<Row>()
    private val expanded = HashMap<String, Boolean>()
    private val byFolder = rows.none { it is Row.Header }
    private val dateFmt = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())

    override val view: View

    companion object {
        fun junk(act: MainActivity, kind: JunkKind): ListScreen {
            val items = act.result!!.junk.filter { it.junk == kind }
            // Real photos/videos/documents are never pre-selected for deletion.
            items.forEach { it.selected = it.preselect && (kind == JunkKind.THUMBS || kind == JunkKind.EMPTY || it.cat !in PROTECTED) }
            val tip = if (items.any { it.cat == Cat.IMAGES || it.cat == Cat.VIDEOS }) " Want to keep a picture? Tap Save to move it to a folder instead of deleting it." else ""
            return ListScreen(act, kind.title, kind.desc + tip,
                items.map { Row.Item(it, null, false) }.toMutableList(), "Nothing to clean here.", allowMove = true, isJunk = true)
        }

        val PROTECTED = setOf(Cat.IMAGES, Cat.VIDEOS, Cat.DOCS)

        fun large(act: MainActivity): ListScreen {
            val r = act.result!!
            r.large.forEach { it.selected = false }
            return ListScreen(act, "Large files", "Biggest files on your phone. Tap the picture to open a file before deciding.",
                r.large.map { Row.Item(it, null, false) }.toMutableList(), "No files over 50 MB.", allowMove = true)
        }

        fun category(act: MainActivity, c: Cat): ListScreen {
            val items = act.result!!.byCat(c)
            items.forEach { it.selected = false }
            return ListScreen(act, c.label, "Tick files to move them into a folder (to organize or keep them safe) or to delete them.",
                items.map { Row.Item(it, null, false) }.toMutableList(), "Nothing here.", allowMove = true)
        }

        fun duplicates(act: MainActivity): ListScreen {
            val r = act.result!!
            val rows = ArrayList<Row>()
            for (g in r.dups) {
                g.items.forEachIndexed { i, f -> f.selected = i > 0 }
                rows.add(Row.Header("${g.items.size} copies of ${g.items[0].name}", "${fmtSize(g.size)} each", g))
                g.items.forEachIndexed { i, f -> rows.add(Row.Item(f, g, i == 0)) }
            }
            return ListScreen(act, "Duplicate files", "Same content, stored more than once. We kept the oldest copy in each group unselected so you never lose the original.",
                rows, "No duplicates found. Nice!")
        }
    }

    init {
        val col = ctx.vbox()

        // Top bar
        val bar = ctx.hbox().apply { setPadding(ctx.dp(8), ctx.dp(10), ctx.dp(16), ctx.dp(8)) }
        val back = GlyphView(ctx, "back", C.TEXT).apply {
            bgAlpha = 0
            background = ripple(rounded(0, ctx.dpf(20f)), ctx.dpf(20f))
            isClickable = true
            setOnClickListener { act.pop() }
            contentDescription = "Back"
        }
        bar.addView(back, lp(ctx.dp(44), ctx.dp(44)))
        val tt = ctx.vbox().apply { setPadding(ctx.dp(6), 0, 0, 0) }
        tt.addView(ctx.text(title, 20f, C.TEXT, SANS_BOLD))
        tt.addView(subText.margins(t = ctx.dp(4)))
        bar.addView(tt, lp(0, WRAP, 1f))
        selAll.setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(8))
        selAll.background = ripple(rounded(0x1A2EE6A8, ctx.dpf(16f)), ctx.dpf(16f))
        selAll.setOnClickListener { toggleAll() }
        bar.addView(selAll)
        col.addView(bar, lp(MATCH, WRAP))

        list.divider = null
        list.selector = android.graphics.drawable.ColorDrawable(0)
        list.isVerticalScrollBarEnabled = false
        list.clipToPadding = false
        list.setPadding(ctx.dp(16), 0, ctx.dp(16), ctx.dp(16))
        if (note != null) {
            val n = ctx.text(note, 13f, 0xFFB7C3E8.toInt()).apply {
                setLineSpacing(0f, 1.25f)
                background = Theme.note(ctx, ctx.dpf(16f))
                setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(14), ctx.dp(12))
            }
            val wrap = FrameLayout(ctx).apply { setPadding(0, ctx.dp(4), 0, ctx.dp(12)); addView(n) }
            list.addHeaderView(wrap, null, false)
        }
        list.adapter = adapter

        val body = FrameLayout(ctx)
        body.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        empty.setGravity(Gravity.CENTER)
        empty.addView(GlyphView(ctx, "shield", C.ACCENT), lp(ctx.dp(72), ctx.dp(72)))
        empty.addView(ctx.text("All clean!", 20f, C.TEXT, SANS_BOLD).margins(t = ctx.dp(16)))
        empty.addView(ctx.text(emptyText, 14f, C.MUTED).apply { gravity = Gravity.CENTER }.margins(t = ctx.dp(6)))
        body.addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
        col.addView(body, lp(MATCH, 0, 1f))

        val bottom = FrameLayout(ctx).apply {
            setPadding(ctx.dp(16), ctx.dp(10), ctx.dp(16), ctx.dp(16))
            setBackgroundColor(Theme.scrim)
        }
        delBtn.setOnClickListener { deleteSelected() }
        if (allowMove) {
            val two = ctx.hbox()
            moveBtn.setOnClickListener { moveSelected() }
            two.addView(moveBtn, lp(0, WRAP, 1f).apply { rightMargin = ctx.dp(10) })
            two.addView(delBtn, lp(0, WRAP, 1.4f))
            bottom.addView(two, FrameLayout.LayoutParams(MATCH, WRAP))
        } else bottom.addView(delBtn, FrameLayout.LayoutParams(MATCH, WRAP))
        col.addView(bottom, lp(MATCH, WRAP))
        view = col
        refresh()
    }

    private fun items() = rows.filterIsInstance<Row.Item>().map { it.item }

    private fun moveSelected() = moveItems(items().filter { it.selected && !it.isDir })

    /** Move files out (e.g. save pictures found in junk). Moved junk leaves the junk list. */
    private fun moveItems(sel: List<FileItem>) {
        act.pickFolderAndMove(sel) { moves ->
            if (isJunk) {
                rows.removeAll { it is Row.Item && it.item.path in moves }
                act.result?.let { r -> r.junk.removeAll { j -> moves.values.any { it.path == j.path } } }
                refresh()
                return@pickFolderAndMove
            }
            for (i in rows.indices) {
                val r = rows[i]
                if (r is Row.Item) { val to = moves[r.item.path]; if (to != null) rows[i] = Row.Item(r.item.moved(to), r.group, r.first) }
            }
            refresh()
        }
    }

    private fun refresh() {
        val all = items()
        val sel = all.filter { it.selected }
        subText.text = "${plural(all.size, "item")} • ${fmtSize(all.sumOf { it.size })}"
        val itemRows = rows.filterIsInstance<Row.Item>()
        val hasGroups = rows.any { it is Row.Header }
        selAll.text = when {
            hasGroups -> if (itemRows.all { it.item.selected == !it.first } || sel.size == all.size) "Clear" else "Select copies"
            all.isNotEmpty() && sel.size == all.size -> "Clear"
            else -> "Select all"
        }
        selAll.visibility = if (all.isEmpty()) View.GONE else View.VISIBLE
        if (sel.isEmpty()) {
            delBtn.text = if (allowMove) "Delete" else "Select files to delete"; delBtn.alpha = 0.4f; delBtn.isEnabled = false
            moveBtn.text = "Move to folder"; moveBtn.alpha = 0.4f; moveBtn.isEnabled = false
        } else {
            delBtn.text = if (allowMove) "Delete ${sel.size}" else "Delete ${sel.size} • ${fmtSize(sel.sumOf { it.size })}"; delBtn.alpha = 1f; delBtn.isEnabled = true
            moveBtn.text = "Move ${sel.size}"; moveBtn.alpha = 1f; moveBtn.isEnabled = true
        }
        empty.visibility = if (all.isEmpty()) View.VISIBLE else View.GONE
        list.visibility = if (all.isEmpty()) View.GONE else View.VISIBLE
        buildDisplay()
        adapter.notifyDataSetChanged()
    }

    private fun buildDisplay() {
        display.clear()
        if (!byFolder) { display.addAll(rows); return }
        val groups = LinkedHashMap<String, MutableList<Row.Item>>()
        for (r in rows) if (r is Row.Item) groups.getOrPut(r.item.file.parent ?: "") { ArrayList() }.add(r)
        val sorted = groups.entries.sortedByDescending { e -> e.value.sumOf { it.item.size } }
        val collapseByDefault = sorted.size > 1 && rows.size > 25
        for ((dir, items) in sorted) {
            val open = expanded[dir] ?: !collapseByDefault
            val f = java.io.File(dir)
            val app = act.appFor(f)
            val rel = act.relPath(java.io.File(f, "x"))
            val label = if (app != null) "$app • ${f.name}" else f.name.ifEmpty { "Internal storage" }
            val sel = items.count { it.item.selected }
            val sub = "$rel\n${plural(items.size, "file")} • ${fmtSize(items.sumOf { it.item.size })}" +
                (if (sel > 0) " • $sel selected" else "")
            display.add(Row.Folder(dir, label, sub, items, open))
            if (open) display.addAll(items)
        }
    }

    private fun toggleAll() {
        val itemRows = rows.filterIsInstance<Row.Item>()
        val hasGroups = rows.any { it is Row.Header }
        val anySelected = itemRows.any { it.item.selected }
        if (hasGroups) {
            // For duplicates, "select" picks only the extra copies, always keeping one of each.
            val onlyExtras = itemRows.all { it.item.selected == !it.first }
            itemRows.forEach { it.item.selected = if (onlyExtras || (anySelected && itemRows.all { r -> r.item.selected })) false else !it.first }
        } else {
            val all = itemRows.all { it.item.selected }
            itemRows.forEach { it.item.selected = !all }
        }
        refresh()
    }

    private fun deleteSelected() {
        val sel = items().filter { it.selected }
        var warning: String? = null
        // Show exactly which folders/apps the files come from before deleting.
        val perFolder = sel.groupBy { it.file.parent ?: "" }.entries.sortedByDescending { it.value.size }
        val inList = items().groupBy { it.file.parent ?: "" }
        val lines = perFolder.take(6).map { (dir, list) ->
            val f = java.io.File(dir)
            val name = act.appFor(f)?.let { "$it • ${f.name}" } ?: f.name.ifEmpty { "Internal storage" }
            val all = list.size == (inList[dir]?.size ?: -1) && list.size > 1
            "• $name: ${list.size}" + (if (all) " (all files here)" else "")
        }
        val from = "From these folders:\n" + lines.joinToString("\n") + (if (perFolder.size > 6) "\n• …and ${perFolder.size - 6} more folders" else "")
        val groups = rows.filterIsInstance<Row.Header>().map { it.group }
        val wipedGroups = groups.count { g -> g.items.isNotEmpty() && g.items.all { it.selected } }
        if (wipedGroups > 0) warning = "You selected every copy in ${plural(wipedGroups, "group")}. Those files will be gone completely."
        if (sel.any { it.cat == Cat.DOCS || it.cat == Cat.IMAGES || it.cat == Cat.VIDEOS } && rows.none { it is Row.Header } && title != "Junk files") {
            warning = (warning?.plus("\n\n") ?: "") + "Some selected files are photos, videos or documents. Make sure you have a backup."
        }
        warning = if (warning == null) from else "$from\n\n⚠ $warning"
        act.confirmDelete(sel, warning, warnPrefix = false) { ok ->
            rows.removeAll { it is Row.Item && it.item.path in ok }
            // Drop duplicate groups that no longer have 2+ copies
            val keep = ArrayList<Row>()
            val byGroup = rows.filterIsInstance<Row.Item>().groupingBy { r -> r.group }.eachCount()
            for (r in rows) {
                when (r) {
                    is Row.Header -> if ((byGroup[r.group] ?: 0) >= 2) keep.add(r)
                    is Row.Item -> if (r.group == null || (byGroup[r.group] ?: 0) >= 2) keep.add(r)
                    is Row.Folder -> {}
                }
            }
            rows.clear(); rows.addAll(keep)
            refresh()
        }
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = display.size
        override fun getItem(p: Int) = display[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getViewTypeCount() = 3
        override fun getItemViewType(p: Int) = when (display[p]) { is Row.Header -> 0; is Row.Item -> 1; else -> 2 }

        override fun getView(p: Int, convert: View?, parent: ViewGroup): View {
            return when (val r = display[p]) {
                is Row.Header -> header(r, convert)
                is Row.Item -> item(r, convert, p)
                is Row.Folder -> folder(r, convert)
            }
        }

        private inner class FolderHolder(val outer: View, val card: LinearLayout, val arrow: GlyphView, val glyph: GlyphView,
                                         val title: TextView, val sub: TextView, val check: CheckDot)

        private fun folder(r: Row.Folder, convert: View?): View {
            val h = (convert?.tag as? FolderHolder) ?: run {
                val card = ctx.hbox().apply { setPadding(ctx.dp(8), ctx.dp(12), ctx.dp(12), ctx.dp(12)) }
                val arrow = GlyphView(ctx, "chev", C.TEXT).apply { bgAlpha = 0 }
                card.addView(arrow, lp(ctx.dp(26), ctx.dp(26)))
                val g = GlyphView(ctx, "folder", C.WARN)
                card.addView(g, lp(ctx.dp(42), ctx.dp(42)).apply { leftMargin = ctx.dp(4) })
                val tx = ctx.vbox().apply { setPadding(ctx.dp(12), 0, ctx.dp(8), 0) }
                val title = ctx.text("", 15f, C.TEXT, SANS_BOLD).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
                val sub = ctx.text("", 12f, C.MUTED).apply { maxLines = 2; setLineSpacing(0f, 1.15f) }
                tx.addView(title, lp(MATCH, WRAP)); tx.addView(sub, lp(MATCH, WRAP).apply { topMargin = ctx.dp(3) })
                card.addView(tx, lp(0, WRAP, 1f))
                val check = CheckDot(ctx).apply { contentDescription = "Select all in this folder" }
                val checkWrap = FrameLayout(ctx).apply { setPadding(ctx.dp(8), ctx.dp(8), 0, ctx.dp(8)); addView(check, FrameLayout.LayoutParams(ctx.dp(26), ctx.dp(26))) }
                card.addView(checkWrap)
                val outer = FrameLayout(ctx).apply { setPadding(0, ctx.dp(4), 0, ctx.dp(8)); addView(card, FrameLayout.LayoutParams(MATCH, WRAP)) }
                FolderHolder(outer, card, arrow, g, title, sub, check).also { outer.tag = it }
            }
            val allSel = r.items.isNotEmpty() && r.items.all { it.item.selected }
            h.card.background = ripple(Theme.surface(ctx, ctx.dpf(16f)), ctx.dpf(16f))
            h.arrow.rotation = if (r.expanded) 90f else 0f
            h.title.text = r.label
            h.sub.text = r.sub
            h.check.checked = allSel
            h.card.setOnClickListener {
                expanded[r.dir] = !r.expanded
                refresh()
            }
            (h.check.parent as View).setOnClickListener {
                r.items.forEach { it.item.selected = !allSel }
                refresh()
            }
            return h.outer
        }

        private fun header(r: Row.Header, convert: View?): View {
            val v = (convert as? LinearLayout) ?: ctx.vbox().apply {
                setPadding(ctx.dp(4), ctx.dp(18), ctx.dp(4), ctx.dp(8))
                addView(ctx.text("", 14f, C.TEXT, SANS_BOLD).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
                addView(ctx.text("", 12f, C.MUTED).margins(t = ctx.dp(3)))
            }
            (v.getChildAt(0) as TextView).text = r.title
            (v.getChildAt(1) as TextView).text = r.sub
            return v
        }

        private inner class Holder(val outer: View, val root: LinearLayout, val check: CheckDot, val glyph: GlyphView,
                                   val name: TextView, val sub: TextView, val size: TextView, val tag: TextView, val save: TextView)

        private fun item(r: Row.Item, convert: View?, pos: Int): View {
            val h = (convert?.tag as? Holder) ?: run {
                val root = ctx.hbox().apply { setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(14), ctx.dp(10)) }
                val check = CheckDot(ctx)
                root.addView(check, lp(ctx.dp(26), ctx.dp(26)))
                val g = GlyphView(ctx, "other", C.MUTED)
                root.addView(g, lp(ctx.dp(48), ctx.dp(48)).apply { leftMargin = ctx.dp(12) })
                val tx = ctx.vbox().apply { setPadding(ctx.dp(12), 0, ctx.dp(8), 0) }
                val nameRow = ctx.hbox()
                val name = ctx.text("", 14.5f, C.TEXT, SANS_MED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }
                nameRow.addView(name, lp(0, WRAP, 1f))
                val tag = ctx.chip("Original", C.ACCENT)
                nameRow.addView(tag, lp(WRAP, WRAP).apply { leftMargin = ctx.dp(6) })
                tx.addView(nameRow, lp(MATCH, WRAP))
                val sub = ctx.text("", 12f, C.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.START }
                tx.addView(sub, lp(MATCH, WRAP).apply { topMargin = ctx.dp(4) })
                root.addView(tx, lp(0, WRAP, 1f))
                val right = ctx.vbox().apply { setGravity(Gravity.END or Gravity.CENTER_VERTICAL) }
                val size = ctx.text("", 13.5f, C.TEXT, SANS_BOLD)
                right.addView(size)
                val save = ctx.text("Save", 12.5f, 0xFF06131A.toInt(), SANS_BOLD).apply {
                    background = ripple(gradient(ctx.dpf(12f), C.ACCENT, 0xFF22C4E0.toInt()), ctx.dpf(12f))
                    setPadding(ctx.dp(12), ctx.dp(6), ctx.dp(12), ctx.dp(6))
                    contentDescription = "Move this file to a folder"
                }
                right.addView(save, lp(WRAP, WRAP).apply { topMargin = ctx.dp(6) })
                root.addView(right)
                val outer = FrameLayout(ctx).apply { setPadding(0, 0, 0, ctx.dp(8)); addView(root, FrameLayout.LayoutParams(MATCH, WRAP)) }
                val wrap = Holder(outer, root, check, g, name, sub, size, tag, save)
                outer.tag = wrap
                wrap
            }
            val f = r.item
            val inGroup = r.group != null
            h.root.background = Theme.surface(ctx, ctx.dpf(16f), f.selected)
            h.check.checked = f.selected
            h.glyph.kind = if (f.isDir) "folder" else glyphFor(f.cat)
            h.glyph.tint = if (f.isDir) C.WARN else f.cat.color
            Thumbs.bind(act, f, h.glyph)
            h.glyph.invalidate()
            h.name.text = if (f.isDir) f.name + "/" else f.name
            val where = act.relPath(f.file).let { p -> act.appFor(f.file.parentFile ?: f.file)?.let { "$it • $p" } ?: p }
            h.sub.text = when {
                f.note.isNotEmpty() -> "${f.note} • $where"
                inGroup -> "$where • ${dateFmt.format(Date(f.modified))}"
                else -> "$where • ${dateFmt.format(Date(f.modified))}"
            }
            h.size.text = if (f.isDir) "" else fmtSize(f.size)
            h.size.visibility = if (inGroup) View.GONE else View.VISIBLE
            h.tag.visibility = if (inGroup && r.first) View.VISIBLE else View.GONE
            h.root.setOnClickListener {
                f.selected = !f.selected
                h.check.animate().scaleX(1.15f).scaleY(1.15f).setDuration(80).withEndAction {
                    h.check.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                }.start()
                refresh()
            }
            h.glyph.setOnClickListener { act.openFile(f) }
            val canSave = isJunk && !f.isDir && (f.cat == Cat.IMAGES || f.cat == Cat.VIDEOS || f.cat == Cat.DOCS || f.cat == Cat.AUDIO)
            h.save.visibility = if (canSave) View.VISIBLE else View.GONE
            h.save.setOnClickListener { moveItems(listOf(f)) }
            return h.outer
        }
    }
}
