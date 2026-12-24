package com.example

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.net.URLDecoder

data class WorkspaceEntry(
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long
)

/**
 * Manages the app-private static web hosting directory (filesDir/workspace/www/)
 * with strict path confinement to block traversal outside the web root.
 */
object WebWorkspaceManager {
    private const val MAX_TEXT_BYTES = 262_144
    private const val MAX_IMPORT_BYTES = 5 * 1024 * 1024L

    private val _filesRevision = MutableStateFlow(0)
    val filesRevision: StateFlow<Int> = _filesRevision.asStateFlow()

    fun getWebRoot(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "workspace/www")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    @Synchronized
    fun ensureInitialized(context: Context) {
        val root = getWebRoot(context)
        val indexFile = File(root, "index.html")
        if (!indexFile.exists()) {
            val nodeName = NodeTokenManager.getNodeName(context).ifBlank { "ider-vps" }
            val safeNodeName = escapeHtml(nodeName)
            val defaultHtml = """
                <!DOCTYPE html>
                <html lang="id">
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1" />
                  <title>$safeNodeName — Local Web Server</title>
                  <style>
                    body { font-family: system-ui, sans-serif; margin: 0; min-height: 100vh; display: grid; place-items: center; background: #0f172a; color: #f8fafc; padding: 24px; }
                    .card { max-width: 520px; width: 100%; background: #1e293b; border-radius: 20px; padding: 28px; box-shadow: 0 20px 40px rgba(0,0,0,0.35); }
                    .badge { display: inline-block; background: #10b981; color: #052e16; font-weight: 700; font-size: 12px; padding: 4px 12px; border-radius: 999px; margin-bottom: 12px; }
                    h1 { margin: 0 0 8px; font-size: 24px; }
                    p { color: #cbd5e1; line-height: 1.6; margin: 0 0 12px; }
                    code { background: #0f172a; padding: 2px 6px; border-radius: 6px; color: #38bdf8; }
                  </style>
                </head>
                <body>
                  <div class="card">
                    <div class="badge">ONLINE</div>
                    <h1>Server HP Aktif</h1>
                    <p>Halaman ini disajikan langsung dari perangkat Android <code>$safeNodeName</code> tanpa Termux dan tanpa root.</p>
                    <p>Ubah atau tambahkan file HTML/CSS/JS melalui tab <strong>Files &amp; DB</strong> di aplikasi, atau gunakan perintah <code>write</code> di tab <strong>Console</strong>.</p>
                  </div>
                </body>
                </html>
            """.trimIndent()
            runCatching { indexFile.writeText(defaultHtml, Charsets.UTF_8) }
        }
    }

    /**
     * Resolves a relative path safely inside www/. Returns null if traversal or invalid.
     */
    fun resolveSafePath(context: Context, rawPath: String): File? {
        val root = getWebRoot(context)
        val rootCanonical = runCatching { root.canonicalFile }.getOrNull() ?: return null
        val decoded = runCatching { URLDecoder.decode(rawPath, "UTF-8") }.getOrDefault(rawPath)
        val cleaned = decoded
            .replace('\\', '/')
            .trim()
            .trimStart('/')
        if (cleaned.contains('\u0000')) return null
        if (cleaned.isEmpty()) return rootCanonical

        val candidate = File(rootCanonical, cleaned)
        val candidateCanonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        val rootPath = rootCanonical.path
        val candidatePath = candidateCanonical.path
        if (candidatePath != rootPath && !candidatePath.startsWith(rootPath + File.separator)) {
            return null
        }
        return candidateCanonical
    }

    fun resolveWebRequestFile(context: Context, requestSubPath: String): File? {
        ensureInitialized(context)
        val target = resolveSafePath(context, requestSubPath) ?: return null
        return if (target.isDirectory) {
            val index = File(target, "index.html")
            if (index.exists() && index.isFile) index else null
        } else if (target.exists() && target.isFile) {
            target
        } else {
            null
        }
    }

