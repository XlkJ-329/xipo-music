package icu.xinbio.xipo.music.data

import android.content.Context
import android.net.Uri
import icu.xinbio.xipo.music.Store
import icu.xinbio.xipo.music.model.CacheStats
import icu.xinbio.xipo.music.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure Native Audio + Cover Art + Lyrics Cache & Offline Download Manager.
 * Wraps Store.java for lossless FLAC caching/offline storage with LRU eviction & SHA-256 verification,
 * and keeps each track's cover image & synced lyrics file cached/downloaded alongside the audio.
 */
class AudioCacheManager(private val context: Context) {
    private val store = Store(context.cacheDir, context.filesDir)
    private val coverCacheDir = File(context.cacheDir, "xipo_covers").apply { mkdirs() }
    private val coverOfflineDir = File(context.filesDir, "xipo_covers_offline").apply { mkdirs() }
    private val lyricsCacheDir = File(context.cacheDir, "xipo_lyrics").apply { mkdirs() }
    private val lyricsOfflineDir = File(context.filesDir, "xipo_lyrics_offline").apply { mkdirs() }
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    @Volatile var maxCacheBytes: Long = 5L * 1024 * 1024 * 1024
    /**
     * Optional smart LFU-DA retention scorer keyed by lowercase 64-hex audio sha256.
     * Higher score = stronger protection (e.g. 200+ play evergreen classics & favorites stay cached).
     */
    @Volatile var retentionScoreProvider: ((sha256: String) -> Double)? = null

    fun findLocalFile(track: Track): File? {
        if (track.isDemo) return null
        return runCatching { store.find(track.sha256, false) }.getOrNull()
    }

    fun findLocalCoverFile(track: Track): File? {
        val hash = track.sha256.lowercase()
        if (!Store.HASH.matcher(hash).matches()) return null
        val off = File(coverOfflineDir, "$hash.img")
        if (off.isFile && off.length() > 64) return off
        val cac = File(coverCacheDir, "$hash.img")
        return if (cac.isFile && cac.length() > 64) cac else null
    }

    fun findLocalLyricsFile(track: Track): File? {
        val hash = track.sha256.lowercase()
        if (!Store.HASH.matcher(hash).matches()) return null
        val off = File(lyricsOfflineDir, "$hash.lrc")
        if (off.isFile && off.length() > 0) return off
        val cac = File(lyricsCacheDir, "$hash.lrc")
        return if (cac.isFile && cac.length() > 0) cac else null
    }

    fun findLocalWordLyricsFile(track: Track): File? {
        val hash = track.sha256.lowercase()
        if (!Store.HASH.matcher(hash).matches()) return null
        val off = File(lyricsOfflineDir, "$hash.wlrc.json")
        if (off.isFile && off.length() > 2) return off
        val cac = File(lyricsCacheDir, "$hash.wlrc.json")
        return if (cac.isFile && cac.length() > 2) cac else null
    }

    fun saveLyricsToCache(track: Track, rawLrc: String) {
        val hash = track.sha256.lowercase()
        if (!Store.HASH.matcher(hash).matches() || rawLrc.isBlank()) return
        runCatching {
            val dest = File(lyricsCacheDir, "$hash.lrc")
            if (!dest.isFile) dest.writeText(rawLrc, Charsets.UTF_8)
        }
    }

    fun saveWordLyricsToCache(track: Track, rawJson: String) {
        val hash = track.sha256.lowercase()
        if (!Store.HASH.matcher(hash).matches() || rawJson.isBlank()) return
        runCatching {
            val dest = File(lyricsCacheDir, "$hash.wlrc.json")
            if (!dest.isFile || dest.length() == 0L) dest.writeText(rawJson, Charsets.UTF_8)
        }
    }

    fun resolvePlayableUri(track: Track): Uri {
        val local = findLocalFile(track)
        return if (local != null && local.isFile) Uri.fromFile(local) else Uri.parse(track.audioUrl)
    }

