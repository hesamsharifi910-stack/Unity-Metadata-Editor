package com.example.ui

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {

    fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }

    fun formatCount(value: Int): String {
        return NumberFormat.getIntegerInstance(Locale.US).format(value)
    }

    fun formatHex(value: UInt): String {
        return "0x" + value.toString(16).uppercase(Locale.US).padStart(8, '0')
    }

    fun formatHex(value: Int): String {
        return "0x" + value.toUInt().toString(16).uppercase(Locale.US).padStart(6, '0')
    }

    fun formatTimestamp(millis: Long): String {
        val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
        return fmt.format(Date(millis))
    }

    fun containsNonAscii(text: String): Boolean {
        return text.any { it.code > 127 }
    }
}
