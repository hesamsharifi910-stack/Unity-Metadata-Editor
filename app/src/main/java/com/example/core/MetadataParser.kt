package com.example.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Offline binary parser for Unity IL2CPP `global-metadata.dat` files (versions 24..31).
 *
 * Strictly read-only: rejects encrypted, obfuscated, corrupted, or unsupported files
 * with clear Persian error messages instead of attempting decryption.
 */
object MetadataParser {

    const val MAGIC_NUMBER: UInt = 0xFAB11BAFu
    const val MIN_SUPPORTED_VERSION = 24
    const val MAX_SUPPORTED_VERSION = 31

    // Standard header indices (consistent across Unity metadata v24..v31)
    private const val IDX_STRING_LITERAL = 0
    private const val IDX_STRING_LITERAL_DATA = 1
    private const val IDX_STRING = 2
    private const val IDX_EVENTS = 3
    private const val IDX_PROPERTIES = 4
    private const val IDX_METHODS = 5
    private const val IDX_PARAM_DEFAULTS = 6
    private const val IDX_FIELD_DEFAULTS = 7
    private const val IDX_DEFAULT_DATA = 8
    private const val IDX_FIELD_MARSHALED = 9
    private const val IDX_PARAMETERS = 10
    private const val IDX_FIELDS = 11
    private const val IDX_GENERIC_PARAMS = 12
    private const val IDX_GENERIC_CONSTRAINTS = 13
    private const val IDX_GENERIC_CONTAINERS = 14
    private const val IDX_NESTED_TYPES = 15
    private const val IDX_INTERFACES = 16
    private const val IDX_VTABLE_METHODS = 17
    private const val IDX_INTERFACE_OFFSETS = 18
    private const val IDX_TYPE_DEFINITIONS = 19

    private val TABLE_LABELS: List<Pair<String, String>> = listOf(
        "stringLiteral" to "اشاره‌گر متن‌ها",
        "stringLiteralData" to "داده متن‌ها",
        "string" to "رشته‌های شناسه",
        "events" to "رویدادها",
        "properties" to "ویژگی‌ها (Properties)",
        "methods" to "متدها",
        "parameterDefaultValues" to "مقادیر پیش‌فرض پارامتر",
        "fieldDefaultValues" to "مقادیر پیش‌فرض فیلد",
        "fieldAndParameterDefaultValueData" to "داده مقادیر پیش‌فرض",
        "fieldMarshaledSizes" to "اندازه Marshal فیلد",
        "parameters" to "پارامترها",
        "fields" to "فیلدها",
        "genericParameters" to "پارامترهای جنریک",
        "genericParameterConstraints" to "محدودیت‌های جنریک",
        "genericContainers" to "ظرف‌های جنریک",
        "nestedTypes" to "انواع تودرتو",
        "interfaces" to "اینترفیس‌ها",
        "vtableMethods" to "متدهای VTable",
        "interfaceOffsets" to "آفست اینترفیس‌ها",
        "typeDefinitions" to "تعریف کلاس‌ها و انواع",
        "images" to "تصاویر (Images)",
        "assemblies" to "اسمبلی‌ها",
        "fieldRefs" to "ارجاعات فیلد",
        "referencedAssemblies" to "اسمبلی‌های ارجاعی",
        "attributesInfo" to "اطلاعات Attribute",
        "attributeTypes" to "انواع Attribute",
        "unresolvedVirtualCallParameterTypes" to "پارامترهای فراخوانی مجازی",
        "unresolvedVirtualCallParameterRanges" to "بازه‌های فراخوانی مجازی",
        "windowsRuntimeTypeNames" to "نام‌های WinRT",
        "windowsRuntimeStrings" to "رشته‌های WinRT",
        "exportedTypeDefinitions" to "انواع صادرشده"
    )

