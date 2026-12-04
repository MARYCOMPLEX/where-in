package com.foodagent.app.core.agent

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import androidx.webkit.WebViewCompat
import com.foodagent.app.BuildConfig
import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.CacheStats
import com.foodagent.app.core.model.ChatMessage
import com.foodagent.app.core.model.PlatformLoginState
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

enum class DebugLogLevel(val shortCode: String) {
    VERBOSE("V"),
    DEBUG("D"),
    INFO("I"),
    WARN("W"),
    ERROR("E")
}

data class DebugLogEntry(
    val timestampMs: Long,
    val level: DebugLogLevel,
    val category: String,
    val message: String
)

data class DebugLogStats(
    val enabled: Boolean = false,
    val memoryLineCount: Int = 0,
    val fileSizeBytes: Long = 0L,
    val lastWriteAtMs: Long? = null
)

/**
 * Pure on-device structured debug log recorder with rotating file persistence, automatic secret
 * scrubbing (API keys, Bearer tokens, cookies, xsec_token), uncaught crash capture, and 5-section
 * diagnostic bundle export.
 *
 * JVM-testable directly via `DebugLogRecorder(logDir, secretRedactor)`.
 */
class DebugLogRecorder(
    private val logDir: File? = null,
    private val secretRedactor: (String) -> String = { it },
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val maxMemoryLines: Int = DEFAULT_MAX_MEMORY_LINES,
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    private val lock = Any()
    private val entries = ArrayDeque<DebugLogEntry>()
    private val enabledFlag = AtomicBoolean(false)

    @Volatile
    private var lastWriteAtMs: Long? = null

    private val activeLogFile: File?
        get() = logDir?.let { File(it, ACTIVE_LOG_FILENAME) }

    private val backupLogFile: File?
        get() = logDir?.let { File(it, BACKUP_LOG_FILENAME) }

    val isEnabled: Boolean
        get() = enabledFlag.get()

    fun setEnabled(enabled: Boolean) {
        val prev = enabledFlag.getAndSet(enabled)
        if (prev != enabled) {
            recordInternal(
                level = DebugLogLevel.INFO,
                category = "DEBUG",
                rawMessage = if (enabled) {
                    "详细调试日志模式已开启（将持久化记录全链路事件、工具轨迹、WebView 快照与异常堆栈）"
                } else {
                    "详细调试日志模式已关闭（仅保留高危告警与错误记录）"
                },
                forcePersist = true
            )
        }
    }

    fun log(
        level: DebugLogLevel,
        category: String,
        message: String,
        throwable: Throwable? = null
    ) {
        val shouldRecord = enabledFlag.get() || level == DebugLogLevel.WARN || level == DebugLogLevel.ERROR
        if (!shouldRecord) return
        val fullMsg = if (throwable != null) {
            val stack = throwable.stackTraceToString().take(MAX_STACKTRACE_CHARS)
            "$message\n$stack"
        } else {
            message
        }
        recordInternal(
            level = level,
            category = category,
            rawMessage = fullMsg,
            forcePersist = enabledFlag.get() || level == DebugLogLevel.ERROR
        )
    }

    fun v(category: String, message: String) = log(DebugLogLevel.VERBOSE, category, message)
    fun d(category: String, message: String) = log(DebugLogLevel.DEBUG, category, message)
    fun i(category: String, message: String) = log(DebugLogLevel.INFO, category, message)
    fun w(category: String, message: String, t: Throwable? = null) = log(DebugLogLevel.WARN, category, message, t)
    fun e(category: String, message: String, t: Throwable? = null) = log(DebugLogLevel.ERROR, category, message, t)

    fun stats(): DebugLogStats = synchronized(lock) {
        val totalBytes = (activeLogFile?.takeIf { it.exists() }?.length() ?: 0L) +
            (backupLogFile?.takeIf { it.exists() }?.length() ?: 0L)
        DebugLogStats(
            enabled = enabledFlag.get(),
            memoryLineCount = entries.size,
            fileSizeBytes = totalBytes,
            lastWriteAtMs = lastWriteAtMs
        )
    }

    fun getMemoryEntries(
        categoryFilter: String? = null,
        errorsOnly: Boolean = false
    ): List<DebugLogEntry> = synchronized(lock) {
        entries.filter { entry ->
            val levelOk = !errorsOnly || entry.level == DebugLogLevel.WARN || entry.level == DebugLogLevel.ERROR
            val catOk = categoryFilter.isNullOrBlank() ||
                entry.category.equals(categoryFilter, ignoreCase = true) ||
                matchesCategoryGroup(entry.category, categoryFilter)
            levelOk && catOk
        }
    }

    fun formatMemoryLogs(
        categoryFilter: String? = null,
        errorsOnly: Boolean = false,
        maxLines: Int = 500
    ): String {
        val list = getMemoryEntries(categoryFilter, errorsOnly).takeLast(maxLines.coerceAtLeast(1))
        if (list.isEmpty()) {
            return if (enabledFlag.get()) {
                "当前筛选条件下暂无调试日志（请执行一次调研或页面操作后刷新查看）。"
            } else {
                "当前未开启详细调试模式，暂无异常日志。可在上方打开「详细调试日志模式」后复现问题再导出。"
            }
        }
        return list.joinToString("\n") { formatEntryLine(it) }
    }

    fun readPersistedLogs(): String = synchronized(lock) {
        val sb = StringBuilder()
        backupLogFile?.takeIf { it.exists() }?.let { bf ->
            runCatching { sb.append(bf.readText(Charsets.UTF_8)) }
        }
        activeLogFile?.takeIf { it.exists() }?.let { af ->
            runCatching { sb.append(af.readText(Charsets.UTF_8)) }
        }
        val persisted = sb.toString().trim()
        if (persisted.isNotEmpty()) {
            scrub(persisted)
        } else {
            entries.joinToString("\n") { formatEntryLine(it) }
        }
    }

    fun clear() = synchronized(lock) {
        entries.clear()
        lastWriteAtMs = null
        runCatching { activeLogFile?.delete() }
        runCatching { backupLogFile?.delete() }
    }

    fun scrub(raw: String): String {
        if (raw.isEmpty()) return raw
        var out = runCatching { secretRedactor(raw) }.getOrDefault(raw)
        out = BEARER_PATTERN.replace(out, "Bearer [REDACTED]")
        out = SK_KEY_PATTERN.replace(out, "sk-[REDACTED]")
        out = SENSITIVE_KV_PATTERN.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = COOKIE_HEADER_PATTERN.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        return out
    }

    private fun recordInternal(
        level: DebugLogLevel,
        category: String,
        rawMessage: String,
        forcePersist: Boolean
    ) {
        val ts = clockMs()
        val cleanCat = category.trim().uppercase(Locale.US).ifBlank { "APP" }.take(16)
        val cleanMsg = scrub(rawMessage).take(MAX_SINGLE_MESSAGE_CHARS)
        val entry = DebugLogEntry(ts, level, cleanCat, cleanMsg)
        val line = formatEntryLine(entry)

        synchronized(lock) {
            entries.addLast(entry)
            while (entries.size > maxMemoryLines.coerceAtLeast(50)) {
                entries.removeFirst()
            }
            lastWriteAtMs = ts
            if (forcePersist && logDir != null) {
                appendLineToDiskLocked(line)
            }
        }
    }

    private fun appendLineToDiskLocked(line: String) {
        runCatching {
            val dir = logDir ?: return
            if (!dir.exists()) dir.mkdirs()
            val active = activeLogFile ?: return
            if (active.exists() && active.length() >= maxFileBytes) {
                val backup = backupLogFile
                if (backup != null) {
                    if (backup.exists()) backup.delete()
                    active.renameTo(backup)
                }
            }
            active.appendText("$line\n", Charsets.UTF_8)
        }
    }

    private fun formatEntryLine(entry: DebugLogEntry): String {
        val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
        val tsStr = fmt.format(Date(entry.timestampMs))
        val collapsed = entry.message.replace("\r\n", "\n").replace("\r", "\n")
        return "$tsStr [${entry.level.shortCode}/${entry.category}] $collapsed"
    }

    private fun matchesCategoryGroup(category: String, group: String): Boolean {
        val cat = category.uppercase(Locale.US)
        return when (group.uppercase(Locale.US)) {
            "WEBVIEW" -> cat in setOf("WEBVIEW", "XHS", "DIANPING", "QR")
            "TOOL" -> cat in setOf("TOOL", "AMAP", "CTRIP", "CACHE")
            "LLM" -> cat in setOf("LLM", "AGENT", "DOSSIER")
            else -> cat == group.uppercase(Locale.US)
        }
    }

    companion object {
        const val ACTIVE_LOG_FILENAME = "wherein_debug.log"
        const val BACKUP_LOG_FILENAME = "wherein_debug.log.1"
        private const val DEFAULT_MAX_FILE_BYTES = 2L * 1024L * 1024L // 2 MB x 2 rotating files
        private const val DEFAULT_MAX_MEMORY_LINES = 1500
        private const val MAX_SINGLE_MESSAGE_CHARS = 2400
        private const val MAX_STACKTRACE_CHARS = 1800

        private val BEARER_PATTERN = Regex("(?i)\\bBearer\\s+[A-Za-z0-9._\\-+/=]{6,}")
        private val SK_KEY_PATTERN = Regex("\\bsk-[A-Za-z0-9_\\-]{8,}")
        private val SENSITIVE_KV_PATTERN = Regex(
            "(?i)((?:api[_-]?key|llm[_-]?api[_-]?key|amap[_-]?key|(?<![A-Za-z0-9_])key|access_token|refresh_token|auth_token|xsec_token|nav_xsec|web_session|dper|cticket|id_token|customer-sso-sid|cookie|authorization)\\s*[:=]\\s*\"?)([^&\\s\"',;}\\]]+)"
        )
        private val COOKIE_HEADER_PATTERN = Regex("(?im)^((?:set-)?cookie\\s*:\\s*)(.+)$")
    }
}

