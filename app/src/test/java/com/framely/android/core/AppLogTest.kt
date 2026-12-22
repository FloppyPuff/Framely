package com.framely.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class AppLogTest {

    @Test
    fun formatLogLineFormatsTimestampLevelTagAndIndentsMultiline() {
        val line = AppLog.formatLogLine(
            epochMillis = 0L,
            level = "I",
            tag = "Orch",
            message = "第一行\n第二行",
            zone = ZoneId.of("UTC"),
        )
        assertEquals(
            "1970-01-01 00:00:00.000 [I] [Orch] 第一行\n    第二行",
            line,
        )
    }

    @Test
    fun formatLogLineCapsVeryLongMessage() {
        val line = AppLog.formatLogLine(
            epochMillis = 0L,
            level = "E",
            tag = "Crash",
            message = "x".repeat(5000),
            zone = ZoneId.of("UTC"),
        )
        val messagePart = line.substringAfter("[Crash] ")
        assertEquals(AppLog.MAX_MESSAGE_CHARS, messagePart.length)
        assertTrue(line.length < 1700)
    }

    @Test
    fun parseStoredLinesSupportsLegacyAndNewFormatsAndContinuationLines() {
        val zone = ZoneId.of("UTC")
        val now = java.time.LocalDateTime.of(2026, 12, 22, 12, 0)
            .atZone(zone).toInstant().toEpochMilli()
        // 第二行单独作为续行输入，模拟磁盘文件
        val parsed = AppLog.parseStoredLines(
            listOf(
                "12-22 10:48:17.247 [I] [App] 旧格式启动",
                "2026-12-22 10:48:18.380 [W] [Orch] 第一行",
                "    第二行",
            ),
            nowMillis = now,
            zone = zone,
        )
        assertEquals(2, parsed.size)
        assertEquals("旧格式启动", parsed[0].message)
        assertEquals("I", parsed[0].level)
        assertEquals("App", parsed[0].tag)
        assertEquals("2026-12-22T10:48:17.247Z", java.time.OffsetDateTime
            .ofInstant(java.time.Instant.ofEpochMilli(parsed[0].epochMillis), zone)
            .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSX")))
        assertEquals("第一行\n第二行", parsed[1].message)
        assertEquals("Orch", parsed[1].tag)
    }

    @Test
    fun buildExportJsonEscapesAndIncludesMetadataAndEntries() {
        val zone = ZoneId.of("UTC")
        val entries = listOf(
            AppLog.LogEntry(
                epochMillis = 0L,
                level = "I",
                tag = "App",
                message = "含 \"引号\" 与\n换行 \\ 反斜杠",
            ),
        )
        val json = AppLog.buildExportJson(
            entries = entries,
            exportedAtMillis = 0L,
            versionName = "1.0.4",
            versionCode = 5,
            packageName = "com.framely.android",
            manufacturer = "OPPO",
            model = "PMW110",
            androidRelease = "17",
            sdkInt = 37,
            buildDisplay = "PMW110_17.0.2.301",
            zone = zone,
        )
        assertTrue(json.contains("\"schema\": \"${AppLog.SCHEMA}\""))
        assertTrue(json.contains("\"exportedAt\": \"1970-01-01T00:00:00.000Z\""))
        assertTrue(json.contains("\"versionName\": \"1.0.4\""))
        assertTrue(json.contains("\"versionCode\": 5"))
        assertTrue(json.contains("\"entryCount\": 1"))
        assertTrue(json.contains("\"timestamp\": \"1970-01-01T00:00:00.000Z\""))
        assertTrue(json.contains("\"epochMillis\": 0"))
        assertTrue(json.contains("\"message\": \"含 \\\"引号\\\" 与\\n换行 \\\\ 反斜杠\""))
        assertEquals("a\\\"b\\nc\\\\d", AppLog.jsonEscape("a\"b\nc\\d"))
    }
}
