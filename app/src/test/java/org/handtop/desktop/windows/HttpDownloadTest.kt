package org.handtop.desktop.windows

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest

class HttpDownloadTest {

    private val body = "0123456789".toByteArray()
    private lateinit var server: HttpServer
    private lateinit var dir: File
    private val ranges = mutableListOf<String?>()

    private val url get() = "http://127.0.0.1:${server.address.port}/file"

    @Before
    fun start() {
        dir = Files.createTempDirectory("download").toFile()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/file") { exchange ->
            val range = exchange.requestHeaders.getFirst("Range")
            ranges += range
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            val part = body.copyOfRange(from, body.size)
            if (range != null) exchange.responseHeaders.add("Content-Range", "bytes $from-${body.size - 1}/${body.size}")
            exchange.sendResponseHeaders(if (range != null) 206 else 200, part.size.toLong())
            exchange.responseBody.use { it.write(part) }
        }
        server.createContext("/moved") { exchange ->
            exchange.responseHeaders.add("Location", url)
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.start()
    }

    @After
    fun stop() {
        server.stop(0)
        dir.deleteRecursively()
    }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun resumesOnlyAValidPart() {
        assertEquals(0L, HttpDownload.resumeOffset(0, 100))
        assertEquals(40L, HttpDownload.resumeOffset(40, 100))
        assertEquals(0L, HttpDownload.resumeOffset(150, 100))
        assertEquals(0L, HttpDownload.resumeOffset(100, 100))
    }

    @Test
    fun completeDownloadMatchesTheHash() {
        val target = File(dir, "file.bin")
        HttpDownload(url, target, sha(body), body.size.toLong()).run { _, _ -> }
        assertArrayEquals(body, target.readBytes())
        assertFalse(File(dir, "file.bin.part").exists())
    }

    @Test
    fun cancelKeepsThePartForLater() {
        val target = File(dir, "file.bin")
        File(dir, "file.bin.part").writeBytes(body.copyOf(4))
        try {
            HttpDownload(url, target, sha(body), body.size.toLong(), cancelled = { true }).run { _, _ -> }
            fail("a cancelled download must stop")
        } catch (_: HttpDownload.Cancelled) {
        }
        assertFalse(target.exists())
        assertArrayEquals(body.copyOf(4), File(dir, "file.bin.part").readBytes())
    }

    @Test
    fun mismatchDeletesThePart() {
        val target = File(dir, "file.bin")
        try {
            HttpDownload(url, target, "0".repeat(64), body.size.toLong()).run { _, _ -> }
            fail("a wrong hash must fail")
        } catch (_: IOException) {
        }
        assertFalse(target.exists())
        assertFalse(File(dir, "file.bin.part").exists())
    }

    @Test
    fun continuesAPartialDownload() {
        val target = File(dir, "file.bin")
        File(dir, "file.bin.part").writeBytes(body.copyOfRange(0, 4))
        HttpDownload(url, target, sha(body), body.size.toLong()).run { _, _ -> }
        assertEquals("bytes=4-", ranges.last())
        assertArrayEquals(body, target.readBytes())
    }

    @Test
    fun followsRedirects() {
        val target = File(dir, "file.bin")
        HttpDownload("http://127.0.0.1:${server.address.port}/moved", target, sha(body), body.size.toLong()).run { _, _ -> }
        assertTrue(target.exists())
    }

    @Test
    fun hashesAFile() {
        val f = File(dir, "x")
        f.writeBytes(body)
        assertEquals(sha(body), HttpDownload.sha256(f))
    }
}
