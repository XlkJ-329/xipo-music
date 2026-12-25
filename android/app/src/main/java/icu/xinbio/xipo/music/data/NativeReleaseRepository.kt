package icu.xinbio.xipo.music.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import icu.xinbio.xipo.music.BuildConfig
import icu.xinbio.xipo.music.Store
import icu.xinbio.xipo.music.UpdatePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Arrays

data class UpdateInfo(
    val hasUpdate: Boolean = false,
    val version: String = "",
    val versionCode: Long = 0L,
    val bytes: Long = 0L,
    val sha256: String = "",
    val note: String = "",
    val url: String = ""
)

/**
 * Pure Native Auto-Update Manager (ported directly from GPT's verified XipoRelease.java).
 * Verifies versionCode, resumable HTTP Range download, SHA-256 digest, and APK signing certificate equality
 * before launching FileProvider package installer.
 */
class NativeReleaseRepository(private val context: Context) {

    private fun openHttps(link: String): HttpURLConnection {
        val u = URL(link)
        if (u.protocol != "https" || u.userInfo != null) throw IOException("invalid_url")
        return (u.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = false
            setRequestProperty("Accept-Encoding", "identity")
        }
    }

    suspend fun checkUpdate(feedUrlOverride: String = ""): UpdateInfo = withContext(Dispatchers.IO) {
        val feed = feedUrlOverride.ifBlank {
            val root = BuildConfig.FEED.trim().trimEnd('/')
            if (root.isBlank()) return@withContext UpdateInfo(hasUpdate = false)
            val builder = Uri.parse(root).buildUpon()
            if (!root.endsWith("/app")) {
                builder.appendPath("APP自动更新")
            }
            builder.appendPath("汐珀音乐-自研")
                .appendPath("latest.json")
                .build()
                .toString()
        }
        val conn = openHttps(feed)
        try {
            if (conn.responseCode != 200) throw IOException("feed_error")
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(text)
            val pkg = json.optString("packageName", "")
            if (pkg.isNotBlank() && pkg != context.packageName) throw IOException("wrong_package")
            val candidate = json.getLong("versionCode")
            if (!UpdatePolicy.newer(BuildConfig.VERSION_CODE.toLong(), candidate)) {
                return@withContext UpdateInfo(hasUpdate = false)
            }
            val url = json.getString("url")
            val bytes = json.getLong("bytes")
            if (bytes <= 0) throw IOException("invalid_size")
            UpdateInfo(
                hasUpdate = true,
                version = json.getString("version"),
                versionCode = candidate,
                bytes = bytes,
                sha256 = Store.hash(json.getString("sha256")),
                note = json.optString("note", ""),
                url = url
            )
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadAndInstall(
        info: UpdateInfo,
        onProgress: (receivedBytes: Long, totalBytes: Long, stage: String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val size = info.bytes
        if (size <= 0) throw IOException("invalid_size")
        val hash = Store.hash(info.sha256)
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val apk = File(dir, "$hash.apk")

        var offset = if (apk.isFile) apk.length() else 0L
        if (offset > size) offset = 0L
        if (offset != size) {
            val conn = openHttps(info.url)
            try {
                if (offset > 0) conn.setRequestProperty("Range", "bytes=$offset-")
                val code = conn.responseCode
                if (code == 200) offset = 0L
                else if (code != 206 || !UpdatePolicy.resume(offset, size, conn.getHeaderField("Content-Range"))) {
                    throw IOException("download_failed")
                }
                conn.inputStream.use { inp ->
                    FileOutputStream(apk, offset > 0).use { out ->
                        val buf = ByteArray(65536)
                        var lastTick = 0L
                        while (true) {
                            val n = inp.read(buf)
                            if (n == -1) break
                            offset += n
                            if (offset > size) throw IOException("invalid_size")
                            out.write(buf, 0, n)
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastTick >= 200L || offset == size) {
                                onProgress(offset, size, "downloading")
                                lastTick = now
                            }
                        }
                        out.fd.sync()
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
        if (offset != size) throw IOException("incomplete")

        onProgress(size, size, "verifying")
        val pm = context.packageManager
        val id = context.packageName
        try {
            Store.verify(apk, hash, size)
            @Suppress("DEPRECATION")
            val next = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)
            @Suppress("DEPRECATION")
            val self = pm.getPackageInfo(id, PackageManager.GET_SIGNING_CERTIFICATES)
            if (next == null || id != next.packageName ||
                !UpdatePolicy.newer(self.longVersionCode, next.longVersionCode) ||
                next.signingInfo == null || self.signingInfo == null ||
                !Arrays.equals(self.signingInfo!!.apkContentsSigners, next.signingInfo!!.apkContentsSigners)
            ) {
                throw IOException("untrusted_update")
            }
        } catch (e: Exception) {
            apk.delete()
            throw e
        }

        val intent = if (!pm.canRequestPackageInstalls()) {
            onProgress(size, size, "need_permission")
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$id"))
        } else {
            onProgress(size, size, "installing")
            val uri = FileProvider.getUriForFile(context, "$id.fileprovider", apk)
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
