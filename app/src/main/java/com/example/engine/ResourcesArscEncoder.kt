package com.example.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Generates a minimal, spec-compliant resources.arsc binary table containing:
 *  - @drawable/ic_launcher (0x7f010000) -> "res/drawable/ic_launcher.png"
 *  - @string/app_name      (0x7f020000) -> appName
 */
object ResourcesArscEncoder {

    const val RES_ID_IC_LAUNCHER = 0x7f010000
    const val RES_ID_APP_NAME = 0x7f020000
    const val ICON_ENTRY_PATH = "res/drawable/ic_launcher.png"

    private const val RES_TABLE_TYPE = 0x0002
    private const val RES_TABLE_PACKAGE_TYPE = 0x0200
    private const val RES_TABLE_TYPE_TYPE = 0x0201
    private const val RES_TABLE_TYPE_SPEC_TYPE = 0x0202

    private const val TYPE_STRING = 0x03

    fun encode(packageName: String, appName: String): ByteArray {
        val globalStrings = BinaryManifestEncoder.encodeStringPoolUtf16(
            listOf(ICON_ENTRY_PATH, appName)
        )
        val typeStrings = BinaryManifestEncoder.encodeStringPoolUtf16(
            listOf("drawable", "string")
        )
        val keyStrings = BinaryManifestEncoder.encodeStringPoolUtf16(
            listOf("ic_launcher", "app_name")
        )

        val drawableSpec = encodeTypeSpec(typeId = 1, entryCount = 1)
        val drawableType = encodeSingleStringType(typeId = 1, keyIdx = 0, globalStringIdx = 0)

        val stringSpec = encodeTypeSpec(typeId = 2, entryCount = 1)
        val stringType = encodeSingleStringType(typeId = 2, keyIdx = 1, globalStringIdx = 1)

        val packageHeaderSize = 288
        val typeStringsOffset = packageHeaderSize
        val keyStringsOffset = packageHeaderSize + typeStrings.size
        val packageTotalSize = packageHeaderSize +
            typeStrings.size +
            keyStrings.size +
            drawableSpec.size +
            drawableType.size +
            stringSpec.size +
            stringType.size

        val pkgBuf = ByteBuffer.allocate(packageTotalSize).order(ByteOrder.LITTLE_ENDIAN)
        pkgBuf.putShort(RES_TABLE_PACKAGE_TYPE.toShort())
        pkgBuf.putShort(packageHeaderSize.toShort())
        pkgBuf.putInt(packageTotalSize)
        pkgBuf.putInt(0x7f) // package id

        // Package name: 128 UTF-16 code units = 256 bytes
        val nameBytes = packageName.take(127).toByteArray(StandardCharsets.UTF_16LE)
        val nameField = ByteArray(256)
        System.arraycopy(nameBytes, 0, nameField, 0, minOf(nameBytes.size, 254))
        pkgBuf.put(nameField)

        pkgBuf.putInt(typeStringsOffset)
        pkgBuf.putInt(2) // lastPublicType
        pkgBuf.putInt(keyStringsOffset)
        pkgBuf.putInt(2) // lastPublicKey
        pkgBuf.putInt(0) // typeIdOffset

        pkgBuf.put(typeStrings)
        pkgBuf.put(keyStrings)
        pkgBuf.put(drawableSpec)
        pkgBuf.put(drawableType)
        pkgBuf.put(stringSpec)
        pkgBuf.put(stringType)

        val pkgBytes = pkgBuf.array()
        val tableHeaderSize = 12
        val totalTableSize = tableHeaderSize + globalStrings.size + pkgBytes.size

        val tableBuf = ByteBuffer.allocate(totalTableSize).order(ByteOrder.LITTLE_ENDIAN)
        tableBuf.putShort(RES_TABLE_TYPE.toShort())
        tableBuf.putShort(tableHeaderSize.toShort())
        tableBuf.putInt(totalTableSize)
        tableBuf.putInt(1) // packageCount
        tableBuf.put(globalStrings)
        tableBuf.put(pkgBytes)
        return tableBuf.array()
    }

    private fun encodeTypeSpec(typeId: Int, entryCount: Int): ByteArray {
        val headerSize = 16
        val totalSize = headerSize + entryCount * 4
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(RES_TABLE_TYPE_SPEC_TYPE.toShort())
        buf.putShort(headerSize.toShort())
        buf.putInt(totalSize)
        buf.put(typeId.toByte())
        buf.put(0.toByte()) // res0
        buf.putShort(0.toShort()) // res1
        buf.putInt(entryCount)
        for (i in 0 until entryCount) {
            buf.putInt(0) // config flags
        }
        return buf.array()
    }

    private fun encodeSingleStringType(typeId: Int, keyIdx: Int, globalStringIdx: Int): ByteArray {
        val configSize = 64
        val headerSize = 20 + configSize // 84 bytes
        val entriesStart = headerSize + 4 // 1 entry offset (uint32)
        val entryDataSize = 16 // ResTable_entry (8) + Res_value (8)
        val totalSize = entriesStart + entryDataSize

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(RES_TABLE_TYPE_TYPE.toShort())
        buf.putShort(headerSize.toShort())
        buf.putInt(totalSize)
        buf.put(typeId.toByte())
        buf.put(0.toByte()) // flags
        buf.putShort(0.toShort()) // reserved
        buf.putInt(1) // entryCount
        buf.putInt(entriesStart)

        // ResTable_config (64 bytes, starting with size = 64)
        buf.putInt(configSize)
        buf.put(ByteArray(configSize - 4))

        // Entry offset array: entry 0 at offset 0
        buf.putInt(0)

        // ResTable_entry
        buf.putShort(8.toShort()) // size
        buf.putShort(0.toShort()) // flags
        buf.putInt(keyIdx) // key string index

        // Res_value
        buf.putShort(8.toShort()) // size
        buf.put(0.toByte()) // res0
        buf.put(TYPE_STRING.toByte()) // dataType
        buf.putInt(globalStringIdx)

        return buf.array()
    }
}
