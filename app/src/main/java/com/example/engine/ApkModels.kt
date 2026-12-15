package com.example.engine

data class WebAssetFile(
    val relativePath: String, // e.g. "index.html", "css/style.css"
    val bytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WebAssetFile) return false
        return relativePath == other.relativePath && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        return 31 * relativePath.hashCode() + bytes.contentHashCode()
    }
}

enum class ScreenOrientationOption(val label: String, val manifestValue: Int, val configValue: String) {
    AUTO("Auto", -1, "unspecified"),
    PORTRAIT("Portrait", 1, "portrait"),
    LANDSCAPE("Landscape", 0, "landscape"),
}

data class ApkBuildConfig(
    val appName: String,
    val packageName: String,
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val entryFile: String = "index.html",
    val webAssets: List<WebAssetFile>,
    val iconPngBytes: ByteArray?,
    val enableInternet: Boolean = true,
    val enableCameraPermission: Boolean = false,
    val enableLocationPermission: Boolean = false,
    val enableVibratePermission: Boolean = false,
    val enableJavaScript: Boolean = true,
    val enableDomStorage: Boolean = true,
    val enableZoom: Boolean = false,
    val fullscreen: Boolean = false,
    val showProgressBar: Boolean = true,
    val enableBackNavigation: Boolean = true,
    val keepExternalLinksInApp: Boolean = false,
    val orientation: ScreenOrientationOption = ScreenOrientationOption.AUTO,
    val statusBarColorHex: String = "#0B0F14",
    val backgroundColorHex: String = "#0B0F14",
)

data class BuildLogEntry(
    val stepIndex: Int,
    val totalSteps: Int,
    val message: String,
    val isCompleted: Boolean = false,
)

data class BuiltApkRecord(
    val id: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val apkFilePath: String,
    val iconFilePath: String?,
    val fileSizeBytes: Long,
    val assetCount: Int,
    val certSha256: String,
    val createdAtMillis: Long,
)

data class SigningCertificateInfo(
    val commonName: String,
    val organization: String,
    val country: String,
    val sha256Fingerprint: String,
    val sha1Fingerprint: String,
    val validUntilMillis: Long,
)
