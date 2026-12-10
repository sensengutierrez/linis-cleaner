package app.linis.cleaner.data

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.widget.Toast
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A newer build published on GitHub Releases (tag `app-v<versionCode>`). */
class UpdateInfo(
    val versionCode: Int,
    val tag: String,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val apkSize: Long,
    val shaUrl: String?,
)

/**
 * Self-update via GitHub Releases ("OTA" / in-app updater):
 *  1. check()    – finds the release with the highest app-vN tag above the installed versionCode
 *  2. download() – saves the APK, resuming a partial download if it was interrupted
 *  3. verify()   – SHA-256 must match the .sha256 file from the release, and the APK must be this app
 *  4. install()  – hands the APK to Android's installer (the user confirms)
 * Updates only install when the APK is signed with the same key as the installed app.
 */
object Updater {
    const val OWNER = "sensengutierrez"
    const val REPO = "linis-cleaner"
    private const val ACTION_STATUS = "app.linis.cleaner.INSTALL_STATUS"
    private val TAG = Regex("^app-v(\\d+)$")

    @Suppress("DEPRECATION")
    fun installedVersion(ctx: Context): Int = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode

    fun installedName(ctx: Context): String = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"

    /** Network call: run off the main thread. Returns null when already up to date. */
    fun check(ctx: Context): UpdateInfo? {
        val json = String(get("https://api.github.com/repos/$OWNER/$REPO/releases?per_page=20").readBytes(), Charsets.UTF_8)
        val arr = JSONArray(json)
        val current = installedVersion(ctx)
        var best: UpdateInfo? = null
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
            val tag = r.optString("tag_name")
            val code = TAG.find(tag)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (code <= current || (best != null && code <= best.versionCode)) continue
            val assets = r.optJSONArray("assets") ?: continue
            var apk: String? = null; var size = 0L; var sha: String? = null
            for (j in 0 until assets.length()) {
                val a = assets.getJSONObject(j)
                val name = a.optString("name")
                when {
                    name.endsWith(".apk") -> { apk = a.optString("browser_download_url"); size = a.optLong("size") }
                    name.endsWith(".sha256") -> sha = a.optString("browser_download_url")
                }
            }
            if (apk == null) continue
            best = UpdateInfo(code, tag, r.optString("name").ifEmpty { tag }, cleanNotes(r.optString("body")), apk, size, sha)
        }
        return best
    }

    /** Release notes for people: drops commit trailers, links and PR numbers. */
    fun cleanNotes(raw: String): String {
        val skip = Regex("^(Co-Authored-By|Claude-Session|Signed-off-by|Generated with|https?://)", RegexOption.IGNORE_CASE)
        return raw.replace("\r", "").lines()
            .map { it.trim().replace(Regex("\\s*\\(#\\d+\\)$"), "") }
            .filter { !skip.containsMatchIn(it) && !it.startsWith("🤖") && !it.startsWith("<!--") }
            .joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
    }

    private fun dir(ctx: Context): File = File(ctx.cacheDir, "updates").apply { mkdirs() }

    /** Downloads with resume support. [progress] gets (bytesDone, bytesTotal). */
    fun download(ctx: Context, u: UpdateInfo, progress: (Long, Long) -> Unit, cancelled: () -> Boolean): File {
        val d = dir(ctx)
        d.listFiles()?.forEach { if (!it.name.startsWith(u.tag)) it.delete() } // old versions
        val done = File(d, "${u.tag}.apk")
        if (done.exists() && done.length() == u.apkSize) return done
        val part = File(d, "${u.tag}.apk.part")
        var attempts = 0
        while (true) {
            try {
                val have = if (part.exists()) part.length() else 0L
                val conn = open(u.apkUrl, if (have > 0) have else -1)
                val code = conn.responseCode
                val append = code == 206
                if (code != 200 && code != 206) throw IOException("HTTP $code")
                val total = if (append) have + conn.contentLengthLong() else conn.contentLengthLong().let { if (it > 0) it else u.apkSize }
                var got = if (append) have else 0L
                conn.inputStream.use { input ->
                    FileOutputStream(part, append).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var last = 0L
                        while (true) {
                            if (cancelled()) throw IOException("cancelled")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n); got += n
                            val now = System.currentTimeMillis()
                            if (now - last > 150) { last = now; progress(got, total) }
                        }
                    }
                }
                progress(got, total)
                if (u.apkSize > 0 && part.length() != u.apkSize) throw IOException("incomplete")
                done.delete()
                if (!part.renameTo(done)) throw IOException("rename failed")
                return done
            } catch (e: IOException) {
                if (e.message == "cancelled" || ++attempts >= 4) throw e
                Thread.sleep(1500L * attempts) // network hiccup: resume from where we stopped
            }
        }
    }

    /** Returns null when the file is good, or a reason it isn't. */
    fun verify(ctx: Context, file: File, u: UpdateInfo): String? {
        if (u.shaUrl != null) {
            val expected = String(get(u.shaUrl).readBytes(), Charsets.UTF_8).trim().split(Regex("\\s+"))[0].lowercase()
            val actual = sha256(file)
            if (expected != actual) { file.delete(); return "Download is corrupted (checksum mismatch). Please try again." }
        }
        @Suppress("DEPRECATION")
        val info = ctx.packageManager.getPackageArchiveInfo(file.path, 0)
            ?: run { file.delete(); return "Downloaded file is not a valid APK." }
        if (info.packageName != ctx.packageName) return "This update is for a different app."
        @Suppress("DEPRECATION")
        if (info.versionCode != u.versionCode) return "Version number doesn't match the release."
        return null
    }

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Android 8+: the user must allow "Install unknown apps" for Linis once. */
    fun canInstall(ctx: Context): Boolean = try {
        ctx.packageManager.javaClass.getMethod("canRequestPackageInstalls").invoke(ctx.packageManager) as Boolean
    } catch (e: Exception) { true }

    fun openInstallPermission(a: Activity) {
        try { a.startActivity(Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", Uri.parse("package:${a.packageName}"))) }
        catch (e: Exception) { Toast.makeText(a, "Allow \"Install unknown apps\" for Linis in Settings", Toast.LENGTH_LONG).show() }
    }

    /**
     * Opens Android's own installer screen for the APK. Called from the visible activity, so phones
     * that block pop-ups from the background (MIUI/HyperOS, Android 14+) still show it.
     */
    fun openInstaller(a: Activity, file: File) {
        @Suppress("DEPRECATION")
        val i = Intent(Intent.ACTION_INSTALL_PACKAGE)
            .setDataAndType(ApkProvider.uriFor(file), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            .putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, a.packageName)
        try { a.startActivity(i) }
        catch (e: android.content.ActivityNotFoundException) {
            a.startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(ApkProvider.uriFor(file), "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }

    /** Streams the APK into a PackageInstaller session; Android then asks the user to confirm. */
    fun install(ctx: Context, file: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        val id = pi.createSession(params)
        val session = pi.openSession(id)
        try {
            session.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out, 64 * 1024) }
                session.fsync(out)
            }
            val intent = Intent(ctx, UpdateReceiver::class.java).setAction(ACTION_STATUS)
            val mutable = if (Build.VERSION.SDK_INT >= 31) 0x02000000 else 0 // FLAG_MUTABLE: installer adds status extras
            val pending = PendingIntent.getBroadcast(ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
            session.commit(pending.intentSender)
        } catch (e: Exception) {
            session.abandon(); throw e
        } finally {
            session.close()
        }
    }

    private fun open(url: String, rangeFrom: Long): HttpURLConnection {
        var u = url
        for (hop in 0 until 6) {
            val c = URL(u).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("User-Agent", "Linis-Updater")
            c.setRequestProperty("Accept", if (u.contains("api.github.com")) "application/vnd.github+json" else "application/octet-stream")
            if (rangeFrom > 0) c.setRequestProperty("Range", "bytes=$rangeFrom-")
            val code = c.responseCode
            if (code in 300..399) {
                u = c.getHeaderField("Location") ?: throw IOException("redirect without location")
                c.disconnect(); continue
            }
            return c
        }
        throw IOException("too many redirects")
    }

    private fun get(url: String): java.io.InputStream {
        val c = open(url, -1)
        if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
        return c.inputStream
    }

    private fun HttpURLConnection.contentLengthLong(): Long = getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
}

/** Receives the installer's status and shows the confirm screen when Android asks for it. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try { ctx.startActivity(confirm) } catch (e: Exception) { }
            }
            PackageInstaller.STATUS_SUCCESS -> Toast.makeText(ctx, "Linis updated ✨", Toast.LENGTH_SHORT).show()
            PackageInstaller.STATUS_FAILURE_ABORTED -> Toast.makeText(ctx, "Update cancelled", Toast.LENGTH_SHORT).show()
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                Toast.makeText(ctx, "Update blocked: it was signed with a different key. Uninstall this version, then install the new one.", Toast.LENGTH_LONG).show()
            else -> Toast.makeText(ctx, "Update failed ($status): " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""), Toast.LENGTH_LONG).show()
        }
    }
}
