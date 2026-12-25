package icu.xinbio.xipo.music

import icu.xinbio.xipo.music.data.AudioCacheManager
import icu.xinbio.xipo.music.data.CatalogRepository
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class AudioCacheResumeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * Minimal zero-dependency HTTP/1.1 test server backed by standard `java.net.ServerSocket`,
     * allowing deterministic mid-stream disconnects and exact Range header verification.
     */
    private class MiniHttpServer(
        private val handler: (headers: Map<String, String>, out: OutputStream) -> Unit
    ) : AutoCloseable {
        private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = server.localPort
        @Volatile private var running = true
        private val worker = Thread {
            while (running) {
                val sock = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                sock.use { s ->
                    s.soTimeout = 5000
                    val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.ISO_8859_1))
                    val reqLine = reader.readLine() ?: return@use
                    if (reqLine.isBlank()) return@use
                    val headers = LinkedHashMap<String, String>()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        val idx = line.indexOf(':')
                        if (idx > 0) {
                            headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                        }
                    }
                    runCatching {
                        handler(headers, s.getOutputStream())
                        s.getOutputStream().flush()
                    }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }

        override fun close() {
            running = false
            runCatching { server.close() }
            runCatching { worker.join(1000) }
        }
    }

    @Test
    fun resumesInterruptedDownloadViaHttp206RangeWithoutReDownloading() {
        val payload = ByteArray(128 * 1024) { ((it * 31 + 7) and 0xFF).toByte() }
        val expectedHash = sha256(payload)
        val splitPoint = 48 * 1024
        val seenRange = AtomicReference<String?>(null)
        val reqCount = AtomicInteger(0)

        MiniHttpServer { headers, out ->
            val n = reqCount.incrementAndGet()
            val range = headers["range"]
            seenRange.set(range)
            if (n == 1) {
                // First attempt: advertise full Content-Length then close socket mid-transfer
                val head = "HTTP/1.1 200 OK\r\n" +
                    "Accept-Ranges: bytes\r\n" +
                    "Content-Length: ${payload.size}\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.ISO_8859_1))
                out.write(payload, 0, splitPoint)
                out.flush()
            } else {
                val start = Regex("""bytes=(\d+)-""").find(range ?: "")!!.groupValues[1].toInt()
                val restLen = payload.size - start
                val head = "HTTP/1.1 206 Partial Content\r\n" +
                    "Content-Range: bytes $start-${payload.size - 1}/${payload.size}\r\n" +
                    "Content-Length: $restLen\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.ISO_8859_1))
                out.write(payload, start, restLen)
                out.flush()
            }
        }.use { srv ->
            val dir = tmp.newFolder("resume-206")
            val url = "http://127.0.0.1:${srv.port}/track.flac"

            val firstOk = AudioCacheManager.downloadWithResume(
                urlStr = url,
                targetDir = dir,
                cacheKey = expectedHash,
                expectedSize = payload.size.toLong(),
                verifyContentHash = true
            )
            assertFalse(firstOk)
            val part = File(dir, "$expectedHash.part")
            assertTrue("Expected partial .part file to be preserved", part.isFile)
            assertEquals(splitPoint.toLong(), part.length())

            val secondOk = AudioCacheManager.downloadWithResume(
                urlStr = url,
                targetDir = dir,
                cacheKey = expectedHash,
                expectedSize = payload.size.toLong(),
                verifyContentHash = true
            )
            assertTrue(secondOk)
            assertEquals("bytes=$splitPoint-", seenRange.get())
            assertFalse(part.exists())
            val finalFile = File(dir, expectedHash)
            assertTrue(finalFile.isFile)
            assertArrayEquals(payload, finalFile.readBytes())
        }
    }

    @Test
    fun restartsCleanlyWhenServerIgnoresRangeAndReturns200() {
        val payload = ByteArray(32 * 1024) { ((it * 13 + 3) and 0xFF).toByte() }
        val expectedHash = sha256(payload)

        MiniHttpServer { _, out ->
            val head = "HTTP/1.1 200 OK\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.write(payload)
        }.use { srv ->
            val dir = tmp.newFolder("resume-200")
            File(dir, "$expectedHash.part").writeBytes(ByteArray(4096) { 0x55 })
            val url = "http://127.0.0.1:${srv.port}/no-range.flac"

            val ok = AudioCacheManager.downloadWithResume(
                urlStr = url,
                targetDir = dir,
                cacheKey = expectedHash,
                expectedSize = payload.size.toLong(),
                verifyContentHash = true
            )
            assertTrue(ok)
            assertArrayEquals(payload, File(dir, expectedHash).readBytes())
        }
    }

    @Test
    fun downloadsWithoutContentHashWhenSkipHashModeEnabled() {
        val payload = ByteArray(16 * 1024) { (it and 0x7F).toByte() }
        MiniHttpServer { _, out ->
            val head = "HTTP/1.1 200 OK\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.write(payload)
        }.use { srv ->
            val dir = tmp.newFolder("skip-hash")
            val url = "http://127.0.0.1:${srv.port}/sample.wav"
            val urlKey = CatalogRepository.sha256Hex("xipo-url:$url")

            val ok = AudioCacheManager.downloadWithResume(
                urlStr = url,
                targetDir = dir,
                cacheKey = urlKey,
                expectedSize = payload.size.toLong(),
                verifyContentHash = false
            )
            assertTrue(ok)
            assertArrayEquals(payload, File(dir, urlKey).readBytes())
        }
    }

    @Test
    fun rejectsAndDeletesCorruptPartOnSha256Mismatch() {
        val payload = ByteArray(8192) { 0x11 }
        val wrongHash = "f".repeat(64)
        MiniHttpServer { _, out ->
            val head = "HTTP/1.1 200 OK\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.write(payload)
        }.use { srv ->
            val dir = tmp.newFolder("corrupt-hash")
            val url = "http://127.0.0.1:${srv.port}/corrupt.flac"

            val ok = AudioCacheManager.downloadWithResume(
                urlStr = url,
                targetDir = dir,
                cacheKey = wrongHash,
                expectedSize = payload.size.toLong(),
                verifyContentHash = true
            )
            assertFalse(ok)
            assertFalse(File(dir, "$wrongHash.part").exists())
            assertFalse(File(dir, wrongHash).exists())
        }
    }

    @Test
    fun promoteCachedToOfflineFailsHonestWhenSourceMissing() {
        val store = Store(tmp.newFolder("auto-fail"), tmp.newFolder("offline-fail"))
        val hash = "a".repeat(64)
        val missing = File(store.cache, hash)

        val ok = AudioCacheManager.promoteCachedToOffline(store, missing, hash)
        assertFalse(ok)
        assertNull(store.find(hash, true))
    }

    @Test
    fun promoteCachedToOfflineMovesAndVerifiesOfflinePresence() {
        val store = Store(tmp.newFolder("auto-ok"), tmp.newFolder("offline-ok"))
        val hash = "c".repeat(64)
        val cached = File(store.cache, hash)
        cached.writeBytes(ByteArray(2048) { 0x2A })

        val ok = AudioCacheManager.promoteCachedToOffline(store, cached, hash)
        assertTrue(ok)
        assertFalse(cached.exists())
        val offline = store.find(hash, true)
        assertNotNull(offline)
        assertEquals(2048L, offline!!.length())
    }

    @Test
    fun rejectsMisalignedHttp206ContentRangeAndRetriesCleanFullDownload() {
        // Reproduces the exact review case: full="abcdefghij", local .part="abc",
        // buggy server returns 206 Content-Range bytes 5-9/10 ("fghij") on Range request,
        // then returns clean 200 full body when client drops Range and retries.
        val full = "abcdefghij".toByteArray(Charsets.US_ASCII)
        val badSlice = "fghij".toByteArray(Charsets.US_ASCII)
        val reqCount = AtomicInteger(0)

        MiniHttpServer { headers, out ->
            reqCount.incrementAndGet()
            if (headers["range"] != null) {
                val head = "HTTP/1.1 206 Partial Content\r\n" +
                    "Content-Range: bytes 5-9/10\r\n" +
                    "Content-Length: ${badSlice.size}\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.ISO_8859_1))
                out.write(badSlice)
            } else {
                val head = "HTTP/1.1 200 OK\r\n" +
                    "Content-Length: ${full.size}\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.ISO_8859_1))
                out.write(full)
            }
        }.use { srv ->
            val dir = tmp.newFolder("misaligned-206")
            val url = "http://127.0.0.1:${srv.port}/nohash.wav"
            val key = CatalogRepository.sha256Hex("xipo-url:$url")
            File(dir, "$key.part").writeBytes("abc".toByteArray(Charsets.US_ASCII))

            val ok = AudioCacheManager.downloadWithResume(
                urlStr = url,
                targetDir = dir,
                cacheKey = key,
                expectedSize = full.size.toLong(),
                verifyContentHash = false
            )
            assertTrue(ok)
            assertEquals(2, reqCount.get())
            assertArrayEquals(full, File(dir, key).readBytes())
        }
    }

    @Test
    fun failsCleanlyWithoutSavingCorruptFileWhenServerAlwaysReturnsMisaligned206() {
        val badSlice = "fghij".toByteArray(Charsets.US_ASCII)
        MiniHttpServer { _, out ->
            val head = "HTTP/1.1 206 Partial Content\r\n" +
                "Content-Range: bytes 5-9/10\r\n" +
                "Content-Length: ${badSlice.size}\r\n" +
                "Connection: close\r\n\r\n"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.write(badSlice)
        }.use { srv ->
            val dir = tmp.newFolder("always-bad-206")
            val url = "http://127.0.0.1:${srv.port}/broken.wav"
            val key = CatalogRepository.sha256Hex("xipo-url:$url")
            File(dir, "$key.part").writeBytes("abc".toByteArray(Charsets.US_ASCII))

            val ok = AudioCacheManager.downloadWithResume(
                urlStr = url,
                targetDir = dir,
                cacheKey = key,
                expectedSize = 10L,
                verifyContentHash = false
            )
            assertFalse(ok)
            assertFalse(File(dir, key).exists())
            assertFalse(File(dir, "$key.part").exists())
        }
    }

    @Test
    fun restartsFullDownloadWhenRemoteEtagChangesOnResume() {
        val oldData = "OLD_PREFIX_DATA_0000".toByteArray(Charsets.US_ASCII)
        val newData = "NEW_VERSION_FILE_999".toByteArray(Charsets.US_ASCII)
        val seenIfRange = AtomicReference<String?>(null)
        val attempt = AtomicInteger(0)

        MiniHttpServer { headers, out ->
            val n = attempt.incrementAndGet()
            if (n == 1) {
                // Cut off after 6 bytes with ETag "v1"
                val head = "HTTP/1.1 200 OK\r\n" +
                    "ETag: \"v1\"\r\n" +
                    "Content-Length: ${oldData.size}\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.ISO_8859_1))
                out.write(oldData, 0, 6)
            } else if (headers["range"] != null) {
                seenIfRange.set(headers["if-range"])
                // Simulate a server that returns 200 with new ETag "v2" when If-Range mismatches
                val head = "HTTP/1.1 200 OK\r\n" +
                    "ETag: \"v2\"\r\n" +
                    "Content-Length: ${newData.size}\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.ISO_8859_1))
                out.write(newData)
            }
        }.use { srv ->
            val dir = tmp.newFolder("etag-ifrange")
            val url = "http://127.0.0.1:${srv.port}/evolving.wav"
            val key = CatalogRepository.sha256Hex("xipo-url:$url")

            val first = AudioCacheManager.downloadWithResume(url, dir, key, oldData.size.toLong(), verifyContentHash = false)
            assertFalse(first)
            assertTrue(File(dir, "$key.part.meta").isFile)

            val second = AudioCacheManager.downloadWithResume(url, dir, key, newData.size.toLong(), verifyContentHash = false)
            assertTrue(second)
            assertEquals("\"v1\"", seenIfRange.get())
            assertArrayEquals(newData, File(dir, key).readBytes())
            assertFalse(File(dir, "$key.part.meta").exists())
        }
    }

    @Test
    fun pruneStalePartsDeletesExpiredPartsButPreservesActiveAndFreshOnes() {
        val dir = tmp.newFolder("stale-parts")
        val now = 1_000_000_000L
        val maxAge = 72L * 60 * 60 * 1000

        val expiredKey = "1".repeat(64)
        val activeKey = "2".repeat(64)
        val freshKey = "3".repeat(64)
        val orphanMetaKey = "4".repeat(64)

        val expiredPart = File(dir, "$expiredKey.part").apply { writeBytes(ByteArray(1000)); setLastModified(now - maxAge - 5000) }
        val expiredMeta = File(dir, "$expiredKey.part.meta").apply { writeText("etag=\"x\""); setLastModified(now - maxAge - 5000) }
        val activePart = File(dir, "$activeKey.part").apply { writeBytes(ByteArray(2000)); setLastModified(now - maxAge - 5000) }
        val freshPart = File(dir, "$freshKey.part").apply { writeBytes(ByteArray(3000)); setLastModified(now - 1000) }
        val orphanMeta = File(dir, "$orphanMetaKey.part.meta").apply { writeText("etag=\"y\""); setLastModified(now - 1000) }

        val beforeBytes = AudioCacheManager.partFilesBytes(dir)
        assertTrue(beforeBytes >= 6000L)

        val reclaimed = AudioCacheManager.pruneStaleParts(dir, activeKeys = setOf(activeKey), maxAgeMs = maxAge, nowMs = now)
        assertTrue(reclaimed >= 1000L)
        assertFalse(expiredPart.exists())
        assertFalse(expiredMeta.exists())
        assertFalse(orphanMeta.exists())
        assertTrue(activePart.exists())
        assertTrue(freshPart.exists())
        assertEquals(5000L, AudioCacheManager.partFilesBytes(dir))
    }
}
