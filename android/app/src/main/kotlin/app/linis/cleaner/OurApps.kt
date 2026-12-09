package app.linis.cleaner

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment

/** Our apps listed in Settings. Add a new App(...) here to show another one. */
object OurApps {
    class App(val name: String, val desc: String, val icon: Int, val apkUrl: String, val fileName: String)

    val list = listOf(
        App("Linis Cleaner", "Storage cleaner", R.drawable.ic_launcher, QrData.URL, "linis-cleaner.apk"),
    )

    /** Downloads the APK straight to Downloads; the link itself is never shown. */
    fun download(act: MainActivity, app: App) {
        try {
            val req = DownloadManager.Request(Uri.parse(app.apkUrl))
                .setTitle(app.name)
                .setDescription("Downloading ${app.name}")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, app.fileName)
            (act.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            act.toast("Downloading ${app.name}… check your notifications")
        } catch (e: Exception) {
            act.toast("Download failed: ${e.message ?: "try again"}")
        }
    }
}
