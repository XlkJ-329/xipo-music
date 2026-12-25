package icu.xinbio.xipo.music.data

import android.content.Context
import icu.xinbio.xipo.music.model.Track
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

data class LocalTrackStat(
    val trackId: String,
    val playCount: Int = 0,
    val completeCount: Int = 0,
    val skipCount: Int = 0,
    val totalListenMs: Long = 0L,
    val lastPlayedAt: Long = 0L
)

data class CloudTasteProfile(
    val categoryWeights: TasteMixWeights,
    val topArtists: Map<String, Float>,
    val totalPlays: Int,
    val totalListenMs: Long,
    val updatedAt: Long
)

/**
 * Commercial-grade Listening Analytics & LFU-DA Smart Cache Retention Engine.
 * - Tracks per-track playCount, completeCount, skipCount, totalListenMs, and lastPlayedAt locally
 *   (partitioned by account uid / "guest") so smart eviction works offline & instantly.
 * - Queues idempotent playback events for batched upload to POST /api/v1/analytics/events.
 * - Merges cloud retention scores (GET /api/v1/analytics/retention) & taste profile (GET /api/v1/analytics/profile).
 * - Guarantees high-frequency evergreen classics (e.g. 200+ plays untouched for 6 months) are NEVER blindly
 *   evicted ahead of 1-play casual or frequently skipped songs.
 */
class TrackAnalyticsEngine(context: Context) {
    private val prefs = context.getSharedPreferences("xipo_analytics_v1", Context.MODE_PRIVATE)

    @Volatile private var activeUid: String = "guest"
    private val localStats = ConcurrentHashMap<String, LocalTrackStat>()
    private val cloudScores = ConcurrentHashMap<String, Double>()
    private val pendingEvents = ArrayList<JSONObject>()
    @Volatile var cloudProfile: CloudTasteProfile? = null
        private set

    companion object {
        private const val DAY_MS = 86_400_000.0
        private val HEX_ID = Regex("^[0-9a-f]{16}$")

        /**
         * Exact `lfu-da-v1` retention scoring formula matching the cloud analytics service.
         */
        fun computeLfuDaScore(
            playCount: Int,
            completeCount: Int,
            skipCount: Int,
            lastPlayedAt: Long,
            isFavorite: Boolean,
            inPlaylist: Boolean,
            nowMs: Long = System.currentTimeMillis()
        ): Double {
            val plays = max(0, playCount)
            val completes = max(0, completeCount)
            val skips = max(0, skipCount)
            val completeRate = if (plays > 0) min(1.0, completes.toDouble() / plays.toDouble()) else 0.0
            val skipRate = if (plays + skips > 0) min(1.0, skips.toDouble() / (plays + skips).toDouble()) else 0.0

            val playBase = ln(1.0 + plays.toDouble()) * 38.0
            val qualityBonus = completeRate * 18.0 - skipRate * 24.0
            val daysSince = if (lastPlayedAt > 0L) max(0.0, (nowMs - lastPlayedAt).toDouble() / DAY_MS) else 365.0
            val recencyBonus = 24.0 * exp(-daysSince / 60.0)
            val favBonus = if (isFavorite) 42.0 else 0.0
            val playlistBonus = if (inPlaylist) 22.0 else 0.0
            val evergreenBonus = when {
                plays >= 50 && completeRate >= 0.5 -> 28.0
                plays >= 20 && completeRate >= 0.5 -> 12.0
                else -> 0.0
            }
            val raw = playBase + qualityBonus + recencyBonus + favBonus + playlistBonus + evergreenBonus
            return max(0.0, round(raw * 10.0) / 10.0)
        }
    }

    init {
        switchAccount(null)
    }

