package com.example.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Encodes an Android Binary XML (AXML) AndroidManifest.xml from scratch.
 */
object BinaryManifestEncoder {

    private const val CHUNK_AXML_FILE = 0x0003
    private const val CHUNK_STRING_POOL = 0x0001
    private const val CHUNK_RESOURCE_IDS = 0x0180
    private const val CHUNK_START_NAMESPACE = 0x0100
    private const val CHUNK_END_NAMESPACE = 0x0101
    private const val CHUNK_START_ELEMENT = 0x0102
    private const val CHUNK_END_ELEMENT = 0x0103

    private const val TYPE_REFERENCE = 0x01
    private const val TYPE_STRING = 0x03
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_BOOLEAN = 0x12

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private const val ANDROID_PREFIX = "android"

    // Exact android.R.attr resource IDs ordered ascending so attribute resolution matches AAPT2.
    private data class AttrKey(val name: String, val resId: Int)

    private val ATTR_KEYS = listOf(
        AttrKey("theme", 0x01010000),
        AttrKey("label", 0x01010001),
        AttrKey("icon", 0x01010002),
        AttrKey("name", 0x01010003),
        AttrKey("exported", 0x01010010),
        AttrKey("launchMode", 0x0101001d),
        AttrKey("screenOrientation", 0x0101001e),
        AttrKey("configChanges", 0x0101001f),
        AttrKey("minSdkVersion", 0x0101020c),
        AttrKey("versionCode", 0x0101021b),
        AttrKey("versionName", 0x0101021c),
        AttrKey("windowSoftInputMode", 0x0101022b),
        AttrKey("targetSdkVersion", 0x01010270),
        AttrKey("hardwareAccelerated", 0x010102d3),
        AttrKey("usesCleartextTraffic", 0x010104ec),
    )

    private val ATTR_RES_MAP = ATTR_KEYS.associate { it.name to it.resId }

    private data class XmlAttr(
        val namespace: String?,
        val name: String,
        val valueType: Int,
        val intData: Int = 0,
        val strValue: String? = null,
    )

    private sealed interface XmlNode {
        data class StartElement(
            val name: String,
            val attrs: List<XmlAttr>,
            val line: Int,
        ) : XmlNode

        data class EndElement(
            val name: String,
            val line: Int,
        ) : XmlNode
    }

