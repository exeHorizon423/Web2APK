package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ApkStorageRepository
import com.example.data.SigningPreferences
import com.example.engine.ApkBuildConfig
import com.example.engine.ApkBuilderEngine
import com.example.engine.BuildLogEntry
import com.example.engine.BuiltApkRecord
import com.example.engine.HtmlTemplates
import com.example.engine.ScreenOrientationOption
import com.example.engine.SigningCertificateInfo
import com.example.engine.SigningKeyManager
import com.example.engine.WebAssetFile
import com.example.engine.WebSourceImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets

sealed interface BuildUiState {
    data object Idle : BuildUiState
    data class Building(val logs: List<BuildLogEntry>, val progress: Float) : BuildUiState
    data class Success(val record: BuiltApkRecord, val logs: List<BuildLogEntry>) : BuildUiState
    data class Error(val message: String, val logs: List<BuildLogEntry>) : BuildUiState
}

enum class HtmlSourceMode {
    EDITOR,
    IMPORTED,
}

data class Web2ApkUiState(
    val sourceMode: HtmlSourceMode = HtmlSourceMode.EDITOR,
    val selectedTemplateId: String = HtmlTemplates.all.first().id,
    val htmlCode: String = HtmlTemplates.all.first().html,
    val importedSourceLabel: String = "",
    val importedAssets: List<WebAssetFile> = emptyList(),
    val entryFile: String = "index.html",
    val appName: String = HtmlTemplates.all.first().defaultAppName,
    val packageName: String = ApkBuilderEngine.suggestPackageName(HtmlTemplates.all.first().defaultAppName),
    val isPackageManuallyEdited: Boolean = false,
    val versionName: String = "1.0.0",
    val versionCodeText: String = "1",
    val customIconPngBytes: ByteArray? = null,
    val orientation: ScreenOrientationOption = ScreenOrientationOption.AUTO,
    val statusBarColorHex: String = "#0B0F14",
    val enableJavaScript: Boolean = true,
    val enableDomStorage: Boolean = true,
    val enableZoom: Boolean = false,
    val fullscreen: Boolean = false,
    val showProgressBar: Boolean = true,
    val enableBackNavigation: Boolean = true,
    val keepExternalLinksInApp: Boolean = false,
    val enableInternet: Boolean = true,
    val enableCameraPermission: Boolean = false,
    val enableLocationPermission: Boolean = false,
    val enableVibratePermission: Boolean = false,
    val buildState: BuildUiState = BuildUiState.Idle,
    val builtApks: List<BuiltApkRecord> = emptyList(),
    val certInfo: SigningCertificateInfo? = null,
    val signingPrefs: SigningPreferences = SigningPreferences(),
    val isDarkTheme: Boolean = true,
    val statusBannerMessage: String? = null,
) {
    val activeWebAssets: List<WebAssetFile>
        get() = when (sourceMode) {
            HtmlSourceMode.EDITOR -> {
                val base = importedAssets.filterNot { it.relativePath.equals(entryFile, ignoreCase = true) }
                listOf(WebAssetFile(entryFile, htmlCode.toByteArray(StandardCharsets.UTF_8))) + base
            }
            HtmlSourceMode.IMPORTED -> importedAssets
        }

    val isPackageValid: Boolean
        get() = ApkBuilderEngine.isValidPackageName(packageName)

    val canBuild: Boolean
        get() = appName.isNotBlank() &&
            isPackageValid &&
            activeWebAssets.isNotEmpty() &&
            buildState !is BuildUiState.Building
}

