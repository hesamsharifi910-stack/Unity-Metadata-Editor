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

        // 1 Il2CppTypeDefinition (88 bytes)
        val typeDefBuf = ByteBuffer.allocate(88).order(ByteOrder.LITTLE_ENDIAN)
        typeDefBuf.putInt(0, classIdx)
        typeDefBuf.putInt(4, nsIdx)

        // 1 Il2CppMethodDefinition (32 bytes)
        val methodBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        methodBuf.putInt(0, methodIdx)
        methodBuf.putInt(4, 0) // declaringType = 0

        // 1 Il2CppFieldDefinition (12 bytes)
        val fieldBuf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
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
        // Make sure unused identifier is referenced cleanly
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
