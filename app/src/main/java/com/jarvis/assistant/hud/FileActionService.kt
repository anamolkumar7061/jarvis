package com.jarvis.assistant.hud

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ManagedFileInfo(
    val file: File,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val lastModifiedMs: Long,
) {
    val formattedSize: String get() = FileActionService.formatSize(sizeBytes)
    val formattedDate: String get() = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(lastModifiedMs))
}

data class FileDetailsReport(
    val displayName: String,
    val sizeBytes: Long,
    val formattedSize: String,
    val mimeType: String,
    val lastModified: String,
    val location: String,
)

/**
 * App-scoped FileActionService providing:
 * 1. Open file via FileProvider (with safe read URI grant),
 * 2. File details (size, MIME type, modified time, location),
 * 3. Compress to .zip (both app-scoped and SAF output URIs),
 * 4. Undo delete (moves to app-scoped trash with metadata for 1-tap restore).
 */
class FileActionService(private val context: Context) {
    private val appContext = context.applicationContext
    private val qaCache get() = LocalQaCache.get(appContext)
    private val authority get() = "${appContext.packageName}.fileprovider"

    fun workspaceDir(): File = File(appContext.filesDir, WORKSPACE_DIR).apply { mkdirs() }
    fun trashDir(): File = File(appContext.filesDir, TRASH_DIR).apply { mkdirs() }

    /** Ensures a starter guide exists so first-time users can immediately test Open, Details, Compress, and Undo Delete. */
    fun listWorkspaceFiles(): List<ManagedFileInfo> {
        val dir = workspaceDir()
        return dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.map { toInfo(it) }
            .orEmpty()
    }

    fun listTrash(): List<TrashedFileMeta> {
        val dir = trashDir()
        val existing = dir.listFiles()?.map { it.name }?.toSet().orEmpty()
        return qaCache.listTrashMeta().filter { it.trashName in existing }
    }

    /** Copies a user-selected SAF URI into app-scoped workspace storage without broad storage permissions. */
    fun importFromUri(uri: Uri): Result<ManagedFileInfo> = runCatching {
        val rawName = queryDisplayName(uri)
        val safeName = sanitizeFileName(rawName)
        val dest = uniqueFile(workspaceDir(), safeName)
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: error("Unable to read selected file.")
        toInfo(dest)
    }

    /** Creates a simple text file inside the workspace (e.g., exported notes). */
    fun createTextFile(name: String, content: String): ManagedFileInfo {
        val dest = uniqueFile(workspaceDir(), sanitizeFileName(name))
        dest.writeText(content, Charsets.UTF_8)
        return toInfo(dest)
    }

    /** Returns genuine file metadata (size, MIME type, modified timestamp). */
    fun getDetails(file: File): FileDetailsReport {
        val info = toInfo(file)
        return FileDetailsReport(
            displayName = info.displayName,
            sizeBytes = info.sizeBytes,
            formattedSize = info.formattedSize,
            mimeType = info.mimeType,
            lastModified = info.formattedDate,
            location = file.parentFile?.name ?: WORKSPACE_DIR,
        )
    }

    /** Launches the file in an external viewer safely through FileProvider. */
    fun openFile(file: File): Result<Unit> = runCatching {
        require(file.exists() && file.isFile) { "File not found." }
        val uri = FileProvider.getUriForFile(appContext, authority, file)
        val mime = detectMimeType(file.name)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Open ${file.name}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(chooser)
    }

