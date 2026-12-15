package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Pure on-device HTML-to-APK compiler and signer (ZIP + 4-byte alignment + JAR v1 + APK Signature Scheme v2).
 */
object ApkBuilderEngine {

    private const val TEMPLATE_DEX_ASSET = "apk_template/classes.dex"
    private const val APK_SIG_BLOCK_V2_ID = 0x7109871a
    private const val SIG_ALG_RSA_PKCS1_V1_5_SHA256 = 0x0103
    private const val CHUNK_SIZE_BYTES = 1024 * 1024 // 1 MiB

    private data class ZipInputEntry(
        val name: String,
        val data: ByteArray,
        val storeUncompressed: Boolean,
        val alignBytes: Int = 0,
    )

    private data class CentralDirEntry(
        val nameBytes: ByteArray,
        val compressionMethod: Int,
        val crc32: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long,
    )

    suspend fun buildSignedApk(
        context: Context,
        config: ApkBuildConfig,
        outputApkFile: File,
        credentials: SigningCredentials,
        onProgress: (BuildLogEntry) -> Unit = {},
    ): BuiltApkRecord = withContext(Dispatchers.IO) {
        val classesDexBytes = context.assets.open(TEMPLATE_DEX_ASSET).use { it.readBytes() }
        val iconPngBytes = normalizeIconToPng(config.iconPngBytes, config.appName)
        buildSignedApkFromDex(
            classesDexBytes = classesDexBytes,
            normalizedIconPngBytes = iconPngBytes,
            config = config,
            outputApkFile = outputApkFile,
            credentials = credentials,
            onProgress = onProgress,
        )
    }

    suspend fun buildSignedApkFromDex(
        classesDexBytes: ByteArray,
        normalizedIconPngBytes: ByteArray,
        config: ApkBuildConfig,
        outputApkFile: File,
        credentials: SigningCredentials,
        onProgress: (BuildLogEntry) -> Unit = {},
    ): BuiltApkRecord = withContext(Dispatchers.IO) {
        val totalSteps = 6

        onProgress(BuildLogEntry(1, totalSteps, "Validating ${config.entryFile} & ${config.webAssets.size} web asset(s)..."))
        require(config.appName.isNotBlank()) { "App name cannot be blank" }
        require(isValidPackageName(config.packageName)) { "Invalid Android package name: ${config.packageName}" }
        require(config.webAssets.isNotEmpty()) { "At least one web file (index.html) is required" }

        onProgress(BuildLogEntry(2, totalSteps, "Compiling binary AndroidManifest.xml (${config.packageName})..."))
        val manifestBytes = BinaryManifestEncoder.encode(config)

        onProgress(BuildLogEntry(3, totalSteps, "Compiling resources.arsc & launcher icon..."))
        val resourcesBytes = ResourcesArscEncoder.encode(config.packageName, config.appName)
        val iconPngBytes = normalizedIconPngBytes

        onProgress(BuildLogEntry(4, totalSteps, "Packaging WebView runtime classes.dex (${formatBytes(classesDexBytes.size.toLong())})..."))

        val runtimeConfigJson = buildRuntimeConfigJson(config).toByteArray(StandardCharsets.UTF_8)

        val entries = mutableListOf<ZipInputEntry>()
        entries += ZipInputEntry("AndroidManifest.xml", manifestBytes, storeUncompressed = false)
        // Android 11+ requires resources.arsc to be stored uncompressed and 4-byte aligned.
        entries += ZipInputEntry("resources.arsc", resourcesBytes, storeUncompressed = true, alignBytes = 4)
        entries += ZipInputEntry("classes.dex", classesDexBytes, storeUncompressed = false)
        entries += ZipInputEntry(ResourcesArscEncoder.ICON_ENTRY_PATH, iconPngBytes, storeUncompressed = true, alignBytes = 4)
        entries += ZipInputEntry("assets/webapp_config.json", runtimeConfigJson, storeUncompressed = false)

        val seenPaths = mutableSetOf("assets/webapp_config.json")
        for (asset in config.webAssets) {
            val cleanRel = asset.relativePath.trimStart('/')
            if (cleanRel.isBlank() || cleanRel.contains("..")) continue
            val zipPath = "assets/$cleanRel"
            if (seenPaths.add(zipPath)) {
                val shouldStore = isPrecompressedAsset(cleanRel)
                entries += ZipInputEntry(zipPath, asset.bytes, storeUncompressed = shouldStore)
            }
        }

        onProgress(BuildLogEntry(5, totalSteps, "Packaging & 4-byte aligning APK archive..."))
        val v1Entries = generateJarV1SignatureEntries(entries, credentials)
        val allEntries = entries + v1Entries

        val rawZip = writeAlignedZip(allEntries)

        onProgress(BuildLogEntry(6, totalSteps, "Signing APK (JAR v1 + APK Signature Scheme v2, RSA-2048)..."))
        val signedApkBytes = applyApkSignatureSchemeV2(rawZip, credentials)

        outputApkFile.parentFile?.mkdirs()
        FileOutputStream(outputApkFile).use { it.write(signedApkBytes) }

        val iconOutFile = File(outputApkFile.parentFile, outputApkFile.nameWithoutExtension + "_icon.png")
        FileOutputStream(iconOutFile).use { it.write(iconPngBytes) }

        onProgress(BuildLogEntry(totalSteps, totalSteps, "Build complete: ${outputApkFile.name} (${formatBytes(signedApkBytes.size.toLong())})", isCompleted = true))

        BuiltApkRecord(
            id = System.currentTimeMillis().toString(),
            appName = config.appName,
            packageName = config.packageName,
            versionName = config.versionName,
            versionCode = config.versionCode,
            apkFilePath = outputApkFile.absolutePath,
            iconFilePath = iconOutFile.absolutePath,
            fileSizeBytes = signedApkBytes.size.toLong(),
            assetCount = config.webAssets.size,
            certSha256 = credentials.info.sha256Fingerprint,
            createdAtMillis = System.currentTimeMillis(),
        )
    }

