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
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure Native Audio + Cover Art + Lyrics Cache & Offline Download Manager.
 * Wraps Store.java for lossless caching/offline storage with strict HTTP Range (206)
 * resume + If-Range/ETag validation, LFU-DA eviction, `.part` accounting & expiry cleanup,
 * and SHA-256 verification (or size verification when a custom manifest omits content hashes).
 */
class AudioCacheManager(private val context: Context) {
    private val store = Store(context.cacheDir, context.filesDir)
    private val coverCacheDir = File(context.cacheDir, "xipo_covers").apply { mkdirs() }
    private val coverOfflineDir = File(context.filesDir, "xipo_covers_offline").apply { mkdirs() }
    private val lyricsCacheDir = File(context.cacheDir, "xipo_lyrics").apply { mkdirs() }
    private val lyricsOfflineDir = File(context.filesDir, "xipo_lyrics_offline").apply { mkdirs() }
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    @Volatile var maxCacheBytes: Long = 5L * 1024 * 1024 * 1024
    @Volatile var stalePartMaxAgeMs: Long = DEFAULT_STALE_PART_MAX_AGE_MS
    /**
     * Optional smart LFU-DA retention scorer keyed by lowercase 64-hex audio cache key.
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

        // Reclaim expired stale .part files opportunistically without touching active downloads
        val activeSnapshot = inFlight.toSet()
        pruneStaleParts(store.cache, activeSnapshot, stalePartMaxAgeMs)
        pruneStaleParts(store.offline, activeSnapshot, stalePartMaxAgeMs)

        // Always ensure cover art & lyrics are cached/downloaded alongside the song
        cacheCompanionAssets(track, offline)

        val existing = store.find(hash, offline)
        if (existing != null) {
            onProgress?.invoke(100)
            return@withContext true
        }

        // If already in auto-cache and user requested offline download, promote and verify it truly landed offline!
        if (offline) {
            val cached = store.find(hash, false)
            if (cached != null) {
                val promoted = promoteCachedToOffline(store, cached, hash)
                if (promoted) {
                    onProgress?.invoke(100)
                    return@withContext true
                }
            }
        }

        if (!inFlight.add(hash)) return@withContext false
        val targetDir = if (offline) store.offline else store.cache
        try {
            val ok = downloadWithResume(
                urlStr = track.audioUrl,
                targetDir = targetDir,
                cacheKey = hash,
                expectedSize = track.sizeBytes,
                verifyContentHash = track.hasContentHash,
                onProgress = onProgress
            )
            if (ok && !offline) {
                trimCache(maxCacheBytes)
            }
            ok
        } finally {
            inFlight.remove(hash)
        }
    }

    /**
     * Smart LFU-DA cache eviction: accounts for both committed audio files and incomplete `.part`
     * files, reclaims expired/inactive `.part` files first, then evicts lowest retention-score
     * tracks (tie-breaking by oldest lastModified) along with companion cover/lyrics files.
     */
    fun trimCache(maxBytes: Long) {
        maxCacheBytes = maxBytes
        val activeSnapshot = inFlight.toSet()
        pruneStaleParts(store.cache, activeSnapshot, stalePartMaxAgeMs)
        pruneStaleParts(store.offline, activeSnapshot, stalePartMaxAgeMs)
        if (maxBytes <= 0L) return

        val files = Store.list(store.cache)
        var sum = files.sumOf { it.length() } +
            partFilesBytes(store.cache) +
            dirBytes(coverCacheDir) +
            dirBytes(lyricsCacheDir)
        if (sum <= maxBytes) return

        // Reclaim inactive incomplete `.part` files before evicting completed songs
        val inactiveParts = store.cache.listFiles { f ->
            f.isFile && f.name.endsWith(".part") && f.name.removeSuffix(".part").lowercase() !in activeSnapshot
        }?.sortedBy { it.lastModified() }.orEmpty()
        for (part in inactiveParts) {
            if (sum <= maxBytes) break
            val pSize = part.length()
            if (part.delete()) sum -= pSize
            val meta = File(store.cache, "${part.name}.meta")
            if (meta.isFile) {
                val mSize = meta.length()
                if (meta.delete()) sum -= mSize
            }
        }
        if (sum <= maxBytes) return

        val scorer = retentionScoreProvider
        if (scorer == null) {
            store.trim(maxBytes)
            return
        }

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
            File(store.offline, "$hash.part").delete()
            File(store.offline, "$hash.part.meta").delete()
            File(store.cache, hash).delete()
            File(store.cache, "$hash.part").delete()
            File(store.cache, "$hash.part.meta").delete()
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
        clearPartFiles(store.cache)
        coverCacheDir.listFiles()?.forEach { it.delete() }
        lyricsCacheDir.listFiles()?.forEach { it.delete() }
        File(context.cacheDir, "image_cache").deleteRecursively()
        CoverImageCache.cacheDir(context).listFiles()?.forEach { it.deleteRecursively() }
        return stats()
    }