    private fun downloadSmallFile(urlStr: String, dest: File, promoteFrom: File?) {
        if (dest.isFile && dest.length() > 0) return
        if (promoteFrom != null && promoteFrom.isFile && promoteFrom.length() > 0) {
            runCatching {
                promoteFrom.copyTo(dest, overwrite = true)
                return
            }
        }
        if (!urlStr.startsWith("http")) return
        val tmp = File(dest.parentFile, "${dest.name}.part")
        runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 15000
                instanceFollowRedirects = true
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { inp ->
                        FileOutputStream(tmp).use { out -> inp.copyTo(out) }
                    }
                    if (tmp.length() > 0) {
                        if (dest.exists()) dest.delete()
                        if (!tmp.renameTo(dest)) {
                            tmp.copyTo(dest, overwrite = true)
                            tmp.delete()
                        }
                    } else {
                        tmp.delete()
                    }
                }
            } finally {
                conn.disconnect()
            }
        }.onFailure { tmp.delete() }
    }

    fun cacheCompanionAssets(track: Track, offline: Boolean) {
        val hash = track.sha256.lowercase()
        if (!Store.HASH.matcher(hash).matches()) return
        if (track.coverUrl.startsWith("http")) {
            val cDest = File(if (offline) coverOfflineDir else coverCacheDir, "$hash.img")
            val cFrom = if (offline) File(coverCacheDir, "$hash.img") else null
            downloadSmallFile(track.coverUrl, cDest, cFrom)
        }
        if (track.wordLyricsUrl.startsWith("http")) {
            val wDest = File(if (offline) lyricsOfflineDir else lyricsCacheDir, "$hash.wlrc.json")
            val wFrom = if (offline) File(lyricsCacheDir, "$hash.wlrc.json") else null
            downloadSmallFile(track.wordLyricsUrl, wDest, wFrom)
        }
        if (track.lyricsUrl.startsWith("http")) {
            val lDest = File(if (offline) lyricsOfflineDir else lyricsCacheDir, "$hash.lrc")
            val lFrom = if (offline) File(lyricsCacheDir, "$hash.lrc") else null
            downloadSmallFile(track.lyricsUrl, lDest, lFrom)
        }
    }

    suspend fun cacheTrack(
        track: Track,
        offline: Boolean,
        onProgress: ((Int) -> Unit)? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (track.isDemo || !track.audioUrl.startsWith("http")) return@withContext false
        val hash = track.sha256.lowercase()
        if (!Store.HASH.matcher(hash).matches()) return@withContext false

        // Always ensure cover art & lyrics are cached/downloaded alongside the song
        cacheCompanionAssets(track, offline)

        val existing = store.find(hash, offline)
        if (existing != null) {
            onProgress?.invoke(100)
            return@withContext true
        }

        // If already in auto-cache and user requested offline download, atomically promote it!
        if (offline) {
            val cached = store.find(hash, false)
            if (cached != null) {
                runCatching { store.promote(cached) }
                onProgress?.invoke(100)
                return@withContext true
            }
        }

        if (!inFlight.add(hash)) return@withContext false
        val targetDir = if (offline) store.offline else store.cache
        val tmp = File(targetDir, "$hash.part")
        val dest = File(targetDir, hash)
        try {
            val conn = (URL(track.audioUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = true
            }
            try {
                if (conn.responseCode !in 200..299) return@withContext false
                val total = if (track.sizeBytes > 0) track.sizeBytes else conn.contentLengthLong
                var downloaded = 0L
                var lastPct = -1
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { output ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = input.read(buf)
                            if (n == -1) break
                            output.write(buf, 0, n)
                            downloaded += n
                            if (onProgress != null && total > 0) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            if (track.sizeBytes > 0) {
                Store.verify(tmp, hash, track.sizeBytes)
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            if (!offline) {
                trimCache(maxCacheBytes)
            }
            onProgress?.invoke(100)
            true
        } catch (_: Exception) {
            tmp.delete()
            false
        } finally {
            inFlight.remove(hash)
        }
    }

    /**
     * Smart LFU-DA cache eviction: when auto-cache exceeds `maxBytes`, evicts the lowest retention-score
     * tracks first (tie-breaking by oldest lastModified), protecting high-play-count evergreen classics,
     * favorites, and playlist tracks even if not played recently, and removes companion cover/lyrics files.
     */
    fun trimCache(maxBytes: Long) {
        maxCacheBytes = maxBytes
        if (maxBytes <= 0L) return
        val scorer = retentionScoreProvider
        if (scorer == null) {
            store.trim(maxBytes)
            return
        }
        val files = Store.list(store.cache)
        var sum = files.sumOf { it.length() } + dirBytes(coverCacheDir) + dirBytes(lyricsCacheDir)
        if (sum <= maxBytes) return

        // Sort ascending by retention score (evict lowest-value casual/skipped songs first; keep 200-play classics!)
        val ranked = files.map { f ->
            Triple(f, scorer(f.name.lowercase()), f.lastModified())
        }.sortedWith(compareBy<Triple<File, Double, Long>> { it.second }.thenBy { it.third })

        for ((f, _, _) in ranked) {
            if (sum <= maxBytes) break
            val hash = f.name.lowercase()
            val aSize = f.length()
            if (f.delete()) sum -= aSize
            val cov = File(coverCacheDir, "$hash.img")
            if (cov.isFile) {
                val s = cov.length()
                if (cov.delete()) sum -= s
            }
            val lrc = File(lyricsCacheDir, "$hash.lrc")
            if (lrc.isFile) {
                val s = lrc.length()
                if (lrc.delete()) sum -= s
            }
            val wlrc = File(lyricsCacheDir, "$hash.wlrc.json")
            if (wlrc.isFile) {
                val s = wlrc.length()
                if (wlrc.delete()) sum -= s
            }
        }
    }

    fun removeLocalTrack(sha256: String): CacheStats {
        val hash = sha256.lowercase()
        if (Store.HASH.matcher(hash).matches()) {
            File(store.offline, hash).delete()
            File(store.cache, hash).delete()
            File(coverOfflineDir, "$hash.img").delete()
            File(coverCacheDir, "$hash.img").delete()
            File(lyricsOfflineDir, "$hash.lrc").delete()
            File(lyricsCacheDir, "$hash.lrc").delete()
            File(lyricsOfflineDir, "$hash.wlrc.json").delete()
            File(lyricsCacheDir, "$hash.wlrc.json").delete()
        }
        return stats()
    }

    fun clearAutoCache(): CacheStats {
        for (f in Store.list(store.cache)) f.delete()
        coverCacheDir.listFiles()?.forEach { it.delete() }
        lyricsCacheDir.listFiles()?.forEach { it.delete() }
        File(context.cacheDir, "image_cache").deleteRecursively()
        CoverImageCache.cacheDir(context).listFiles()?.forEach { it.deleteRecursively() }
        return stats()
    }

    fun clearOfflineDownloads(): CacheStats {
        for (f in Store.list(store.offline)) f.delete()
        coverOfflineDir.listFiles()?.forEach { it.delete() }
        lyricsOfflineDir.listFiles()?.forEach { it.delete() }
        return stats()
    }

    private fun dirBytes(dir: File): Long =
        dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

    fun stats(): CacheStats {
        val cached = Store.list(store.cache)
        val offline = Store.list(store.offline)
        val diskCovers = dirBytes(CoverImageCache.cacheDir(context))
        val cBytes = cached.sumOf { it.length() } + dirBytes(coverCacheDir) + dirBytes(lyricsCacheDir) + diskCovers
        val oBytes = offline.sumOf { it.length() } + dirBytes(coverOfflineDir) + dirBytes(lyricsOfflineDir)
        return CacheStats(
            count = cached.size,
            bytes = cBytes,
            maxBytes = maxCacheBytes,
            downloadCount = offline.size,
            downloadBytes = oBytes,
            downloadedHashes = offline.map { it.name }.toSet(),
            cachedHashes = cached.map { it.name }.toSet()
        )
    }
}
