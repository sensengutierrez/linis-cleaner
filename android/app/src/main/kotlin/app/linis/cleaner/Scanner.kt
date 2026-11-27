package app.linis.cleaner

import android.os.Build
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

enum class Cat(val label: String, val color: Int) {
    IMAGES("Images", 0xFF2EE6A8.toInt()),
    VIDEOS("Videos", 0xFF3B82F6.toInt()),
    AUDIO("Audio", 0xFFA78BFA.toInt()),
    DOCS("Documents", 0xFFFFB547.toInt()),
    APKS("APK files", 0xFF4ADE80.toInt()),
    ARCHIVES("Archives", 0xFFF472B6.toInt()),
    OTHER("Other", 0xFF8C93B5.toInt());

    companion object {
        private val map = HashMap<String, Cat>().apply {
            listOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "dng", "raw").forEach { put(it, IMAGES) }
            listOf("mp4", "mkv", "3gp", "webm", "mov", "avi", "m4v", "ts", "flv").forEach { put(it, VIDEOS) }
            listOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "amr", "wma", "mid").forEach { put(it, AUDIO) }
            listOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "odt", "rtf", "epub").forEach { put(it, DOCS) }
            listOf("apk", "xapk", "apks", "apkm").forEach { put(it, APKS) }
            listOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz").forEach { put(it, ARCHIVES) }
        }
        fun of(name: String): Cat {
            val dot = name.lastIndexOf('.')
            if (dot < 0) return OTHER
            return map[name.substring(dot + 1).lowercase()] ?: OTHER
        }
    }
}

enum class JunkKind(val title: String, val desc: String, val glyph: String, val color: Int) {
    TEMP("Temp & log files", "Leftover temporary files and logs that apps forgot to clean up.", "doc", 0xFFFFB547.toInt()),
    THUMBS("Thumbnail cache", "Small preview copies of your pictures. Your real photos are not touched; the phone rebuilds these when needed.", "image", 0xFF2EE6A8.toInt()),
    APKS("Old APK installers", "App installer files you already downloaded. Ones for apps that are already installed are pre-selected.", "apk", 0xFF4ADE80.toInt()),
    EMPTY("Empty files & folders", "Files and folders with nothing inside, so nothing is lost.", "folder", 0xFF8C93B5.toInt()),
}

class FileItem(
    val file: File,
    val size: Long,
    val modified: Long,
    val cat: Cat,
    val note: String = "",
    val isDir: Boolean = false,
    val junk: JunkKind? = null,
    val preselect: Boolean = true,
) {
    fun moved(to: File) = FileItem(to, size, modified, cat, note, isDir, junk, preselect)
    @Volatile var selected = false
    val path: String get() = file.path
    val name: String get() = file.name
}

class DupGroup(val size: Long, val items: MutableList<FileItem>) {
    val wasted: Long get() = size * (items.size - 1)
}

class Progress(val phase: String, val detail: String, val fraction: Float) // fraction < 0 = indeterminate

class ScanResult(
    val files: MutableList<FileItem>,
    val junk: MutableList<FileItem>,
    val large: MutableList<FileItem>,
    val dups: MutableList<DupGroup>,
    val durationMs: Long,
) {
    val catSize = LongArray(Cat.values().size)
    val catCount = IntArray(Cat.values().size)
    init { recount() }

    fun recount() {
        catSize.fill(0); catCount.fill(0)
        for (f in files) { catSize[f.cat.ordinal] += f.size; catCount[f.cat.ordinal]++ }
    }

    val junkSize: Long get() = junk.sumOf { it.size }
    val dupWasted: Long get() = dups.sumOf { it.wasted }
    val largeSize: Long get() = large.sumOf { it.size }

    fun byCat(c: Cat): List<FileItem> = files.filter { it.cat == c }.sortedByDescending { it.size }

    private var folderCache: HashMap<String, Long>? = null

    /** Total bytes under each folder (from the last scan). */
    fun folderSizes(): Map<String, Long> {
        folderCache?.let { return it }
        val m = HashMap<String, Long>()
        for (f in files) {
            var p = f.file.parentFile
            while (p != null) { m[p.path] = (m[p.path] ?: 0L) + f.size; p = p.parentFile }
        }
        folderCache = m
        return m
    }

    /** Keep lists in sync after files were moved (old path -> new file). */
    fun applyMoves(moves: Map<String, File>) {
        fun fix(list: MutableList<FileItem>) {
            for (i in list.indices) { val to = moves[list[i].path]; if (to != null) list[i] = list[i].moved(to) }
        }
        fix(files); fix(junk); fix(large)
        for (g in dups) fix(g.items)
        folderCache = null
    }

    fun addNew(items: List<FileItem>) { files.addAll(items); folderCache = null; recount() }

    /** Drop deleted paths from every list so the UI stays honest after cleaning. */
    fun removeDeleted(paths: Set<String>) {
        files.removeAll { it.path in paths }
        junk.removeAll { it.path in paths }
        large.removeAll { it.path in paths }
        val it = dups.iterator()
        while (it.hasNext()) {
            val g = it.next()
            g.items.removeAll { f -> f.path in paths }
            if (g.items.size < 2) it.remove()
        }
        folderCache = null
        recount()
    }
}

