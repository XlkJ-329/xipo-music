package icu.xinbio.xipo.music.data

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import icu.xinbio.xipo.music.BuildConfig
import icu.xinbio.xipo.music.model.Playlist
import icu.xinbio.xipo.music.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Result of GET profile/avatar/{numericUid}. */
sealed class AvatarFetch {
    data class Fresh(val bytes: ByteArray, val etag: String) : AvatarFetch()
    object NotModified : AvatarFetch()
    object Missing : AvatarFetch()
}

data class AvatarUploadResult(val avatarUpdatedAt: Long, val etag: String)

data class CloudSyncResult(
    val mergedFavorites: Set<String>,
    val mergedPlaylists: List<Playlist>,
    val syncedAtMs: Long
)

/**
 * Pure Native Account Auth & Cloudflare D1 Cloud Sync Repository.
 * - Stores session tokens encrypted via AES-256-GCM in AndroidKeyStore.
 * - Full 100% protocol parity with existing xipo-auth Cloudflare D1 endpoints:
 *   /api/v1/auth/{login,register,logout}, /api/v1/sync/{snapshot,operations,library}.
 */
class NativeAuthRepository(context: Context) {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val syncPrefs = context.getSharedPreferences("account_sync_meta", Context.MODE_PRIVATE)

    companion object {
        private const val ALIAS = "xipo.auth.v1"
        private val HEX_TRACK_ID = Regex("^[0-9a-f]{16}$")
    }

