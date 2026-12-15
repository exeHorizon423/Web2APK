package com.example.engine

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.charset.StandardCharsets

/**
 * Minimal ASN.1 DER encoder used to build self-signed X.509 v3 certificates
 * and PKCS#7 SignedData blocks for APK v1 (JAR) signing without sun.security.* APIs.
 */
internal object DerEncoder {

    fun tlv(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        writeLength(out, content.size)
        out.write(content)
        return out.toByteArray()
    }

    fun sequence(vararg items: ByteArray): ByteArray = tlv(0x30, concat(*items))

    fun set(vararg items: ByteArray): ByteArray = tlv(0x31, concat(*items))

    fun explicitTag(tagIndex: Int, content: ByteArray): ByteArray =
        tlv(0xA0 or tagIndex, content)

    fun integer(value: BigInteger): ByteArray = tlv(0x02, value.toByteArray())

    fun integer(value: Long): ByteArray = integer(BigInteger.valueOf(value))

    fun octetString(bytes: ByteArray): ByteArray = tlv(0x04, bytes)

    fun bitString(bytes: ByteArray, unusedBits: Int = 0): ByteArray {
        val out = ByteArrayOutputStream(bytes.size + 1)
        out.write(unusedBits)
        out.write(bytes)
        return tlv(0x03, out.toByteArray())
    }

    fun nullValue(): ByteArray = byteArrayOf(0x05, 0x00)

    fun utf8String(value: String): ByteArray =
        tlv(0x0C, value.toByteArray(StandardCharsets.UTF_8))

    fun printableString(value: String): ByteArray =
        tlv(0x13, value.toByteArray(StandardCharsets.US_ASCII))

    fun generalizedTime(utcTimestampFormatted: String): ByteArray =
        tlv(0x18, utcTimestampFormatted.toByteArray(StandardCharsets.US_ASCII))

    fun utcTime(yymmddhhmmssZ: String): ByteArray =
        tlv(0x17, yymmddhhmmssZ.toByteArray(StandardCharsets.US_ASCII))

    fun oid(dotSeparated: String): ByteArray {
        val parts = dotSeparated.split(".").map { it.toInt() }
        require(parts.size >= 2)
        val out = ByteArrayOutputStream()
        out.write(parts[0] * 40 + parts[1])
        for (i in 2 until parts.size) {
            var v = parts[i]
            val stack = ArrayDeque<Int>()
            stack.addFirst(v and 0x7F)
            v = v ushr 7
            while (v > 0) {
                stack.addFirst((v and 0x7F) or 0x80)
                v = v ushr 7
            }
            for (b in stack) out.write(b)
        }
        return tlv(0x06, out.toByteArray())
    }

    fun concat(vararg arrays: ByteArray): ByteArray {
        val total = arrays.sumOf { it.size }
        val out = ByteArray(total)
        var pos = 0
        for (a in arrays) {
            System.arraycopy(a, 0, out, pos, a.size)
            pos += a.size
        }
        return out
    }

    private fun writeLength(out: ByteArrayOutputStream, len: Int) {
        if (len < 128) {
            out.write(len)
        } else {
            val bytes = mutableListOf<Int>()
            var n = len
            while (n > 0) {
                bytes.add(0, n and 0xFF)
                n = n ushr 8
            }
            out.write(0x80 or bytes.size)
            for (b in bytes) out.write(b)
        }
    }
}
