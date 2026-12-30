package com.example.core

/**
 * Known failure categories when opening or validating a global-metadata.dat file.
 */
enum class MetadataErrorReason {
    EMPTY_OR_TOO_SMALL,
    INVALID_MAGIC_OR_ENCRYPTED,
    UNSUPPORTED_VERSION,
    CORRUPTED_HEADER,
    CORRUPTED_TABLES,
    APK_METADATA_NOT_FOUND,
    IO_ERROR
}

/**
 * Typed exception raised by [MetadataParser] and [ApkMetadataExtractor]
 * with a user-facing Persian explanation.
 */
class MetadataParseException(
    val reason: MetadataErrorReason,
    val persianMessage: String,
    val detectedMagic: UInt? = null,
    val detectedVersion: Int? = null,
    cause: Throwable? = null
) : Exception(persianMessage, cause)

enum class LoadedFileSource {
    DAT_FILE,
    APK_EXTRACTED
}

/**
 * Describes a single `(offset, size)` pair (v24..v31) or `(offset, size, count)` triple (v39)
 * table entry inside the IL2CPP header.
 */
data class MetadataTableInfo(
    val index: Int,
    val label: String,
    val key: String,
    val offset: Int,
    val size: Int,
    val isValid: Boolean,
    val count: Int? = null
)

/**
 * Parsed metadata header including magic, version, and all discovered tables.
 */
data class MetadataHeader(
    val sanity: UInt,
    val version: Int,
    val headerSize: Int,
    val fileSize: Int,
    val tables: List<MetadataTableInfo>,
    val stringLiteralOffset: Int,
    val stringLiteralSize: Int,
    val stringLiteralDataOffset: Int,
    val stringLiteralDataSize: Int,
    val stringOffset: Int,
    val stringSize: Int,
    val methodsOffset: Int,
    val methodsSize: Int,
    val fieldsOffset: Int,
    val fieldsSize: Int,
    val typeDefinitionsOffset: Int,
    val typeDefinitionsSize: Int,
    val usesTripleHeader: Boolean = false
) {
    val descriptorSize: Int
        get() = if (usesTripleHeader) 12 else 8
}

/**
 * A string literal entry decoded from the stringLiteral and stringLiteralData tables.
 */
data class StringLiteralItem(
    val index: Int,
    val dataIndex: Int,
    val originalByteLength: Int,
    val originalText: String,
    val sharedAliasCount: Int = 1
) {
    val absoluteDataOffset: Int
        get() = dataIndex
}

/**
 * A class/struct/enum/interface entry decoded from typeDefinitions.
 */
data class TypeDefinitionItem(
    val index: Int,
    val name: String,
    val namespace: String
) {
    val fullName: String
        get() = if (namespace.isBlank()) name else "$namespace.$name"
}

/**
 * A method entry decoded from methods table.
 */
data class MethodDefinitionItem(
    val index: Int,
    val name: String,
    val declaringTypeIndex: Int,
    val declaringTypeName: String
)

/**
 * A field entry decoded from fields table.
 */
data class FieldDefinitionItem(
    val index: Int,
    val name: String,
    val typeIndex: Int
)

/**
 * Complete parsed representation of a loaded global-metadata.dat file.
 * Keeps the raw immutable byte array so edits are applied non-destructively on a copy.
 */
class ParsedMetadata(
    val fileName: String,
    val source: LoadedFileSource,
    val originalBytes: ByteArray,
    val header: MetadataHeader,
    val stringLiterals: List<StringLiteralItem>,
    val typeDefinitions: List<TypeDefinitionItem>,
    val methods: List<MethodDefinitionItem>,
    val fields: List<FieldDefinitionItem>,
    val typeDefStride: Int,
    val methodStride: Int,
    val fieldStride: Int,
    val backupPath: String? = null
)

/**
 * Result of checking a pending edit's UTF-8 byte budget.
 */
data class PendingEditValidation(
    val originalBytesLength: Int,
    val newBytesLength: Int,
    val remainingBytes: Int,
    val isAllowed: Boolean
)

/**
 * Verification report produced before writing an edited file to storage.
 */
data class IntegrityReport(
    val isValid: Boolean,
    val magicValid: Boolean,
    val versionValid: Boolean,
    val sizePreserved: Boolean,
    val tablesInBounds: Boolean,
    val literalsInBounds: Boolean,
    val appliedEditCount: Int,
    val issues: List<String>
)

/**
 * Metadata about an internally stored backup file.
 */
data class BackupEntry(
    val fileName: String,
    val absolutePath: String,
    val sizeBytes: Long,
    val createdAtMillis: Long
)
