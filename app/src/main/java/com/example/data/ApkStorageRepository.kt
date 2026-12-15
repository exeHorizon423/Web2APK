package com.example.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.BuiltApkRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "web2apk_prefs")

data class SigningPreferences(
    val commonName: String = "Web2APK Builder",
    val organization: String = "On-Device Studio",
    val country: String = "US",
)

class ApkStorageRepository(private val context: Context) {

    private object Keys {
        val CERT_CN = stringPreferencesKey("cert_common_name")
        val CERT_ORG = stringPreferencesKey("cert_organization")
        val CERT_COUNTRY = stringPreferencesKey("cert_country")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
    }

    private val buildsDir: File
        get() = File(context.filesDir, "built_apks").apply { mkdirs() }

    private val recordsFile: File
        get() = File(buildsDir, "records.json")

    val signingPreferencesFlow: Flow<SigningPreferences> = context.dataStore.data.map { prefs ->
        SigningPreferences(
            commonName = prefs[Keys.CERT_CN] ?: "Web2APK Builder",
            organization = prefs[Keys.CERT_ORG] ?: "On-Device Studio",
            country = prefs[Keys.CERT_COUNTRY] ?: "US",
        )
    }

    val isDarkThemeFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.DARK_THEME] ?: true
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun saveSigningPreferences(cn: String, org: String, country: String) {
        context.dataStore.edit {
            it[Keys.CERT_CN] = cn.ifBlank { "Web2APK Builder" }
            it[Keys.CERT_ORG] = org.ifBlank { "On-Device Studio" }
            it[Keys.CERT_COUNTRY] = country.take(2).uppercase().ifBlank { "US" }
        }
    }

    suspend fun getSigningPreferences(): SigningPreferences = signingPreferencesFlow.first()

    fun createOutputApkFile(appName: String, versionName: String): File {
        val safeName = appName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "webapp" }
        val safeVer = versionName.replace(Regex("[^a-zA-Z0-9._-]"), "")
        val ts = System.currentTimeMillis() % 100000
        return File(buildsDir, "${safeName}_v${safeVer}_${ts}.apk")
    }

    suspend fun loadRecords(): List<BuiltApkRecord> = withContext(Dispatchers.IO) {
        if (!recordsFile.exists()) return@withContext emptyList()
        return@withContext try {
            val arr = JSONArray(recordsFile.readText(StandardCharsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val apkPath = o.getString("apkFilePath")
                    if (File(apkPath).exists()) {
                        add(
                            BuiltApkRecord(
                                id = o.getString("id"),
                                appName = o.getString("appName"),
                                packageName = o.getString("packageName"),
                                versionName = o.getString("versionName"),
                                versionCode = o.getInt("versionCode"),
                                apkFilePath = apkPath,
                                iconFilePath = o.optString("iconFilePath").takeIf { it.isNotBlank() },
                                fileSizeBytes = o.getLong("fileSizeBytes"),
                                assetCount = o.getInt("assetCount"),
                                certSha256 = o.getString("certSha256"),
                                createdAtMillis = o.getLong("createdAtMillis"),
                            )
                        )
                    }
                }
            }.sortedByDescending { it.createdAtMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveRecord(record: BuiltApkRecord) = withContext(Dispatchers.IO) {
        val current = loadRecords().toMutableList()
        current.add(0, record)
        persistRecords(current)
    }

    suspend fun deleteRecord(record: BuiltApkRecord) = withContext(Dispatchers.IO) {
        File(record.apkFilePath).delete()
        record.iconFilePath?.let { File(it).delete() }
        val updated = loadRecords().filterNot { it.id == record.id }
        persistRecords(updated)
    }

    private fun persistRecords(records: List<BuiltApkRecord>) {
        val arr = JSONArray()
        for (r in records) {
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("appName", r.appName)
                put("packageName", r.packageName)
                put("versionName", r.versionName)
                put("versionCode", r.versionCode)
                put("apkFilePath", r.apkFilePath)
                put("iconFilePath", r.iconFilePath ?: "")
                put("fileSizeBytes", r.fileSizeBytes)
                put("assetCount", r.assetCount)
                put("certSha256", r.certSha256)
                put("createdAtMillis", r.createdAtMillis)
            })
        }
        recordsFile.writeText(arr.toString(2), StandardCharsets.UTF_8)
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createInstallApkIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createShareApkIntent(apkFile: File, appName: String): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "$appName.apk")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(shareIntent, "Share $appName APK").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun saveToDownloads(apkFile: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, apkFile.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Web2APK")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create Downloads entry")
                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(apkFile).use { input -> input.copyTo(out) }
                } ?: error("Could not write to Downloads")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                "Downloads/Web2APK/${apkFile.name}"
            } else {
                error("Use Save As on Android 9 or lower")
            }
        }
    }

    suspend fun copyApkToUri(apkFile: File, destUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                FileInputStream(apkFile).use { input -> input.copyTo(out) }
            } ?: error("Failed to open destination file")
            Unit
        }
    }
}
