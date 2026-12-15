package com.example

import com.example.engine.ApkBuildConfig
import com.example.engine.ApkBuilderEngine
import com.example.engine.ScreenOrientationOption
import com.example.engine.SigningKeyManager
import com.example.engine.WebAssetFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.jar.JarFile
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

class ApkBuilderVerificationTest {

    // Valid 1x1 emerald PNG for pure-JVM test
    private val samplePngBytes = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
    )

    @Test
    fun `build signed APK passes ZIP, alignment, JAR v1, aapt2, and apksigner verification`() = runBlocking {
        val tempDir = Files.createTempDirectory("apk_verify_").toFile()
        try {
            val apkFile = File(tempDir, "test_app.apk")
            val dexFile = listOf(
                File("src/main/assets/apk_template/classes.dex"),
                File("app/src/main/assets/apk_template/classes.dex"),
            ).first { it.exists() }
            val classesDexBytes = dexFile.readBytes()

            val creds = SigningKeyManager.getOrCreateCredentials(tempDir)
            val html = "<!DOCTYPE html><html><head><title>Test Web App</title></head><body><h1>Works!</h1></body></html>"
            val js = "console.log('ok');"

            val config = ApkBuildConfig(
                appName = "My HTML5 App",
                packageName = "com.web2apk.testapp",
                versionName = "1.2.3",
                versionCode = 7,
                entryFile = "index.html",
                webAssets = listOf(
                    WebAssetFile("index.html", html.toByteArray(StandardCharsets.UTF_8)),
                    WebAssetFile("js/app.js", js.toByteArray(StandardCharsets.UTF_8)),
                ),
                iconPngBytes = samplePngBytes,
                enableInternet = true,
                enableCameraPermission = true,
                orientation = ScreenOrientationOption.PORTRAIT,
            )

            val record = ApkBuilderEngine.buildSignedApkFromDex(
                classesDexBytes = classesDexBytes,
                normalizedIconPngBytes = samplePngBytes,
                config = config,
                outputApkFile = apkFile,
                credentials = creds,
            )

            assertTrue("APK file should exist", apkFile.exists())
            assertTrue("APK size should be > 4KB", record.fileSizeBytes > 4096)

            // 1. Verify ZIP contents and resources.arsc STORED
            ZipFile(apkFile).use { zip ->
                val required = listOf(
                    "AndroidManifest.xml",
                    "resources.arsc",
                    "classes.dex",
                    "res/drawable/ic_launcher.png",
                    "assets/index.html",
                    "assets/js/app.js",
                    "assets/webapp_config.json",
                    "META-INF/MANIFEST.MF",
                    "META-INF/CERT.SF",
                    "META-INF/CERT.RSA",
                )
                for (name in required) {
                    assertNotNull("Missing entry $name", zip.getEntry(name))
                }
                val arscEntry = zip.getEntry("resources.arsc")!!
                assertEquals("resources.arsc must be STORED", ZipEntry.STORED, arscEntry.method)
            }

            // Verify exact 4-byte alignment of resources.arsc data offset in APK bytes
            val apkBytes = apkFile.readBytes()
            val arscOffset = findZipEntryDataOffset(apkBytes, "resources.arsc")
            assertTrue("resources.arsc data offset ($arscOffset) must be 4-byte aligned", arscOffset >= 0 && arscOffset % 4 == 0)

            // 2. Verify JAR v1 signature via java.util.jar.JarFile
            JarFile(apkFile, true).use { jar ->
                val entries = jar.entries().toList()
                for (entry in entries) {
                    if (!entry.isDirectory && !entry.name.startsWith("META-INF/")) {
                        jar.getInputStream(entry).use { it.readBytes() }
                        assertNotNull("Entry ${entry.name} should have code signers", entry.codeSigners)
                    }
                }
            }

            // 3. Verify using official Android SDK tools (apksigner & aapt2) when available in SDK
            val sdkRoot = System.getenv("ANDROID_SDK_ROOT") ?: System.getenv("ANDROID_HOME")
            if (!sdkRoot.isNullOrBlank()) {
                val buildTools = File(sdkRoot, "build-tools").listFiles()
                    ?.filter { it.isDirectory }
                    ?.sortedByDescending { it.name }
                    ?.firstOrNull()
                if (buildTools != null) {
                    val apksigner = File(buildTools, "apksigner")
                    if (apksigner.exists()) {
                        val proc = ProcessBuilder(apksigner.absolutePath, "verify", "--verbose", apkFile.absolutePath)
                            .redirectErrorStream(true)
                            .start()
                        val output = proc.inputStream.bufferedReader().readText()
                        assertEquals("apksigner verify failed:\n$output", 0, proc.waitFor())
                        assertTrue(
                            "APK v2 signature should be verified:\n$output",
                            output.contains("Verified using v2 scheme (APK Signature Scheme v2): true")
                        )
                    }

                    val aapt2 = File(buildTools, "aapt2")
                    if (aapt2.exists()) {
                        val badging = ProcessBuilder(aapt2.absolutePath, "dump", "badging", apkFile.absolutePath)
                            .redirectErrorStream(true)
                            .start()
                        val badgingOut = badging.inputStream.bufferedReader().readText()
                        assertEquals("aapt2 dump badging failed:\n$badgingOut", 0, badging.waitFor())
                        assertTrue("Badging should contain package name:\n$badgingOut", badgingOut.contains("name='com.web2apk.testapp'"))
                        assertTrue("Badging should contain app label:\n$badgingOut", badgingOut.contains("application-label:'My HTML5 App'"))
                    }
                }
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun findZipEntryDataOffset(zipBytes: ByteArray, entryName: String): Int {
        val nameBytes = entryName.toByteArray(StandardCharsets.UTF_8)
        var pos = 0
        while (pos + 30 <= zipBytes.size) {
            val sig = ByteBuffer.wrap(zipBytes, pos, 4).slice().order(ByteOrder.LITTLE_ENDIAN).int
            if (sig != 0x04034b50) break
            val buf = ByteBuffer.wrap(zipBytes, pos, 30).slice().order(ByteOrder.LITTLE_ENDIAN)
            val compSize = buf.getInt(18)
            val nameLen = buf.getShort(26).toInt() and 0xFFFF
            val extraLen = buf.getShort(28).toInt() and 0xFFFF
            val curName = zipBytes.copyOfRange(pos + 30, pos + 30 + nameLen)
            val dataOffset = pos + 30 + nameLen + extraLen
            if (curName.contentEquals(nameBytes)) {
                return dataOffset
            }
            pos = dataOffset + compSize
        }
        return -1
    }
}