    fun parse(
        bytes: ByteArray,
        fileName: String,
        source: LoadedFileSource,
        backupPath: String? = null
    ): ParsedMetadata {
        if (bytes.size < 256) {
            throw MetadataParseException(
                reason = MetadataErrorReason.EMPTY_OR_TOO_SMALL,
                persianMessage = "حجم فایل بسیار کم است (${bytes.size} بایت) و ساختار معتبر global-metadata.dat ندارد."
            )
        }

        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val sanity = buffer.getInt(0).toUInt()
        if (sanity != MAGIC_NUMBER) {
            val hex = "0x" + sanity.toString(16).uppercase().padStart(8, '0')
            throw MetadataParseException(
                reason = MetadataErrorReason.INVALID_MAGIC_OR_ENCRYPTED,
                persianMessage = "این فایل محافظت‌شده، رمزنگاری‌شده یا خراب است. شناسه هدر (magic number) برابر $hex است و با مقدار استاندارد 0xFAB11BAF مطابقت ندارد؛ بنابراین قابل خواندن نیست.",
                detectedMagic = sanity
            )
        }

        val version = buffer.getInt(4)
        if (version < MIN_SUPPORTED_VERSION || version > MAX_SUPPORTED_VERSION) {
            throw MetadataParseException(
                reason = MetadataErrorReason.UNSUPPORTED_VERSION,
                persianMessage = "نسخه متادیتای شناسایی‌شده ($version) خارج از بازه پشتیبانی‌شده (۲۴ تا ۳۱) است.",
                detectedMagic = sanity,
                detectedVersion = version
            )
        }

        // First table offset (stringLiteralOffset) defines the header boundary in Unity IL2CPP.
        val firstTableOffset = buffer.getInt(8)
        if (firstTableOffset < 168 || firstTableOffset > 512 || firstTableOffset % 8 != 0 || firstTableOffset >= bytes.size) {
            throw MetadataParseException(
                reason = MetadataErrorReason.CORRUPTED_HEADER,
                persianMessage = "هدر فایل خراب یا دستکاری‌شده است و اندازه آن ($firstTableOffset بایت) معتبر نیست.",
                detectedMagic = sanity,
                detectedVersion = version
            )
        }

        val pairCount = (firstTableOffset - 8) / 8
        if (pairCount <= IDX_TYPE_DEFINITIONS) {
            throw MetadataParseException(
                reason = MetadataErrorReason.CORRUPTED_HEADER,
                persianMessage = "تعداد جدول‌های هدر ($pairCount) کمتر از حداقل موردنیاز برای خواندن کلاس‌ها و متدها است.",
                detectedMagic = sanity,
                detectedVersion = version
            )
        }

        val tables = ArrayList<MetadataTableInfo>(pairCount)
        var pos = 8
        for (i in 0 until pairCount) {
            val offset = buffer.getInt(pos)
            val size = buffer.getInt(pos + 4)
            pos += 8
            val valid = offset >= 0 && size >= 0 && (offset.toLong() + size.toLong()) <= bytes.size.toLong()
            val (key, label) = if (i < TABLE_LABELS.size) {
                TABLE_LABELS[i]
            } else {
                "table_$i" to "جدول #$i"
            }
            tables.add(
                MetadataTableInfo(
                    index = i,
                    label = label,
                    key = key,
                    offset = offset,
                    size = size,
                    isValid = valid
                )
            )
        }

        val strLitTable = tables[IDX_STRING_LITERAL]
        val strLitDataTable = tables[IDX_STRING_LITERAL_DATA]
        val stringTable = tables[IDX_STRING]
        val methodsTable = tables[IDX_METHODS]
        val fieldsTable = tables[IDX_FIELDS]
        val typeDefsTable = tables[IDX_TYPE_DEFINITIONS]

        if (!strLitTable.isValid || !strLitDataTable.isValid || !stringTable.isValid ||
            !methodsTable.isValid || !fieldsTable.isValid || !typeDefsTable.isValid
        ) {
            throw MetadataParseException(
                reason = MetadataErrorReason.CORRUPTED_TABLES,
                persianMessage = "اندازه یا آفست جدول‌های اصلی فایل از محدوده فایل فراتر رفته است. احتمالاً فایل آسیب دیده یا محافظت‌شده است.",
                detectedMagic = sanity,
                detectedVersion = version
            )
        }

        if (strLitTable.size % 8 != 0) {
            throw MetadataParseException(
                reason = MetadataErrorReason.CORRUPTED_TABLES,
                persianMessage = "جدول stringLiteral ساختار ۸ بایتی استاندارد ندارد و فایل ممکن است خراب یا رمزنگاری‌شده باشد.",
                detectedMagic = sanity,
                detectedVersion = version
            )
        }

        val header = MetadataHeader(
            sanity = sanity,
            version = version,
            headerSize = firstTableOffset,
            fileSize = bytes.size,
            tables = tables,
            stringLiteralOffset = strLitTable.offset,
            stringLiteralSize = strLitTable.size,
            stringLiteralDataOffset = strLitDataTable.offset,
            stringLiteralDataSize = strLitDataTable.size,
            stringOffset = stringTable.offset,
            stringSize = stringTable.size,
            methodsOffset = methodsTable.offset,
            methodsSize = methodsTable.size,
            fieldsOffset = fieldsTable.offset,
            fieldsSize = fieldsTable.size,
            typeDefinitionsOffset = typeDefsTable.offset,
            typeDefinitionsSize = typeDefsTable.size
        )

        val stringLiterals = parseStringLiterals(bytes, buffer, header)
        val typeDefStride = detectTypeDefinitionStride(bytes, buffer, header)
        val typeDefinitions = parseTypeDefinitions(bytes, header, typeDefStride)
        val methodStride = detectMethodStride(bytes, buffer, header, typeDefinitions.size)
        val methods = parseMethods(bytes, buffer, header, methodStride, typeDefinitions)
        val fieldStride = detectFieldStride(bytes, buffer, header)
        val fields = parseFields(bytes, buffer, header, fieldStride)

        return ParsedMetadata(
            fileName = fileName,
            source = source,
            originalBytes = bytes,
            header = header,
            stringLiterals = stringLiterals,
            typeDefinitions = typeDefinitions,
            methods = methods,
            fields = fields,
            typeDefStride = typeDefStride,
            methodStride = methodStride,
            fieldStride = fieldStride,
            backupPath = backupPath
        )
    }