    fun listEntries(context: Context, subDir: String = ""): List<WorkspaceEntry> {
        ensureInitialized(context)
        val root = getWebRoot(context).canonicalFile
        val dir = resolveSafePath(context, subDir) ?: return emptyList()
        if (!dir.exists() || !dir.isDirectory) return emptyList()

        return (dir.listFiles() ?: emptyArray())
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            .mapNotNull { file ->
                val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return@mapNotNull null
                val rel = canonical.path.removePrefix(root.path).trimStart(File.separatorChar)
                    .replace(File.separatorChar, '/')
                WorkspaceEntry(
                    relativePath = rel,
                    name = file.name,
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isFile) file.length() else 0L,
                    lastModified = file.lastModified()
                )
            }
    }

    fun listAllFilesRecursive(context: Context): List<WorkspaceEntry> {
        ensureInitialized(context)
        val root = getWebRoot(context).canonicalFile
        val result = mutableListOf<WorkspaceEntry>()
        root.walkTopDown().maxDepth(4).forEach { file ->
            if (file == root) return@forEach
            val rel = file.path.removePrefix(root.path).trimStart(File.separatorChar)
                .replace(File.separatorChar, '/')
            result.add(
                WorkspaceEntry(
                    relativePath = rel,
                    name = file.name,
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isFile) file.length() else 0L,
                    lastModified = file.lastModified()
                )
            )
        }
        return result.sortedWith(compareByDescending<WorkspaceEntry> { it.isDirectory }.thenBy { it.relativePath.lowercase() })
    }

    fun countFiles(context: Context): Int = listAllFilesRecursive(context).count { !it.isDirectory }

    fun readTextFile(context: Context, relativePath: String): Result<String> {
        val target = resolveSafePath(context, relativePath)
            ?: return Result.failure(IllegalArgumentException("Path file tidak valid."))
        if (!target.exists() || !target.isFile) {
            return Result.failure(IllegalArgumentException("File '$relativePath' tidak ditemukan."))
        }
        if (target.length() > MAX_TEXT_BYTES) {
            return Result.failure(IllegalArgumentException("File terlalu besar untuk editor teks (maks 256KB)."))
        }
        return runCatching { target.readText(Charsets.UTF_8) }
    }

    fun writeTextFile(context: Context, relativePath: String, content: String): Result<WorkspaceEntry> {
        val cleaned = relativePath.trim().trimStart('/')
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Nama file tidak boleh kosong."))
        }
        val contentBytes = content.toByteArray(Charsets.UTF_8)
        if (contentBytes.size > MAX_TEXT_BYTES) {
            return Result.failure(IllegalArgumentException("Isi file melebihi batas 256KB."))
        }
        val root = getWebRoot(context).canonicalFile
        val target = resolveSafePath(context, cleaned)
            ?: return Result.failure(IllegalArgumentException("Path file tidak valid."))
        if (target == root || target.isDirectory) {
            return Result.failure(IllegalArgumentException("Path mengarah ke folder, bukan file."))
        }
        return runCatching {
            target.parentFile?.mkdirs()
            target.writeBytes(contentBytes)
            bumpRevision()
            val rel = target.path.removePrefix(root.path).trimStart(File.separatorChar)
                .replace(File.separatorChar, '/')
            WorkspaceEntry(rel, target.name, false, target.length(), target.lastModified())
        }
    }

    fun makeDirectory(context: Context, relativePath: String): Result<Unit> {
        val cleaned = relativePath.trim().trimStart('/')
        if (cleaned.isEmpty()) return Result.failure(IllegalArgumentException("Nama folder tidak boleh kosong."))
        val target = resolveSafePath(context, cleaned)
            ?: return Result.failure(IllegalArgumentException("Path folder tidak valid."))
        if (target.exists() && !target.isDirectory) {
            return Result.failure(IllegalArgumentException("Sudah ada file dengan nama yang sama."))
        }
        return runCatching {
            target.mkdirs()
            bumpRevision()
        }
    }

    fun deleteEntry(context: Context, relativePath: String): Result<Unit> {
        val root = getWebRoot(context).canonicalFile
        val target = resolveSafePath(context, relativePath)
            ?: return Result.failure(IllegalArgumentException("Path tidak valid."))
        if (target == root) {
            return Result.failure(IllegalArgumentException("Folder utama tidak dapat dihapus."))
        }
        if (!target.exists()) {
            return Result.failure(IllegalArgumentException("File atau folder tidak ditemukan."))
        }
        return runCatching {
            val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
            if (!ok) error("Gagal menghapus '$relativePath'.")
            bumpRevision()
        }
    }

    /**
     * Imports a user-selected file via Android SAF (zero broad storage permissions).
     */
    fun importFromUri(context: Context, uri: Uri): Result<WorkspaceEntry> {
        ensureInitialized(context)
        val rawName = resolveDisplayName(context, uri) ?: "imported_file.txt"
        val safeName = sanitizeFileName(rawName)
        return runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0L
                while (true) {
                    val read = input.read(chunk)
                    if (read == -1) break
                    total += read
                    if (total > MAX_IMPORT_BYTES) {
                        throw IllegalArgumentException("Ukuran file melebihi batas 5MB.")
                    }
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            } ?: throw IllegalArgumentException("Gagal membaca file yang dipilih.")

            val root = getWebRoot(context).canonicalFile
            val target = resolveSafePath(context, safeName)
                ?: throw IllegalArgumentException("Nama file tidak valid.")
            target.writeBytes(bytes)
            bumpRevision()
            WorkspaceEntry(safeName, target.name, false, target.length(), target.lastModified())
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun sanitizeFileName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.')
        return base.ifEmpty { "file_${System.currentTimeMillis()}.txt" }.take(80)
    }

    fun getMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "txt", "md", "log", "csv" -> "text/plain; charset=utf-8"
            "xml" -> "application/xml; charset=utf-8"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "ico" -> "image/x-icon"
            "woff2" -> "font/woff2"
            else -> "application/octet-stream"
        }
    }

    fun escapeHtml(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    private fun bumpRevision() {
        _filesRevision.value = _filesRevision.value + 1
    }
}
