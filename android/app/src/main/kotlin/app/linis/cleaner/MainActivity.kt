package app.linis.cleaner

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.StrictMode
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.FrameLayout
import android.widget.Toast
import app.linis.cleaner.data.UpdateInfo
import app.linis.cleaner.data.Updater
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

abstract class Screen(val act: MainActivity) {
    abstract val view: View
    open fun onShow() {}
    /** Return true if the screen handled back itself (e.g. going up a folder). */
    open fun onBack(): Boolean = false
}

class MainActivity : Activity() {
    companion object { const val REQ_PHOTO = 42 }
    lateinit var root: FrameLayout
    private val stack = ArrayList<Screen>()
    val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    lateinit var home: HomeScreen

    lateinit var bgView: BgView
    var result: ScanResult? = null
    var scanner: Scanner? = null
    var progress: Progress? = null

    private val net = Executors.newSingleThreadExecutor()
    var update: UpdateInfo? = null
    var updateStatus: String? = null   // shown on the update card while working
    var updating = false
    var checkingUpdate = false
    val scanning: Boolean get() = scanner != null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Lets "open file" hand a plain file:// link to viewer apps (no support library available).
        StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().build())
        Theme.load(this)
        // Draw the background behind the status & navigation bars; content keeps clear of them.
        window.statusBarColor = 0x33000000
        window.navigationBarColor = 0x55000000
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        val outer = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        bgView = BgView(this)
        outer.addView(bgView, FrameLayout.LayoutParams(MATCH, MATCH))
        root = FrameLayout(this).apply { fitsSystemWindows = true }
        outer.addView(root, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(outer)
        home = HomeScreen(this)
        stack.add(home)
        root.addView(home.view)
        home.onShow()
        checkUpdates(manual = false)
    }

    override fun onResume() {
        super.onResume()
        if (stack.lastOrNull() === home) home.onShow()
    }

    // ---------- navigation ----------
    fun push(s: Screen) {
        val old = stack.last().view
        stack.add(s)
        val v = s.view
        root.addView(v)
        v.translationX = root.width * 0.3f; v.alpha = 0f
        v.animate().translationX(0f).alpha(1f).setDuration(260).setInterpolator(Decel(1.6f))
            .withEndAction { old.visibility = View.GONE }.start()
        s.onShow()
    }

    fun pop() {
        if (stack.size < 2) return
        val top = stack.removeAt(stack.size - 1)
        val under = stack.last()
        under.view.visibility = View.VISIBLE
        under.onShow()
        top.view.animate().translationX(root.width * 0.3f).alpha(0f).setDuration(220)
            .withEndAction { root.removeView(top.view) }.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stack.last().onBack()) return
        if (stack.size > 1) pop() else super.onBackPressed()
    }

    // ---------- look & feel ----------
    /** Rebuild screens after the box style / border changed (keeps the scan result). */
    fun applyTheme() {
        Theme.save(this)
        bgView.invalidate()
        val settings = stack.lastOrNull() as? SettingsScreen
        val y = settings?.scrollY() ?: 0
        root.removeAllViews(); stack.clear()
        GlowBorder.reset()
        home = HomeScreen(this); stack.add(home); root.addView(home.view); home.onShow()
        if (settings != null) {
            val s = SettingsScreen(this); stack.add(s)
            home.view.visibility = View.GONE
            root.addView(s.view); s.onShow(); s.restoreScroll(y)
        }
    }

    fun pickBackgroundPhoto() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_PHOTO)
        } catch (e: Exception) { toast("No gallery app found") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req != REQ_PHOTO || res != RESULT_OK) return
        val uri = data?.data ?: return
        worker.execute {
            val ok = try { savePhoto(uri) } catch (e: Throwable) { false }
            main.post {
                if (ok) { Theme.bg = Theme.Bg.PHOTO; bgView.reload(); applyTheme() } else toast("Couldn't use that picture")
            }
        }
    }

    /** Copies the chosen picture (scaled down to screen size) into app storage. */
    private fun savePhoto(uri: Uri): Boolean {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0) return false
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= 1600) sample *= 2
        val bmp = contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return false
        val tmp = File(filesDir, "background.tmp")
        tmp.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        return tmp.renameTo(Theme.photoFile(this))
    }

    // ---------- self-update (GitHub Releases) ----------
    fun checkUpdates(manual: Boolean) {
        if (checkingUpdate || updating) return
        checkingUpdate = true
        if (manual) { updateStatus = "Checking for updates…"; home.renderUpdate() }
        net.execute {
            val r = try { Result.success(Updater.check(this)) } catch (e: Throwable) { Result.failure(e) }
            main.post {
                checkingUpdate = false
                updateStatus = null
                r.onSuccess { u ->
                    update = u
                    if (manual && u == null) toast("You have the latest version (v${Updater.installedName(this)})")
                }
                r.onFailure { if (manual) toast("Couldn't check for updates. Check your internet.") }
                home.renderUpdate()
            }
        }
    }

    fun startUpdate() {
        val u = update ?: return
        if (updating) return
        if (!Updater.canInstall(this)) {
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("One-time permission")
                .setMessage("To install updates, allow \"Install unknown apps\" for Linis. Then come back and tap Update again.")
                .setNegativeButton("Later", null)
                .setPositiveButton("Open settings") { _, _ -> Updater.openInstallPermission(this) }
                .show()
            return
        }
        updating = true
        updateStatus = "Starting download…"
        home.renderUpdate()
        net.execute {
            var err: String? = null
            try {
                val f = Updater.download(this, u, { got, total ->
                    val pct = if (total > 0) (got * 100 / total).toInt() else 0
                    main.post { updateStatus = "Downloading… $pct% (${fmtSize(got)} of ${fmtSize(total)})"; home.renderUpdate() }
                }, { isFinishing })
                main.post { updateStatus = "Checking file…"; home.renderUpdate() }
                err = Updater.verify(this, f, u)
                if (err == null) {
                    main.post {
                        updateStatus = "Opening installer…"; home.renderUpdate()
                        try { Updater.openInstaller(this, f) }
                        catch (e: Throwable) {
                            // Last resort: the PackageInstaller session (worked on most phones before 1.8).
                            try { Updater.install(this, f) }
                            catch (e2: Throwable) { toast("Couldn't open the installer: ${e2.message ?: e2.javaClass.simpleName}") }
                        }
                    }
                }
            } catch (e: Throwable) {
                err = if (e is java.io.IOException) "Download stopped. Tap Update to resume."
                      else "Update failed: ${e.message ?: e.javaClass.simpleName}"
            }
            main.post {
                updating = false
                updateStatus = null
                if (err != null) toast(err!!)
                home.renderUpdate()
            }
        }
    }

    // ---------- permissions ----------
    fun hasAccess(): Boolean = if (Build.VERSION.SDK_INT >= 30) {
        try { Environment::class.java.getMethod("isExternalStorageManager").invoke(null) as Boolean }
        catch (e: Exception) { false }
    } else {
        checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    fun requestAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION", Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                try { startActivity(Intent("android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION")) }
                catch (e2: Exception) { toast("Open Settings › Apps › Linis › Permissions to allow file access") }
            }
        } else {
            requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 7)
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        home.onShow()
        if (hasAccess() && result == null) startScan()
    }

    // ---------- storage ----------
    /** total, free bytes of internal storage. */
    fun storageTotals(): Pair<Long, Long> {
        try {
            val ssm = getSystemService("storagestats")
            if (ssm != null) {
                val uuid = UUID.fromString("41217664-9172-527a-b3d5-edabb50a7d69")
                val total = ssm.javaClass.getMethod("getTotalBytes", UUID::class.java).invoke(ssm, uuid) as Long
                val free = ssm.javaClass.getMethod("getFreeBytes", UUID::class.java).invoke(ssm, uuid) as Long
                if (total > 0) return total to free
            }
        } catch (e: Exception) { }
        val st = StatFs(Environment.getDataDirectory().path)
        return st.totalBytes to st.availableBytes
    }

    fun startScan() {
        if (scanning) return
        if (!hasAccess()) { requestAccess(); return }
        val s = Scanner(Environment.getExternalStorageDirectory(), { apk -> isApkInstalled(apk) }) { p ->
            main.post { progress = p; home.renderProgress() }
        }
        scanner = s
        progress = Progress("Scanning storage", "Starting…", -1f)
        home.render()
        worker.execute {
            val r = try { s.run() } catch (e: Throwable) { null }
            main.post {
                scanner = null
                if (!s.cancelled && r != null) result = r
                if (r == null && !s.cancelled) toast("Scan failed. Please try again.")
                home.render()
            }
        }
    }

    fun stopScan() { scanner?.cancelled = true }

    private fun isApkInstalled(apk: File): Boolean = try {
        val info = packageManager.getPackageArchiveInfo(apk.path, 0)
        if (info == null) false else {
            val inst = packageManager.getPackageInfo(info.packageName, 0)
            @Suppress("DEPRECATION") (inst.versionCode >= info.versionCode)
        }
    } catch (e: Exception) { false }

    // ---------- move ----------
    fun storageRoot(): File = Environment.getExternalStorageDirectory()

    fun pickFolderAndMove(items: List<FileItem>, done: (Map<String, File>) -> Unit) {
        if (items.isEmpty()) return
        push(BrowserScreen(this, storageRoot(), pickFor = items) { dest ->
            confirmMove(items, dest) { m -> pop(); done(m) }
        })
    }

    private fun confirmMove(items: List<FileItem>, dest: File, done: (Map<String, File>) -> Unit) {
        val clash = items.count { File(dest, it.name).exists() && File(dest, it.name).path != it.path }
        val msg = StringBuilder("${plural(items.size, "file")} (${fmtSize(items.sumOf { it.size })}) will be moved to\n\n📁 ${relPath(File(dest, "x"))}")
        if (clash > 0) msg.append("\n\n${plural(clash, "file")} with the same name already there will be kept; the moved copies get a number added.")
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Move ${plural(items.size, "file")}?")
            .setMessage(msg)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Move") { _, _ -> moveNow(items, dest, done) }
            .show()
    }

    private fun moveNow(items: List<FileItem>, dest: File, done: (Map<String, File>) -> Unit) {
        worker.execute {
            val moves = HashMap<String, File>()
            dest.mkdirs()
            for (it in items) {
                if (it.isDir || it.file.parentFile == dest) continue
                val to = uniqueTarget(dest, it.name)
                val ok = try { it.file.renameTo(to) || copyThenDelete(it.file, to) } catch (e: Exception) { false }
                if (ok) moves[it.path] = to
            }
            val scan = ArrayList<String>()
            moves.forEach { (from, to) -> scan.add(from); scan.add(to.path) }
            if (scan.isNotEmpty()) try { android.media.MediaScannerConnection.scanFile(this, scan.toTypedArray(), null, null) } catch (e: Exception) { }
            main.post {
                result?.applyMoves(moves)
                val failed = items.count { !it.isDir } - moves.size
                toast(if (failed <= 0) "Moved ${plural(moves.size, "file")} ✨" else "Moved ${moves.size} • ${plural(failed, "file")} couldn't be moved")
                done(moves)
            }
        }
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (f.exists()) { f = File(dir, "$base ($i)$ext"); i++ }
        return f
    }

    private fun copyThenDelete(src: File, to: File): Boolean {
        src.inputStream().use { i -> to.outputStream().use { o -> i.copyTo(o, 256 * 1024) } }
        if (to.length() != src.length()) { to.delete(); return false }
        to.setLastModified(src.lastModified())
        if (!src.delete()) { to.delete(); return false }
        return true
    }

    fun askNewFolder(parent: File, done: (File) -> Unit) {
        val input = android.widget.EditText(this).apply {
            hint = "Folder name"; setSingleLine(); setTextColor(C.TEXT); setHintTextColor(C.MUTED)
        }
        val box = FrameLayout(this).apply { setPadding(dp(22), dp(8), dp(22), 0); addView(input) }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("New folder")
            .setView(box)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim().replace("/", "")
                if (name.isEmpty()) return@setPositiveButton
                val f = File(parent, name)
                if (f.exists() || f.mkdirs()) done(f) else toast("Couldn't create that folder")
            }
            .show()
    }

    // ---------- delete ----------
    fun confirmDelete(items: List<FileItem>, warning: String?, warnPrefix: Boolean = true, done: (Set<String>) -> Unit) {
        if (items.isEmpty()) return
        val size = items.sumOf { it.size }
        val msg = StringBuilder()
        msg.append("${plural(items.size, "item")} (${fmtSize(size)}) will be permanently deleted from your phone. This can't be undone.")
        if (warning != null) msg.append(if (warnPrefix) "\n\n⚠ " else "\n\n").append(warning)
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Delete ${plural(items.size, "item")}?")
            .setMessage(msg)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> deleteNow(items, done) }
            .show()
    }

    private fun deleteNow(items: List<FileItem>, done: (Set<String>) -> Unit) {
        worker.execute {
            val ok = HashSet<String>()
            var freed = 0L
            for (it in items) {
                try {
                    if (it.file.delete() || !it.file.exists()) { ok.add(it.path); freed += it.size }
                } catch (e: Exception) { }
            }
            if (ok.isNotEmpty()) {
                try { android.media.MediaScannerConnection.scanFile(this, ok.toTypedArray(), null, null) } catch (e: Exception) { }
            }
            main.post {
                result?.removeDeleted(ok)
                val failed = items.size - ok.size
                toast(if (failed == 0) "Freed ${fmtSize(freed)} ✨" else "Freed ${fmtSize(freed)} • ${plural(failed, "item")} couldn't be deleted")
                done(ok)
            }
        }
    }

    fun openFile(item: FileItem) {
        if (item.isDir) return
        val ext = item.name.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
        try {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(item.file), mime)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) { toast("No app can open this file") }
    }

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private val appCache = HashMap<String, String?>()

    /** Which app a folder belongs to (WhatsApp, Camera, Telegram, or any app under Android/media/<package>). */
    fun appFor(dir: File): String? {
        val rel = relPath(File(dir, "x")).lowercase()
        appCache[rel]?.let { return it }
        val known = listOf("whatsapp business" to "WhatsApp Business", "whatsapp" to "WhatsApp", "telegram" to "Telegram",
            "messenger" to "Messenger", "com.facebook.orca" to "Messenger", "facebook" to "Facebook", "instagram" to "Instagram",
            "tiktok" to "TikTok", "musically" to "TikTok", "viber" to "Viber", "snapchat" to "Snapchat", "shopee" to "Shopee",
            "lazada" to "Lazada", "gcash" to "GCash", "dcim/camera" to "Camera", "screenshots" to "Screenshots",
            "screen recordings" to "Screen recorder", "bluetooth" to "Bluetooth", "download" to "Downloads", "recordings" to "Recorder")
        var label: String? = null
        val m = Regex("android/(media|data|obb)/([a-z0-9_.]+)").find(rel)
        if (m != null) {
            val pkg = m.groupValues[2]
            label = try { packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString() } catch (e: Exception) { null }
        }
        if (label == null) label = known.firstOrNull { rel.contains(it.first) }?.second
        appCache[rel] = label
        return label
    }

    fun relPath(f: File): String {
        val base = Environment.getExternalStorageDirectory().path
        val p = (f.parent ?: "").removePrefix(base).trimStart('/')
        return if (p.isEmpty()) "Internal storage" else p
    }
}