    fun encode(config: ApkBuildConfig): ByteArray {
        val permissions = buildList {
            if (config.enableInternet) {
                add("android.permission.INTERNET")
                add("android.permission.ACCESS_NETWORK_STATE")
            }
            if (config.enableCameraPermission) {
                add("android.permission.CAMERA")
            }
            if (config.enableLocationPermission) {
                add("android.permission.ACCESS_FINE_LOCATION")
                add("android.permission.ACCESS_COARSE_LOCATION")
            }
            if (config.enableVibratePermission) {
                add("android.permission.VIBRATE")
            }
        }

        val nodes = mutableListOf<XmlNode>()
        var line = 2

        val manifestAttrs = listOf(
            XmlAttr(ANDROID_NS, "versionCode", TYPE_INT_DEC, intData = config.versionCode),
            XmlAttr(ANDROID_NS, "versionName", TYPE_STRING, strValue = config.versionName),
            XmlAttr(null, "package", TYPE_STRING, strValue = config.packageName),
        )
        nodes += XmlNode.StartElement("manifest", manifestAttrs, line++)

        nodes += XmlNode.StartElement(
            "uses-sdk",
            listOf(
                XmlAttr(ANDROID_NS, "minSdkVersion", TYPE_INT_DEC, intData = 24),
                XmlAttr(ANDROID_NS, "targetSdkVersion", TYPE_INT_DEC, intData = 35),
            ),
            line++,
        )
        nodes += XmlNode.EndElement("uses-sdk", line++)

        for (perm in permissions) {
            nodes += XmlNode.StartElement(
                "uses-permission",
                listOf(XmlAttr(ANDROID_NS, "name", TYPE_STRING, strValue = perm)),
                line++,
            )
            nodes += XmlNode.EndElement("uses-permission", line++)
        }

        val themeResId = if (config.fullscreen) 0x01030007 else 0x01030006 // Theme_NoTitleBar_Fullscreen / Theme_NoTitleBar
        val appAttrs = listOf(
            XmlAttr(ANDROID_NS, "theme", TYPE_REFERENCE, intData = themeResId),
            XmlAttr(ANDROID_NS, "label", TYPE_REFERENCE, intData = ResourcesArscEncoder.RES_ID_APP_NAME),
            XmlAttr(ANDROID_NS, "icon", TYPE_REFERENCE, intData = ResourcesArscEncoder.RES_ID_IC_LAUNCHER),
            XmlAttr(ANDROID_NS, "hardwareAccelerated", TYPE_INT_BOOLEAN, intData = -1),
            XmlAttr(ANDROID_NS, "usesCleartextTraffic", TYPE_INT_BOOLEAN, intData = -1),
        )
        nodes += XmlNode.StartElement("application", appAttrs, line++)

        // configChanges: orientation(0x80) | screenSize(0x400) | smallestScreenSize(0x800) | keyboardHidden(0x20) | screenLayout(0x100)
        val configChangesMask = 0x00000da0
        val activityAttrs = buildList {
            add(XmlAttr(ANDROID_NS, "theme", TYPE_REFERENCE, intData = themeResId))
            add(XmlAttr(ANDROID_NS, "label", TYPE_REFERENCE, intData = ResourcesArscEncoder.RES_ID_APP_NAME))
            add(XmlAttr(ANDROID_NS, "name", TYPE_STRING, strValue = "com.web2apk.runtime.WebAppActivity"))
            add(XmlAttr(ANDROID_NS, "exported", TYPE_INT_BOOLEAN, intData = -1))
            add(XmlAttr(ANDROID_NS, "launchMode", TYPE_INT_DEC, intData = 1)) // singleTop
            if (config.orientation != ScreenOrientationOption.AUTO) {
                add(XmlAttr(ANDROID_NS, "screenOrientation", TYPE_INT_DEC, intData = config.orientation.manifestValue))
            }
            add(XmlAttr(ANDROID_NS, "configChanges", TYPE_INT_DEC, intData = configChangesMask))
            add(XmlAttr(ANDROID_NS, "windowSoftInputMode", TYPE_INT_DEC, intData = 0x10)) // adjustResize
        }
        nodes += XmlNode.StartElement("activity", activityAttrs, line++)

        nodes += XmlNode.StartElement("intent-filter", emptyList(), line++)
        nodes += XmlNode.StartElement(
            "action",
            listOf(XmlAttr(ANDROID_NS, "name", TYPE_STRING, strValue = "android.intent.action.MAIN")),
            line++,
        )
        nodes += XmlNode.EndElement("action", line++)
        nodes += XmlNode.StartElement(
            "category",
            listOf(XmlAttr(ANDROID_NS, "name", TYPE_STRING, strValue = "android.intent.category.LAUNCHER")),
            line++,
        )
        nodes += XmlNode.EndElement("category", line++)
        nodes += XmlNode.EndElement("intent-filter", line++)

        nodes += XmlNode.EndElement("activity", line++)
        nodes += XmlNode.EndElement("application", line++)
        nodes += XmlNode.EndElement("manifest", line++)

        // Build string pool: first ATTR_KEYS in exact order, then all remaining strings.
        val strings = mutableListOf<String>()
        val stringIndices = mutableMapOf<String, Int>()

        fun intern(s: String): Int {
            return stringIndices.getOrPut(s) {
                val idx = strings.size
                strings.add(s)
                idx
            }
        }

        for (attr in ATTR_KEYS) {
            intern(attr.name)
        }
        intern(ANDROID_PREFIX)
        intern(ANDROID_NS)

        for (node in nodes) {
            when (node) {
                is XmlNode.StartElement -> {
                    intern(node.name)
                    for (attr in node.attrs) {
                        if (attr.namespace != null) intern(attr.namespace)
                        intern(attr.name)
                        if (attr.strValue != null) intern(attr.strValue)
                    }
                }
                is XmlNode.EndElement -> intern(node.name)
            }
        }

        val stringPoolChunk = encodeStringPoolUtf16(strings)
        val resourceIdsChunk = encodeResourceIdsChunk(ATTR_KEYS.map { it.resId })

        val treeBody = ByteArrayOutputStream()
        writeStartNamespace(treeBody, line = 2, prefixIdx = intern(ANDROID_PREFIX), uriIdx = intern(ANDROID_NS))

        for (node in nodes) {
            when (node) {
                is XmlNode.StartElement -> {
                    val sortedAttrs = node.attrs.sortedBy { attr ->
                        ATTR_RES_MAP[attr.name] ?: Int.MAX_VALUE
                    }
                    writeStartElement(treeBody, node.line, intern(node.name), sortedAttrs, ::intern)
                }
                is XmlNode.EndElement -> {
                    writeEndElement(treeBody, node.line, intern(node.name))
                }
            }
        }

        writeEndNamespace(treeBody, line = line, prefixIdx = intern(ANDROID_PREFIX), uriIdx = intern(ANDROID_NS))

        val treeBytes = treeBody.toByteArray()
        val totalSize = 8 + stringPoolChunk.size + resourceIdsChunk.size + treeBytes.size

        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(CHUNK_AXML_FILE.toShort())
        out.putShort(8.toShort())
        out.putInt(totalSize)
        out.put(stringPoolChunk)
        out.put(resourceIdsChunk)
        out.put(treeBytes)
        return out.array()
    }