    @Synchronized
    fun switchAccount(uid: String?) {
        val next = uid?.takeIf { it.isNotBlank() } ?: "guest"
        activeUid = next
        localStats.clear()
        cloudScores.clear()
        pendingEvents.clear()
        cloudProfile = null

        runCatching {
            val raw = prefs.getString("stats_$next", null) ?: return@runCatching
            val obj = JSONObject(raw)
            obj.keys().forEach { tid ->
                val o = obj.optJSONObject(tid) ?: return@forEach
                localStats[tid] = LocalTrackStat(
                    trackId = tid,
                    playCount = o.optInt("p", 0),
                    completeCount = o.optInt("c", 0),
                    skipCount = o.optInt("s", 0),
                    totalListenMs = o.optLong("m", 0L),
                    lastPlayedAt = o.optLong("t", 0L)
                )
            }
        }
        runCatching {
            val raw = prefs.getString("cloud_scores_$next", null) ?: return@runCatching
            val obj = JSONObject(raw)
            obj.keys().forEach { tid ->
                cloudScores[tid] = obj.optDouble(tid, 0.0)
            }
        }
        runCatching {
            val raw = prefs.getString("pending_$next", null) ?: return@runCatching
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { pendingEvents.add(it) }
            }
        }
    }

    @Synchronized
    fun recordPlaySession(
        track: Track,
        listenedMs: Long,
        durationMs: Long,
        completed: Boolean,
        skipped: Boolean
    ) {
        if (track.isDemo || listenedMs < 1500L) return
        val now = System.currentTimeMillis()
        val ratio = if (durationMs > 0L) listenedMs.toDouble() / durationMs.toDouble() else 0.0
        val isComplete = completed || (durationMs > 0L && ratio >= 0.85)
        val isValidPlay = isComplete || listenedMs >= 30_000L || (durationMs > 0L && ratio >= 0.40)
        val isSkip = !isValidPlay && (skipped || listenedMs < 15_000L)
        if (!isValidPlay && !isSkip) return

        val prev = localStats[track.id] ?: LocalTrackStat(track.id)
        localStats[track.id] = prev.copy(
            playCount = prev.playCount + if (isValidPlay) 1 else 0,
            completeCount = prev.completeCount + if (isComplete) 1 else 0,
            skipCount = prev.skipCount + if (isSkip) 1 else 0,
            totalListenMs = prev.totalListenMs + listenedMs,
            lastPlayedAt = now
        )
        persistLocalStatsLocked()

        if (HEX_ID.matches(track.id)) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val cat = PersonalRecommender.classify(track).id
            val ev = JSONObject()
                .put("eventId", UUID.randomUUID().toString())
                .put("trackId", track.id)
                .put("artist", track.artist.take(160))
                .put("category", cat)
                .put("listenedMs", listenedMs.coerceIn(0L, 86_400_000L))
                .put("durationMs", durationMs.coerceIn(0L, 86_400_000L))
                .put("completed", isComplete)
                .put("skipped", isSkip)
                .put("playedAt", now)
                .put("hour", hour)
            pendingEvents.add(ev)
            while (pendingEvents.size > 200) pendingEvents.removeAt(0)
            persistPendingLocked()
        }
    }

    @Synchronized
    fun peekPendingBatch(maxCount: Int = 50): Pair<List<String>, JSONArray> {
        val ids = ArrayList<String>()
        val arr = JSONArray()
        for (ev in pendingEvents.take(maxCount)) {
            ids.add(ev.optString("eventId"))
            arr.put(ev)
        }
        return ids to arr
    }

    @Synchronized
    fun ackPendingEvents(eventIds: Set<String>) {
        if (eventIds.isEmpty()) return
        pendingEvents.removeAll { it.optString("eventId") in eventIds }
        persistPendingLocked()
    }

    @Synchronized
    fun updateCloudRetention(scores: Map<String, Double>) {
        if (scores.isEmpty()) return
        cloudScores.clear()
        cloudScores.putAll(scores)
        val obj = JSONObject()
        scores.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString("cloud_scores_$activeUid", obj.toString()).apply()
    }

    fun updateCloudProfile(profile: CloudTasteProfile?) {
        if (profile != null) cloudProfile = profile
    }

    /**
     * Returns unified LFU-DA retention score for a track (takes the higher of local real-time score
     * and cross-device cloud score so newly logged plays and historical 200-play classics are BOTH protected).
     */
    fun retentionScoreFor(
        trackId: String,
        isFavorite: Boolean,
        inPlaylist: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): Double {
        val st = localStats[trackId]
        val local = if (st != null || isFavorite || inPlaylist) {
            computeLfuDaScore(
                playCount = st?.playCount ?: 0,
                completeCount = st?.completeCount ?: 0,
                skipCount = st?.skipCount ?: 0,
                lastPlayedAt = st?.lastPlayedAt ?: 0L,
                isFavorite = isFavorite,
                inPlaylist = inPlaylist,
                nowMs = nowMs
            )
        } else 0.0
        val cloud = cloudScores[trackId] ?: 0.0
        // Apply immediate local fav/playlist bonus even before next cloud sync
        val cloudBoosted = if (cloud > 0.0) cloud else 0.0
        return max(local, cloudBoosted)
    }

    private fun persistLocalStatsLocked() {
        val obj = JSONObject()
        localStats.entries.take(1500).forEach { (tid, st) ->
            obj.put(
                tid,
                JSONObject()
                    .put("p", st.playCount)
                    .put("c", st.completeCount)
                    .put("s", st.skipCount)
                    .put("m", st.totalListenMs)
                    .put("t", st.lastPlayedAt)
            )
        }
        prefs.edit().putString("stats_$activeUid", obj.toString()).apply()
    }

    private fun persistPendingLocked() {
        val arr = JSONArray()
        pendingEvents.forEach { arr.put(it) }
        prefs.edit().putString("pending_$activeUid", arr.toString()).apply()
    }
}
