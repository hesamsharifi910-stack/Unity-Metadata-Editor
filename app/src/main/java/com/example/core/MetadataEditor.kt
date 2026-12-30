package com.example.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Performs safe, in-place string literal editing on a copy of the loaded
 * `global-metadata.dat` buffer and verifies structural integrity prior to saving.
 *
 * Stage 1 rule (versions 24..31 and 39): replacement text MUST be equal or shorter in UTF-8 bytes
 * than the original slot. Unused trailing bytes are zero-padded.
 * - For v24..v31: the `length` field in the stringLiteral table is also updated.
 * - For v39: the sentinel offset table is left strictly untouched so subsequent offsets never shift.
 */
class MetadataEditor {

    /**
     * Checks whether [newText] fits inside the original literal's UTF-8 byte budget.
     */
    fun validateEdit(item: StringLiteralItem, newText: String): PendingEditValidation {
        val newLength = newText.toByteArray(Charsets.UTF_8).size
        val remaining = item.originalByteLength - newLength
        return PendingEditValidation(
            originalBytesLength = item.originalByteLength,
            newBytesLength = newLength,
            remainingBytes = remaining,
            isAllowed = newLength <= item.originalByteLength
        )
    }

    /**
     * Builds a new byte array containing all edits applied to a copy of [metadata.originalBytes],
     * leaving [metadata.originalBytes] strictly untouched.
     */
    fun buildEditedBytes(
        metadata: ParsedMetadata,
        edits: Map<Int, String>
    ): ByteArray {
        val output = metadata.originalBytes.copyOf()
        val buffer = ByteBuffer.wrap(output).order(ByteOrder.LITTLE_ENDIAN)
        val header = metadata.header
        val isV39 = header.version == MetadataParser.VERSION_39

        for ((index, newText) in edits) {
            if (index !in metadata.stringLiterals.indices) continue
            val item = metadata.stringLiterals[index]
            val newBytes = newText.toByteArray(Charsets.UTF_8)
            if (newBytes.size > item.originalByteLength) {
                throw IllegalArgumentException(
                    "متن #$index از طول مجاز (${item.originalByteLength} بایت UTF-8) بلندتر است (${newBytes.size} بایت)."
                )
            }

            val dataStart = header.stringLiteralDataOffset + item.dataIndex
            // Copy replacement UTF-8 bytes
            System.arraycopy(newBytes, 0, output, dataStart, newBytes.size)
            // Zero-pad remaining slack bytes so stale characters cannot leak
            // and subsequent offsets in v39 remain completely unchanged
            val padStart = dataStart + newBytes.size
            val padEnd = dataStart + item.originalByteLength
            for (p in padStart until padEnd) {
                output[p] = 0
            }

            if (!isV39) {
                // Update length field in stringLiteral table for v24..v31
                val tableEntryPos = header.stringLiteralOffset + index * 8
                buffer.putInt(tableEntryPos, newBytes.size)

                // If another literal aliases the exact same dataIndex, keep its length consistent too
                if (item.sharedAliasCount > 1) {
                    for (other in metadata.stringLiterals) {
                        if (other.index != index && other.dataIndex == item.dataIndex) {
                            val otherEntryPos = header.stringLiteralOffset + other.index * 8
                            buffer.putInt(otherEntryPos, newBytes.size)
                        }
                    }
                }
            }
        }
        return output
    }

