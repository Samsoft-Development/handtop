package org.handtop.desktop.windows

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads [url] into [target], checking its SHA-256. It writes to `<target>.part` first and
 * continues that part on the next try (HTTP Range) when the server allows it, so a dropped
 * connection does not start a 75 MB download over. A file that does not match [sha256] is
 * deleted, never kept.
 */
class HttpDownload(
    private val url: String,
    private val target: File,
    private val sha256: String,
    private val size: Long,
    /** Asked before each piece: true stops the download, keeping the part for a later try. */
    private val cancelled: () -> Boolean = { false },
) {

    /** The download was cancelled; its part stays for the next try. */
    class Cancelled : IOException("Cancelled")

    /** Blocks until done; [onProgress] gets bytes so far and the total. */
    fun run(onProgress: (done: Long, total: Long) -> Unit) {
        val part = File(target.path + ".part")
        target.parentFile?.mkdirs()
        var offset = resumeOffset(if (part.exists()) part.length() else 0L, size)
        if (offset == 0L) part.delete()

        val connection = open(url, offset)
        try {
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_OK && offset > 0) {
                // The server sends the whole file again: start over.
                offset = 0
                part.delete()
            } else if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                throw IOException("HTTP $code: $url")
            }
            var done = offset
            onProgress(done, size)
            connection.inputStream.use { input ->
                FileOutputStream(part, offset > 0).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelled()) throw Cancelled()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        onProgress(done, size)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }

        val actual = sha256(part)
        if (!actual.equals(sha256, ignoreCase = true)) {
            part.delete()
            throw IOException("Downloaded file does not match (SHA-256 $actual): $url")
        }
        target.delete()
        if (!part.renameTo(target)) throw IOException("Cannot move ${part.name} to ${target.name}")
    }

    /** A connection to [address] after following redirects, also from http to https. */
    private fun open(address: String, offset: Long): HttpURLConnection {
        var current = address
        repeat(MAX_REDIRECTS + 1) {
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 30_000
            connection.readTimeout = 60_000
            connection.setRequestProperty("User-Agent", "HandTop")
            if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location") ?: throw IOException("HTTP $code without a location: $current")
                connection.disconnect()
                current = URL(URL(current), location).toString()
            } else {
                return connection
            }
        }
        throw IOException("Too many redirects: $address")
    }

    companion object {
        private const val MAX_REDIRECTS = 5

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        /** Where to continue: an earlier part, unless it is already as long as the file (or longer). */
        fun resumeOffset(partBytes: Long, size: Long): Long = if (partBytes in 1 until size) partBytes else 0L
    }
}