    private fun generateJarV1SignatureEntries(
        entries: List<ZipInputEntry>,
        credentials: SigningCredentials,
    ): List<ZipInputEntry> {
        val sha256 = MessageDigest.getInstance("SHA-256")
        val b64 = Base64.getEncoder()

        val manifestSb = StringBuilder()
        manifestSb.append("Manifest-Version: 1.0\r\n")
        manifestSb.append("Created-By: Web2APK On-Device Builder\r\n\r\n")

        val sfEntriesSb = StringBuilder()
        for (entry in entries) {
            val digestB64 = b64.encodeToString(sha256.digest(entry.data))
            val section = "Name: ${entry.name}\r\nSHA-256-Digest: $digestB64\r\n\r\n"
            manifestSb.append(section)

            val sectionDigestB64 = b64.encodeToString(sha256.digest(section.toByteArray(StandardCharsets.UTF_8)))
            sfEntriesSb.append("Name: ${entry.name}\r\nSHA-256-Digest: $sectionDigestB64\r\n\r\n")
        }

        val manifestBytes = manifestSb.toString().toByteArray(StandardCharsets.UTF_8)
        val manifestDigestB64 = b64.encodeToString(sha256.digest(manifestBytes))

        val sfSb = StringBuilder()
        sfSb.append("Signature-Version: 1.0\r\n")
        sfSb.append("Created-By: Web2APK On-Device Builder\r\n")
        sfSb.append("SHA-256-Digest-Manifest: $manifestDigestB64\r\n")
        sfSb.append("X-Android-APK-Signed: 2\r\n\r\n")
        sfSb.append(sfEntriesSb)

        val sfBytes = sfSb.toString().toByteArray(StandardCharsets.UTF_8)
        val pkcs7Bytes = SigningKeyManager.createPkcs7SignatureBlock(sfBytes, credentials)

        return listOf(
            ZipInputEntry("META-INF/MANIFEST.MF", manifestBytes, storeUncompressed = false),
            ZipInputEntry("META-INF/CERT.SF", sfBytes, storeUncompressed = false),
            ZipInputEntry("META-INF/CERT.RSA", pkcs7Bytes, storeUncompressed = false),
        )
    }