/**
 * Process-wide façade so low-level engines (`IsolatedWebViewEngine`, `OnDeviceToolRegistry`,
 * `OnDeviceAgentEngine`, `OpenAiCompatibleLlmClient`, `PlatformQrLoginController`, `ChatViewModel`)
 * can emit detailed debug events without changing every constructor signature.
 */
object AppDebugLogger {
    private const val LOGCAT_TAG = "WhereInDebug"
    private val initialized = AtomicBoolean(false)
    private val crashHandlerInstalled = AtomicBoolean(false)

    @Volatile
    private var recorder: DebugLogRecorder = DebugLogRecorder()

    fun init(
        appContext: Context,
        secretRedactor: (String) -> String,
        initialEnabled: Boolean
    ) {
        if (initialized.compareAndSet(false, true)) {
            val dir = File(appContext.filesDir, "debug_logs").apply { mkdirs() }
            recorder = DebugLogRecorder(
                logDir = dir,
                secretRedactor = secretRedactor
            )
            installUncaughtCrashHook()
        }
        recorder.setEnabled(initialEnabled)
        i(
            "APP",
            "AppDebugLogger ready ver=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) " +
                "sha=${BuildConfig.GIT_SHA} sdk=${Build.VERSION.SDK_INT} model=${Build.MANUFACTURER} ${Build.MODEL} " +
                "debugEnabled=$initialEnabled"
        )
    }