class Scanner(
    private val root: File,
    private val apkInstalled: (File) -> Boolean = { false },
    private val onProgress: (Progress) -> Unit,
) {
    @Volatile var cancelled = false

    companion object {
        const val LARGE_BYTES = 50L * 1000 * 1000
        const val MIN_DUP_BYTES = 1024L
        private const val CHUNK = 64 * 1024
        private const val FULL_HASH_LIMIT = 64L * 1024 * 1024
        private val JUNK_EXT = setOf("tmp", "temp", "log", "dmp", "chck", "partial", "crdownload")
        private val KEEP_DIRS = setOf(
            "dcim", "download", "downloads", "pictures", "music", "movies", "documents", "android",
            "alarms", "notifications", "ringtones", "podcasts", "audiobooks", "recordings", "screenshots"
        )
    }

    private val OLDEST_FIRST = object : Comparator<FileItem> {
        override fun compare(a: FileItem, b: FileItem): Int =
            if (a.modified != b.modified) a.modified.compareTo(b.modified) else a.path.length.compareTo(b.path.length)
    }

    fun run(): ScanResult {
        val t0 = System.currentTimeMillis()
        val files = ArrayList<FileItem>(4096)
        val junk = ArrayList<FileItem>()
        val emptyDirs = ArrayList<File>()
        val legacyAppData = Build.VERSION.SDK_INT < 30
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        var lastPost = 0L

        while (stack.isNotEmpty() && !cancelled) {
            val dir = stack.removeLast()
            val kids = dir.listFiles() ?: continue
            if (kids.isEmpty()) {
                val protectedTop = dir.parentFile == root && dir.name.lowercase() in KEEP_DIRS
                if (dir != root && !protectedTop) emptyDirs.add(dir)
                continue
            }
            val dirLower = dir.path.lowercase()
            val inThumbs = dirLower.contains("/.thumbnails")
            val inAppCache = legacyAppData && dirLower.contains("/android/data/") &&
                (dirLower.contains("/cache") || dirLower.endsWith("/cache"))
            for (k in kids) {
                if (k.isDirectory) {
                    // Android 11+ blocks Android/data and Android/obb; skip to save time.
                    val p = k.path.lowercase()
                    if (!legacyAppData && (p.endsWith("/android/data") || p.endsWith("/android/obb"))) continue
                    stack.addLast(k)
                } else {
                    val size = k.length()
                    val item = FileItem(k, size, k.lastModified(), Cat.of(k.name))
                    files.add(item)
                    val ext = k.name.substringAfterLast('.', "").lowercase()
                    when {
                        inThumbs -> junk.add(FileItem(k, size, item.modified, item.cat, "Preview copy", junk = JunkKind.THUMBS))
                        inAppCache -> junk.add(FileItem(k, size, item.modified, item.cat, "App cache", junk = JunkKind.TEMP))
                        ext in JUNK_EXT -> junk.add(FileItem(k, size, item.modified, item.cat, "Temporary / log file", junk = JunkKind.TEMP))
                        ext == "apk" -> {
                            val installed = apkInstalled(k)
                            junk.add(FileItem(k, size, item.modified, item.cat,
                                if (installed) "App already installed" else "App not installed", junk = JunkKind.APKS, preselect = installed))
                        }
                        size == 0L -> junk.add(FileItem(k, 0, item.modified, item.cat, "Empty file", junk = JunkKind.EMPTY))
                    }
                }
            }
            val now = System.currentTimeMillis()
            if (now - lastPost > 80) {
                lastPost = now
                onProgress(Progress("Scanning storage", "${files.size} files • ${shortPath(dir)}", -1f))
            }
        }
        for (d in emptyDirs) junk.add(FileItem(d, 0, d.lastModified(), Cat.OTHER, "Empty folder", isDir = true, junk = JunkKind.EMPTY))

        val large = files.filter { it.size >= LARGE_BYTES }.sortedByDescending { it.size }.take(200)
            .map { FileItem(it.file, it.size, it.modified, it.cat) }
        val dups = if (cancelled) ArrayList() else findDuplicates(files)
        junk.sortByDescending { it.size }
        return ScanResult(files, junk.toMutableList(), large.toMutableList(), dups, System.currentTimeMillis() - t0)
    }

    private fun shortPath(f: File): String {
        val p = f.path.removePrefix(root.path).trimStart('/')
        return if (p.isEmpty()) "Internal storage" else if (p.length > 40) "…" + p.takeLast(39) else p
    }

    private fun findDuplicates(files: List<FileItem>): MutableList<DupGroup> {
        val bySize = HashMap<Long, MutableList<FileItem>>()
        for (f in files) if (f.size >= MIN_DUP_BYTES) bySize.getOrPut(f.size) { ArrayList(2) }.add(f)
        val candidates = bySize.values.filter { it.size > 1 }
        val total = candidates.sumOf { it.size }.coerceAtLeast(1)
        var done = 0
        var lastPost = 0L
        val out = ArrayList<DupGroup>()
        for (group in candidates) {
            if (cancelled) break
            // Pass 1: quick fingerprint (head + tail). Pass 2: full or sampled content hash.
            val quick = HashMap<String, MutableList<FileItem>>()
            for (f in group) {
                val h = hash(f.file, f.size, quick = true) ?: continue
                quick.getOrPut(h) { ArrayList(2) }.add(f)
            }
            for (q in quick.values) {
                if (q.size < 2) continue
                val full = HashMap<String, MutableList<FileItem>>()
                for (f in q) {
                    val h = hash(f.file, f.size, quick = false) ?: continue
                    full.getOrPut(h) { ArrayList(2) }.add(f)
                }
                for (g in full.values) if (g.size > 1) {
                    val copies = g.sortedWith(OLDEST_FIRST)
                        .map { FileItem(it.file, it.size, it.modified, it.cat) }.toMutableList()
                    out.add(DupGroup(g[0].size, copies))
                }
            }
            done += group.size
            val now = System.currentTimeMillis()
            if (now - lastPost > 80) {
                lastPost = now
                onProgress(Progress("Finding duplicates", "Checked $done of $total similar files", done / total.toFloat()))
            }
        }
        out.sortByDescending { it.wasted }
        return out
    }

    private fun hash(f: File, size: Long, quick: Boolean): String? = try {
        val md = MessageDigest.getInstance("MD5")
        val buf = ByteArray(CHUNK)
        RandomAccessFile(f, "r").use { raf ->
            if (quick || size > FULL_HASH_LIMIT) {
                val n = if (quick) 2 else 16
                val step = if (n > 1) (size - CHUNK).coerceAtLeast(0) / (n - 1) else 0
                for (i in 0 until n) {
                    raf.seek(i * step)
                    val r = raf.read(buf)
                    if (r > 0) md.update(buf, 0, r)
                }
            } else {
                while (true) {
                    val r = raf.read(buf)
                    if (r <= 0) break
                    md.update(buf, 0, r)
                }
            }
        }
        md.digest().joinToString("") { "%02x".format(it) } + ":" + size
    } catch (e: Exception) { null }
}
