package icu.xinbio.xipo.music.data

import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import java.io.File

/**
 * Shared persistent high-capacity album cover image cache (1 GB disk cap).
 * Disables HTTP cache-header revalidation (`respectCacheHeaders(false)`) because B2 cover URLs
 * are content-addressed and immutable, keeping all 4,500+ album covers cached offline on disk.
 */
object CoverImageCache {
    private const val DISK_CACHE_DIR = "xipo_cover_disk_cache"
    private const val MAX_DISK_BYTES = 1024L * 1024L * 1024L

    @Volatile
    private var loader: ImageLoader? = null

    fun cacheDir(context: Context): File = File(context.cacheDir, DISK_CACHE_DIR)

    fun getLoader(context: Context): ImageLoader {
        loader?.let { return it }
        return synchronized(this) {
            loader ?: run {
                val app = context.applicationContext
                val built = ImageLoader.Builder(app)
                    .respectCacheHeaders(false)
                    .crossfade(160)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCache {
                        MemoryCache.Builder(app)
                            .maxSizePercent(0.25)
                            .build()
                    }
                    .diskCache {
                        DiskCache.Builder()
                            .directory(cacheDir(app))
                            .maxSizeBytes(MAX_DISK_BYTES)
                            .build()
                    }
                    .build()
                Coil.setImageLoader(built)
                loader = built
                built
            }
        }
    }

    fun isDiskCached(context: Context, url: String): Boolean {
        val dc = getLoader(context).diskCache ?: return false
        return runCatching {
            val snap = dc.openSnapshot(url)
            if (snap != null) {
                snap.close()
                true
            } else false
        }.getOrDefault(false)
    }

    fun prefetch(context: Context, urls: Collection<String>) {
        if (urls.isEmpty()) return
        val app = context.applicationContext
        val imgLoader = getLoader(app)
        for (raw in urls) {
            val u = raw.trim()
            if (!u.startsWith("http") || isDiskCached(app, u)) continue
            val req = ImageRequest.Builder(app)
                .data(u)
                .size(384)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
            imgLoader.enqueue(req)
        }
    }

    /**
     * Gently warms a large list of album covers into persistent disk cache in small throttled batches,
     * skipping already-cached URLs so playback streaming is never starved.
     */
    suspend fun prefetchBatched(
        context: Context,
        urls: List<String>,
        batchSize: Int = 5,
        delayMs: Long = 140L
    ) {
        if (urls.isEmpty()) return
        val app = context.applicationContext
        val imgLoader = getLoader(app)
        val pending = ArrayList<String>(batchSize)
        for (raw in urls) {
            val u = raw.trim()
            if (!u.startsWith("http") || isDiskCached(app, u)) continue
            pending.add(u)
            if (pending.size >= batchSize) {
                for (item in pending) {
                    val req = ImageRequest.Builder(app)
                        .data(item)
                        .size(384)
                        .memoryCachePolicy(CachePolicy.DISABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .build()
                    imgLoader.enqueue(req)
                }
                pending.clear()
                delay(delayMs)
            }
        }
        for (item in pending) {
            val req = ImageRequest.Builder(app)
                .data(item)
                .size(384)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
            imgLoader.enqueue(req)
        }
    }
}