    fun setEnabled(enabled: Boolean) {
        recorder.setEnabled(enabled)
    }

    fun isEnabled(): Boolean = recorder.isEnabled

    fun stats(): DebugLogStats = recorder.stats()

    fun v(category: String, message: String) {
        recorder.v(category, message)
        if (recorder.isEnabled) runCatching { Log.v(LOGCAT_TAG, "[$category] ${recorder.scrub(message).take(400)}") }
    }

    fun d(category: String, message: String) {
        recorder.d(category, message)
        if (recorder.isEnabled) runCatching { Log.d(LOGCAT_TAG, "[$category] ${recorder.scrub(message).take(400)}") }
    }

    fun i(category: String, message: String) {
        recorder.i(category, message)
        if (recorder.isEnabled) runCatching { Log.i(LOGCAT_TAG, "[$category] ${recorder.scrub(message).take(400)}") }
    }

    fun w(category: String, message: String, t: Throwable? = null) {
        recorder.w(category, message, t)
        runCatching { Log.w(LOGCAT_TAG, "[$category] ${recorder.scrub(message).take(400)}", t) }
    }

    fun e(category: String, message: String, t: Throwable? = null) {
        recorder.e(category, message, t)
        runCatching { Log.e(LOGCAT_TAG, "[$category] ${recorder.scrub(message).take(400)}", t) }
    }

