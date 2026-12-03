package com.foodagent.app.core.agent

import com.foodagent.app.core.model.TurnTokenUsage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiagnosticStepRecord(
    val round: Int,
    val toolName: String,
    val status: String,
    val durationMs: Long,
    val pausedWaitMs: Long = 0L,
    val cacheHit: Boolean = false,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val observationPreview: String = ""
)

data class TurnDiagnosticReport(
    val reportId: String,
    val sessionId: String,
    val turnId: String,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val model: String,
    val baseUrlHost: String,
    val rounds: Int,
    val dossierStatus: String,
    val droppedHallucinatedIds: List<String> = emptyList(),
    val backfilledShopNames: List<String> = emptyList(),
    val mergedDuplicatePairs: List<String> = emptyList(),
    val unverifiedSources: List<String> = emptyList(),
    val cancelled: Boolean = false,
    val errorMessage: String? = null,
    val tokenUsage: TurnTokenUsage = TurnTokenUsage(),
    val steps: List<DiagnosticStepRecord> = emptyList()
)

/**
 * In-memory ring buffer storing sanitized per-turn diagnostic reports for one-tap copy in Settings.
 * Guarantees API keys, bearer tokens, and platform cookies never enter stored or exported logs.
 */
class DiagnosticReportStore(
    private val secretRedactor: (String) -> String = { it },
    private val maxReports: Int = 5
) {
    private val lock = Any()
    private val reports = ArrayDeque<TurnDiagnosticReport>()

    fun record(report: TurnDiagnosticReport) {
        val cleaned = sanitizeReport(report)
        synchronized(lock) {
            reports.addLast(cleaned)
            while (reports.size > maxReports.coerceAtLeast(1)) {
                reports.removeFirst()
            }
        }
    }

    fun latestReport(): TurnDiagnosticReport? = synchronized(lock) {
        reports.lastOrNull()
    }

    fun allReports(): List<TurnDiagnosticReport> = synchronized(lock) {
        reports.toList()
    }

    fun hasReport(): Boolean = synchronized(lock) {
        reports.isNotEmpty()
    }

    fun getLatestSanitizedReport(): String {
        val report = latestReport() ?: return "暂无诊断记录（完成一次端侧调研后可在此复制脱敏诊断报告）。"
        return scrub(formatReport(report))
    }

    fun formatLatestForClipboard(): String = getLatestSanitizedReport()

    fun clear() {
        synchronized(lock) {
            reports.clear()
        }
    }

    private fun sanitizeReport(raw: TurnDiagnosticReport): TurnDiagnosticReport {
        return raw.copy(
            model = scrub(raw.model),
            baseUrlHost = scrub(raw.baseUrlHost),
            dossierStatus = scrub(raw.dossierStatus),
            droppedHallucinatedIds = raw.droppedHallucinatedIds.map(::scrub),
            backfilledShopNames = raw.backfilledShopNames.map(::scrub),
            mergedDuplicatePairs = raw.mergedDuplicatePairs.map(::scrub),
            unverifiedSources = raw.unverifiedSources.map(::scrub),
            errorMessage = raw.errorMessage?.let(::scrub),
            steps = raw.steps.map { step ->
                step.copy(
                    toolName = scrub(step.toolName),
                    status = scrub(step.status),
                    errorCode = step.errorCode?.let(::scrub),
                    errorMessage = step.errorMessage?.let(::scrub),
                    observationPreview = scrub(step.observationPreview).take(MAX_PREVIEW_CHARS)
                )
            }
        )
    }

    private fun formatReport(r: TurnDiagnosticReport): String = buildString {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val totalElapsedSec = ((r.finishedAtMs - r.startedAtMs).coerceAtLeast(0L)) / 1000.0
        appendLine("=== 食途端侧调研脱敏诊断报告 ===")
        appendLine("报告 ID: ${r.reportId} | 会话: ${r.sessionId} | 轮次 ID: ${r.turnId}")
        appendLine("时间: ${fmt.format(Date(r.startedAtMs))} -> ${fmt.format(Date(r.finishedAtMs))} (总耗时 ${String.format(Locale.US, "%.1fs", totalElapsedSec)})")
        appendLine("模型: ${r.model} @ ${r.baseUrlHost} | 工具轮次: ${r.rounds}")
        appendLine(
            "Token 用量: prompt=${r.tokenUsage.promptTokens}, completion=${r.tokenUsage.completionTokens}, " +
                "cache_hit=${r.tokenUsage.cachedPromptTokens}, total=${r.tokenUsage.totalTokens}" +
                (r.tokenUsage.estimatedCostYuan?.let { ", 估算=¥${String.format(Locale.US, "%.4f", it)}" } ?: "")
        )
        appendLine("终态组装: ${r.dossierStatus} | 已取消=${r.cancelled}")
        if (!r.errorMessage.isNullOrBlank()) {
            appendLine("错误信息: ${r.errorMessage}")
        }
        if (r.droppedHallucinatedIds.isNotEmpty()) {
            appendLine("拦截幻觉 ID (${r.droppedHallucinatedIds.size}): ${r.droppedHallucinatedIds.joinToString(", ")}")
        }
        if (r.backfilledShopNames.isNotEmpty()) {
            appendLine("自动补查坐标 (${r.backfilledShopNames.size}): ${r.backfilledShopNames.joinToString(", ")}")
        }
        if (r.mergedDuplicatePairs.isNotEmpty()) {
            appendLine("跨源去重合并 (${r.mergedDuplicatePairs.size}): ${r.mergedDuplicatePairs.joinToString(" | ")}")
        }
        if (r.unverifiedSources.isNotEmpty()) {
            appendLine("未核验来源: ${r.unverifiedSources.joinToString(", ")}")
        }
        appendLine("--- 工具执行轨迹 (${r.steps.size}) ---")
        r.steps.forEachIndexed { idx, s ->
            val cacheTag = if (s.cacheHit) " [CACHE]" else ""
            val waitTag = if (s.pausedWaitMs > 0L) " [WAIT=${s.pausedWaitMs}ms]" else ""
            val errTag = listOfNotNull(s.errorCode, s.errorMessage).joinToString(": ").takeIf { it.isNotBlank() }
                ?.let { " | ERR=$it" } ?: ""
            appendLine("${idx + 1}. [R${s.round}] ${s.toolName} -> ${s.status} (${s.durationMs}ms)$cacheTag$waitTag$errTag")
            if (s.observationPreview.isNotBlank()) {
                appendLine("   obs: ${s.observationPreview.replace("\n", " / ")}")
            }
        }
    }.trimEnd()

    internal fun scrub(raw: String): String {
        if (raw.isEmpty()) return raw
        var out = secretRedactor(raw)
        out = BEARER_PATTERN.replace(out, "Bearer [REDACTED]")
        out = SK_KEY_PATTERN.replace(out, "sk-[REDACTED]")
        out = SENSITIVE_KV_PATTERN.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = COOKIE_HEADER_PATTERN.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        return out
    }

    companion object {
        private const val MAX_PREVIEW_CHARS = 320
        private val BEARER_PATTERN = Regex("(?i)\\bBearer\\s+[A-Za-z0-9._\\-+/=]{6,}")
        private val SK_KEY_PATTERN = Regex("\\bsk-[A-Za-z0-9_\\-]{8,}")
        private val SENSITIVE_KV_PATTERN = Regex(
            "(?i)((?:api[_-]?key|llm[_-]?api[_-]?key|amap[_-]?key|(?<![A-Za-z0-9_])key|access_token|refresh_token|auth_token|web_session|dper|cticket|id_token|customer-sso-sid)\\s*[:=]\\s*\"?)([^&\\s\"',;}\\]]+)"
        )
        private val COOKIE_HEADER_PATTERN = Regex("(?im)^((?:set-)?cookie\\s*:\\s*)(.+)$")
    }
}