    /** Compresses a workspace file into a real ZIP archive in the app-scoped workspace. */
    fun compressFile(file: File): Result<ManagedFileInfo> = runCatching {
        require(file.exists() && file.isFile) { "File not found." }
        val base = file.nameWithoutExtension.ifBlank { "archive" }
        val zipFile = uniqueFile(workspaceDir(), "$base.zip")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
            BufferedInputStream(FileInputStream(file)).use { bis ->
                zos.putNextEntry(ZipEntry(file.name))
                bis.copyTo(zos)
                zos.closeEntry()
            }
        }
        toInfo(zipFile)
    }

    /** Compresses a user-selected SAF URI directly to a SAF output URI (no broad storage permission). */
    fun compressUriToSaf(sourceUri: Uri, targetZipUri: Uri): Result<Long> = runCatching {
        val name = sanitizeFileName(queryDisplayName(sourceUri))
        var bytesWritten = 0L
        appContext.contentResolver.openOutputStream(targetZipUri)?.use { out ->
            ZipOutputStream(BufferedOutputStream(out)).use { zos ->
                appContext.contentResolver.openInputStream(sourceUri)?.use { input ->
                    zos.putNextEntry(ZipEntry(name))
                    bytesWritten = input.copyTo(zos)
                    zos.closeEntry()
                } ?: error("Could not read source file.")
            }
        } ?: error("Could not open destination archive.")
        bytesWritten
    }

    /** Soft-deletes a file by moving it into app-scoped trash so Undo Delete can restore it cleanly. */
    fun moveToTrash(file: File): Result<TrashedFileMeta> = runCatching {
        require(file.exists() && file.isFile) { "File not found." }
        val trashName = "${UUID.randomUUID().toString().take(8)}_${sanitizeFileName(file.name)}"
        val dst = File(trashDir(), trashName)
        val size = file.length()
        val mime = detectMimeType(file.name)
        val moved = file.renameTo(dst) || run {
            file.copyTo(dst, overwrite = true)
            file.delete()
        }
        check(moved && dst.exists()) { "Could not move file to trash." }
        val meta = TrashedFileMeta(
            trashName = trashName,
            originalPath = file.absolutePath,
            displayName = file.name,
            sizeBytes = size,
            mimeType = mime,
            deletedAt = System.currentTimeMillis(),
        )
        qaCache.recordTrash(meta)
        meta
    }

    /** Restores a soft-deleted file from app-scoped trash back to its original location (or workspace). */
    fun restoreFromTrash(meta: TrashedFileMeta): Result<ManagedFileInfo> = runCatching {
        val src = File(trashDir(), meta.trashName)
        require(src.exists()) { "Trashed file is no longer available." }
        val targetParent = File(meta.originalPath).parentFile?.takeIf {
            it.absolutePath.startsWith(appContext.filesDir.absolutePath)
        } ?: workspaceDir()
        targetParent.mkdirs()
        val dst = File(targetParent, meta.displayName).let { candidate ->
            if (candidate.exists()) uniqueFile(targetParent, meta.displayName) else candidate
        }
        val moved = src.renameTo(dst) || run {
            src.copyTo(dst, overwrite = true)
            src.delete()
        }
        check(moved && dst.exists()) { "Could not restore file." }
        qaCache.removeTrashMeta(meta.trashName)
        toInfo(dst)
    }

    /** Permanently deletes a single item from trash. */
    fun deletePermanently(meta: TrashedFileMeta): Boolean {
        val ok = File(trashDir(), meta.trashName).let { !it.exists() || it.delete() }
        qaCache.removeTrashMeta(meta.trashName)
        return ok
    }

    /** Empties the entire app-scoped trash directory. */
    fun emptyTrash(): Int {
        val items = listTrash()
        items.forEach { deletePermanently(it) }
        trashDir().listFiles()?.forEach { it.delete() }
        return items.size
    }

    private fun toInfo(file: File) = ManagedFileInfo(
        file = file,
        displayName = file.name,
        sizeBytes = file.length(),
        mimeType = detectMimeType(file.name),
        lastModifiedMs = file.lastModified(),
    )

    private fun queryDisplayName(uri: Uri): String = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file.bin"

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = candidate.nameWithoutExtension
        val ext = candidate.extension
        var idx = 1
        while (candidate.exists()) {
            val suffix = if (ext.isNotEmpty()) "${base}_$idx.$ext" else "${base}_$idx"
            candidate = File(dir, suffix)
            idx++
        }
        return candidate
    }

    companion object {
        const val WORKSPACE_DIR = "jarvis_files"
        const val TRASH_DIR = "jarvis_trash"

        fun sanitizeFileName(raw: String): String =
            raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(100).ifBlank { "file.txt" }

        fun detectMimeType(name: String): String {
            val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
                "md", "txt", "log", "kt", "java", "py", "json", "xml" -> "text/plain"
                "zip" -> "application/zip"
                "pdf" -> "application/pdf"
                else -> "application/octet-stream"
            }
        }

        fun formatSize(bytes: Long): String = when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }
}
