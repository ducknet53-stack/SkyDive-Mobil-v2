package com.ducknet53.skydive.update

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.Settings
import com.ducknet53.skydive.R
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app updates from GitHub Releases. The release asset must be named
 * SkyDiveMobil-<version>.apk (e.g. SkyDiveMobil-2.0.1.apk) and the tag v<version>.
 */
object Updater {
    private const val API =
        "https://api.github.com/repos/ducknet53-stack/SkyDive-Mobil-v2/releases/latest"
    const val CURRENT = "2.0.1"
    private val ASSET_PATTERN = Regex("""^SkyDiveMobil-(.+)\.apk$""", RegexOption.IGNORE_CASE)

    data class Release(val version: String, val apkUrl: String, val notes: String)

    private fun versionParts(v: String) =
        v.trim().removePrefix("v").split(".").map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }

    fun isNewer(remote: String, current: String = CURRENT): Boolean {
        val r = versionParts(remote); val c = versionParts(current)
        for (i in 0 until maxOf(r.size, c.size)) {
            val rv = r.getOrElse(i) { 0 }; val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    /** Checks in the background; calls exactly one of the callbacks (on a background thread). */
    fun check(
        ctx: Context,
        onAvailable: (Release) -> Unit,
        onUpToDate: () -> Unit = {},
        onError: (String) -> Unit = {},
    ) {
        val app = ctx.applicationContext
        Thread {
            try {
                val conn = (URL(API).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000; readTimeout = 20000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "SkyDiveMobil/$CURRENT")
                }
                if (conn.responseCode !in 200..299) {
                    onError(app.getString(R.string.update_no_reply, conn.responseCode)); return@Thread
                }
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val tag = json.optString("tag_name").removePrefix("v")
                val assets = json.optJSONArray("assets")
                var apkUrl = ""
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        val name = a.optString("name")
                        // Exact asset for this tag first: SkyDiveMobil-<version>.apk
                        if (name.equals("SkyDiveMobil-$tag.apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url"); break
                        }
                        if (apkUrl.isBlank() && ASSET_PATTERN.matches(name)) {
                            apkUrl = a.optString("browser_download_url")
                        }
                    }
                }
                if (tag.isBlank() || apkUrl.isBlank()) {
                    onError(app.getString(R.string.update_unreadable)); return@Thread
                }
                if (isNewer(tag)) onAvailable(Release(tag, apkUrl, json.optString("body")))
                else onUpToDate()
            } catch (e: Exception) {
                onError(e.message ?: app.getString(R.string.update_connection_error))
            }
        }.start()
    }

    /** Downloads the APK and opens the system installer. [log] is called on a background thread. */
    fun downloadAndInstall(ctx: Context, release: Release, log: (String) -> Unit) {
        val app = ctx.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) {
            log(app.getString(R.string.update_install_permission))
            try {
                app.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                log(app.getString(R.string.update_permission_screen_failed, e.message ?: ""))
            }
            return
        }
        Thread {
            try {
                log(app.getString(R.string.update_downloading, release.version))
                val dir = File(app.cacheDir, "updates").apply { mkdirs() }
                val file = File(dir, "SkyDiveMobil-update.apk")
                val conn = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000; readTimeout = 60000
                    setRequestProperty("User-Agent", "SkyDiveMobil/$CURRENT")
                    instanceFollowRedirects = true
                }
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    FileOutputStream(file).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L; var lastPct = -1
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            out.write(buf, 0, n); done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct >= lastPct + 25) {
                                    lastPct = pct
                                    log(app.getString(R.string.update_downloading_pct, pct))
                                }
                            }
                        }
                    }
                }
                if (file.length() < 100_000) {
                    log(app.getString(R.string.update_corrupt)); return@Thread
                }
                log(app.getString(R.string.update_installing))
                val uri = Uri.parse("content://${app.packageName}.apkprovider/update.apk")
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                app.startActivity(intent)
            } catch (e: Exception) {
                log(app.getString(R.string.update_download_failed, e.message ?: e.javaClass.simpleName))
            }
        }.start()
    }
}

/** Hands the downloaded APK to the system installer. */
class ApkProvider : ContentProvider() {
    override fun onCreate() = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: return null
        val file = File(File(ctx.cacheDir, "updates"), "SkyDiveMobil-update.apk")
        if (!file.exists()) return null
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun getType(uri: Uri) = "application/vnd.android.package-archive"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