    /**
     * Runs structural integrity checks on [editedBytes] prior to writing to disk.
     */
    fun verifyIntegrity(
        metadata: ParsedMetadata,
        editedBytes: ByteArray,
        appliedEditCount: Int
    ): IntegrityReport {
        val issues = mutableListOf<String>()

        val sizePreserved = editedBytes.size == metadata.originalBytes.size
        if (!sizePreserved) {
            issues.add("اندازه فایل تغییر کرده است (${editedBytes.size} در برابر ${metadata.originalBytes.size}).")
        }

        val buffer = if (editedBytes.size >= 8) {
            ByteBuffer.wrap(editedBytes).order(ByteOrder.LITTLE_ENDIAN)
        } else {
            null
        }

        val magicValid = buffer != null && buffer.getInt(0).toUInt() == MetadataParser.MAGIC_NUMBER
        if (!magicValid) {
            issues.add("شناسه magic number در هدر فایل نامعتبر است.")
        }

        val version = buffer?.getInt(4)
        val versionValid = version != null &&
            version == metadata.header.version &&
            MetadataParser.isSupportedVersion(version)
        if (!versionValid) {
            issues.add("نسخه متادیتا در هدر تغییر کرده یا پشتیبانی نمی‌شود.")
        }

        val isV39 = metadata.header.usesTripleHeader
        val descSize = metadata.header.descriptorSize
        var tablesInBounds = true
        if (buffer != null) {
            for (table in metadata.header.tables) {
                val pos = 8 + table.index * descSize
                if (pos + descSize > editedBytes.size) {
                    tablesInBounds = false
                    issues.add("هدر جدول ${table.key} خارج از محدوده فایل است.")
                    break
                }
                val off = buffer.getInt(pos)
                val sz = buffer.getInt(pos + 4)
                val countOk = if (isV39) {
                    val cnt = buffer.getInt(pos + 8)
                    cnt == table.count && cnt >= 0
                } else {
                    true
                }
                if (!countOk || off != table.offset || sz != table.size || off < 0 || sz < 0 ||
                    off.toLong() + sz.toLong() > editedBytes.size.toLong()
                ) {
                    tablesInBounds = false
                    issues.add("محدوده جدول ${table.key} با ساختار اصلی هم‌خوانی ندارد.")
                    break
                }
            }
        } else {
            tablesInBounds = false
        }

        var literalsInBounds = true
        if (buffer != null && tablesInBounds) {
            if (isV39) {
                literalsInBounds = verifyStringLiteralOffsetsV39(metadata, editedBytes, buffer, issues)
            } else {
                val count = metadata.header.stringLiteralSize / 8
                val maxDataSize = metadata.header.stringLiteralDataSize.toLong()
                for (i in 0 until count) {
                    val pos = metadata.header.stringLiteralOffset + i * 8
                    val len = buffer.getInt(pos).toUInt().toLong()
                    val idx = buffer.getInt(pos + 4).toLong()
                    if (idx < 0 || len < 0 || idx + len > maxDataSize) {
                        literalsInBounds = false
                        issues.add("مدخل متن #$i پس از ویرایش از محدوده داده خارج شده است.")
                        break
                    }
                }
            }
        } else {
            literalsInBounds = false
        }

        return IntegrityReport(
            isValid = sizePreserved && magicValid && versionValid && tablesInBounds && literalsInBounds,
            magicValid = magicValid,
            versionValid = versionValid,
            sizePreserved = sizePreserved,
            tablesInBounds = tablesInBounds,
            literalsInBounds = literalsInBounds,
            appliedEditCount = appliedEditCount,
            issues = issues
        )
    }

    private fun verifyStringLiteralOffsetsV39(
        metadata: ParsedMetadata,
        editedBytes: ByteArray,
        buffer: ByteBuffer,
        issues: MutableList<String>
    ): Boolean {
        val header = metadata.header
        if (header.stringLiteralSize == 0) return true
        if (header.stringLiteralSize % 4 != 0) {
            issues.add("اندازه جدول stringLiteral در نسخه ۳۹ مضرب ۴ نیست.")
            return false
        }

        val tableStart = header.stringLiteralOffset
        val tableEnd = tableStart + header.stringLiteralSize
        if (tableEnd > editedBytes.size || tableEnd > metadata.originalBytes.size) {
            issues.add("جدول stringLiteral در نسخه ۳۹ خارج از محدوده فایل است.")
            return false
        }

        // Ensure no offset in the v39 sentinel table was shifted or modified.
        for (i in tableStart until tableEnd) {
            if (editedBytes[i] != metadata.originalBytes[i]) {
                issues.add("جدول آفست متن‌های نسخه ۳۹ تغییر کرده است و ساختار sentinel ایمن نیست.")
                return false
            }
        }

        val entryCount = header.stringLiteralSize / 4
        val maxDataSize = header.stringLiteralDataSize.toLong()
        var prevOffset = -1L
        for (i in 0 until entryCount) {
            val off = buffer.getInt(tableStart + i * 4).toUInt().toLong()
            if (off > maxDataSize || off < prevOffset) {
                issues.add("آفست مدخل #$i در جدول stringLiteral نسخه ۳۹ نامعتبر است.")
                return false
            }
            prevOffset = off
        }
        return true
    }

    /**
     * Generates a safe default output file name without reusing the original name.
     */
    fun suggestEditedFileName(originalName: String): String {
        val base = originalName.removeSuffix(".dat").ifBlank { "global-metadata" }
        return "${base}.edited.dat"
    }
}