    internal fun encodeStringPoolUtf16(strings: List<String>): ByteArray {
        val offsets = IntArray(strings.size)
        val strData = ByteArrayOutputStream()

        for (i in strings.indices) {
            offsets[i] = strData.size()
            val s = strings[i]
            val utf16 = s.toByteArray(StandardCharsets.UTF_16LE)
            val charCount = utf16.size / 2
            if (charCount >= 0x8000) {
                val high = ((charCount shr 16) and 0x7FFF) or 0x8000
                val low = charCount and 0xFFFF
                strData.write(high and 0xFF)
                strData.write((high ushr 8) and 0xFF)
                strData.write(low and 0xFF)
                strData.write((low ushr 8) and 0xFF)
            } else {
                strData.write(charCount and 0xFF)
                strData.write((charCount ushr 8) and 0xFF)
            }
            strData.write(utf16)
            // Null terminator (2 zero bytes)
            strData.write(0)
            strData.write(0)
        }

        while (strData.size() % 4 != 0) {
            strData.write(0)
        }

        val rawStringBytes = strData.toByteArray()
        val headerSize = 28
        val stringsStart = headerSize + strings.size * 4
        val chunkSize = stringsStart + rawStringBytes.size

        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_STRING_POOL.toShort())
        buf.putShort(headerSize.toShort())
        buf.putInt(chunkSize)
        buf.putInt(strings.size)
        buf.putInt(0) // styleCount
        buf.putInt(0) // flags: UTF-16
        buf.putInt(stringsStart)
        buf.putInt(0) // stylesStart
        for (off in offsets) {
            buf.putInt(off)
        }
        buf.put(rawStringBytes)
        return buf.array()
    }

    private fun encodeResourceIdsChunk(resIds: List<Int>): ByteArray {
        val chunkSize = 8 + resIds.size * 4
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_RESOURCE_IDS.toShort())
        buf.putShort(8.toShort())
        buf.putInt(chunkSize)
        for (id in resIds) {
            buf.putInt(id)
        }
        return buf.array()
    }

    private fun writeStartNamespace(out: ByteArrayOutputStream, line: Int, prefixIdx: Int, uriIdx: Int) {
        val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_START_NAMESPACE.toShort())
        buf.putShort(16.toShort())
        buf.putInt(24)
        buf.putInt(line)
        buf.putInt(-1)
        buf.putInt(prefixIdx)
        buf.putInt(uriIdx)
        out.write(buf.array())
    }

    private fun writeEndNamespace(out: ByteArrayOutputStream, line: Int, prefixIdx: Int, uriIdx: Int) {
        val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_END_NAMESPACE.toShort())
        buf.putShort(16.toShort())
        buf.putInt(24)
        buf.putInt(line)
        buf.putInt(-1)
        buf.putInt(prefixIdx)
        buf.putInt(uriIdx)
        out.write(buf.array())
    }

    private fun writeStartElement(
        out: ByteArrayOutputStream,
        line: Int,
        nameIdx: Int,
        attrs: List<XmlAttr>,
        intern: (String) -> Int,
    ) {
        val chunkSize = 36 + attrs.size * 20
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_START_ELEMENT.toShort())
        buf.putShort(16.toShort())
        buf.putInt(chunkSize)
        buf.putInt(line)
        buf.putInt(-1) // comment
        buf.putInt(-1) // ns
        buf.putInt(nameIdx)
        buf.putShort(20.toShort()) // attributeStart
        buf.putShort(20.toShort()) // attributeSize
        buf.putShort(attrs.size.toShort())
        buf.putShort(0.toShort()) // idIndex
        buf.putShort(0.toShort()) // classIndex
        buf.putShort(0.toShort()) // styleIndex

        for (attr in attrs) {
            val nsIdx = if (attr.namespace != null) intern(attr.namespace) else -1
            val attrNameIdx = intern(attr.name)
            val strIdx = if (attr.valueType == TYPE_STRING && attr.strValue != null) {
                intern(attr.strValue)
            } else {
                -1
            }
            val data = if (attr.valueType == TYPE_STRING) strIdx else attr.intData

            buf.putInt(nsIdx)
            buf.putInt(attrNameIdx)
            buf.putInt(strIdx) // rawValue
            buf.putShort(8.toShort()) // Res_value.size
            buf.put(0.toByte()) // Res_value.res0
            buf.put(attr.valueType.toByte()) // Res_value.dataType
            buf.putInt(data) // Res_value.data
        }
        out.write(buf.array())
    }

    private fun writeEndElement(out: ByteArrayOutputStream, line: Int, nameIdx: Int) {
        val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_END_ELEMENT.toShort())
        buf.putShort(16.toShort())
        buf.putInt(24)
        buf.putInt(line)
        buf.putInt(-1)
        buf.putInt(-1)
        buf.putInt(nameIdx)
        out.write(buf.array())
    }
}
