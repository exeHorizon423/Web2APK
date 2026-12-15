package com.example.engine

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

data class ImportedWebSource(
    val sourceLabel: String,
    val entryFile: String,
    val assets: List<WebAssetFile>,
    val suggestedTitle: String?,
)

object WebSourceImporter {

    private const val MAX_FILE_BYTES = 25 * 1024 * 1024 // 25 MB per file
    private const val MAX_TOTAL_BYTES = 80 * 1024 * 1024 // 80 MB total bundle

    suspend fun importSingleFile(context: Context, uri: Uri): ImportedWebSource =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val name = queryDisplayName(resolver, uri) ?: "index.html"
            val bytes = readUriBytes(resolver, uri)

            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext == "zip") {
                return@withContext importZipBytes(name, bytes)
            }

            // Always normalize a single HTML file to index.html unless user changes entry
            val normalizedName = if (ext == "html" || ext == "htm") "index.html" else name
            val title = if (normalizedName.endsWith(".html", ignoreCase = true)) {
                extractHtmlTitle(String(bytes, StandardCharsets.UTF_8))
            } else null

            ImportedWebSource(
                sourceLabel = name,
                entryFile = normalizedName,
                assets = listOf(WebAssetFile(normalizedName, bytes)),
                suggestedTitle = title,
            )
        }

    suspend fun importMultipleFiles(context: Context, uris: List<Uri>): ImportedWebSource =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val assets = mutableListOf<WebAssetFile>()
            var totalBytes = 0L
            for (uri in uris) {
                val name = queryDisplayName(resolver, uri) ?: continue
                val bytes = readUriBytes(resolver, uri)
                totalBytes += bytes.size
                if (totalBytes > MAX_TOTAL_BYTES) {
                    error("Web bundle exceeds 80 MB limit")
                }
                assets += WebAssetFile(name, bytes)
            }
            val entry = findEntryHtml(assets) ?: "index.html"
            val title = assets.firstOrNull { it.relativePath == entry }
                ?.let { extractHtmlTitle(String(it.bytes, StandardCharsets.UTF_8)) }

            ImportedWebSource(
                sourceLabel = "${assets.size} files selected",
                entryFile = entry,
                assets = assets,
                suggestedTitle = title,
            )
        }

    suspend fun importFolderTree(context: Context, treeUri: Uri): ImportedWebSource =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val assets = mutableListOf<WebAssetFile>()
            var totalBytes = 0L

            fun walk(parentDocId: String, prefix: String) {
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                )
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(idCol)
                        val name = cursor.getString(nameCol) ?: continue
                        val mime = cursor.getString(mimeCol) ?: ""
                        if (name.startsWith(".") || name == "node_modules") continue
                        val relPath = if (prefix.isEmpty()) name else "$prefix/$name"
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            walk(docId, relPath)
                        } else {
                            val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val bytes = readUriBytes(resolver, fileUri)
                            totalBytes += bytes.size
                            if (totalBytes <= MAX_TOTAL_BYTES) {
                                assets += WebAssetFile(relPath, bytes)
                            }
                        }
                    }
                }
            }

            walk(rootDocId, "")

            val entry = findEntryHtml(assets)
                ?: error("No index.html or .html file found in selected folder")
            val title = assets.firstOrNull { it.relativePath == entry }
                ?.let { extractHtmlTitle(String(it.bytes, StandardCharsets.UTF_8)) }

            val folderLabel = rootDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Web Folder" }
            ImportedWebSource(
                sourceLabel = "$folderLabel (${assets.size} files)",
                entryFile = entry,
                assets = assets,
                suggestedTitle = title,
            )
        }

    private fun importZipBytes(zipName: String, zipBytes: ByteArray): ImportedWebSource {
        val rawEntries = mutableListOf<WebAssetFile>()
        var totalBytes = 0L
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val clean = entry.name.replace("\\", "/").trimStart('/')
                    if (clean.isNotBlank() && !clean.contains("..") && !clean.startsWith("__MACOSX/")) {
                        val bytes = zis.readBytes()
                        totalBytes += bytes.size
                        if (totalBytes <= MAX_TOTAL_BYTES) {
                            rawEntries += WebAssetFile(clean, bytes)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        // Flatten single wrapper directory (e.g. "dist/index.html" -> "index.html")
        val normalized = flattenSingleTopFolderIfNeeded(rawEntries)
        val entryFile = findEntryHtml(normalized)
            ?: error("No index.html found inside $zipName")
        val title = normalized.firstOrNull { it.relativePath == entryFile }
            ?.let { extractHtmlTitle(String(it.bytes, StandardCharsets.UTF_8)) }

        return ImportedWebSource(
            sourceLabel = "$zipName (${normalized.size} files)",
            entryFile = entryFile,
            assets = normalized,
            suggestedTitle = title,
        )
    }

    private fun flattenSingleTopFolderIfNeeded(files: List<WebAssetFile>): List<WebAssetFile> {
        if (files.any { !it.relativePath.contains('/') }) return files
        val topFolders = files.map { it.relativePath.substringBefore('/') }.distinct()
        if (topFolders.size == 1) {
            val prefix = topFolders.first() + "/"
            return files.map { it.copy(relativePath = it.relativePath.removePrefix(prefix)) }
        }
        return files
    }

    private fun findEntryHtml(files: List<WebAssetFile>): String? {
        return files.firstOrNull { it.relativePath.equals("index.html", ignoreCase = true) }?.relativePath
            ?: files.firstOrNull { it.relativePath.endsWith("/index.html", ignoreCase = true) }?.relativePath
            ?: files.firstOrNull {
                it.relativePath.endsWith(".html", ignoreCase = true) ||
                    it.relativePath.endsWith(".htm", ignoreCase = true)
            }?.relativePath
    }

    fun extractHtmlTitle(html: String): String? {
        val regex = Regex("<title[^>]*>\\s*([^<]{1,60})\\s*</title>", RegexOption.IGNORE_CASE)
        return regex.find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun readUriBytes(resolver: ContentResolver, uri: Uri): ByteArray {
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Unable to read selected file")
        if (bytes.size > MAX_FILE_BYTES) {
            error("File exceeds 25 MB limit")
        }
        return bytes
    }
}