    private fun parseStringLiterals(
        bytes: ByteArray,
        buffer: ByteBuffer,
        header: MetadataHeader
    ): List<StringLiteralItem> {
        val count = header.stringLiteralSize / 8
        if (count == 0) return emptyList()

        // First count aliasing of dataIndex so the editor can warn/handle shared slices safely.
        val aliasCounts = HashMap<Int, Int>(min(count, 4096))
        val rawOffsets = IntArray(count)
        val rawLengths = IntArray(count)

        var pos = header.stringLiteralOffset
        for (i in 0 until count) {
            val length = buffer.getInt(pos).toUInt()
            val dataIndex = buffer.getInt(pos + 4)
            pos += 8

            if (dataIndex < 0 || length > header.stringLiteralDataSize.toUInt() ||
                dataIndex.toLong() + length.toLong() > header.stringLiteralDataSize.toLong()
            ) {
                throw MetadataParseException(
                    reason = MetadataErrorReason.CORRUPTED_TABLES,
                    persianMessage = "مدخل متن #$i خارج از محدوده داده stringLiteralData است. فایل ممکن است خراب یا رمزنگاری‌شده باشد.",
                    detectedMagic = header.sanity,
                    detectedVersion = header.version
                )
            }
            val lenInt = length.toInt()
            rawOffsets[i] = dataIndex
            rawLengths[i] = lenInt
            aliasCounts[dataIndex] = (aliasCounts[dataIndex] ?: 0) + 1
        }

        val items = ArrayList<StringLiteralItem>(count)
        val base = header.stringLiteralDataOffset
        for (i in 0 until count) {
            val len = rawLengths[i]
            val dataIndex = rawOffsets[i]
            val text = if (len == 0) {
                ""
            } else {
                String(bytes, base + dataIndex, len, Charsets.UTF_8)
            }
            items.add(
                StringLiteralItem(
                    index = i,
                    dataIndex = dataIndex,
                    originalByteLength = len,
                    originalText = text,
                    sharedAliasCount = aliasCounts[dataIndex] ?: 1
                )
            )
        }
        return items
    }

