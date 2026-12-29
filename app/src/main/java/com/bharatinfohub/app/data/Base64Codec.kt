package com.bharatinfohub.app.data

/**
 * Pure-Kotlin Base64 encoder/decoder supporting both standard and URL-safe (no-pad) formats.
 * Works identically on Android API 24+ and JVM 17 unit tests without android.util.Base64 stubs.
 */
internal object Base64Codec {
    private const val STD = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val URL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private val DEC = IntArray(128) { -1 }.apply {
        for (i in STD.indices) {
            this[STD[i].code] = i
        }
        this['-'.code] = 62
        this['_'.code] = 63
    }

    fun encode(data: ByteArray, urlSafe: Boolean = false, pad: Boolean = true): String {
        if (data.isEmpty()) return ""
        val alpha = if (urlSafe) URL else STD
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val has1 = i + 1 < data.size
            val has2 = i + 2 < data.size
            val b1 = if (has1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (has2) data[i + 2].toInt() and 0xFF else 0
            val n = (b0 shl 16) or (b1 shl 8) or b2
            out.append(alpha[(n ushr 18) and 0x3F])
            out.append(alpha[(n ushr 12) and 0x3F])
            if (has1) out.append(alpha[(n ushr 6) and 0x3F]) else if (pad) out.append('=')
            if (has2) out.append(alpha[n and 0x3F]) else if (pad) out.append('=')
            i += 3
        }
        return out.toString()
    }

    fun decode(input: String): ByteArray {
        val clean = input.filter { !it.isWhitespace() && it != '=' }
        if (clean.isEmpty()) return ByteArray(0)
        val out = ByteArray((clean.length * 3) / 4)
        var outLen = 0
        var buf = 0
        var bits = 0
        for (ch in clean) {
            val code = ch.code
            val val6 = if (code in 0..127) DEC[code] else -1
            if (val6 < 0) throw IllegalArgumentException("Invalid Base64 character: $ch")
            buf = (buf shl 6) or val6
            bits += 6
            if (bits >= 8) {
                bits -= 8
                if (outLen < out.size) {
                    out[outLen++] = ((buf ushr bits) and 0xFF).toByte()
                }
            }
        }
        return if (outLen == out.size) out else out.copyOf(outLen)
    }
}
