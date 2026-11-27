package app.linis.cleaner

import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * File storage view. Browse mode: open folders, tick files, move or delete them.
 * Pick mode (pickFor != null): choose a destination folder for a move.
 */
class BrowserScreen(
    act: MainActivity,
    private val root: File,
    private val pickFor: List<FileItem>? = null,
    private val onPick: ((File) -> Unit)? = null,
) : Screen(act) {
    private val ctx = act
    private val picking = pickFor != null
    private var cur: File = root
    private val folders = ArrayList<File>()
    private val files = ArrayList<FileItem>()
    private val top = TopBar(act, "") { if (!onBack()) act.pop() }
    private val list = ListView(ctx)
    private val emptyText = ctx.text("", 14f, C.MUTED).apply { gravity = android.view.Gravity.CENTER }
    private val adapter = Adapter()
    private val dateFmt = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    private val leftBtn = ctx.secondaryButton(if (picking) "New folder" else "Move")
    private val rightBtn = if (picking) ctx.primaryButton("Move here") else ctx.dangerButton("Delete")
    private val bottom = ctx.hbox().apply { setPadding(ctx.dp(16), ctx.dp(10), ctx.dp(16), ctx.dp(16)); setBackgroundColor(C.BG) }

    override val view: View

    init {
        val col = ctx.vbox().apply { setBackgroundColor(C.BG) }
        col.addView(top.view, lp(MATCH, WRAP))
        if (picking) {
            col.addView(ctx.text("Choose where to put ${plural(pickFor!!.size, "file")}. Open a folder, then tap Move here.", 13f, 0xFFB7C3E8.toInt()).apply {
                setLineSpacing(0f, 1.25f)
                background = rounded(0xFF1A2040.toInt(), ctx.dpf(16f))
                setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(14), ctx.dp(12))
            }, lp(MATCH, WRAP).apply { leftMargin = ctx.dp(16); rightMargin = ctx.dp(16); bottomMargin = ctx.dp(8) })
        }
        list.divider = null
        list.selector = android.graphics.drawable.ColorDrawable(0)
        list.isVerticalScrollBarEnabled = false
        list.clipToPadding = false
        list.setPadding(ctx.dp(16), ctx.dp(4), ctx.dp(16), ctx.dp(16))
        list.adapter = adapter
        val body = FrameLayout(ctx)
        body.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        body.addView(emptyText, FrameLayout.LayoutParams(MATCH, MATCH))
        col.addView(body, lp(MATCH, 0, 1f))

        leftBtn.setOnClickListener {
            if (picking) act.askNewFolder(cur) { f -> cur = f; load() }
            else {
                val sel = files.filter { it.selected }
                act.pickFolderAndMove(sel) { load() }
            }
        }
        rightBtn.setOnClickListener {
            if (picking) onPick?.invoke(cur)
            else {
                val sel = files.filter { it.selected }
                val sensitive = sel.any { it.cat in ListScreen.PROTECTED }
                act.confirmDelete(sel, if (sensitive) "Some selected files are photos, videos or documents. Make sure you have a backup." else null) { load() }
            }
        }
        bottom.addView(leftBtn, lp(0, WRAP, 1f).apply { rightMargin = ctx.dp(10) })
        bottom.addView(rightBtn, lp(0, WRAP, 1.2f))
        col.addView(bottom, lp(MATCH, WRAP))
        view = col
        load()
    }

    override fun onShow() = load()

    override fun onBack(): Boolean {
        if (cur.path == root.path) return false
        cur = cur.parentFile ?: root
        load()
        return true
    }

    private fun load() {
        folders.clear(); files.clear()
        val sizes = act.result?.folderSizes()
        val kids = cur.listFiles()?.filter { !it.name.startsWith(".") } ?: emptyList()
        for (k in kids) {
            if (k.isDirectory) folders.add(k)
            else if (!picking) files.add(FileItem(k, k.length(), k.lastModified(), Cat.of(k.name)))
        }
        if (sizes != null) folders.sortByDescending { sizes[it.path] ?: 0L } else folders.sortBy { it.name.lowercase() }
        files.sortByDescending { it.size }
        val atRoot = cur.path == root.path
        top.title.text = if (atRoot) "Internal storage" else cur.name
        top.sub.text = if (picking) "📁 " + (if (atRoot) "Internal storage" else act.relPath(File(cur, "x")))
                       else "${plural(folders.size, "folder")} • ${plural(files.size, "file")}" +
                            (sizes?.get(cur.path)?.let { " • ${fmtSize(it)}" } ?: "")
        emptyText.text = if (kids.isEmpty() && cur.listFiles() == null) "Android blocks access to this folder." else "This folder is empty."
        emptyText.visibility = if (folders.isEmpty() && files.isEmpty()) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
        list.setSelection(0)
        updateBottom()
    }

    private fun updateBottom() {
        if (picking) {
            val same = pickFor!!.all { it.file.parentFile?.path == cur.path }
            rightBtn.alpha = if (same) 0.4f else 1f; rightBtn.isEnabled = !same
            return
        }
        val sel = files.filter { it.selected }
        bottom.visibility = if (sel.isEmpty()) View.GONE else View.VISIBLE
        leftBtn.text = "Move ${sel.size}"
        rightBtn.text = "Delete ${sel.size} • ${fmtSize(sel.sumOf { it.size })}"
    }

    private fun open(f: File) { cur = f; load() }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = folders.size + files.size
        override fun getItem(p: Int): Any = if (p < folders.size) folders[p] else files[p - folders.size]
        override fun getItemId(p: Int) = p.toLong()
        override fun getViewTypeCount() = 1

        override fun getView(p: Int, convert: View?, parent: ViewGroup): View {
            val h = (convert?.tag as? Holder) ?: Holder()
            if (p < folders.size) h.bindFolder(folders[p]) else h.bindFile(files[p - folders.size])
            return h.outer
        }
    }

    private inner class Holder {
        val root: LinearLayout = ctx.hbox().apply { setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(10)) }
        val outer = FrameLayout(ctx).apply { setPadding(0, 0, 0, ctx.dp(8)); addView(root, FrameLayout.LayoutParams(MATCH, WRAP)) }
        val check = CheckDot(ctx)
        val glyph = GlyphView(ctx, "folder", C.WARN)
        val name: TextView = ctx.text("", 14.5f, C.TEXT, SANS_MED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }
        val sub: TextView = ctx.text("", 12f, C.MUTED).apply { maxLines = 1 }
        val size: TextView = ctx.text("", 13.5f, C.TEXT, SANS_BOLD)
        val chev = GlyphView(ctx, "chev", C.MUTED).apply { bgAlpha = 0 }

        init {
            root.addView(check, lp(ctx.dp(26), ctx.dp(26)).apply { rightMargin = ctx.dp(12) })
            root.addView(glyph, lp(ctx.dp(46), ctx.dp(46)))
            val tx = ctx.vbox().apply { setPadding(ctx.dp(12), 0, ctx.dp(8), 0) }
            tx.addView(name, lp(MATCH, WRAP)); tx.addView(sub, lp(MATCH, WRAP).apply { topMargin = ctx.dp(4) })
            root.addView(tx, lp(0, WRAP, 1f))
            root.addView(size)
            root.addView(chev, lp(ctx.dp(22), ctx.dp(22)))
            outer.tag = this
        }

        fun bindFolder(f: File) {
            check.visibility = View.GONE; chev.visibility = View.VISIBLE
            glyph.kind = "folder"; glyph.tint = C.WARN; glyph.tag = null; glyph.bitmap = null
            glyph.setOnClickListener(null); glyph.isClickable = false
            glyph.invalidate()
            name.text = f.name
            val n = f.list()?.count { !it.startsWith(".") }
            sub.text = if (n == null) "Restricted" else plural(n, "item")
            val s = act.result?.folderSizes()?.get(f.path)
            size.text = if (s != null && s > 0) fmtSize(s) else ""
            root.background = ripple(rounded(C.SURFACE, ctx.dpf(16f), C.STROKE, ctx.dp(1)), ctx.dpf(16f))
            root.setOnClickListener { open(f) }
        }

        fun bindFile(f: FileItem) {
            check.visibility = View.VISIBLE; chev.visibility = View.GONE
            check.checked = f.selected
            glyph.kind = glyphFor(f.cat); glyph.tint = f.cat.color
            Thumbs.bind(act, f, glyph)
            glyph.invalidate()
            glyph.setOnClickListener { act.openFile(f) }
            name.text = f.name
            sub.text = dateFmt.format(Date(f.modified))
            size.text = fmtSize(f.size)
            root.background = rounded(if (f.selected) 0xFF1B2A3A.toInt() else C.SURFACE, ctx.dpf(16f),
                if (f.selected) 0xFF2A5A5A.toInt() else C.STROKE, ctx.dp(1))
            root.setOnClickListener {
                f.selected = !f.selected
                check.checked = f.selected
                root.background = rounded(if (f.selected) 0xFF1B2A3A.toInt() else C.SURFACE, ctx.dpf(16f),
                    if (f.selected) 0xFF2A5A5A.toInt() else C.STROKE, ctx.dp(1))
                updateBottom()
            }
        }
    }
}