    private fun detectTypeDefinitionStride(
        bytes: ByteArray,
        buffer: ByteBuffer,
        header: MetadataHeader
    ): Int {
        if (header.typeDefinitionsSize == 0) return 88
        val candidates = intArrayOf(88, 92, 96, 100, 104, 84)
        var bestStride = 88
        var bestScore = -1

        for (stride in candidates) {
            if (header.typeDefinitionsSize % stride != 0) continue
            val count = header.typeDefinitionsSize / stride
            val sampleCount = min(count, 48)
            var validCount = 0
            for (i in 0 until sampleCount) {
                val base = header.typeDefinitionsOffset + i * stride
                val nameIdx = buffer.getInt(base)
                val nsIdx = buffer.getInt(base + 4)
                val nameOk = isValidIdentifierAt(bytes, header.stringOffset, header.stringSize, nameIdx, allowEmpty = false)
                val nsOk = isValidIdentifierAt(bytes, header.stringOffset, header.stringSize, nsIdx, allowEmpty = true)
                if (nameOk && nsOk) validCount++
            }
            val score = validCount * 100 / sampleCount.coerceAtLeast(1)
            if (score > bestScore) {
                bestScore = score
                bestStride = stride
            }
        }
        return bestStride
    }

    private fun parseTypeDefinitions(
        bytes: ByteArray,
        header: MetadataHeader,
        stride: Int
    ): List<TypeDefinitionItem> {
        if (header.typeDefinitionsSize == 0 || stride <= 0) return emptyList()
        val count = header.typeDefinitionsSize / stride
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val result = ArrayList<TypeDefinitionItem>(count)

        for (i in 0 until count) {
            val base = header.typeDefinitionsOffset + i * stride
            if (base + 8 > bytes.size) break
            val nameIdx = buffer.getInt(base)
            val nsIdx = buffer.getInt(base + 4)
            val name = readNullTerminatedUtf8(bytes, header.stringOffset, header.stringSize, nameIdx)
            val namespace = readNullTerminatedUtf8(bytes, header.stringOffset, header.stringSize, nsIdx)
            result.add(TypeDefinitionItem(index = i, name = name, namespace = namespace))
        }
        return result
    }

    private fun detectMethodStride(
        bytes: ByteArray,
        buffer: ByteBuffer,
        header: MetadataHeader,
        typeDefCount: Int
    ): Int {
        if (header.methodsSize == 0) return 32
        val candidates = intArrayOf(32, 36, 40, 44, 48, 52, 56)
        var bestStride = 32
        var bestScore = -1

        for (stride in candidates) {
            if (header.methodsSize % stride != 0) continue
            val count = header.methodsSize / stride
            val sampleCount = min(count, 64)
            var validCount = 0
            for (i in 0 until sampleCount) {
                val base = header.methodsOffset + i * stride
                val nameIdx = buffer.getInt(base)
                val declaringType = buffer.getInt(base + 4)
                val nameOk = isValidIdentifierAt(bytes, header.stringOffset, header.stringSize, nameIdx, allowEmpty = false)
                val typeOk = typeDefCount == 0 || declaringType in 0 until typeDefCount
                if (nameOk && typeOk) validCount++
            }
            val score = validCount * 100 / sampleCount.coerceAtLeast(1)
            if (score > bestScore) {
                bestScore = score
                bestStride = stride
            }
        }
        return bestStride
    }