    private fun writeAlignedZip(entries: List<ZipInputEntry>): ByteArray {
        val out = ByteArrayOutputStream()
        val cdEntries = mutableListOf<CentralDirEntry>()

        for (entry in entries) {
            val nameBytes = entry.name.toByteArray(StandardCharsets.UTF_8)
            val crc = CRC32().apply { update(entry.data) }.value
            val uncompressedSize = entry.data.size.toLong()

            val compressedData: ByteArray
            val method: Int
            if (entry.storeUncompressed) {
                compressedData = entry.data
                method = 0 // STORED
            } else {
                val deflated = deflateRaw(entry.data)
                if (deflated.size < entry.data.size) {
                    compressedData = deflated
                    method = 8 // DEFLATED
                } else {
                    compressedData = entry.data
                    method = 0
                }
            }

            val localHeaderOffset = out.size().toLong()
            val extraBytes = if (method == 0 && entry.alignBytes > 1) {
                val dataOffsetWithoutExtra = localHeaderOffset + 30L + nameBytes.size
                val mod = (dataOffsetWithoutExtra % entry.alignBytes).toInt()
                val pad = if (mod == 0) 0 else entry.alignBytes - mod
                ByteArray(pad)
            } else {
                ByteArray(0)
            }

            val lfh = ByteBuffer.allocate(30 + nameBytes.size + extraBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            lfh.putInt(0x04034b50) // Local file header signature
            lfh.putShort(20.toShort()) // version needed
            lfh.putShort(0x0800.toShort()) // UTF-8 filename flag
            lfh.putShort(method.toShort())
            lfh.putShort(0.toShort()) // mod time
            lfh.putShort(0x5421.toShort()) // mod date
            lfh.putInt(crc.toInt())
            lfh.putInt(compressedData.size)
            lfh.putInt(uncompressedSize.toInt())
            lfh.putShort(nameBytes.size.toShort())
            lfh.putShort(extraBytes.size.toShort())
            lfh.put(nameBytes)
            lfh.put(extraBytes)

            out.write(lfh.array())
            out.write(compressedData)

            cdEntries += CentralDirEntry(
                nameBytes = nameBytes,
                compressionMethod = method,
                crc32 = crc,
                compressedSize = compressedData.size.toLong(),
                uncompressedSize = uncompressedSize,
                localHeaderOffset = localHeaderOffset,
            )
        }

        val centralDirOffset = out.size().toLong()
        for (cd in cdEntries) {
            val cdfh = ByteBuffer.allocate(46 + cd.nameBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            cdfh.putInt(0x02014b50) // Central file header signature
            cdfh.putShort(20.toShort()) // version made by
            cdfh.putShort(20.toShort()) // version needed
            cdfh.putShort(0x0800.toShort()) // UTF-8 flag
            cdfh.putShort(cd.compressionMethod.toShort())
            cdfh.putShort(0.toShort())
            cdfh.putShort(0x5421.toShort())
            cdfh.putInt(cd.crc32.toInt())
            cdfh.putInt(cd.compressedSize.toInt())
            cdfh.putInt(cd.uncompressedSize.toInt())
            cdfh.putShort(cd.nameBytes.size.toShort())
            cdfh.putShort(0.toShort()) // extra len
            cdfh.putShort(0.toShort()) // comment len
            cdfh.putShort(0.toShort()) // disk start
            cdfh.putShort(0.toShort()) // internal attr
            cdfh.putInt(0) // external attr
            cdfh.putInt(cd.localHeaderOffset.toInt())
            cdfh.put(cd.nameBytes)
            out.write(cdfh.array())
        }

        val centralDirSize = out.size().toLong() - centralDirOffset
        val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
        eocd.putInt(0x06054b50) // EoCD signature
        eocd.putShort(0.toShort())
        eocd.putShort(0.toShort())
        eocd.putShort(cdEntries.size.toShort())
        eocd.putShort(cdEntries.size.toShort())
        eocd.putInt(centralDirSize.toInt())
        eocd.putInt(centralDirOffset.toInt())
        eocd.putShort(0.toShort()) // comment len
        out.write(eocd.array())

        return out.toByteArray()
    }

    /**
     * Computes and injects an APK Signature Scheme v2 Signing Block before the Central Directory.
     */
    private fun applyApkSignatureSchemeV2(rawZip: ByteArray, credentials: SigningCredentials): ByteArray {
        val eocdOffset = rawZip.size - 22
        val eocdBuf = ByteBuffer.wrap(rawZip, eocdOffset, 22).slice().order(ByteOrder.LITTLE_ENDIAN)
        require(eocdBuf.getInt(0) == 0x06054b50) { "Invalid ZIP EoCD" }

        val centralDirOffset = eocdBuf.getInt(16)
        val contentsSection = rawZip.copyOfRange(0, centralDirOffset)
        val centralDirSection = rawZip.copyOfRange(centralDirOffset, eocdOffset)
        // Per APK Signature Scheme v2 spec, EoCD uses centralDirOffset = offset of APK Signing Block (before shifting)
        val eocdForDigest = rawZip.copyOfRange(eocdOffset, rawZip.size)

        val rootDigest = computeApkV2Digest(contentsSection, centralDirSection, eocdForDigest)

        val certBytes = credentials.certificate.encoded
        val spkiBytes = credentials.certificate.publicKey.encoded

        val digestEntry = lengthPrefixed(
            ByteBuffer.allocate(4 + 4 + rootDigest.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(SIG_ALG_RSA_PKCS1_V1_5_SHA256)
                putInt(rootDigest.size)
                put(rootDigest)
            }.array()
        )
        val digestsList = digestEntry
        val certsList = lengthPrefixed(certBytes)
        val additionalAttrs = ByteArray(0)

        val signedData = ByteBuffer.allocate(
            4 + digestsList.size + 4 + certsList.size + 4 + additionalAttrs.size
        ).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(digestsList.size)
            put(digestsList)
            putInt(certsList.size)
            put(certsList)
            putInt(additionalAttrs.size)
            put(additionalAttrs)
        }.array()

        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(credentials.privateKey)
        sig.update(signedData)
        val signatureBytes = sig.sign()

        val sigEntry = lengthPrefixed(
            ByteBuffer.allocate(4 + 4 + signatureBytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(SIG_ALG_RSA_PKCS1_V1_5_SHA256)
                putInt(signatureBytes.size)
                put(signatureBytes)
            }.array()
        )

        val signerBlock = ByteBuffer.allocate(
            4 + signedData.size + 4 + sigEntry.size + 4 + spkiBytes.size
        ).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(signedData.size)
            put(signedData)
            putInt(sigEntry.size)
            put(sigEntry)
            putInt(spkiBytes.size)
            put(spkiBytes)
        }.array()

        val v2SchemeValue = lengthPrefixed(lengthPrefixed(signerBlock))

        // Pair: uint64 size (4 + value.size) + uint32 id + value
        val pairSize = 4L + v2SchemeValue.size
        val pairsTotalSize = 8 + 4 + v2SchemeValue.size
        // Block size excludes the leading 8-byte uint64 size field
        val blockSizeAfterFirstField = pairsTotalSize + 8L + 16L

        val signingBlock = ByteBuffer.allocate(8 + blockSizeAfterFirstField.toInt())
            .order(ByteOrder.LITTLE_ENDIAN).apply {
                putLong(blockSizeAfterFirstField)
                putLong(pairSize)
                putInt(APK_SIG_BLOCK_V2_ID)
                put(v2SchemeValue)
                putLong(blockSizeAfterFirstField)
                put("APK Sig Block 42".toByteArray(StandardCharsets.US_ASCII))
            }.array()

        // Update EoCD centralDirOffset to point right after the inserted APK Signing Block
        val updatedEocd = eocdForDigest.copyOf()
        ByteBuffer.wrap(updatedEocd).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(16, centralDirOffset + signingBlock.size)

        val finalOut = ByteArrayOutputStream(rawZip.size + signingBlock.size)
        finalOut.write(contentsSection)
        finalOut.write(signingBlock)
        finalOut.write(centralDirSection)
        finalOut.write(updatedEocd)
        return finalOut.toByteArray()
    }

