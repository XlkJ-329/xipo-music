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
}
