package com.flame26.vaultzero.core.storage

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

class TempStorageService(
    private val context: Context,
    private val customTempDir: File? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    companion object {
        /**
         * Maximum `.vzbackup` payload size (50 MiB). Protects mobile memory from
         * uncontrolled allocations when reading untrusted or accidentally selected files,
         * while comfortably supporting backups containing tens of thousands of records.
         */
        const val MAX_BACKUP_SIZE_BYTES: Long = 50L * 1024L * 1024L
        private const val STREAM_BUFFER_SIZE = 8192
    }

    suspend fun readTextBounded(
        uri: Uri,
        maxBytes: Long = MAX_BACKUP_SIZE_BYTES
    ): String = withContext(ioDispatcher) {
        val resolver = context.contentResolver
        val declaredSize = try {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        } catch (_: Exception) {
            -1L
        }
        val maxMb = maxBytes / (1024L * 1024L)
        if (declaredSize > maxBytes) {
            throw IllegalArgumentException(
                "Backup file exceeds maximum supported size of $maxMb MB."
            )
        }

        val input = resolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Could not open selected backup file.")

        input.use { stream ->
            readStreamBoundedUtf8(stream, maxBytes)
        }
    }

    fun readStreamBoundedUtf8(
        input: InputStream,
        maxBytes: Long = MAX_BACKUP_SIZE_BYTES
    ): String {
        val maxMb = maxBytes / (1024L * 1024L)
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        val out = ByteArrayOutputStream()
        var totalRead = 0L

        while (true) {
            val bytesRead = input.read(buffer)
            if (bytesRead <= 0) break

            for (i in 0 until bytesRead) {
                if (buffer[i] == 0.toByte()) {
                    throw IllegalArgumentException("Selected file is binary and not a valid text backup.")
                }
            }

            totalRead += bytesRead
            if (totalRead > maxBytes) {
                throw IllegalArgumentException(
                    "Backup file exceeds maximum supported size of $maxMb MB."
                )
            }
            out.write(buffer, 0, bytesRead)
        }

        return String(out.toByteArray(), Charsets.UTF_8)
    }
    fun getTempDir(): File {
        val dir = customTempDir ?: File(context.cacheDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun createTempFile(name: String): File {
        val dir = getTempDir()
        if (!dir.exists()) dir.mkdirs()
        return File(dir, name)
    }

    fun createImportTempFile(extension: String): File {
        val dir = getTempDir()
        if (!dir.exists()) dir.mkdirs()
        val ext = if (extension.startsWith(".")) extension else ".$extension"
        return File.createTempFile("import_", ext, dir)
    }

    suspend fun copyUriToImportTempFile(uri: Uri, extension: String): File? = withContext(Dispatchers.IO) {
        val tempFile = createImportTempFile(extension)
        try {
            val stream = context.contentResolver.openInputStream(uri)
            if (stream == null) {
                tempFile.delete()
                return@withContext null
            }
            stream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            }
            tempFile
        } catch (_: Exception) {
            tempFile.delete()
            null
        }
    }

    fun isVaultZeroTempFile(file: File): Boolean {
        if (!file.isFile) return false
        val name = file.name
        return (name.startsWith("vault_zero_") && (name.endsWith(".xlsx") || name.endsWith(".csv"))) ||
            name.startsWith("import_") ||
            name.endsWith(".tmp")
    }

    suspend fun deleteTempFile(file: File?) = withContext(Dispatchers.IO) {
        if (file == null) return@withContext
        try {
            if (file.exists()) {
                file.delete()
            }
        } catch (_: Exception) {}
    }

    suspend fun pruneStaleExportFiles(
        maxAgeMillis: Long = 24 * 60 * 60 * 1000L, // 24 hours
        maxBytesBudget: Long = 50 * 1024 * 1024L // 50 MB
    ): Long = withContext(Dispatchers.IO) {
        var bytesReclaimed = 0L
        try {
            val tempDir = getTempDir()
            if (!tempDir.exists()) return@withContext 0L

            val now = System.currentTimeMillis()
            val files = tempDir.listFiles() ?: return@withContext 0L

            val exportFiles = files.filter { file ->
                isVaultZeroTempFile(file)
            }.sortedBy { it.lastModified() }

            var currentTotalBytes = exportFiles.sumOf { it.length() }

            for (file in exportFiles) {
                val age = now - file.lastModified()
                val isExpired = age > maxAgeMillis
                val isOverBudget = currentTotalBytes > maxBytesBudget

                if (isExpired || isOverBudget) {
                    val size = file.length()
                    if (file.delete()) {
                        bytesReclaimed += size
                        currentTotalBytes -= size
                    }
                }
            }

            // Also sweep any orphaned import_* temp files previously placed in cacheDir root.
            if (customTempDir == null) {
                val rootFiles = context.cacheDir.listFiles().orEmpty()
                for (file in rootFiles) {
                    if (file.isFile && file.name.startsWith("import_") && (now - file.lastModified()) > maxAgeMillis) {
                        val size = file.length()
                        if (file.delete()) {
                            bytesReclaimed += size
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        bytesReclaimed
    }

    suspend fun getTempStorageFootprintBytes(): Long = withContext(Dispatchers.IO) {
        var totalBytes = 0L
        try {
            val tempDir = getTempDir()
            if (!tempDir.exists()) return@withContext 0L

            val files = tempDir.listFiles() ?: return@withContext 0L
            for (file in files) {
                if (isVaultZeroTempFile(file)) {
                    totalBytes += file.length()
                }
            }
        } catch (_: Exception) {}
        totalBytes
    }
}
