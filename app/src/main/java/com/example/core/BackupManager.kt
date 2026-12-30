package com.example.core

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Stores immutable backups of original loaded metadata files in internal app storage
 * so the user's original data is always preserved and recoverable.
 */
class BackupManager(context: Context) {

    private val backupDir = File(context.filesDir, "backups").apply {
        if (!exists()) mkdirs()
    }

    fun createBackup(originalFileName: String, originalBytes: ByteArray): BackupEntry {
        val safeBase = originalFileName
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(48)
            .ifBlank { "global-metadata" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val target = File(backupDir, "${stamp}_${safeBase}.bak")
        target.writeBytes(originalBytes)
        trimOldBackups()
        return BackupEntry(
            fileName = target.name,
            absolutePath = target.absolutePath,
            sizeBytes = target.length(),
            createdAtMillis = target.lastModified()
        )
    }

    fun listBackups(): List<BackupEntry> {
        val files = backupDir.listFiles { f -> f.isFile && f.name.endsWith(".bak") } ?: return emptyList()
        return files
            .sortedByDescending { it.lastModified() }
            .map {
                BackupEntry(
                    fileName = it.name,
                    absolutePath = it.absolutePath,
                    sizeBytes = it.length(),
                    createdAtMillis = it.lastModified()
                )
            }
    }

    fun readBackupBytes(path: String): ByteArray {
        val file = File(path)
        require(file.exists() && file.canonicalPath.startsWith(backupDir.canonicalPath)) {
            "فایل پشتیبان یافت نشد."
        }
        return file.readBytes()
    }

    private fun trimOldBackups(maxCount: Int = 10) {
        val files = backupDir.listFiles { f -> f.isFile && f.name.endsWith(".bak") } ?: return
        if (files.size <= maxCount) return
        files.sortedByDescending { it.lastModified() }
            .drop(maxCount)
            .forEach { runCatching { it.delete() } }
    }
}
