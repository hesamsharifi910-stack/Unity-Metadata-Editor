package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MetadataCoreTest {

    private fun buildSyntheticMetadata(version: Int = 29): ByteArray {
        val headerSize = 256 // 8 + 31 * 8

        // Prepare string literal data
        val literals = listOf("Start Game", "سلام", "Quit")
        val literalDataOut = ByteArrayOutputStream()
        val literalEntries = mutableListOf<Pair<Int, Int>>() // length, dataIndex
        for (text in literals) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val idx = literalDataOut.size()
            literalDataOut.write(bytes)
            literalEntries.add(bytes.size to idx)
        }
        val literalData = literalDataOut.toByteArray()
        val literalTable = ByteBuffer.allocate(literalEntries.size * 8).order(ByteOrder.LITTLE_ENDIAN)
        for ((len, idx) in literalEntries) {
            literalTable.putInt(len)
            literalTable.putInt(idx)
        }

        // Prepare identifier string pool (null-terminated)
        val poolOut = ByteArrayOutputStream()
        fun addIdent(s: String): Int {
            val offset = poolOut.size()
            poolOut.write(s.toByteArray(Charsets.UTF_8))
            poolOut.write(0)
            return offset
        }
        val emptyIdx = addIdent("")
        val nsIdx = addIdent("Game.Core")
        val classIdx = addIdent("PlayerController")
        val methodIdx = addIdent("MovePlayer")
        val fieldIdx = addIdent("moveSpeed")
        val stringPool = poolOut.toByteArray()

        val typeDefStride = 88
        val methodStride = if (version == 31) 36 else 32
        val fieldStride = 12

        // 1 Il2CppTypeDefinition (88 bytes)
        val typeDefBuf = ByteBuffer.allocate(typeDefStride).order(ByteOrder.LITTLE_ENDIAN)
        typeDefBuf.putInt(0, classIdx)
        typeDefBuf.putInt(4, nsIdx)

        // 1 Il2CppMethodDefinition (32 bytes for v27/v29, 36 bytes for v31)
        val methodBuf = ByteBuffer.allocate(methodStride).order(ByteOrder.LITTLE_ENDIAN)
        methodBuf.putInt(0, methodIdx)
        methodBuf.putInt(4, 0) // declaringType = 0

        // 1 Il2CppFieldDefinition (12 bytes)
        val fieldBuf = ByteBuffer.allocate(fieldStride).order(ByteOrder.LITTLE_ENDIAN)
        fieldBuf.putInt(0, fieldIdx)
        fieldBuf.putInt(4, 42) // typeIndex

        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(headerSize).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(0, MetadataParser.MAGIC_NUMBER.toInt())
        header.putInt(4, version)

        var cursor = headerSize
        fun writeTable(index: Int, data: ByteArray) {
            val off = cursor
            header.putInt(8 + index * 8, off)
            header.putInt(8 + index * 8 + 4, data.size)
            out.write(data)
            cursor += data.size
        }

        writeTable(0, literalTable.array())       // stringLiteral
        writeTable(1, literalData)                // stringLiteralData
        writeTable(2, stringPool)                 // string
        writeTable(5, methodBuf.array())          // methods
        writeTable(11, fieldBuf.array())          // fields
        writeTable(19, typeDefBuf.array())        // typeDefinitions

        // Keep remaining tables valid empty pointers at cursor
        for (i in 0 until 31) {
            if (i != 0 && i != 1 && i != 2 && i != 5 && i != 11 && i != 19) {
                header.putInt(8 + i * 8, cursor)
                header.putInt(8 + i * 8 + 4, 0)
            }
        }
        assertTrue(emptyIdx == 0)

        val result = ByteArrayOutputStream()
        result.write(header.array())
        result.write(out.toByteArray())
        return result.toByteArray()
    }

    private fun buildSyntheticMetadataV39(): ByteArray {
        val headerSize = MetadataParser.V39_HEADER_SIZE // 380 bytes = 8 + 31 * 12

        // Prepare string literal data & offset table with sentinel at end
        val literals = listOf("Start Game", "سلام", "Quit")
        val literalDataOut = ByteArrayOutputStream()
        val offsetList = mutableListOf<Int>()
        for (text in literals) {
            offsetList.add(literalDataOut.size())
            literalDataOut.write(text.toByteArray(Charsets.UTF_8))
        }
        // Sentinel entry marking end of the last string literal
        offsetList.add(literalDataOut.size())

        val literalData = literalDataOut.toByteArray()
        val literalTable = ByteBuffer.allocate(offsetList.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (off in offsetList) {
            literalTable.putInt(off)
        }

        // Prepare identifier string pool (null-terminated)
        val poolOut = ByteArrayOutputStream()
        fun addIdent(s: String): Int {
            val offset = poolOut.size()
            poolOut.write(s.toByteArray(Charsets.UTF_8))
            poolOut.write(0)
            return offset
        }
        val emptyIdx = addIdent("")
        val nsIdx = addIdent("Unity6.Core")
        val classIdx = addIdent("HudController")
        val methodIdx = addIdent("Refresh")
        val methodUnboundIdx = addIdent("GlobalInit")
        val fieldIdx = addIdent("score")
        val fieldSentinelIdx = addIdent("unknownRef")
        val stringPool = poolOut.toByteArray()

        // 1 Il2CppTypeDefinition (76 bytes)
        val typeDefBuf = ByteBuffer.allocate(76).order(ByteOrder.LITTLE_ENDIAN)
        typeDefBuf.putInt(0, classIdx)
        typeDefBuf.putInt(4, nsIdx)

        // 2 Il2CppMethodDefinition (30 bytes each)
        val methodBuf = ByteBuffer.allocate(30 * 2).order(ByteOrder.LITTLE_ENDIAN)
        methodBuf.putInt(0, methodIdx)
        methodBuf.putShort(4, 0.toShort()) // declaringType = 0
        methodBuf.putInt(30, methodUnboundIdx)
        methodBuf.putShort(34, 0xFFFF.toShort()) // sentinel -> -1

        // 2 Il2CppFieldDefinition (10 bytes each)
        val fieldBuf = ByteBuffer.allocate(10 * 2).order(ByteOrder.LITTLE_ENDIAN)
        fieldBuf.putInt(0, fieldIdx)
        fieldBuf.putShort(4, 7.toShort()) // typeIndex = 7
        fieldBuf.putInt(10, fieldSentinelIdx)
        fieldBuf.putShort(14, 0xFFFF.toShort()) // sentinel -> -1

        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(headerSize).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(0, MetadataParser.MAGIC_NUMBER.toInt())
        header.putInt(4, 39)

        var cursor = headerSize
        fun writeTriple(index: Int, data: ByteArray, count: Int) {
            val base = 8 + index * 12
            header.putInt(base, cursor)
            header.putInt(base + 4, data.size)
            header.putInt(base + 8, count)
            out.write(data)
            cursor += data.size
        }

        writeTriple(0, literalTable.array(), literals.size)     // stringLiteral (count = 3, entries = 4 with sentinel)
        writeTriple(1, literalData, literalData.size)           // stringLiteralData
        writeTriple(2, stringPool, stringPool.size)             // string
        writeTriple(5, methodBuf.array(), 2)                    // methods
        writeTriple(11, fieldBuf.array(), 2)                    // fields
        writeTriple(19, typeDefBuf.array(), 1)                  // typeDefinitions

        for (i in 0 until MetadataParser.V39_TABLE_COUNT) {
            if (i != 0 && i != 1 && i != 2 && i != 5 && i != 11 && i != 19) {
                val base = 8 + i * 12
                header.putInt(base, cursor)
                header.putInt(base + 4, 0)
                header.putInt(base + 8, 0)
            }
        }
        assertTrue(emptyIdx == 0)

        val result = ByteArrayOutputStream()
        result.write(header.array())
        result.write(out.toByteArray())
        return result.toByteArray()
    }

    @Test
    fun parseValidV29Metadata_extractsTablesAndSymbols() {
        val bytes = buildSyntheticMetadata(29)
        val parsed = MetadataParser.parse(bytes, "global-metadata.dat", LoadedFileSource.DAT_FILE)

        assertEquals(29, parsed.header.version)
        assertFalse(parsed.header.usesTripleHeader)
        assertEquals(88, parsed.typeDefStride)
        assertEquals(32, parsed.methodStride)
        assertEquals(12, parsed.fieldStride)
        assertEquals(3, parsed.stringLiterals.size)
        assertEquals("Start Game", parsed.stringLiterals[0].originalText)
        assertEquals("سلام", parsed.stringLiterals[1].originalText)
        assertEquals(1, parsed.typeDefinitions.size)
        assertEquals("Game.Core.PlayerController", parsed.typeDefinitions[0].fullName)
        assertEquals(1, parsed.methods.size)
        assertEquals("MovePlayer", parsed.methods[0].name)
        assertEquals("Game.Core.PlayerController", parsed.methods[0].declaringTypeName)
        assertEquals(1, parsed.fields.size)
        assertEquals("moveSpeed", parsed.fields[0].name)
    }

    @Test
    fun parseValidV31Metadata_usesFixedMethodStride36() {
        val bytes = buildSyntheticMetadata(31)
        val parsed = MetadataParser.parse(bytes, "v31.dat", LoadedFileSource.DAT_FILE)

        assertEquals(31, parsed.header.version)
        assertEquals(88, parsed.typeDefStride)
        assertEquals(36, parsed.methodStride)
        assertEquals(12, parsed.fieldStride)
        assertEquals("MovePlayer", parsed.methods[0].name)
    }

    @Test
    fun parseValidV39Metadata_readsTripleHeaderSentinelStringsAndUint16Sentinels() {
        val bytes = buildSyntheticMetadataV39()
        val parsed = MetadataParser.parse(bytes, "unity6.dat", LoadedFileSource.DAT_FILE)

        assertEquals(39, parsed.header.version)
        assertTrue(parsed.header.usesTripleHeader)
        assertEquals(380, parsed.header.headerSize)
        assertEquals(31, parsed.header.tables.size)
        assertEquals(3, parsed.header.tables[0].count)
        assertEquals(1, parsed.header.tables[19].count)

        assertEquals(76, parsed.typeDefStride)
        assertEquals(30, parsed.methodStride)
        assertEquals(10, parsed.fieldStride)

        assertEquals(3, parsed.stringLiterals.size)
        assertEquals("Start Game", parsed.stringLiterals[0].originalText)
        assertEquals(10, parsed.stringLiterals[0].originalByteLength)
        assertEquals("سلام", parsed.stringLiterals[1].originalText)
        assertEquals(8, parsed.stringLiterals[1].originalByteLength)
        assertEquals("Quit", parsed.stringLiterals[2].originalText)
        assertEquals(4, parsed.stringLiterals[2].originalByteLength)

        assertEquals("Unity6.Core.HudController", parsed.typeDefinitions[0].fullName)
        assertEquals("Refresh", parsed.methods[0].name)
        assertEquals(0, parsed.methods[0].declaringTypeIndex)
        assertEquals("Unity6.Core.HudController", parsed.methods[0].declaringTypeName)
        assertEquals("GlobalInit", parsed.methods[1].name)
        assertEquals(-1, parsed.methods[1].declaringTypeIndex)
        assertEquals("", parsed.methods[1].declaringTypeName)

        assertEquals("score", parsed.fields[0].name)
        assertEquals(7, parsed.fields[0].typeIndex)
        assertEquals("unknownRef", parsed.fields[1].name)
        assertEquals(-1, parsed.fields[1].typeIndex)
    }

    @Test
    fun editorV39ZeroPadsWithoutShiftingOffsetsAndTrimsNullsOnReparse() {
        val bytes = buildSyntheticMetadataV39()
        val parsed = MetadataParser.parse(bytes, "unity6.dat", LoadedFileSource.DAT_FILE)
        val editor = MetadataEditor()

        val first = parsed.stringLiterals[0] // "Start Game" (10 bytes)
        assertFalse(editor.validateEdit(first, "Start Game Longer").isAllowed)
        assertTrue(editor.validateEdit(first, "Go").isAllowed)

        val edited = editor.buildEditedBytes(parsed, mapOf(0 to "Go"))
        val report = editor.verifyIntegrity(parsed, edited, 1)
        assertTrue(report.isValid)
        assertTrue(report.tablesInBounds)
        assertTrue(report.literalsInBounds)

        // Ensure trailing slack bytes in slot #0 are strictly zero-padded
        val slotStart = parsed.header.stringLiteralDataOffset + first.dataIndex
        assertEquals('G'.code.toByte(), edited[slotStart])
        assertEquals('o'.code.toByte(), edited[slotStart + 1])
        for (i in 2 until 10) {
            assertEquals(0.toByte(), edited[slotStart + i])
        }

        // Ensure v39 stringLiteral offset table is byte-for-byte identical
        val tableStart = parsed.header.stringLiteralOffset
        val tableEnd = tableStart + parsed.header.stringLiteralSize
        for (i in tableStart until tableEnd) {
            assertEquals(bytes[i], edited[i])
        }

        // Re-parse: trailing null bytes trimmed for display, full 10-byte budget kept
        val reparsed = MetadataParser.parse(edited, "unity6.edited.dat", LoadedFileSource.DAT_FILE)
        assertEquals("Go", reparsed.stringLiterals[0].originalText)
        assertEquals(10, reparsed.stringLiterals[0].originalByteLength)
        assertEquals("سلام", reparsed.stringLiterals[1].originalText)
        assertEquals("Quit", reparsed.stringLiterals[2].originalText)
    }

    @Test
    fun parseUnsupportedVersions_rejectsWithClearPersianMessage() {
        for (badVersion in listOf(23, 32, 35, 38, 40)) {
            val bytes = ByteArray(400)
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(0, MetadataParser.MAGIC_NUMBER.toInt())
            buf.putInt(4, badVersion)
            try {
                MetadataParser.parse(bytes, "bad.dat", LoadedFileSource.DAT_FILE)
                fail("Expected MetadataParseException for unsupported version $badVersion")
            } catch (e: MetadataParseException) {
                assertEquals(MetadataErrorReason.UNSUPPORTED_VERSION, e.reason)
                assertTrue(e.persianMessage.contains("۲۴ تا ۳۱ و ۳۹"))
            }
        }
    }

    @Test
    fun parseEncryptedOrInvalidMagic_throwsProtectedException() {
        val garbage = ByteArray(512) { 0x5A.toByte() }
        try {
            MetadataParser.parse(garbage, "protected.dat", LoadedFileSource.DAT_FILE)
            fail("Expected MetadataParseException for invalid magic number")
        } catch (e: MetadataParseException) {
            assertEquals(MetadataErrorReason.INVALID_MAGIC_OR_ENCRYPTED, e.reason)
            assertTrue(e.persianMessage.contains("محافظت"))
        }
    }

    @Test
    fun editorRejectsLongerUtf8AndAppliesShorterEditWithIntegrityCheck() {
        val bytes = buildSyntheticMetadata(29)
        val parsed = MetadataParser.parse(bytes, "global-metadata.dat", LoadedFileSource.DAT_FILE)
        val editor = MetadataEditor()

        val startItem = parsed.stringLiterals[0] // "Start Game" (10 bytes)
        val tooLong = editor.validateEdit(startItem, "Start Game Now!!")
        assertFalse(tooLong.isAllowed)

        val persianTooLong = editor.validateEdit(startItem, "شروع بازی کن") // > 10 UTF-8 bytes
        assertFalse(persianTooLong.isAllowed)

        val ok = editor.validateEdit(startItem, "Play")
        assertTrue(ok.isAllowed)
        assertEquals(6, ok.remainingBytes)

        val edited = editor.buildEditedBytes(parsed, mapOf(0 to "Play"))
        val report = editor.verifyIntegrity(parsed, edited, 1)
        assertTrue(report.isValid)
        assertTrue(report.magicValid)
        assertTrue(report.versionValid)
        assertTrue(report.sizePreserved)
        assertTrue(report.tablesInBounds)
        assertTrue(report.literalsInBounds)

        // Re-parse edited bytes to verify persisted change
        val reparsed = MetadataParser.parse(edited, "edited.dat", LoadedFileSource.DAT_FILE)
        assertEquals("Play", reparsed.stringLiterals[0].originalText)
        assertEquals(4, reparsed.stringLiterals[0].originalByteLength)
        assertEquals("Start Game", parsed.stringLiterals[0].originalText)
    }
}