    fun formatForViewer(categoryFilter: String? = null, errorsOnly: Boolean = false): String =
        recorder.formatMemoryLogs(categoryFilter = categoryFilter, errorsOnly = errorsOnly)

    fun clear() = recorder.clear()

    fun scrub(raw: String): String = recorder.scrub(raw)

    /**
     * Builds the complete 5-section sanitized diagnostic text bundle ready for file saving or sharing.
     */
    fun buildFullDiagnosticBundle(
        context: Context,
        config: AppConfig,
        hasLlmKey: Boolean,
        llmKeyMasked: String,
        hasAmapKey: Boolean,
        amapKeyMasked: String,
        isKeyStoreEncrypted: Boolean,
        isIgnoringBattery: Boolean,
        xhsLogin: PlatformLoginState,
        dianpingLogin: PlatformLoginState,
        cacheStats: CacheStats,
        diagnosticStore: DiagnosticReportStore,
        activeSessionId: String,
        messages: List<ChatMessage>,
        includeProcessLogcat: Boolean = true
    ): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
        val nowStr = fmt.format(Date())
        val dm = context.resources.displayMetrics
        val webViewPkg = runCatching { WebViewCompat.getCurrentWebViewPackage(context) }.getOrNull()
        val webViewVer = if (webViewPkg != null) "${webViewPkg.packageName} ${webViewPkg.versionName}" else "unknown"
        val logStats = recorder.stats()