class Web2ApkViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    val repository = ApkStorageRepository(context)

    private val _uiState = MutableStateFlow(Web2ApkUiState())
    val uiState: StateFlow<Web2ApkUiState> = _uiState.asStateFlow()

    init {
        refreshAll()
    }

    private fun refreshAll() {
        viewModelScope.launch {
            launch {
                repository.isDarkThemeFlow.collect { dark ->
                    _uiState.update { it.copy(isDarkTheme = dark) }
                }
            }
            launch {
                repository.signingPreferencesFlow.collect { prefs ->
                    _uiState.update { it.copy(signingPrefs = prefs) }
                    loadOrInitCert(prefs)
                }
            }
            refreshBuiltApks()
        }
    }

    private fun loadOrInitCert(prefs: SigningPreferences) {
        viewModelScope.launch(Dispatchers.IO) {
            val creds = SigningKeyManager.getOrCreateCredentials(
                filesDir = context.filesDir,
                commonName = prefs.commonName,
                organization = prefs.organization,
                country = prefs.country,
            )
            _uiState.update { it.copy(certInfo = creds.info) }
        }
    }

    fun refreshBuiltApks() {
        viewModelScope.launch {
            val list = repository.loadRecords()
            _uiState.update { it.copy(builtApks = list) }
        }
    }

    fun toggleTheme() {
        val next = !_uiState.value.isDarkTheme
        viewModelScope.launch {
            repository.setDarkTheme(next)
        }
    }

    fun selectTemplate(templateId: String) {
        val tpl = HtmlTemplates.all.firstOrNull { it.id == templateId } ?: return
        _uiState.update { state ->
            val newPkg = if (state.isPackageManuallyEdited) {
                state.packageName
            } else {
                ApkBuilderEngine.suggestPackageName(tpl.defaultAppName)
            }
            state.copy(
                sourceMode = HtmlSourceMode.EDITOR,
                selectedTemplateId = tpl.id,
                htmlCode = tpl.html,
                importedAssets = emptyList(),
                importedSourceLabel = "",
                entryFile = "index.html",
                appName = tpl.defaultAppName,
                packageName = newPkg,
                buildState = BuildUiState.Idle,
            )
        }
    }

    fun updateHtmlCode(code: String) {
        _uiState.update {
            it.copy(
                sourceMode = HtmlSourceMode.EDITOR,
                htmlCode = code,
                buildState = BuildUiState.Idle,
            )
        }
    }

    fun switchToEditorMode() {
        _uiState.update { state ->
            val entryHtml = state.importedAssets
                .firstOrNull { it.relativePath.equals(state.entryFile, ignoreCase = true) }
                ?.let { String(it.bytes, StandardCharsets.UTF_8) }
                ?: state.htmlCode
            state.copy(
                sourceMode = HtmlSourceMode.EDITOR,
                htmlCode = entryHtml,
            )
        }
    }

    fun importSingleFile(uri: Uri) {
        viewModelScope.launch {
            runCatching { WebSourceImporter.importSingleFile(context, uri) }
                .onSuccess { applyImportedSource(it) }
                .onFailure { err ->
                    _uiState.update { it.copy(statusBannerMessage = err.message ?: "Import failed") }
                }
        }
    }

    fun importMultipleFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            runCatching { WebSourceImporter.importMultipleFiles(context, uris) }
                .onSuccess { applyImportedSource(it) }
                .onFailure { err ->
                    _uiState.update { it.copy(statusBannerMessage = err.message ?: "Import failed") }
                }
        }
    }

    fun importFolderTree(treeUri: Uri) {
        viewModelScope.launch {
            runCatching { WebSourceImporter.importFolderTree(context, treeUri) }
                .onSuccess { applyImportedSource(it) }
                .onFailure { err ->
                    _uiState.update { it.copy(statusBannerMessage = err.message ?: "Folder import failed") }
                }
        }
    }

    private fun applyImportedSource(imported: com.example.engine.ImportedWebSource) {
        _uiState.update { state ->
            val suggestedApp = imported.suggestedTitle ?: state.appName
            val suggestedPkg = if (state.isPackageManuallyEdited) {
                state.packageName
            } else {
                ApkBuilderEngine.suggestPackageName(suggestedApp)
            }
            val entryHtml = imported.assets
                .firstOrNull { it.relativePath == imported.entryFile }
                ?.let {
                    if (it.relativePath.endsWith(".html", ignoreCase = true) ||
                        it.relativePath.endsWith(".htm", ignoreCase = true)
                    ) {
                        String(it.bytes, StandardCharsets.UTF_8)
                    } else null
                } ?: state.htmlCode

            val mode = if (imported.assets.size == 1 &&
                (imported.entryFile.endsWith(".html", ignoreCase = true) ||
                    imported.entryFile.endsWith(".htm", ignoreCase = true))
            ) {
                HtmlSourceMode.EDITOR
            } else {
                HtmlSourceMode.IMPORTED
            }

            state.copy(
                sourceMode = mode,
                htmlCode = entryHtml,
                importedAssets = imported.assets,
                importedSourceLabel = imported.sourceLabel,
                entryFile = imported.entryFile,
                appName = suggestedApp,
                packageName = suggestedPkg,
                buildState = BuildUiState.Idle,
                statusBannerMessage = "Loaded ${imported.sourceLabel}",
            )
        }
    }

    fun updateAppName(name: String) {
        _uiState.update { state ->
            val nextPkg = if (state.isPackageManuallyEdited) {
                state.packageName
            } else {
                ApkBuilderEngine.suggestPackageName(name)
            }
            state.copy(appName = name, packageName = nextPkg)
        }
    }

    fun updatePackageName(pkg: String) {
        _uiState.update {
            it.copy(packageName = pkg.trim(), isPackageManuallyEdited = true)
        }
    }

    fun updateVersionName(ver: String) {
        _uiState.update { it.copy(versionName = ver) }
    }

    fun updateVersionCode(code: String) {
        if (code.all { it.isDigit() } && code.length <= 6) {
            _uiState.update { it.copy(versionCodeText = code) }
        }
    }

    fun pickCustomIcon(uri: Uri) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            if (bytes != null) {
                val png = withContext(Dispatchers.Default) {
                    ApkBuilderEngine.normalizeIconToPng(bytes, _uiState.value.appName)
                }
                _uiState.update { it.copy(customIconPngBytes = png) }
            }
        }
    }

    fun selectPresetIcon(bgColorInt: Int, accentColorInt: Int) {
        viewModelScope.launch(Dispatchers.Default) {
            val png = ApkBuilderEngine.generateDefaultMonogramIcon(
                appName = _uiState.value.appName,
                bgColor = bgColorInt,
                accentColor = accentColorInt,
            )
            _uiState.update { it.copy(customIconPngBytes = png) }
        }
    }

    fun clearCustomIcon() {
        _uiState.update { it.copy(customIconPngBytes = null) }
    }

    fun updateOrientation(option: ScreenOrientationOption) {
        _uiState.update { it.copy(orientation = option) }
    }

    fun updateStatusBarColor(hex: String) {
        _uiState.update { it.copy(statusBarColorHex = hex) }
    }

    fun updateRuntimeFlags(
        enableJavaScript: Boolean = _uiState.value.enableJavaScript,
        enableDomStorage: Boolean = _uiState.value.enableDomStorage,
        enableZoom: Boolean = _uiState.value.enableZoom,
        fullscreen: Boolean = _uiState.value.fullscreen,
        showProgressBar: Boolean = _uiState.value.showProgressBar,
        enableBackNavigation: Boolean = _uiState.value.enableBackNavigation,
        keepExternalLinksInApp: Boolean = _uiState.value.keepExternalLinksInApp,
        enableInternet: Boolean = _uiState.value.enableInternet,
        enableCameraPermission: Boolean = _uiState.value.enableCameraPermission,
        enableLocationPermission: Boolean = _uiState.value.enableLocationPermission,
        enableVibratePermission: Boolean = _uiState.value.enableVibratePermission,
    ) {
        _uiState.update {
            it.copy(
                enableJavaScript = enableJavaScript,
                enableDomStorage = enableDomStorage,
                enableZoom = enableZoom,
                fullscreen = fullscreen,
                showProgressBar = showProgressBar,
                enableBackNavigation = enableBackNavigation,
                keepExternalLinksInApp = keepExternalLinksInApp,
                enableInternet = enableInternet,
                enableCameraPermission = enableCameraPermission,
                enableLocationPermission = enableLocationPermission,
                enableVibratePermission = enableVibratePermission,
            )
        }
    }

    fun buildApk() {
        val state = _uiState.value
        if (!state.canBuild) return

        val logs = mutableListOf<BuildLogEntry>()
        _uiState.update { it.copy(buildState = BuildUiState.Building(emptyList(), 0.05f)) }

        viewModelScope.launch {
            runCatching {
                val prefs = repository.getSigningPreferences()
                val creds = withContext(Dispatchers.IO) {
                    SigningKeyManager.getOrCreateCredentials(
                        filesDir = context.filesDir,
                        commonName = prefs.commonName,
                        organization = prefs.organization,
                        country = prefs.country,
                    )
                }

                val versionCode = state.versionCodeText.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val config = ApkBuildConfig(
                    appName = state.appName.trim(),
                    packageName = state.packageName.trim(),
                    versionName = state.versionName.trim().ifBlank { "1.0.0" },
                    versionCode = versionCode,
                    entryFile = state.entryFile,
                    webAssets = state.activeWebAssets,
                    iconPngBytes = state.customIconPngBytes,
                    enableInternet = state.enableInternet,
                    enableCameraPermission = state.enableCameraPermission,
                    enableLocationPermission = state.enableLocationPermission,
                    enableVibratePermission = state.enableVibratePermission,
                    enableJavaScript = state.enableJavaScript,
                    enableDomStorage = state.enableDomStorage,
                    enableZoom = state.enableZoom,
                    fullscreen = state.fullscreen,
                    showProgressBar = state.showProgressBar,
                    enableBackNavigation = state.enableBackNavigation,
                    keepExternalLinksInApp = state.keepExternalLinksInApp,
                    orientation = state.orientation,
                    statusBarColorHex = state.statusBarColorHex,
                    backgroundColorHex = state.statusBarColorHex,
                )

                val outFile = repository.createOutputApkFile(config.appName, config.versionName)
                val record = ApkBuilderEngine.buildSignedApk(
                    context = context,
                    config = config,
                    outputApkFile = outFile,
                    credentials = creds,
                ) { entry ->
                    logs.add(entry)
                    val progress = entry.stepIndex.toFloat() / entry.totalSteps.toFloat()
                    _uiState.update {
                        it.copy(buildState = BuildUiState.Building(logs.toList(), progress))
                    }
                }
                repository.saveRecord(record)
                record
            }.onSuccess { record ->
                refreshBuiltApks()
                _uiState.update {
                    it.copy(buildState = BuildUiState.Success(record, logs.toList()))
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(buildState = BuildUiState.Error(err.message ?: "APK compilation failed", logs.toList()))
                }
            }
        }
    }

    fun deleteBuiltApk(record: BuiltApkRecord) {
        viewModelScope.launch {
            repository.deleteRecord(record)
            refreshBuiltApks()
        }
    }

    fun saveApkToDownloads(apkFile: File) {
        viewModelScope.launch {
            repository.saveToDownloads(apkFile)
                .onSuccess { path ->
                    _uiState.update { it.copy(statusBannerMessage = "Saved to $path") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(statusBannerMessage = err.message ?: "Save failed") }
                }
        }
    }

    fun copyApkToSafUri(apkFile: File, destUri: Uri) {
        viewModelScope.launch {
            repository.copyApkToUri(apkFile, destUri)
                .onSuccess {
                    _uiState.update { it.copy(statusBannerMessage = "APK exported successfully") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(statusBannerMessage = err.message ?: "Export failed") }
                }
        }
    }

    fun updateAndRegenerateSigningKey(cn: String, org: String, country: String) {
        viewModelScope.launch {
            repository.saveSigningPreferences(cn, org, country)
            val creds = withContext(Dispatchers.IO) {
                SigningKeyManager.regenerateCredentials(
                    filesDir = context.filesDir,
                    commonName = cn,
                    organization = org,
                    country = country,
                )
            }
            _uiState.update {
                it.copy(
                    certInfo = creds.info,
                    statusBannerMessage = "New RSA-2048 signing key generated",
                )
            }
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    fun resetBuildState() {
        _uiState.update { it.copy(buildState = BuildUiState.Idle) }
    }
}