    fun clearOfflineDownloads(): CacheStats {
        for (f in Store.list(store.offline)) f.delete()
        clearPartFiles(store.offline)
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
        val cBytes = cached.sumOf { it.length() } +
            partFilesBytes(store.cache) +
            dirBytes(coverCacheDir) +
            dirBytes(lyricsCacheDir) +
            diskCovers
        val oBytes = offline.sumOf { it.length() } +
            partFilesBytes(store.offline) +
            dirBytes(coverOfflineDir) +
            dirBytes(lyricsOfflineDir)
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

    companion object {
        const val DEFAULT_STALE_PART_MAX_AGE_MS: Long = 72L * 60 * 60 * 1000

        private data class ContentRangeSpec(val start: Long, val end: Long, val total: Long?)
        private data class PartValidatorMeta(val etag: String?, val lastModified: String?) {
            fun ifRangeToken(): String? {
                val e = etag?.trim().orEmpty()
                if (e.isNotEmpty() && !e.startsWith("W/", ignoreCase = true)) return e
                val lm = lastModified?.trim().orEmpty()
                return lm.ifEmpty { null }
            }
        }

        internal fun partFilesBytes(dir: File): Long =
            dir.listFiles { f -> f.isFile && (f.name.endsWith(".part") || f.name.endsWith(".part.meta")) }
                ?.sumOf { it.length() } ?: 0L

        private fun clearPartFiles(dir: File) {
            dir.listFiles { f -> f.isFile && (f.name.endsWith(".part") || f.name.endsWith(".part.meta")) }
                ?.forEach { it.delete() }
        }

        internal fun pruneStaleParts(
            dir: File,
            activeKeys: Set<String>,
            maxAgeMs: Long = DEFAULT_STALE_PART_MAX_AGE_MS,
            nowMs: Long = System.currentTimeMillis()
        ): Long {
            if (!dir.isDirectory) return 0L
            var reclaimed = 0L
            val files = dir.listFiles { f ->
                f.isFile && (f.name.endsWith(".part") || f.name.endsWith(".part.meta"))
            } ?: return 0L

            for (f in files) {
                val isMeta = f.name.endsWith(".part.meta")
                val key = (if (isMeta) f.name.removeSuffix(".part.meta") else f.name.removeSuffix(".part")).lowercase()
                if (key in activeKeys) continue
                val orphanedMeta = isMeta && !File(dir, "$key.part").isFile
                val expired = maxAgeMs >= 0L && (nowMs - f.lastModified() >= maxAgeMs)
                if (orphanedMeta || expired) {
                    val sz = f.length()
                    if (f.delete()) reclaimed += sz
                }
            }
            return reclaimed
        }

        internal fun promoteCachedToOffline(store: Store, cached: File, hash: String): Boolean {
            val moved = runCatching { store.promote(cached) }.getOrNull() ?: return false
            if (!moved.isFile || moved.length() <= 0L) return false
            val verified = runCatching { store.find(hash, true) }.getOrNull()
            return verified != null && verified.isFile && verified.length() > 0L
        }

        private fun parseContentRange(header: String?): ContentRangeSpec? {
            if (header.isNullOrBlank()) return null
            val m = Regex("""^bytes\s+(\d+)-(\d+)/(\d+|\*)$""", RegexOption.IGNORE_CASE).find(header.trim())
                ?: return null
            val start = m.groupValues[1].toLongOrNull() ?: return null
            val end = m.groupValues[2].toLongOrNull() ?: return null
            if (end < start) return null
            val totalRaw = m.groupValues[3]
            val total = if (totalRaw == "*") null else totalRaw.toLongOrNull()
            if (total != null && end >= total) return null
            return ContentRangeSpec(start, end, total)
        }

        private fun readPartMeta(metaFile: File): PartValidatorMeta {
            if (!metaFile.isFile) return PartValidatorMeta(null, null)
            return runCatching {
                var etag: String? = null
                var lm: String? = null
                for (line in metaFile.readLines(Charsets.UTF_8)) {
                    when {
                        line.startsWith("etag=") -> etag = line.removePrefix("etag=").trim().ifEmpty { null }
                        line.startsWith("lastModified=") -> lm = line.removePrefix("lastModified=").trim().ifEmpty { null }
                    }
                }
                PartValidatorMeta(etag, lm)
            }.getOrDefault(PartValidatorMeta(null, null))
        }

        private fun writePartMeta(metaFile: File, etag: String?, lastModified: String?) {
            val e = etag?.trim().orEmpty()
            val lm = lastModified?.trim().orEmpty()
            if (e.isEmpty() && lm.isEmpty()) {
                metaFile.delete()
                return
            }
            runCatching {
                val sb = StringBuilder()
                if (e.isNotEmpty()) sb.append("etag=").append(e).append('\n')
                if (lm.isNotEmpty()) sb.append("lastModified=").append(lm).append('\n')
                metaFile.writeText(sb.toString(), Charsets.UTF_8)
            }
        }

        private fun validatorsConflict(saved: PartValidatorMeta, respEtag: String?, respLastMod: String?): Boolean {
            val se = saved.etag?.trim().orEmpty()
            val re = respEtag?.trim().orEmpty()
            if (se.isNotEmpty() && re.isNotEmpty() && se != re) return true
            val slm = saved.lastModified?.trim().orEmpty()
            val rlm = respLastMod?.trim().orEmpty()
            if (slm.isNotEmpty() && rlm.isNotEmpty() && slm != rlm) return true
            return false
        }

        /**
         * Resumable HTTP downloader with strict 206 Content-Range verification,
         * If-Range / ETag / Last-Modified consistency protection, `.part` preservation on
         * transient I/O errors, and integrity verification before atomic commit.
         */
        internal fun downloadWithResume(
            urlStr: String,
            targetDir: File,
            cacheKey: String,
            expectedSize: Long,
            verifyContentHash: Boolean,
            onProgress: ((Int) -> Unit)? = null,
            allowFullRetry: Boolean = true
        ): Boolean {
            targetDir.mkdirs()
            val tmp = File(targetDir, "$cacheKey.part")
            val metaFile = File(targetDir, "$cacheKey.part.meta")
            val dest = File(targetDir, cacheKey)

            fun discardPartial() {
                tmp.delete()
                metaFile.delete()
            }

            var existingBytes = if (tmp.isFile) tmp.length() else 0L
            if (expectedSize > 0L && existingBytes > expectedSize) {
                discardPartial()
                existingBytes = 0L
            }
            val savedMeta = if (existingBytes > 0L) readPartMeta(metaFile) else PartValidatorMeta(null, null)

            var needVerifyOnly = expectedSize > 0L && existingBytes == expectedSize
            if (!needVerifyOnly) {
                var retryFullClean = false
                try {
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 30000
                        instanceFollowRedirects = true
                        if (existingBytes > 0L) {
                            setRequestProperty("Range", "bytes=$existingBytes-")
                            savedMeta.ifRangeToken()?.let { setRequestProperty("If-Range", it) }
                        }
                    }
                    try {
                        val code = conn.responseCode
                        val respEtag = conn.getHeaderField("ETag")
                        val respLastMod = conn.getHeaderField("Last-Modified")
                        when {
                            code == HttpURLConnection.HTTP_PARTIAL -> {
                                val cr = parseContentRange(conn.getHeaderField("Content-Range"))
                                val sizeMismatch = cr?.total != null && expectedSize > 0L && cr.total != expectedSize
                                val validatorMismatch = validatorsConflict(savedMeta, respEtag, respLastMod)
                                // Strict RFC 9110 check: 206 MUST match requested offset, size & validator
                                if (existingBytes <= 0L || cr == null || cr.start != existingBytes || sizeMismatch || validatorMismatch) {
                                    discardPartial()
                                    retryFullClean = true
                                } else {
                                    if (!respEtag.isNullOrBlank() || !respLastMod.isNullOrBlank()) {
                                        writePartMeta(metaFile, respEtag ?: savedMeta.etag, respLastMod ?: savedMeta.lastModified)
                                    }
                                    val total = when {
                                        expectedSize > 0L -> expectedSize
                                        cr.total != null -> cr.total
                                        else -> conn.contentLengthLong.takeIf { it > 0L }?.let { existingBytes + it } ?: -1L
                                    }
                                    streamToPart(conn, tmp, append = true, startOffset = existingBytes, total = total, onProgress = onProgress)
                                }
                            }
                            code in 200..299 -> {
                                writePartMeta(metaFile, respEtag, respLastMod)
                                val total = if (expectedSize > 0L) expectedSize else conn.contentLengthLong
                                streamToPart(conn, tmp, append = false, startOffset = 0L, total = total, onProgress = onProgress)
                            }
                            code == 416 -> {
                                if (expectedSize > 0L && existingBytes == expectedSize) {
                                    needVerifyOnly = true
                                } else {
                                    discardPartial()
                                    retryFullClean = true
                                }
                            }
                            else -> return false
                        }
                    } finally {
                        conn.disconnect()
                    }
                } catch (_: IOException) {
                    // Keep valid partial progress + meta for subsequent resume!
                    if (tmp.isFile && tmp.length() == 0L) discardPartial()
                    return false
                } catch (_: Exception) {
                    return false
                }

                if (retryFullClean) {
                    return if (allowFullRetry) {
                        downloadWithResume(
                            urlStr = urlStr,
                            targetDir = targetDir,
                            cacheKey = cacheKey,
                            expectedSize = expectedSize,
                            verifyContentHash = verifyContentHash,
                            onProgress = onProgress,
                            allowFullRetry = false
                        )
                    } else {
                        false
                    }
                }
            }

            // Integrity verification before committing `.part` -> final destination
            try {
                if (!tmp.isFile || tmp.length() <= 0L) {
                    discardPartial()
                    return false
                }
                if (expectedSize > 0L && tmp.length() != expectedSize) {
                    // Truncated stream (e.g. server closed early): keep .part + .meta for next resume
                    if (tmp.length() < expectedSize) return false
                    discardPartial()
                    return false
                }
                if (verifyContentHash) {
                    val verifySize = if (expectedSize > 0L) expectedSize else tmp.length()
                    Store.verify(tmp, cacheKey, verifySize)
                }
            } catch (_: Exception) {
                // Corrupt content or digest mismatch: discard broken .part + .meta
                discardPartial()
                return false
            }

            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                try {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                } catch (_: Exception) {
                    return false
                }
            }
            metaFile.delete()
            onProgress?.invoke(100)
            return true
        }

        private fun streamToPart(
            conn: HttpURLConnection,
            tmp: File,
            append: Boolean,
            startOffset: Long,
            total: Long,
            onProgress: ((Int) -> Unit)?
        ) {
            var downloaded = startOffset
            var lastPct = -1
            if (onProgress != null && total > 0L && downloaded > 0L) {
                val initPct = ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
                lastPct = initPct
                onProgress(initPct)
            }
            conn.inputStream.use { input ->
                FileOutputStream(tmp, append).use { output ->
                    val buf = ByteArray(65536)
                    while (true) {
                        val n = input.read(buf)
                        if (n == -1) break
                        output.write(buf, 0, n)
                        downloaded += n
                        if (onProgress != null && total > 0L) {
                            val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
        }
    }
}