        val raw = buildString {
            appendLine("======================================================================")
            appendLine("  食途 · Where-In 全量脱敏调试诊断包 (Full Debug Diagnostic Bundle)")
            appendLine("======================================================================")
            appendLine("导出时间: $nowStr")
            appendLine("应用版本: v${BuildConfig.VERSION_NAME} (code=${BuildConfig.VERSION_CODE}, sha=${BuildConfig.GIT_SHA})")
            appendLine("调试模式: ${if (config.debugModeEnabled) "已开启 (FULL TRACE)" else "精简模式 (WARN/ERROR)"}")
            appendLine("日志统计: 内存 ${logStats.memoryLineCount} 条 | 落盘 ${String.format(Locale.US, "%.1f", logStats.fileSizeBytes / 1024.0)} KB")
            appendLine()

            appendLine("[1/5] 设备与脱敏配置快照")
            appendLine("----------------------------------------------------------------------")
            appendLine("设备型号: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT})")
            appendLine("屏幕参数: ${dm.widthPixels}x${dm.heightPixels}px, density=${dm.density} (${dm.densityDpi}dpi)")
            appendLine("WebView 内核: $webViewVer")
            appendLine("LLM 配置: baseUrl=${config.llmBaseUrl}, model=${config.llmModel}, temp=${config.temperature}, maxRounds=${config.maxRounds}, maxInputTokens=${config.maxInputTokens}, timeoutSec=${config.runTimeoutSec}")
            appendLine("密钥状态: LLM=${if (hasLlmKey) "已配置($llmKeyMasked)" else "未配置"} | AMap=${if (hasAmapKey) "已配置($amapKeyMasked)" else "未配置"} | KeyStore持久化=$isKeyStoreEncrypted")
            appendLine("数据源开关: XHS=${config.enableXhs}, Dianping=${config.enableDianping}, Ctrip=${config.enableCtrip}, AMap=${config.enableAmap}, GPS=${config.attachRequestGpsOnce}")
            appendLine("采集节流: dailyWebViewQuota=${config.dailyWebViewQuota}, webViewCooldownMs=${config.webViewCooldownMs}, batteryWhitelist=$isIgnoringBattery")
            appendLine("平台登录态: 小红书=${xhsLogin.hasSessionCookies}(${xhsLogin.statusLabel}) | 大众点评=${dianpingLogin.hasSessionCookies}(${dianpingLogin.statusLabel})")
            appendLine("缓存统计: toolCache=${cacheStats.toolCacheCount}, shopProfiles=${cacheStats.shopProfileCount}, todayXhs=${cacheStats.xhsDailyCount}, todayDp=${cacheStats.dianpingDailyCount}, dbKb=${String.format(Locale.US, "%.1f", cacheStats.dbSizeBytes / 1024.0)}")
            appendLine()

            appendLine("[2/5] 近期端侧调研诊断报告 (${diagnosticStore.allReports().size} 轮)")
            appendLine("----------------------------------------------------------------------")
            val reports = diagnosticStore.allReports()
            if (reports.isEmpty()) {
                appendLine("(暂无已完成的调研诊断报告)")
            } else {
                reports.forEachIndexed { idx, rep ->
                    appendLine("--- 报告 #${idx + 1}: ${rep.reportId} | session=${rep.sessionId} | turn=${rep.turnId} ---")
                    val elapsedSec = ((rep.finishedAtMs - rep.startedAtMs).coerceAtLeast(0L)) / 1000.0
                    appendLine("时间: ${fmt.format(Date(rep.startedAtMs))} (耗时 ${String.format(Locale.US, "%.1fs", elapsedSec)}) | rounds=${rep.rounds} | dossier=${rep.dossierStatus} | cancelled=${rep.cancelled}")
                    appendLine("模型: ${rep.model} @ ${rep.baseUrlHost} | tokens: in=${rep.tokenUsage.promptTokens}, out=${rep.tokenUsage.completionTokens}, cache=${rep.tokenUsage.cachedPromptTokens}")
                    if (!rep.errorMessage.isNullOrBlank()) appendLine("错误: ${rep.errorMessage}")
                    if (rep.droppedHallucinatedIds.isNotEmpty()) appendLine("拦截幻觉ID: ${rep.droppedHallucinatedIds.joinToString(", ")}")
                    if (rep.backfilledShopNames.isNotEmpty()) appendLine("坐标补查: ${rep.backfilledShopNames.joinToString(", ")}")
                    if (rep.mergedDuplicatePairs.isNotEmpty()) appendLine("去重合并: ${rep.mergedDuplicatePairs.joinToString(" | ")}")
                    if (rep.unverifiedSources.isNotEmpty()) appendLine("未核验来源: ${rep.unverifiedSources.joinToString(", ")}")
                    rep.steps.forEachIndexed { sIdx, s ->
                        val cTag = if (s.cacheHit) " [CACHE]" else ""
                        val wTag = if (s.pausedWaitMs > 0L) " [WAIT=${s.pausedWaitMs}ms]" else ""
                        val eTag = listOfNotNull(s.errorCode, s.errorMessage).joinToString(": ").takeIf { it.isNotBlank() }?.let { " | ERR=$it" } ?: ""
                        appendLine("  ${sIdx + 1}. [R${s.round}] ${s.toolName} -> ${s.status} (${s.durationMs}ms)$cTag$wTag$eTag")
                        if (s.observationPreview.isNotBlank()) {
                            appendLine("     obs: ${s.observationPreview.replace("\n", " / ")}")
                        }
                    }
                    appendLine()
                }
            }

            appendLine("[3/5] 当前会话消息与结构化卡片摘要 (session=$activeSessionId, count=${messages.size})")
            appendLine("----------------------------------------------------------------------")
            if (messages.isEmpty()) {
                appendLine("(当前为空会话)")
            } else {
                messages.takeLast(12).forEachIndexed { idx, m ->
                    val markerCount = m.spatialPlan?.markers?.size ?: 0
                    val shopCount = m.restaurants.size
                    val hotelCount = m.spatialPlan?.hotelCandidates?.size ?: 0
                    val evidenceCount = m.evidence.size
                    val controversyCount = m.controversies.size
                    val stepSummary = m.tools.joinToString(", ") { "${it.name}:${it.status.name}" }
                    appendLine(
                        "${idx + 1}. [${m.role.name}] id=${m.id} streaming=${m.isStreaming} " +
                            "textLen=${m.content.length} shops=$shopCount hotels=$hotelCount " +
                            "evidence=$evidenceCount controversies=$controversyCount markers=$markerCount " +
                            "steps=[$stepSummary]"
                    )
                    if (!m.error.isNullOrBlank()) {
                        appendLine("   msgError=${m.error}")
                    }
                }
            }
            appendLine()

            appendLine("[4/5] 端侧全链路详细调试事件日志 (时间正序)")
            appendLine("----------------------------------------------------------------------")
            val persisted = recorder.readPersistedLogs()
            if (persisted.isBlank()) {
                appendLine("(暂无详细事件日志)")
            } else {
                appendLine(persisted)
            }
            appendLine()

            if (includeProcessLogcat) {
                appendLine("[5/5] 本进程 Android Logcat 脱敏尾段 (最近 300 行)")
                appendLine("----------------------------------------------------------------------")
                appendLine(captureProcessLogcatTail(maxLines = 300))
            }
        }
        return recorder.scrub(raw)
    }

    /**
     * Writes the full bundle to `cacheDir/debug_exports/` and returns the exported file for
     * `FileProvider` sharing. Keeps at most the latest 5 export files to avoid cache bloat.
     */
    fun writeExportBundleToCache(context: Context, bundleText: String): File {
        val dir = File(context.cacheDir, "debug_exports").apply { mkdirs() }
        runCatching {
            val existing = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            existing.drop(4).forEach { it.delete() }
        }
        val ts = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val outFile = File(dir, "wherein-debug-v${BuildConfig.VERSION_NAME}-$ts.txt")
        outFile.writeText(recorder.scrub(bundleText), Charsets.UTF_8)
        return outFile
    }

    fun suggestedExportFilename(): String {
        val ts = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        return "wherein-debug-v${BuildConfig.VERSION_NAME}-$ts.txt"
    }

    /**
     * Shares an exported diagnostic file via Android system share sheet (`FileProvider`).
     */
    fun shareExportedFile(hostContext: Context, file: File): Boolean {
        return runCatching {
            val uri: Uri = FileProvider.getUriForFile(
                hostContext,
                "${hostContext.packageName}.fileprovider",
                file
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, file.name)
                putExtra(Intent.EXTRA_SUBJECT, "食途 Where-In v${BuildConfig.VERSION_NAME} 脱敏调试诊断日志")
                putExtra(Intent.EXTRA_TEXT, "附带食途 Where-In 端侧脱敏全量调试日志（已自动脱敏 API Key 与 Cookie）。")
                clipData = android.content.ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "导出并分享食途调试日志").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (hostContext !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            hostContext.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    private fun captureProcessLogcatTail(maxLines: Int): String {
        return runCatching {
            val proc = ProcessBuilder("logcat", "-d", "-v", "time", "-t", maxLines.toString())
                .redirectErrorStream(true)
                .start()
            val text = proc.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                reader.lineSequence()
                    .filter { line ->
                        line.isNotBlank() && LOGCAT_NOISE_MARKERS.none { noise -> line.contains(noise) }
                    }
                    .toList()
                    .takeLast(maxLines)
                    .joinToString("\n")
            }
            runCatching { proc.destroy() }
            if (text.isBlank()) "(本进程暂无可读 logcat 输出)" else recorder.scrub(text)
        }.getOrElse { "(采集本进程 logcat 失败: ${it.message})" }
    }

    private fun installUncaughtCrashHook() {
        if (!crashHandlerInstalled.compareAndSet(false, true)) return
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                recorder.e("CRASH", "Uncaught exception on thread=${thread.name}", throwable)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun formatArgsSafely(args: JSONObject): String {
        return recorder.scrub(args.toString()).take(400)
    }

    private val LOGCAT_NOISE_MARKERS = listOf(
        "SharedImageLifetimeDebug",
        "gralloc_kona",
        "qdgralloc",
        "HWUI",
        "OpenGLRenderer",
        "BufferQueue",
        "ImeTracker",
        "InsetsController",
        "ViewRootImplExt"
    )
}