    fun isConfigured(): Boolean = BuildConfig.AUTH.isNotBlank()

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (ks.containsAlias(ALIAS)) {
            return ks.getKey(ALIAS, null) as SecretKey
        }
        val gen = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_DECRYPT or KeyProperties.PURPOSE_ENCRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun saveSession(session: JSONObject) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(session.toString().toByteArray(Charsets.UTF_8))
        val ok = prefs.edit()
            .putString("nonce", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("blob", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .commit()
        if (!ok) throw IOException("storage")
    }

    private fun loadSession(): JSONObject? {
        if (BuildConfig.AUTH.isBlank() || !prefs.contains("blob")) return null
        return try {
            val iv = Base64.decode(prefs.getString("nonce", ""), Base64.DEFAULT)
            val blob = Base64.decode(prefs.getString("blob", ""), Base64.DEFAULT)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val json = JSONObject(String(cipher.doFinal(blob), Charsets.UTF_8))
            if (json.getLong("expires") > System.currentTimeMillis()) json else {
                prefs.edit().clear().apply()
                null
            }
        } catch (_: Exception) {
            prefs.edit().clear().apply()
            null
        }
    }

    fun currentProfile(): UserProfile? {
        val s = loadSession() ?: return null
        return runCatching { profileFromSession(s) }.getOrNull()
    }

    private fun profileFromSession(s: JSONObject): UserProfile = UserProfile(
        uid = s.getString("uid"),
        username = s.getString("username"),
        expires = s.getLong("expires"),
        numericUid = s.optString("numericUid", "").takeIf { it.matches(Regex("^\\d{6}$")) },
        avatarUpdatedAt = if (s.has("avatarUpdatedAt") && !s.isNull("avatarUpdatedAt")) s.optLong("avatarUpdatedAt") else null
    )

    /** Copies numericUid / avatarUpdatedAt from a server payload (top-level or nested `user`) into the session. */
    private fun mergeProfileFields(session: JSONObject, res: JSONObject) {
        val user = res.optJSONObject("user")
        fun pick(key: String): Any? = when {
            res.has(key) -> res.opt(key)
            user != null && user.has(key) -> user.opt(key)
            else -> null
        }
        val num = pick("numericUid")?.toString()?.trim().orEmpty()
        if (num.matches(Regex("^\\d{6}$"))) session.put("numericUid", num)
        if (res.has("avatarUpdatedAt") || (user != null && user.has("avatarUpdatedAt"))) {
            val v = pick("avatarUpdatedAt")
            val ts = (v as? Number)?.toLong() ?: v?.toString()?.toLongOrNull()
            if (ts != null && ts > 0L) session.put("avatarUpdatedAt", ts) else session.put("avatarUpdatedAt", JSONObject.NULL)
        }
        val name = pick("username")?.toString().orEmpty()
        if (name.isNotBlank()) session.put("username", name)
    }

    /** GET me with the stored Bearer token; merges new profile fields while preserving token/expiry. */
    suspend fun refreshMe(): UserProfile? = withContext(Dispatchers.IO) {
        val s = loadSession() ?: return@withContext null
        val res = request("me", null, s)
        val remoteUid = res.optString("uid").ifBlank { res.optJSONObject("user")?.optString("uid").orEmpty() }
        if (remoteUid.isNotBlank() && remoteUid != s.getString("uid")) throw IOException("uid_mismatch")
        // Re-read in case another call replaced the session meanwhile
        val latest = loadSession() ?: return@withContext null
        if (latest.getString("uid") != s.getString("uid")) return@withContext null
        mergeProfileFields(latest, res)
        saveSession(latest)
        profileFromSession(latest)
    }

    fun updateCachedAvatarUpdatedAt(uid: String, ts: Long) {
        val s = loadSession() ?: return
        if (s.optString("uid") != uid) return
        s.put("avatarUpdatedAt", ts)
        runCatching { saveSession(s) }
    }

    // ---------------- Avatar local meta (partitioned by original uid) ----------------
    fun avatarLocalVersion(uid: String): Long = syncPrefs.getLong("avatar_ver_$uid", 0L)
    fun avatarLocalEtag(uid: String): String = syncPrefs.getString("avatar_etag_$uid", "") ?: ""
    fun avatarPendingUpload(uid: String): Boolean = syncPrefs.getBoolean("avatar_pending_$uid", false)
    fun setAvatarPending(uid: String, pending: Boolean) {
        syncPrefs.edit().putBoolean("avatar_pending_$uid", pending).apply()
    }
    fun recordAvatarVersion(uid: String, version: Long, etag: String) {
        syncPrefs.edit()
            .putLong("avatar_ver_$uid", version)
            .putString("avatar_etag_$uid", etag)
            .apply()
    }

    /** PUT profile/avatar with raw image bytes (image/jpeg or image/webp, <= 65536 bytes). */
    suspend fun uploadAvatar(bytes: ByteArray, mime: String): AvatarUploadResult = withContext(Dispatchers.IO) {
        val s = loadSession() ?: throw IOException("未登录")
        if (bytes.isEmpty() || bytes.size > 65536) throw IOException("头像过大")
        if (mime != "image/jpeg" && mime != "image/webp") throw IOException("格式不支持")
        val conn = openAuthed("profile/avatar", s).apply {
            requestMethod = "PUT"
            doOutput = true
            setRequestProperty("Content-Type", mime)
            setFixedLengthStreamingMode(bytes.size)
            outputStream.use { it.write(bytes) }
        }
        try {
            val status = conn.responseCode
            if (status !in 200..299) throw IOException(avatarError(status, s))
            val body = readLimited(conn.inputStream, 64 * 1024)
            val json = JSONObject(String(body, Charsets.UTF_8))
            val ts = json.optLong("avatarUpdatedAt", 0L)
            if (ts <= 0L) throw IOException("上传失败")
            AvatarUploadResult(ts, json.optString("etag", conn.getHeaderField("ETag") ?: ""))
        } finally {
            conn.disconnect()
        }
    }

    /** GET profile/avatar/{numericUid}; sends If-None-Match when a cached ETag exists. */
    suspend fun downloadAvatar(numericUid: String, ifNoneMatch: String?): AvatarFetch = withContext(Dispatchers.IO) {
        val s = loadSession() ?: throw IOException("未登录")
        if (!numericUid.matches(Regex("^\\d{6}$"))) throw IOException("invalid_uid")
        val conn = openAuthed("profile/avatar/$numericUid", s).apply {
            requestMethod = "GET"
            if (!ifNoneMatch.isNullOrBlank()) setRequestProperty("If-None-Match", ifNoneMatch)
        }
        try {
            when (val status = conn.responseCode) {
                304 -> AvatarFetch.NotModified
                404 -> AvatarFetch.Missing
                in 200..299 -> {
                    val type = (conn.contentType ?: "").lowercase()
                    if (!type.startsWith("image/jpeg") && !type.startsWith("image/webp")) throw IOException("bad_type")
                    val bytes = readLimited(conn.inputStream, 65536)
                    AvatarFetch.Fresh(bytes, conn.getHeaderField("ETag") ?: "")
                }
                else -> throw IOException(avatarError(status, s))
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openAuthed(path: String, session: JSONObject): HttpURLConnection {
        if (BuildConfig.AUTH.isBlank()) throw IOException("not_configured")
        val base = if (BuildConfig.AUTH.endsWith("/")) BuildConfig.AUTH else "${BuildConfig.AUTH}/"
        val url = URL("$base$path")
        if (url.protocol != "https") throw IOException("invalid_url")
        return (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("Authorization", "Bearer ${session.getString("token")}")
        }
    }

    private fun avatarError(status: Int, session: JSONObject): String {
        if (status == 401) {
            val cur = loadSession()
            if (cur != null && cur.optString("token") == session.optString("token")) prefs.edit().clear().apply()
        }
        return when (status) {
            401 -> "登录已过期，请重新登录"
            413 -> "头像过大"
            415 -> "格式不支持"
            429 -> "操作太频繁，请稍后再试"
            400 -> "图片无法识别"
            else -> "头像同步失败 ($status)"
        }
    }

    private fun readLimited(input: java.io.InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        input.use { inp ->
            val buf = ByteArray(8192)
            while (true) {
                val n = inp.read(buf)
                if (n == -1) break
                if (out.size() + n > limit) throw IOException("too_large")
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray()
    }

    suspend fun login(username: String, password: String): UserProfile = authenticate("login", username, password)
    suspend fun register(username: String, password: String): UserProfile = authenticate("register", username, password)

    private suspend fun authenticate(method: String, username: String, password: String): UserProfile =
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("username", username.trim()).put("password", password)
            val res = request("auth/$method", body, null)
            val token = res.optString("token", "")
            val expires = res.optLong("expires", 0L)
            if (!token.matches(Regex("[0-9a-f]{64}")) || expires <= System.currentTimeMillis()) {
                throw IOException("invalid_session")
            }
            val session = JSONObject()
                .put("token", token)
                .put("expires", expires)
                .put("uid", res.optString("uid").ifBlank { res.optJSONObject("user")?.optString("uid").orEmpty() })
                .put("username", res.optString("username").ifBlank { res.optJSONObject("user")?.optString("username").orEmpty() })
            if (session.getString("uid").isBlank()) throw IOException("invalid_session")
            mergeProfileFields(session, res)
            saveSession(session)
            profileFromSession(session)
        }

    suspend fun logout() = withContext(Dispatchers.IO) {
        val s = loadSession()
        prefs.edit().clear().commit()
        syncPrefs.edit().clear().apply()
        if (s != null) {
            runCatching { request("auth/logout", JSONObject(), s) }
        }
    }

    private fun loadFavRevs(uid: String): MutableMap<String, Long> {
        val raw = syncPrefs.getString("fav_revs_$uid", null) ?: return HashMap()
        val out = HashMap<String, Long>()
        runCatching {
            val obj = JSONObject(raw)
            obj.keys().forEach { k -> out[k] = obj.optLong(k, 0L) }
        }
        return out
    }

    private fun saveFavRevs(uid: String, revs: Map<String, Long>) {
        val obj = JSONObject()
        revs.forEach { (k, v) -> obj.put(k, v) }
        syncPrefs.edit().putString("fav_revs_$uid", obj.toString()).apply()
    }

    /**
     * Push a single favorite toggle to Cloudflare D1 via /api/v1/sync/operations,
     * with automatic baseRev conflict resolution.
     */
    suspend fun pushFavoriteToggle(trackId: String, active: Boolean) = withContext(Dispatchers.IO) {
        val s = loadSession() ?: return@withContext
        val uid = s.optString("uid", "")
        if (uid.isBlank() || !HEX_TRACK_ID.matches(trackId)) return@withContext
        val revs = loadFavRevs(uid)
        var baseRev = revs[trackId] ?: 0L
        for (attempt in 0 until 2) {
            val op = JSONObject()
                .put("type", "favorite.set")
                .put("opId", UUID.randomUUID().toString())
                .put("trackId", trackId)
                .put("active", active)
                .put("baseRev", baseRev)
            val res = request("sync/operations", JSONObject().put("ops", JSONArray().put(op)), s)
            val arr = res.optJSONArray("results")
            if (arr != null && arr.length() > 0) {
                val r = arr.getJSONObject(0)
                val st = r.optString("status")
                val newRev = r.optLong("rev", baseRev)
                if (newRev > 0L) {
                    revs[trackId] = newRev
                    saveFavRevs(uid, revs)
                }
                if (st == "conflict" && newRev > baseRev) {
                    baseRev = newRev
                    continue
                }
            }
            break
        }
    }

    /**
     * Full two-way sync with Cloudflare D1:
     *  1. Pulls paginated favorites via /api/v1/sync/snapshot and pushes any local-only favorites.
     *  2. Pulls & merges playlists via /api/v1/sync/library (kind = "lists") with CAS revision retry.
     */
    suspend fun syncAll(
        localFavorites: Set<String>,
        localPlaylists: List<Playlist>,
        pushLocalFavorites: Boolean = true
    ): CloudSyncResult = withContext(Dispatchers.IO) {
        val s = loadSession() ?: throw IOException("未登录")
        val uid = s.getString("uid")

        // 1. Sync favorites via sync/snapshot (+ push local-only favorites in batches of <= 20)
        val cloudFavs = LinkedHashSet<String>()
        val revs = loadFavRevs(uid)
        var page = ""
        for (guard in 0 until 25) {
            val path = if (page.isBlank()) "sync/snapshot" else "sync/snapshot?page=${Uri.encode(page)}"
            val snap = request(path, null, s)
            val changes = snap.optJSONArray("changes")
            if (changes != null) {
                for (i in 0 until changes.length()) {
                    val c = changes.optJSONObject(i) ?: continue
                    val tid = c.optString("trackId")
                    if (tid.isBlank()) continue
                    val rev = c.optLong("rev", 0L)
                    if (rev > 0L) revs[tid] = rev
                    if (c.optBoolean("active", false)) cloudFavs.add(tid) else cloudFavs.remove(tid)
                }
            }
            val hasMore = snap.optBoolean("hasMore", false)
            val nextPage = snap.optString("nextPage", "")
            if (!hasMore || nextPage.isBlank()) break
            page = nextPage
        }
        val mergedFavs = LinkedHashSet<String>(cloudFavs)
        if (pushLocalFavorites) {
            val missingOnCloud = localFavorites.filter { HEX_TRACK_ID.matches(it) && !cloudFavs.contains(it) }
            missingOnCloud.chunked(20).forEach { batch ->
                val ops = JSONArray()
                batch.forEach { tid ->
                    ops.put(
                        JSONObject()
                            .put("type", "favorite.set")
                            .put("opId", UUID.randomUUID().toString())
                            .put("trackId", tid)
                            .put("active", true)
                            .put("baseRev", revs[tid] ?: 0L)
                    )
                }
                runCatching {
                    val pushRes = request("sync/operations", JSONObject().put("ops", ops), s)
                    val results = pushRes.optJSONArray("results")
                    if (results != null) {
                        for (i in 0 until results.length()) {
                            val r = results.optJSONObject(i) ?: continue
                            val rev = r.optLong("rev", 0L)
                            if (rev > 0L && i < batch.size) revs[batch[i]] = rev
                        }
                    }
                }
                mergedFavs.addAll(batch)
            }
        }
        saveFavRevs(uid, revs)

        // 2. Sync custom playlists via /api/v1/sync/library (kind = "lists")
        val mergedPlaylists = runCatching { syncPlaylistsDoc(s, uid, localPlaylists) }.getOrElse { localPlaylists }

        val now = System.currentTimeMillis()
        syncPrefs.edit().putLong("last_sync_$uid", now).apply()
        CloudSyncResult(mergedFavs, mergedPlaylists, now)
    }

    suspend fun pushPlaylistsOnly(localPlaylists: List<Playlist>): List<Playlist> = withContext(Dispatchers.IO) {
        val s = loadSession() ?: return@withContext localPlaylists
        val uid = s.optString("uid", "")
        if (uid.isBlank()) return@withContext localPlaylists
        syncPlaylistsDoc(s, uid, localPlaylists)
    }

    /** POST /api/v1/analytics/events — batched idempotent play/complete/skip event ingestion. */
    suspend fun pushAnalyticsEvents(events: JSONArray): Boolean = withContext(Dispatchers.IO) {
        val s = loadSession() ?: return@withContext false
        if (events.length() == 0) return@withContext true
        val res = request("analytics/events", JSONObject().put("events", events), s)
        res.optBoolean("ok", false)
    }

    /** GET /api/v1/analytics/profile — fetches cross-device user taste weights & top artists. */
    suspend fun fetchAnalyticsProfile(): CloudTasteProfile? = withContext(Dispatchers.IO) {
        val s = loadSession() ?: return@withContext null
        val res = request("analytics/profile", null, s)
        val totalPlays = res.optInt("totalPlays", 0)
        val cw = res.optJSONObject("categoryWeights")
        val weights = if (cw != null && totalPlays > 0) {
            TasteMixWeights(
                mandarin = cw.optDouble("mandarin", 0.45).toFloat().coerceIn(0.03f, 0.95f),
                cantonese = cw.optDouble("cantonese", 0.15).toFloat().coerceIn(0.02f, 0.95f),
                english = cw.optDouble("english", 0.25).toFloat().coerceIn(0.03f, 0.95f),
                jpkr = cw.optDouble("jpkr", 0.08).toFloat().coerceIn(0.02f, 0.95f),
                instrumental = cw.optDouble("instrumental", 0.07).toFloat().coerceIn(0.02f, 0.95f)
            )
        } else TasteMixWeights()
        val artists = HashMap<String, Float>()
        val arr = res.optJSONArray("topArtists")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val name = item.optString("artist").trim().lowercase()
                val sc = item.optDouble("score", 0.0).toFloat()
                if (name.isNotBlank() && sc > 0f) artists[name] = sc
            }
        }
        CloudTasteProfile(
            categoryWeights = weights,
            topArtists = artists,
            totalPlays = totalPlays,
            totalListenMs = res.optLong("totalListenMs", 0L),
            updatedAt = res.optLong("updatedAt", 0L)
        )
    }

    /** GET /api/v1/analytics/retention?limit=500 — fetches LFU-DA smart cache retention scores. */
    suspend fun fetchAnalyticsRetention(limit: Int = 500): Map<String, Double> = withContext(Dispatchers.IO) {
        val s = loadSession() ?: return@withContext emptyMap()
        val safeLimit = limit.coerceIn(1, 1000)
        val res = request("analytics/retention?limit=$safeLimit", null, s)
        val arr = res.optJSONArray("items") ?: return@withContext emptyMap()
        val out = HashMap<String, Double>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val tid = item.optString("trackId")
            val score = item.optDouble("score", 0.0)
            if (tid.isNotBlank()) out[tid] = score
        }
        out
    }

    private fun syncPlaylistsDoc(session: JSONObject, uid: String, localPlaylists: List<Playlist>): List<Playlist> {
        var revision = syncPrefs.getString("lists_rev_$uid", "") ?: ""
        var current = localPlaylists
        // First pull without data if revision is unknown or local is empty, so we never overwrite cloud lists
        var pullOnly = revision.isBlank() || localPlaylists.isEmpty()
        for (attempt in 0 until 3) {
            val body = JSONObject()
                .put("kind", "lists")
                .put("revision", revision)
            if (!pullOnly) {
                body.put("data", encodePlaylists(current))
            }
            val res = request("sync/library", body, session)
            val nextRev = res.optString("revision", "")
            if (nextRev.isNotBlank()) {
                revision = nextRev
                syncPrefs.edit().putString("lists_rev_$uid", revision).apply()
            }
            if (res.optBoolean("unchanged", false)) {
                if (pullOnly && localPlaylists.isNotEmpty()) {
                    pullOnly = false
                    continue
                }
                return current
            }
            if (res.optBoolean("accepted", false)) {
                return current
            }
            val remoteObj = res.optJSONObject("data")
            if (remoteObj != null) {
                val remoteLists = decodePlaylists(remoteObj)
                current = mergePlaylists(current, remoteLists)
                if (localPlaylists.isEmpty() || current == remoteLists) return current
                pullOnly = false
            } else {
                return current
            }
        }
        return current
    }

    private fun encodePlaylists(list: List<Playlist>): JSONObject {
        val arr = JSONArray()
        list.take(50).forEach { pl ->
            val tracksArr = JSONArray()
            val idsArr = JSONArray()
            pl.trackIds.forEach { tid ->
                idsArr.put(tid)
                tracksArr.put(JSONObject().put("id", tid))
            }
            arr.put(
                JSONObject()
                    .put("id", pl.id)
                    .put("name", pl.name)
                    .put("updatedAt", pl.updatedAt)
                    .put("trackIds", idsArr)
                    .put("tracks", tracksArr)
            )
        }
        return JSONObject()
            .put("updatedAt", System.currentTimeMillis())
            .put("playlists", arr)
    }

    private fun decodePlaylists(data: JSONObject): List<Playlist> {
        val arr = data.optJSONArray("playlists") ?: return emptyList()
        val out = ArrayList<Playlist>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
            val name = obj.optString("name").ifBlank { "未命名歌单" }
            val updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            val ids = LinkedHashSet<String>()
            val idsArr = obj.optJSONArray("trackIds")
            if (idsArr != null) {
                for (j in 0 until idsArr.length()) {
                    val tid = idsArr.optString(j)
                    if (tid.isNotBlank()) ids.add(tid)
                }
            }
            val tracksArr = obj.optJSONArray("tracks")
            if (tracksArr != null) {
                for (j in 0 until tracksArr.length()) {
                    val item = tracksArr.opt(j)
                    val tid = when (item) {
                        is String -> item
                        is JSONObject -> item.optString("id").ifBlank { item.optString("trackId") }
                        else -> ""
                    }
                    if (tid.isNotBlank()) ids.add(tid)
                }
            }
            out.add(Playlist(id = id, name = name, trackIds = ids.toList(), updatedAt = updatedAt))
        }
        return out
    }

    private fun mergePlaylists(local: List<Playlist>, remote: List<Playlist>): List<Playlist> {
        val merged = LinkedHashMap<String, Playlist>()
        remote.forEach { merged[it.id] = it }
        local.forEach { l ->
            val r = merged[l.id]
            merged[l.id] = if (r == null || l.updatedAt >= r.updatedAt) l else r
        }
        return merged.values.sortedByDescending { it.updatedAt }.take(50)
    }

    private fun request(path: String, body: JSONObject?, session: JSONObject?): JSONObject {
        if (BuildConfig.AUTH.isBlank()) throw IOException("not_configured")
        val base = if (BuildConfig.AUTH.endsWith("/")) BuildConfig.AUTH else "${BuildConfig.AUTH}/"
        val url = URL("$base$path")
        if (url.protocol != "https") throw IOException("invalid_url")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = false
            useCaches = false
            if (session != null) setRequestProperty("Authorization", "Bearer ${session.getString("token")}")
            if (body != null) {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                doOutput = true
                outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
        }
        try {
            val status = conn.responseCode
            if (status !in 200..299) {
                if (status == 401 && session != null) prefs.edit().clear().apply()
                val msg = when (status) {
                    429 -> "请求过于频繁，请稍后再试"
                    409 -> "该用户名已被占用"
                    400 -> "用户名格式不合法（请使用字母、数字或连字符）"
                    401 -> if (session == null) "用户名或密码错误" else "登录已过期，请重新登录"
                    else -> "账号服务暂不可用 ($status)"
                }
                throw IOException(msg)
            }
            if (status == 204) return JSONObject()
            val out = ByteArrayOutputStream()
            conn.inputStream.use { inp ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = inp.read(buf)
                    if (n == -1) break
                    if (out.size() + n > (6 shl 20)) throw IOException("too_large")
                    out.write(buf, 0, n)
                }
            }
            return JSONObject(out.toString("UTF-8"))
        } finally {
            conn.disconnect()
        }
    }
}