    private fun parseMethods(
        bytes: ByteArray,
        buffer: ByteBuffer,
        header: MetadataHeader,
        stride: Int,
        types: List<TypeDefinitionItem>
    ): List<MethodDefinitionItem> {
        if (header.methodsSize == 0 || stride <= 0) return emptyList()
        val count = header.methodsSize / stride
        val result = ArrayList<MethodDefinitionItem>(count)

        for (i in 0 until count) {
            val base = header.methodsOffset + i * stride
            if (base + 8 > bytes.size) break
            val nameIdx = buffer.getInt(base)
            val declaringType = buffer.getInt(base + 4)
            val name = readNullTerminatedUtf8(bytes, header.stringOffset, header.stringSize, nameIdx)
            val declaringName = if (declaringType in types.indices) {
                types[declaringType].fullName
            } else {
                ""
            }
            result.add(
                MethodDefinitionItem(
                    index = i,
                    name = name,
                    declaringTypeIndex = declaringType,
                    declaringTypeName = declaringName
                )
            )
        }
        return result
    }

    private fun detectFieldStride(
        bytes: ByteArray,
        buffer: ByteBuffer,
        header: MetadataHeader
    ): Int {
        if (header.fieldsSize == 0) return 12
        val candidates = intArrayOf(12, 16)
        var bestStride = 12
        var bestScore = -1

        for (stride in candidates) {
            if (header.fieldsSize % stride != 0) continue
            val count = header.fieldsSize / stride
            val sampleCount = min(count, 64)
            var validCount = 0
            for (i in 0 until sampleCount) {
                val base = header.fieldsOffset + i * stride
                val nameIdx = buffer.getInt(base)
                if (isValidIdentifierAt(bytes, header.stringOffset, header.stringSize, nameIdx, allowEmpty = false)) {
                    validCount++
                }
            }
            val score = validCount * 100 / sampleCount.coerceAtLeast(1)
            if (score > bestScore) {
                bestScore = score
                bestStride = stride
            }
        }
        return bestStride
    }

    private fun parseFields(
        bytes: ByteArray,
        buffer: ByteBuffer,
        header: MetadataHeader,
        stride: Int
    ): List<FieldDefinitionItem> {
        if (header.fieldsSize == 0 || stride <= 0) return emptyList()
        val count = header.fieldsSize / stride
        val result = ArrayList<FieldDefinitionItem>(count)

        for (i in 0 until count) {
            val base = header.fieldsOffset + i * stride
            if (base + 8 > bytes.size) break
            val nameIdx = buffer.getInt(base)
            val typeIdx = buffer.getInt(base + 4)
            val name = readNullTerminatedUtf8(bytes, header.stringOffset, header.stringSize, nameIdx)
            result.add(FieldDefinitionItem(index = i, name = name, typeIndex = typeIdx))
        }
        return result
    }

    private fun readNullTerminatedUtf8(
        bytes: ByteArray,
        tableOffset: Int,
        tableSize: Int,
        stringIndex: Int
    ): String {
        if (stringIndex < 0 || stringIndex >= tableSize) return ""
        val start = tableOffset + stringIndex
        val endLimit = min(bytes.size, tableOffset + tableSize)
        var end = start
        while (end < endLimit && bytes[end] != 0.toByte() && (end - start) < 512) {
            end++
        }
        if (end <= start) return ""
        return String(bytes, start, end - start, Charsets.UTF_8)
    }

    private fun isValidIdentifierAt(
        bytes: ByteArray,
        tableOffset: Int,
        tableSize: Int,
        stringIndex: Int,
        allowEmpty: Boolean
    ): Boolean {
        if (stringIndex < 0 || stringIndex >= tableSize) return false
        val start = tableOffset + stringIndex
        if (start >= bytes.size) return false
        val first = bytes[start].toInt() and 0xFF
        if (first == 0) return allowEmpty
        // Typical C# / IL2CPP identifier characters (ASCII printable, excluding control chars).
        var validStart = (first in 'A'.code..'Z'.code) ||
            (first in 'a'.code..'z'.code) ||
            first == '_'.code ||
            first == '<'.code ||
            first == '.'.code ||
            first == '$'.code
        if (!validStart) return false

        val endLimit = min(bytes.size, min(tableOffset + tableSize, start + 128))
        var i = start
        while (i < endLimit) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return true
            if (b < 0x20 || b == 0x7F) return false
            i++
        }
        return true
    }
}
