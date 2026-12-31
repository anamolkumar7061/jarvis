package com.jarvis.assistant.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

/** Extracted content & honest metadata from a user-selected SAF file. */
data class ParsedFile(
    val displayName: String,
    val extension: String,
    val sizeBytes: Long,
    val text: String,
    val isCode: Boolean,
    val note: String = "",
)

data class CodeSummary(
    val lines: Int,
    val nonEmptyLines: Int,
    val declarations: List<String>,
    val todoCount: Int,
)

/**
 * Zero-permission file intelligence engine working exclusively on user-selected SAF URIs.
 * Supports TXT, MD, JSON, XML, CSV, Kotlin/Java/Python/JS/TS/SQL code, DOCX (real zip XML extraction),
 * and best-effort uncompressed text extraction from PDFs (honestly flags scanned/compressed PDFs).
 */
object FileIntelligence {
    private val codeExtensions = setOf("kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "xml", "json", "sql", "sh", "gradle", "c", "cpp", "rs", "go", "html", "css", "yml", "yaml")
    private const val MAX_READ_BYTES = 2 * 1024 * 1024 // 2 MB cap keeps 4 GB RAM devices safe.

    fun readUri(context: Context, uri: Uri): ParsedFile {
        val name = queryName(context, uri)
        val ext = name.substringAfterLast('.', "").lowercase()
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            input.readBytes().let { if (it.size > MAX_READ_BYTES) it.copyOf(MAX_READ_BYTES) else it }
        } ?: error("Could not open selected file.")

        return parseBytes(name, ext, bytes)
    }

    fun parseBytes(name: String, ext: String, bytes: ByteArray): ParsedFile {
        val cleanExt = ext.lowercase()
        return when (cleanExt) {
            "docx" -> {
                val extracted = extractDocxText(bytes)
                ParsedFile(
                    displayName = name,
                    extension = cleanExt,
                    sizeBytes = bytes.size.toLong(),
                    text = extracted,
                    isCode = false,
                    note = if (extracted.isBlank()) "DOCX contained no readable body text." else "Extracted from DOCX word/document.xml",
                )
            }
            "pdf" -> {
                val extracted = extractPdfTextHeuristic(bytes)
                ParsedFile(
                    displayName = name,
                    extension = cleanExt,
                    sizeBytes = bytes.size.toLong(),
                    text = extracted,
                    isCode = false,
                    note = if (extracted.isBlank()) {
                        "This PDF appears compressed or scanned. For full OCR/PDF rendering, share copied text or use a vision-capable AI model."
                    } else "Extracted readable text streams from PDF.",
                )
            }
            "png", "jpg", "jpeg", "webp", "gif" -> ParsedFile(
                displayName = name,
                extension = cleanExt,
                sizeBytes = bytes.size.toLong(),
                text = "",
                isCode = false,
                note = "Image file (${bytes.size / 1024} KB). Visual analysis requires a vision-capable AI model.",
            )
            else -> {
                val content = String(bytes, StandardCharsets.UTF_8)
                ParsedFile(
                    displayName = name,
                    extension = cleanExt,
                    sizeBytes = bytes.size.toLong(),
                    text = content,
                    isCode = cleanExt in codeExtensions,
                    note = if (bytes.size >= MAX_READ_BYTES) "Truncated at 2 MB to protect RAM." else "",
                )
            }
        }
    }

    fun extractDocxText(bytes: ByteArray): String = runCatching {
        val zip = ZipInputStream(ByteArrayInputStream(bytes))
        var entry = zip.nextEntry
        while (entry != null) {
            if (entry.name == "word/document.xml") {
                val xml = String(zip.readBytes(), StandardCharsets.UTF_8)
                zip.close()
                return xml
                    .replace(Regex("</w:p>"), "\n")
                    .replace(Regex("<[^>]+>"), "")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace(Regex("\n{3,}"), "\n\n")
                    .trim()
            }
            entry = zip.nextEntry
        }
        zip.close()
        ""
    }.getOrDefault("")

    private fun extractPdfTextHeuristic(bytes: ByteArray): String {
        val raw = String(bytes, Charsets.ISO_8859_1)
        val regex = Regex("""\(([^()\\]{3,160})\)""")
        val chunks = regex.findAll(raw)
            .map { it.groupValues[1].trim() }
            .filter { s -> s.any { it.isLetterOrDigit() } && s.count { it.code in 32..126 } >= (s.length * 0.8).toInt() }
            .take(500)
            .toList()
        return chunks.joinToString(" ").trim()
    }

    fun searchLines(text: String, query: String, maxMatches: Int = 40): List<Pair<Int, String>> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return text.lineSequence()
            .mapIndexedNotNull { idx, line ->
                if (line.contains(q, ignoreCase = true)) (idx + 1) to line.trim() else null
            }
            .take(maxMatches)
            .toList()
    }

    fun analyzeCode(text: String): CodeSummary {
        val lines = text.lines()
        val declRegex = Regex("""^\s*(?:public|private|internal|protected|open|data|sealed|abstract|suspend|override|\s)*(?:class|interface|object|fun|def|function|CREATE TABLE)\s+([A-Za-z_][A-Za-z0-9_]*)""")
        val decls = lines.mapNotNull { declRegex.find(it)?.groupValues?.getOrNull(1) }.distinct().take(40)
        val todos = lines.count { it.contains("TODO", ignoreCase = true) || it.contains("FIXME", ignoreCase = true) }
        return CodeSummary(
            lines = lines.size,
            nonEmptyLines = lines.count { it.isNotBlank() },
            declarations = decls,
            todoCount = todos,
        )
    }

    fun buildLocalReport(file: ParsedFile): String = buildString {
        append("File Report — ${file.displayName}\n")
        append("Type: ${file.extension.uppercase().ifBlank { "TEXT" }} · Size: ${file.sizeBytes} bytes\n")
        if (file.note.isNotBlank()) append("Note: ${file.note}\n")
        if (file.text.isNotBlank()) {
            val words = file.text.split(Regex("\\s+")).count { it.isNotBlank() }
            append("Lines: ${file.text.lines().size} · Words: $words\n")
            if (file.isCode) {
                val cs = analyzeCode(file.text)
                append("Symbols found (${cs.declarations.size}): ${cs.declarations.take(15).joinToString(", ")}\n")
                append("TODO/FIXME items: ${cs.todoCount}\n")
            }
            append("\nPreview:\n${file.text.take(600)}")
        }
    }

    private fun queryName(context: Context, uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "document.txt"
}
