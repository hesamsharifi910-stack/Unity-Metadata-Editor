package com.example.core

import android.content.ContentResolver
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * Extracts `assets/bin/Data/Managed/Metadata/global-metadata.dat` directly from
 * a user-selected APK file using streaming ZIP I/O on-device.
 */
object ApkMetadataExtractor {

    const val METADATA_ENTRY_PATH = "assets/bin/Data/Managed/Metadata/global-metadata.dat"
    private const val MAX_METADATA_BYTES = 128L * 1024L * 1024L // 128 MB safety guard

    fun extractMetadataBytes(contentResolver: ContentResolver, apkUri: Uri): ByteArray {
        val inputStream = contentResolver.openInputStream(apkUri)
            ?: throw MetadataParseException(
                reason = MetadataErrorReason.IO_ERROR,
                persianMessage = "دسترسی به فایل APK انتخاب‌شده امکان‌پذیر نبود."
            )

        inputStream.use { raw ->
            ZipInputStream(raw.buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val normalized = entry.name.replace('\\', '/')
                    if (!entry.isDirectory && normalized.equals(METADATA_ENTRY_PATH, ignoreCase = true)) {
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val read = zip.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_METADATA_BYTES) {
                                throw MetadataParseException(
                                    reason = MetadataErrorReason.IO_ERROR,
                                    persianMessage = "حجم فایل متادیتای داخل APK از حد ایمن (۱۲۸ مگابایت) بیشتر است."
                                )
                            }
                            out.write(buffer, 0, read)
                        }
                        return out.toByteArray()
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }

        throw MetadataParseException(
            reason = MetadataErrorReason.APK_METADATA_NOT_FOUND,
            persianMessage = "فایل global-metadata.dat در مسیر $METADATA_ENTRY_PATH داخل این APK پیدا نشد. ممکن است بازی از IL2CPP استفاده نکند یا ساختار فایل محافظت شده باشد."
        )
    }
}
