package com.framely.android.core

import android.content.Context
import android.os.Build
import android.util.Log
import com.framely.android.BuildConfig
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 本机诊断日志（事件级）：记录锁帧、按应用覆盖、省电暂停、保活服务、自检与崩溃等关键事件。
 *
 * 仅保存在应用私有目录的环形文件（最多 [MAX_LINES] 条 / 约 [MAX_FILE_BYTES] 字节），
 * 不联网、不上传；供用户在设置页手动查看、复制或导出 JSON 反馈问题。
 */
object AppLog {
    private const val FILE_NAME = "framely-events.log"
    private const val MAX_LINES = 420
    private const val MAX_FILE_BYTES = 96 * 1024
    internal const val MAX_MESSAGE_CHARS = 1600
    internal const val SCHEMA = "framely.log.v1"

    private val displayFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private val isoFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US)
    private val storedLineRegex = Regex(
        """^(\d{4}-\d{2}-\d{2}|\d{2}-\d{2}) (\d{2}:\d{2}:\d{2}\.\d{3}) \[([IWE])\] \[([^\]]+)\] (.*)$""",
    )
    private val lock = Any()
    private val entries = ArrayDeque<LogEntry>()
    private var logFile: File? = null
    private var initialized = false

    internal data class LogEntry(
        val epochMillis: Long,
        val level: String,
        val tag: String,
        val message: String,
    )

    internal fun formatLogLine(
        epochMillis: Long,
        level: String,
        tag: String,
        message: String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val timestamp = Instant.ofEpochMilli(epochMillis).atZone(zone).format(displayFormatter)
        val normalized = message
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace("\n", "\n    ")
            .take(MAX_MESSAGE_CHARS)
        return "$timestamp [$level] [$tag] $normalized"
    }

    /** 解析磁盘上的文本日志（兼容 v1.0.3 及更早的 `MM-dd` 旧格式与多行堆栈续行）。 */
    internal fun parseStoredLines(
        stored: List<String>,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<LogEntry> {
        val nowYear = Instant.ofEpochMilli(nowMillis).atZone(zone).year
        val parsed = mutableListOf<LogEntry>()
        for (line in stored) {
            if (line.isBlank()) continue
            val match = storedLineRegex.matchEntire(line)
            if (match != null) {
                val datePart = match.groupValues[1]
                val timePart = match.groupValues[2]
                val fullDate = if (datePart.length == 5) "$nowYear-$datePart" else datePart
                val epoch = runCatching {
                    var zoned = LocalDateTime.parse("$fullDate $timePart", displayFormatter).atZone(zone)
                    if (datePart.length == 5 && zoned.toInstant().toEpochMilli() > nowMillis + 86_400_000L) {
                        zoned = zoned.minusYears(1)
                    }
                    zoned.toInstant().toEpochMilli()
                }.getOrNull() ?: continue
                parsed.add(
                    LogEntry(
                        epochMillis = epoch,
                        level = match.groupValues[3],
                        tag = match.groupValues[4],
                        message = match.groupValues[5],
                    ),
                )
            } else if (line.startsWith("    ") && parsed.isNotEmpty()) {
                val last = parsed.removeAt(parsed.lastIndex)
                parsed.add(last.copy(message = last.message + "\n" + line.removePrefix("    ")))
            }
        }
        return parsed
    }

    fun init(context: Context) {
        synchronized(lock) {
            if (initialized) return
            initialized = true
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            logFile = file
            try {
                if (file.exists()) {
                    val loaded = file.readLines(Charsets.UTF_8)
                    val parsed = parseStoredLines(loaded, System.currentTimeMillis())
                    for (entry in parsed.takeLast(MAX_LINES)) entries.addLast(entry)
                    if (loaded.size > MAX_LINES || parsed.size > MAX_LINES || file.length() > MAX_FILE_BYTES) {
                        rewriteLocked()
                    }
                }
            } catch (t: Throwable) {
                Log.w("AppLog", "读取日志失败: ${t.message}")
            }
        }
    }

    fun i(tag: String, message: String) = write("I", tag, message)

    fun w(tag: String, message: String) = write("W", tag, message)

    fun e(tag: String, message: String) = write("E", tag, message)

    private fun write(level: String, tag: String, message: String) {
        // 同时镜像到 Logcat，方便 adb 调试
        try {
            when (level) {
                "E" -> Log.e("Framely-$tag", message)
                "W" -> Log.w("Framely-$tag", message)
                else -> Log.i("Framely-$tag", message)
            }
        } catch (_: Throwable) {
        }
        val normalized = message
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .take(MAX_MESSAGE_CHARS)
        val entry = LogEntry(System.currentTimeMillis(), level, tag, normalized)
        val line = formatLogLine(entry.epochMillis, entry.level, entry.tag, entry.message)
        synchronized(lock) {
            entries.addLast(entry)
            while (entries.size > MAX_LINES) entries.removeFirst()
            appendLocked(line)
        }
    }

    private fun appendLocked(line: String) {
        val file = logFile ?: return
        try {
            if (file.length() + line.length * 3L + 1 > MAX_FILE_BYTES) {
                rewriteLocked()
            } else {
                file.appendText(line + "\n", Charsets.UTF_8)
            }
        } catch (t: Throwable) {
            try {
                Log.w("AppLog", "写入日志失败: ${t.message}")
            } catch (_: Throwable) {
            }
        }
    }

    private fun rewriteLocked() {
        val file = logFile ?: return
        try {
            val text = if (entries.isEmpty()) {
                ""
            } else {
                entries.joinToString("\n") { formatLogLine(it.epochMillis, it.level, it.tag, it.message) } + "\n"
            }
            file.writeText(text, Charsets.UTF_8)
        } catch (t: Throwable) {
            try {
                Log.w("AppLog", "重写日志失败: ${t.message}")
            } catch (_: Throwable) {
            }
        }
    }

    /** 按时间顺序返回当前保留的全部日志文本（换行分隔）。 */
    fun snapshot(): String = synchronized(lock) {
        entries.joinToString("\n") { formatLogLine(it.epochMillis, it.level, it.tag, it.message) }
    }

    /** 当前保留的事件条数（多行堆栈仍算一条事件）。 */
    fun entryCount(): Int = synchronized(lock) { entries.size }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            try {
                logFile?.writeText("", Charsets.UTF_8)
            } catch (_: Throwable) {
            }
        }
        i("Log", "日志已清空")
    }

    /** 导出为包含应用版本、设备信息与结构化事件列表的 JSON 文本。 */
    fun exportJson(context: Context): String {
        val snapshot = synchronized(lock) { entries.toList() }
        val appContext = context.applicationContext
        return buildExportJson(
            entries = snapshot,
            exportedAtMillis = System.currentTimeMillis(),
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            packageName = appContext.packageName,
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            androidRelease = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            buildDisplay = Build.DISPLAY,
        )
    }

    internal fun buildExportJson(
        entries: List<LogEntry>,
        exportedAtMillis: Long,
        versionName: String,
        versionCode: Int,
        packageName: String,
        manufacturer: String,
        model: String,
        androidRelease: String,
        sdkInt: Int,
        buildDisplay: String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val exportedAt = formatIso(exportedAtMillis, zone)
        val sb = StringBuilder(entries.size * 220 + 512)
        sb.append("{\n")
        sb.append("  \"schema\": ").append(jsonString(SCHEMA)).append(",\n")
        sb.append("  \"exportedAt\": ").append(jsonString(exportedAt)).append(",\n")
        sb.append("  \"app\": {\n")
        sb.append("    \"name\": \"帧律\",\n")
        sb.append("    \"nameLatin\": \"Framely\",\n")
        sb.append("    \"packageName\": ").append(jsonString(packageName)).append(",\n")
        sb.append("    \"versionName\": ").append(jsonString(versionName)).append(",\n")
        sb.append("    \"versionCode\": ").append(versionCode).append("\n")
        sb.append("  },\n")
        sb.append("  \"device\": {\n")
        sb.append("    \"manufacturer\": ").append(jsonString(manufacturer)).append(",\n")
        sb.append("    \"model\": ").append(jsonString(model)).append(",\n")
        sb.append("    \"androidRelease\": ").append(jsonString(androidRelease)).append(",\n")
        sb.append("    \"sdkInt\": ").append(sdkInt).append(",\n")
        sb.append("    \"buildDisplay\": ").append(jsonString(buildDisplay)).append("\n")
        sb.append("  },\n")
        sb.append("  \"entryCount\": ").append(entries.size).append(",\n")
        sb.append("  \"entries\": [")
        if (entries.isEmpty()) {
            sb.append("]\n")
        } else {
            sb.append("\n")
            entries.forEachIndexed { index, entry ->
                sb.append("    {\n")
                sb.append("      \"timestamp\": ").append(jsonString(formatIso(entry.epochMillis, zone))).append(",\n")
                sb.append("      \"epochMillis\": ").append(entry.epochMillis).append(",\n")
                sb.append("      \"level\": ").append(jsonString(entry.level)).append(",\n")
                sb.append("      \"tag\": ").append(jsonString(entry.tag)).append(",\n")
                sb.append("      \"message\": ").append(jsonString(entry.message)).append("\n")
                sb.append("    }").append(if (index < entries.lastIndex) "," else "").append("\n")
            }
            sb.append("  ]\n")
        }
        sb.append("}\n")
        return sb.toString()
    }

    private fun formatIso(epochMillis: Long, zone: ZoneId): String =
        OffsetDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), zone).format(isoFormatter)

    internal fun jsonEscape(value: String): String {
        val sb = StringBuilder(value.length + 16)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch < ' ') {
                    sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    private fun jsonString(value: String): String = "\"${jsonEscape(value)}\""

    /** 每次进程启动写入设备与配置摘要，便于对照问题发生时的环境。 */
    fun logSessionStart(context: Context) {
        val state = HzPrefsStore.state.value
        val serviceReady = runCatching { OplusScreenModeBridge.isServiceAvailable() }.getOrDefault(false)
        val a11yRunning = runCatching {
            com.framely.android.service.AppSwitchAccessibilityService.isRunning
        }.getOrDefault(false)
        val pid = runCatching { android.os.Process.myPid() }.getOrDefault(-1)
        val nm = runCatching {
            context.applicationContext.getSystemService(android.app.NotificationManager::class.java)
        }.getOrNull()
        val notifEnabled = runCatching { nm?.areNotificationsEnabled() }.getOrNull()
        val normalCh = runCatching {
            nm?.getNotificationChannel(com.framely.android.service.HzKeepAliveService.CHANNEL_ID)?.importance
        }.getOrNull()
        val silentCh = runCatching {
            nm?.getNotificationChannel(com.framely.android.service.HzKeepAliveService.CHANNEL_ID_SILENT)?.importance
        }.getOrNull()
        i("App", "===== 帧律 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) 启动 (pid=$pid) =====")
        i(
            "App",
            "设备 ${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) / ${Build.DISPLAY}",
        )
        i(
            "App",
            "配置 全局=${state.globalRate.label} 策略=${state.strategy.title} " +
                "省电暂停=${state.pausedByPowerSave} 应用规则=${state.perAppRules.size} " +
                "常驻通知=${state.showNotification} 通知权限=$notifEnabled 渠道(常驻=$normalCh,静默=$silentCh) " +
                "无障碍=$a11yRunning 系统服务=${if (serviceReady) "可用" else "不可用"}",
        )
    }
}
