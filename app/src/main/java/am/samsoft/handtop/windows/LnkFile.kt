package am.samsoft.handtop.windows

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Reads what HandTop needs from a Windows shortcut (`.lnk`, MS-SHLLINK): the program it starts,
 * its arguments and its icon. Installers put these into the Windows Start menu; HandTop turns
 * them into its own Start menu entries.
 */
object LnkFile {

    data class Link(val target: String?, val arguments: String?, val iconLocation: String?)

    private const val HEADER_SIZE = 0x4C
    private const val HAS_ID_LIST = 0x1
    private const val HAS_LINK_INFO = 0x2
    private const val HAS_NAME = 0x4
    private const val HAS_RELATIVE_PATH = 0x8
    private const val HAS_WORKING_DIR = 0x10
    private const val HAS_ARGUMENTS = 0x20
    private const val HAS_ICON_LOCATION = 0x40
    private const val IS_UNICODE = 0x80
    private const val LOCAL_BASE_PATH = 0x1

    /** The shortcut's fields, or null when [bytes] is not a shortcut (or a broken one). */
    fun parse(bytes: ByteArray): Link? = try {
        read(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN))
    } catch (_: RuntimeException) {
        null // IndexOutOfBounds, BufferUnderflow…: cut short or garbage
    }

    private fun read(b: ByteBuffer): Link? {
        if (b.limit() < HEADER_SIZE || b.getInt(0) != HEADER_SIZE) return null
        // The link CLSID 00021401-0000-0000-C000-000000000046.
        if (b.getInt(4) != 0x00021401 || b.getLong(12) != 0x46000000000000C0L) return null
        val flags = b.getInt(0x14)
        var pos = HEADER_SIZE
        if (flags and HAS_ID_LIST != 0) pos += 2 + (b.getShort(pos).toInt() and 0xFFFF)

        var target: String? = null
        if (flags and HAS_LINK_INFO != 0) {
            val info = pos
            val size = b.getInt(info)
            val headerSize = b.getInt(info + 4)
            val infoFlags = b.getInt(info + 8)
            if (infoFlags and LOCAL_BASE_PATH != 0) {
                target = if (headerSize >= 0x24) {
                    unicodeZ(b, info + b.getInt(info + 0x1C)) + unicodeZ(b, info + b.getInt(info + 0x20))
                } else {
                    ansiZ(b, info + b.getInt(info + 0x10)) + ansiZ(b, info + b.getInt(info + 0x18))
                }
            }
            pos += size
        }

        val unicode = flags and IS_UNICODE != 0
        fun string(): String {
            val count = b.getShort(pos).toInt() and 0xFFFF
            pos += 2
            val length = if (unicode) count * 2 else count
            val bytes = ByteArray(length)
            b.position(pos)
            b.get(bytes)
            pos += length
            // Some writers (NSIS under Wine) count the closing NUL too.
            return (if (unicode) String(bytes, Charsets.UTF_16LE) else ansi(bytes)).trimEnd('\u0000')
        }
        if (flags and HAS_NAME != 0) string()
        if (flags and HAS_RELATIVE_PATH != 0) string()
        if (flags and HAS_WORKING_DIR != 0) string()
        val arguments = if (flags and HAS_ARGUMENTS != 0) string() else null
        val icon = if (flags and HAS_ICON_LOCATION != 0) string() else null
        return Link(target?.takeIf { it.isNotEmpty() }, arguments?.takeIf { it.isNotEmpty() }, icon?.takeIf { it.isNotEmpty() })
    }

    private fun ansiZ(b: ByteBuffer, start: Int): String {
        var end = start
        while (b.get(end) != 0.toByte()) end++
        val bytes = ByteArray(end - start)
        b.position(start)
        b.get(bytes)
        return ansi(bytes)
    }

    private fun unicodeZ(b: ByteBuffer, start: Int): String {
        var end = start
        while (b.getShort(end) != 0.toShort()) end += 2
        val bytes = ByteArray(end - start)
        b.position(start)
        b.get(bytes)
        return String(bytes, Charsets.UTF_16LE)
    }

    /** Wine writes the "ANSI" fields in the Unix code page (UTF-8 here); Windows in its own. */
    private fun ansi(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        String(bytes, Charset.forName("windows-1252"))
    }
}
