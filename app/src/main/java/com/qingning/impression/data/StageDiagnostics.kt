package com.qingning.impression.data

import android.content.Context
import android.os.Environment
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Lightweight in-memory ring buffer for spatial tracking and lifecycle diagnostics so real-device
 * plane jitter, anchor updates, and recenter behavior can be exported directly from Settings.
 */
class StageDiagnostics(private val capacity: Int = 400) {

    private val entries = ArrayDeque<String>(capacity)
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun record(tag: String, message: String) {
        val stamp = timeFormat.format(Date())
        if (entries.size >= capacity) entries.removeFirst()
        entries.addLast("$stamp [$tag] $message")
    }

    @Synchronized
    fun snapshot(limit: Int = capacity): List<String> {
        if (entries.isEmpty()) return emptyList()
        val list = entries.toList()
        return if (list.size <= limit) list else list.takeLast(limit)
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    fun formatReport(context: Context, lines: List<String> = snapshot()): String {
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
        val exportedAt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return buildString {
            appendLine("Impression Spatial Diagnostics")
            appendLine("exportedAt=$exportedAt version=$version entries=${lines.size}")
            appendLine("---")
            if (lines.isEmpty()) {
                appendLine("(no spatial events recorded in this session yet)")
            } else {
                lines.forEach { appendLine(it) }
            }
        }
    }

    /** Writes a timestamped log file under the app's external Documents directory (falls back to internal filesDir). */
    fun exportToFile(context: Context): File? = runCatching {
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val dir = File(baseDir, "diagnostics").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val target = File(dir, "impression-diag-$stamp.txt")
        target.writeText(formatReport(context), Charsets.UTF_8)
        target
    }.getOrNull()
}