    private fun computeApkV2Digest(vararg sections: ByteArray): ByteArray {
        val sha256 = MessageDigest.getInstance("SHA-256")
        val chunkDigests = mutableListOf<ByteArray>()
        val lenBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)

        for (section in sections) {
            var offset = 0
            while (offset < section.size) {
                val chunkLen = minOf(CHUNK_SIZE_BYTES, section.size - offset)
                sha256.reset()
                sha256.update(0xA5.toByte())
                lenBuf.clear()
                lenBuf.putInt(chunkLen)
                sha256.update(lenBuf.array())
                sha256.update(section, offset, chunkLen)
                chunkDigests += sha256.digest()
                offset += chunkLen
            }
        }

        sha256.reset()
        sha256.update(0x5A.toByte())
        lenBuf.clear()
        lenBuf.putInt(chunkDigests.size)
        sha256.update(lenBuf.array())
        for (cd in chunkDigests) {
            sha256.update(cd)
        }
        return sha256.digest()
    }

    private fun lengthPrefixed(data: ByteArray): ByteArray {
        return ByteBuffer.allocate(4 + data.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(data.size)
            put(data)
        }.array()
    }

    private fun deflateRaw(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream(input.size)
        val buffer = ByteArray(8192)
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            out.write(buffer, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun isPrecompressedAsset(path: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in setOf("png", "jpg", "jpeg", "webp", "gif", "mp3", "ogg", "mp4", "webm", "woff2")
    }

    /**
     * Converts any user-picked image bytes into a crisp 192x192 PNG, or generates a sleek monogram icon.
     */
    fun normalizeIconToPng(rawBytes: ByteArray?, appName: String): ByteArray {
        if (rawBytes != null && rawBytes.isNotEmpty()) {
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
            if (decoded != null) {
                val size = 192
                val minDim = minOf(decoded.width, decoded.height)
                val x = (decoded.width - minDim) / 2
                val y = (decoded.height - minDim) / 2
                val cropped = Bitmap.createBitmap(decoded, x, y, minDim, minDim)
                val scaled = Bitmap.createScaledBitmap(cropped, size, size, true)
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                if (cropped !== decoded) cropped.recycle()
                if (scaled !== cropped) scaled.recycle()
                decoded.recycle()
                return out.toByteArray()
            }
        }
        return generateDefaultMonogramIcon(appName)
    }

    fun generateDefaultMonogramIcon(
        appName: String,
        bgColor: Int = Color.parseColor("#0D1B2A"),
        accentColor: Int = Color.parseColor("#10B981"),
    ): ByteArray {
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), 36f, 36f, bgPaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.STROKE
            strokeWidth = 8f
        }
        canvas.drawRoundRect(RectF(18f, 18f, size - 18f, size - 18f), 28f, 28f, ringPaint)

        val letter = appName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 88f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val textY = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(letter, size / 2f, textY, textPaint)

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    fun isValidPackageName(pkg: String): Boolean {
        val regex = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
        return regex.matches(pkg)
    }

    fun suggestPackageName(appName: String): String {
        val cleaned = appName.lowercase()
            .replace(Regex("[^a-z0-9]"), "")
            .ifBlank { "webapp" }
        val safeSegment = if (cleaned.first().isDigit()) "app$cleaned" else cleaned
        return "com.web2apk.${safeSegment.take(20)}"
    }

    fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
            else -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }

    private fun buildRuntimeConfigJson(config: ApkBuildConfig): String {
        fun esc(s: String): String = s
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
        return """
            |{
            |  "entryFile": "${esc(config.entryFile.trimStart('/'))}",
            |  "enableJavaScript": ${config.enableJavaScript},
            |  "enableDomStorage": ${config.enableDomStorage},
            |  "enableZoom": ${config.enableZoom},
            |  "fullscreen": ${config.fullscreen},
            |  "showProgressBar": ${config.showProgressBar},
            |  "enableBackNavigation": ${config.enableBackNavigation},
            |  "keepExternalLinksInApp": ${config.keepExternalLinksInApp},
            |  "orientation": "${esc(config.orientation.configValue)}",
            |  "statusBarColor": "${esc(config.statusBarColorHex)}",
            |  "backgroundColor": "${esc(config.backgroundColorHex)}"
            |}
        """.trimMargin()
    }
}
