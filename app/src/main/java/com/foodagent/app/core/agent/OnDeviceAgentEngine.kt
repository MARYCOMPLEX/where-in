package com.foodagent.app.core.agent

import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.ChatMessage
import com.foodagent.app.core.model.DiagnosticItem
import com.foodagent.app.core.model.DiagnosticStatus
import com.foodagent.app.core.model.MessageRole
import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.ShopProfileRecord
import com.foodagent.app.core.model.TurnMemorySummary
import com.foodagent.app.core.model.TurnTokenUsage
import com.foodagent.app.core.network.SseFrame
import com.foodagent.app.core.storage.AgentCacheStore
import com.foodagent.app.core.tools.OnDeviceToolExecutor
import com.foodagent.app.core.tools.ToolCallInvocation
import com.foodagent.app.core.tools.ToolExecutionContext
import com.foodagent.app.core.tools.ToolExecutionResult
import com.foodagent.app.core.tools.ToolProgressEvent
import com.foodagent.app.core.tools.ToolStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class AgentTurnRequest(
    val sessionId: String,
    val query: String,
    val config: AppConfig,
    val history: List<ChatMessage>,
    val priorTurnMemories: List<TurnMemorySummary> = emptyList(),
    val pinnedShops: List<PinnedShop> = emptyList(),
    val ephemeralGpsWgs84: Pair<Double, Double>? = null,
    val turnId: String = "turn_${UUID.randomUUID().toString().take(8)}",
    val nowEpochMs: Long = System.currentTimeMillis(),
    val timeZoneId: String = TimeZone.getDefault().id
)

data class AgentTurnOutcome(
    val sessionId: String,
    val turnId: String,
    val completed: Boolean,
    val cancelled: Boolean = false,
    val finalMarkdown: String = "",
    val resultJson: JSONObject? = null,
    val turnMemory: TurnMemorySummary? = null,
    val tokenUsage: TurnTokenUsage = TurnTokenUsage(),
    val errorMessage: String? = null,
    val diagnosticReportId: String? = null
)

/**
 * Pure on-device ReAct Agent Engine.
 *
 * Orchestrates OpenAI-compatible streaming LLM calls, 13 on-device tools via `OnDeviceToolExecutor`,
 * deterministic fact grounding via `TurnFactLedger` + `DossierAssembler`, configurable guardrails
 * (rounds / input tokens / wall-clock excluding human challenge & background waits), full cancellation,
 * foreground service notifications, and existing `SseFrame` emission for zero-diff UI rendering.
 */
class OnDeviceAgentEngine(
    private val llmClient: LlmStreamClient,
    private val toolExecutor: OnDeviceToolExecutor,
    private val shopProfileSink: suspend (List<ShopProfileRecord>) -> Unit = {},
    private val diagnosticStore: DiagnosticReportStore = DiagnosticReportStore(),
    private val webViewStopper: () -> Unit = {},
    private val foregroundNotifier: AgentForegroundNotifier? = null,
    private val clockMs: () -> Long = System::currentTimeMillis
) {

    constructor(
        llmClient: LlmStreamClient,
        toolExecutor: OnDeviceToolExecutor,
        cacheStore: AgentCacheStore,
        diagnosticStore: DiagnosticReportStore = DiagnosticReportStore(),
        webViewStopper: () -> Unit = {},
        foregroundNotifier: AgentForegroundNotifier? = null,
        clockMs: () -> Long = System::currentTimeMillis
    ) : this(
        llmClient = llmClient,
        toolExecutor = toolExecutor,
        shopProfileSink = { records -> cacheStore.upsertShopProfiles(records, clockMs()) },
        diagnosticStore = diagnosticStore,
        webViewStopper = webViewStopper,
        foregroundNotifier = foregroundNotifier,
        clockMs = clockMs
    )

    private val dossierAssembler = DossierAssembler()
    private val frameSeq = AtomicLong(0L)
    private val manualCancelRequested = AtomicBoolean(false)

    @Volatile
    private var activeInnerJob: Job? = null

    fun cancelActiveTurn() {
        manualCancelRequested.set(true)
        runCatching { llmClient.cancelActiveCalls() }
        runCatching { toolExecutor.cancelActiveTools() }
        runCatching { webViewStopper() }
        activeInnerJob?.cancel(CancellationException("User cancelled active turn"))
    }

    suspend fun probeLlm(config: AppConfig): DiagnosticItem {
        val result = llmClient.testConfiguration(
            baseUrl = config.llmBaseUrl,
            model = config.llmModel,
            temperature = config.temperature
        )
        val status = when {
            result.ok && result.supportsToolCalling -> DiagnosticStatus.OK
            result.errorCategory == LlmErrorCategory.TOOL_CALLING_UNSUPPORTED -> DiagnosticStatus.WARN
            else -> DiagnosticStatus.ERROR
        }
        return DiagnosticItem(
            id = "llm",
            title = "大模型与工具调用",
            status = status,
            message = result.message
        )
    }

    suspend fun runTurn(
        request: AgentTurnRequest,
        onFrame: (SseFrame) -> Unit,
        onUsageUpdate: ((TurnTokenUsage) -> Unit)? = null
    ): AgentTurnOutcome {
        manualCancelRequested.set(false)
        val reportId = "diag_${UUID.randomUUID().toString().take(8)}"
        val startedAtMs = clockMs()
        val cfg = request.config
        val maxRounds = cfg.maxRounds.coerceIn(1, 15)
        val maxInputTokens = cfg.maxInputTokens.coerceAtLeast(8_000)
        val maxActiveMs = cfg.runTimeoutSec.coerceAtLeast(30) * 1000L
        val baseUrlHost = cfg.llmBaseUrl.trim().toHttpUrlOrNull()?.host.orEmpty().ifBlank { cfg.llmBaseUrl.take(40) }

        val ledger = TurnFactLedger()
        ledger.restoreFromPriorSummaries(request.priorTurnMemories)

        val enabledTools = toolExecutor.enabledToolNames(cfg)
        val openAiTools = toolExecutor.openAiToolsFor(cfg)
        AppDebugLogger.i(
            "AGENT",
            "turnStart session=${request.sessionId} turn=${request.turnId} model=${cfg.llmModel}@$baseUrlHost " +
                "maxRounds=$maxRounds queryLen=${request.query.length} tools=${enabledTools.size} " +
                "priorTurns=${request.priorTurnMemories.size} pinned=${request.pinnedShops.size} hasGps=${request.ephemeralGpsWgs84 != null}"
        )
        val priorContext = ledger.renderPriorContextForPrompt(request.priorTurnMemories)
        val systemPrompt = AgentPrompts.buildSystemPrompt(
            config = cfg,
            enabledTools = enabledTools,
            pinnedShops = request.pinnedShops,
            hasEphemeralGps = request.ephemeralGpsWgs84 != null,
            priorLedgerContext = priorContext,
            nowEpochMs = request.nowEpochMs,
            timeZoneId = request.timeZoneId
        )

        val messages = buildInitialMessages(systemPrompt, request.history, request.query)
        val diagnosticSteps = mutableListOf<DiagnosticStepRecord>()
        val unverifiedSources = LinkedHashSet<String>()
        if (!cfg.enableXhs) unverifiedSources.add("小红书（已关闭）")
        if (!cfg.enableDianping) unverifiedSources.add("大众点评（已关闭）")
        if (!cfg.enableCtrip) unverifiedSources.add("携程酒店（已关闭）")
        if (!cfg.enableAmap) unverifiedSources.add("高德地理路网（已关闭）")

        var totalPromptTokens = 0
        var totalCompletionTokens = 0
        var totalCachedPromptTokens = 0
        var completedToolRounds = 0
        var llmCallRounds = 0
        var accumulatedPausedWaitMs = 0L

        val streamedVisibleSoFar = StringBuilder()
        var finalVisibleMarkdown = ""
        var rawDossierJson: String? = null
        var step1Open = false
        var finalOutcome: AgentTurnOutcome? = null
        val cancellationFinalized = AtomicBoolean(false)

        fun currentUsage(): TurnTokenUsage {
            val total = totalPromptTokens + totalCompletionTokens
            val cost = computeEstimatedCost(
                promptTokens = totalPromptTokens,
                completionTokens = totalCompletionTokens,
                inputPricePer1M = cfg.inputPricePer1MTokensYuan,
                outputPricePer1M = cfg.outputPricePer1MTokensYuan
            )
            return TurnTokenUsage(
                promptTokens = totalPromptTokens,
                completionTokens = totalCompletionTokens,
                cachedPromptTokens = totalCachedPromptTokens,
                totalTokens = total,
                rounds = llmCallRounds,
                estimatedCostYuan = cost
            )
        }

        fun emit(event: String, json: JSONObject) {
            onFrame(
                SseFrame(
                    id = "${request.turnId}_${frameSeq.incrementAndGet()}",
                    event = event,
                    json = json,
                    rawData = json.toString()
                )
            )
        }

        fun accumulateUsage(u: LlmUsage) {
            llmCallRounds += 1
            totalPromptTokens += u.promptTokens
            totalCompletionTokens += u.completionTokens
            totalCachedPromptTokens += u.cachedPromptTokens
            onUsageUpdate?.invoke(currentUsage())
        }

        suspend fun finalizeCancelledTurn(): AgentTurnOutcome {
            val partialText = streamedVisibleSoFar.toString().trim()
            val usageSnapshot = currentUsage()
            if (cancellationFinalized.compareAndSet(false, true)) {
                withContext(NonCancellable) {
                    runCatching { llmClient.cancelActiveCalls() }
                    runCatching { toolExecutor.cancelActiveTools() }
                    runCatching { webViewStopper() }
                    emit(
                        "done",
                        JSONObject()
                            .put("message", "已停止调研")
                            .put("cancelled", true)
                    )
                    diagnosticStore.record(
                        TurnDiagnosticReport(
                            reportId = reportId,
                            sessionId = request.sessionId,
                            turnId = request.turnId,
                            startedAtMs = startedAtMs,
                            finishedAtMs = clockMs(),
                            model = cfg.llmModel,
                            baseUrlHost = baseUrlHost,
                            rounds = completedToolRounds,
                            dossierStatus = "cancelled",
                            unverifiedSources = unverifiedSources.toList(),
                            cancelled = true,
                            errorMessage = "用户已停止调研",
                            tokenUsage = usageSnapshot,
                            steps = diagnosticSteps.toList()
                        )
                    )
                }
            }
            return AgentTurnOutcome(
                sessionId = request.sessionId,
                turnId = request.turnId,
                completed = false,
                cancelled = true,
                finalMarkdown = partialText,
                tokenUsage = usageSnapshot,
                errorMessage = null,
                diagnosticReportId = reportId
            )
        }

        fun activeElapsedMs(): Long = (clockMs() - startedAtMs - accumulatedPausedWaitMs).coerceAtLeast(0L)

        foregroundNotifier?.onTurnStarted(request.query.take(24), "正在规划小红书、点评与路网取证路径…")

        try {
            coroutineScope {
                val innerJob = launch {
                    emit(
                        "step_start",
                        JSONObject()
                            .put("step", "step1")
                            .put("name", "planner")
                            .put("kind", "think")
                            .put("label", "理解诉求并自主规划工具路径")
                            .put("target", request.query.take(24))
                            .put("status", "running")
                    )
                    step1Open = true

                    var guardrailReason: String? = null
                    var finishedNaturally = false
                    var round = 1

                    while (round <= maxRounds) {
                        currentCoroutineContext().ensureActive()

                        // Check token and wall-clock guardrails before starting next tool-capable round
                        if (round > 1) {
                            val elapsed = activeElapsedMs()
                            when {
                                totalPromptTokens >= maxInputTokens -> {
                                    guardrailReason = "已达到单次调研输入 Token 上限（$maxInputTokens）"
                                    break
                                }
                                elapsed >= maxActiveMs -> {
                                    guardrailReason = "已达到单次调研有效时长上限（${cfg.runTimeoutSec} 秒，不含验证与后台挂起）"
                                    break
                                }
                            }
                        }

                        val splitter = DossierStreamSplitter()
                        var lastReasonProgressAt = 0L
                        val llmResp = llmClient.streamChat(
                            request = LlmStreamRequest(
                                baseUrl = cfg.llmBaseUrl,
                                model = cfg.llmModel,
                                messages = messages,
                                tools = openAiTools.takeIf { it.length() > 0 },
                                temperature = cfg.temperature,
                                includeUsage = true
                            ),
                            onContentDelta = { delta ->
                                val safeVisible = splitter.append(delta)
                                if (safeVisible.isNotEmpty()) {
                                    streamedVisibleSoFar.append(safeVisible)
                                    emit("chunk", JSONObject().put("delta", safeVisible))
                                }
                            },
                            onReasoningDelta = { _ ->
                                val now = clockMs()
                                if (now - lastReasonProgressAt >= 600L) {
                                    lastReasonProgressAt = now
                                    emit(
                                        "progress",
                                        JSONObject()
                                            .put("step", "step1")
                                            .put("message", "第 $round 轮深度思考中…")
                                    )
                                }
                            }
                        )
                        accumulateUsage(llmResp.usage)
                        AppDebugLogger.i(
                            "LLM",
                            "round=$round finish=${llmResp.finishReason} in=${llmResp.usage.promptTokens} " +
                                "out=${llmResp.usage.completionTokens} cache=${llmResp.usage.cachedPromptTokens} " +
                                "toolCalls=${llmResp.toolCalls.map { it.name }} contentLen=${llmResp.content.length} " +
                                "reasoningLen=${llmResp.reasoningContent?.length ?: 0}"
                        )

                        if (llmResp.toolCalls.isEmpty()) {
                            val split = splitter.finish()
                            if (split.trailingFlushDelta.isNotEmpty()) {
                                streamedVisibleSoFar.append(split.trailingFlushDelta)
                                emit("chunk", JSONObject().put("delta", split.trailingFlushDelta))
                            }
                            finalVisibleMarkdown = split.visibleMarkdown.ifBlank { streamedVisibleSoFar.toString().trim() }
                            rawDossierJson = split.rawDossierJson
                            finishedNaturally = true
                            break
                        }

                        // Tool calls requested
                        val preambleFlush = splitter.finish().trailingFlushDelta
                        if (preambleFlush.isNotEmpty()) {
                            streamedVisibleSoFar.append(preambleFlush)
                            emit("chunk", JSONObject().put("delta", preambleFlush))
                        }
                        if (streamedVisibleSoFar.isNotEmpty() && !streamedVisibleSoFar.endsWith("\n\n")) {
                            streamedVisibleSoFar.append("\n\n")
                            emit("chunk", JSONObject().put("delta", "\n\n"))
                        }
                        if (step1Open) {
                            emit(
                                "step_done",
                                JSONObject()
                                    .put("step", "step1")
                                    .put("ok", true)
                                    .put("result", "第 $round 轮调度 ${llmResp.toolCalls.size} 项工具")
                            )
                            step1Open = false
                        }

                        completedToolRounds = round
                        messages.put(buildAssistantToolCallMessage(llmResp))

                        val acceptedCalls = llmResp.toolCalls.take(MAX_TOOLS_PER_ROUND)
                        val overflowCalls = llmResp.toolCalls.drop(MAX_TOOLS_PER_ROUND)

                        val invocations = acceptedCalls.map { tc ->
                            val parsedArgs = runCatching { JSONObject(tc.argumentsJson) }.getOrElse { JSONObject() }
                            ToolCallInvocation(callId = tc.id, toolName = tc.name, args = parsedArgs)
                        }

                        // Emit step_start grouped by domain step ID
                        val stepGroups = LinkedHashMap<String, MutableList<ToolCallInvocation>>()
                        invocations.forEach { inv ->
                            val stepId = mapToolToStepId(inv.toolName, round)
                            stepGroups.getOrPut(stepId) { mutableListOf() }.add(inv)
                        }
                        stepGroups.forEach { (stepId, group) ->
                            val (kind, label) = mapStepMeta(stepId, group.first().toolName)
                            foregroundNotifier?.onStepUpdated(label)
                            val subTasks = JSONArray()
                            group.forEach { inv ->
                                subTasks.put(
                                    JSONObject()
                                        .put("id", inv.callId)
                                        .put("title", describeToolCall(inv.toolName, inv.args))
                                        .put("done", false)
                                        .put("active", true)
                                )
                            }
                            emit(
                                "step_start",
                                JSONObject()
                                    .put("step", stepId)
                                    .put("name", group.first().toolName)
                                    .put("kind", kind)
                                    .put("label", label)
                                    .put("target", request.query.take(24))
                                    .put("status", "running")
                                    .put("tasks", subTasks)
                            )
                        }

                        // Execute parallel batch and deduct wall-clock / max pausedWaitMs (never double-count!)
                        val batchStartMs = clockMs()
                        val batchResults = toolExecutor.executeBatch(invocations) { callId ->
                            val inv = invocations.firstOrNull { it.callId == callId }
                            val stepId = inv?.let { mapToolToStepId(it.toolName, round) } ?: "step_geo_r$round"
                            val title = inv?.let { describeToolCall(it.toolName, it.args) } ?: callId
                            ToolExecutionContext(
                                sessionId = request.sessionId,
                                turnId = request.turnId,
                                callId = callId,
                                config = cfg,
                                ephemeralGpsWgs84 = request.ephemeralGpsWgs84,
                                pinnedShops = request.pinnedShops,
                                nowEpochMs = request.nowEpochMs,
                                timeZoneId = request.timeZoneId,
                                onProgress = { ev ->
                                    when (ev) {
                                        is ToolProgressEvent.Info -> emit(
                                            "progress",
                                            JSONObject()
                                                .put("step", stepId)
                                                .put("kind", "tool_item")
                                                .put("item_id", callId)
                                                .put("title", title)
                                                .put("message", ev.message)
                                                .put("done", false)
                                                .put("active", true)
                                        )
                                        is ToolProgressEvent.AwaitingHumanChallenge -> {
                                            foregroundNotifier?.onChallengeNeedsUser(ev.platformLabel, ev.reason)
                                            emit(
                                                "progress",
                                                JSONObject()
                                                    .put("step", stepId)
                                                    .put("kind", "tool_item")
                                                    .put("item_id", callId)
                                                    .put("title", "$title · 等待${ev.platformLabel}验证")
                                                    .put("message", ev.reason)
                                                    .put("done", false)
                                                    .put("active", true)
                                            )
                                        }
                                        is ToolProgressEvent.PausedInBackground -> {
                                            foregroundNotifier?.onWebViewPausedInBackground(ev.platformLabel)
                                            emit(
                                                "progress",
                                                JSONObject()
                                                    .put("step", stepId)
                                                    .put("kind", "tool_item")
                                                    .put("item_id", callId)
                                                    .put("title", "$title · 后台持续采集中")
                                                    .put("message", "正在后台采集${ev.platformLabel}")
                                                    .put("done", false)
                                                    .put("active", true)
                                            )
                                        }
                                        is ToolProgressEvent.ResumedFromWait -> {
                                            foregroundNotifier?.onChallengeCleared()
                                            foregroundNotifier?.onStepUpdated("已完成${ev.platformLabel}验证，继续采集…")
                                            emit(
                                                "progress",
                                                JSONObject()
                                                    .put("step", stepId)
                                                    .put("kind", "tool_item")
                                                    .put("item_id", callId)
                                                    .put("title", title)
                                                    .put("message", "已恢复${ev.platformLabel}采集")
                                                    .put("done", false)
                                                    .put("active", true)
                                            )
                                        }
                                    }
                                }
                            )
                        }
                        val batchElapsedMs = (clockMs() - batchStartMs).coerceAtLeast(0L)
                        val maxBatchPausedMs = batchResults.maxOfOrNull { it.second.pausedWaitMs } ?: 0L
                        val effectivePausedMs = if (batchElapsedMs > 0L) {
                            maxBatchPausedMs.coerceAtMost(batchElapsedMs)
                        } else {
                            maxBatchPausedMs
                        }
                        accumulatedPausedWaitMs += effectivePausedMs

                        // Process results per domain group & feed trimmed observations back to LLM
                        val stepSuccessBadges = LinkedHashMap<String, MutableList<String>>()
                        val stepFailures = LinkedHashMap<String, MutableList<String>>()

                        batchResults.forEach { (inv, res) ->
                            val stepId = mapToolToStepId(inv.toolName, round)
                            val reg = ledger.registerToolResult(inv.toolName, inv.args, res)

                            messages.put(
                                JSONObject()
                                    .put("role", "tool")
                                    .put("tool_call_id", inv.callId)
                                    .put("name", inv.toolName)
                                    .put("content", reg.llmObservation)
                            )

                            diagnosticSteps.add(
                                DiagnosticStepRecord(
                                    round = round,
                                    toolName = inv.toolName,
                                    status = res.status.name,
                                    durationMs = res.durationMs,
                                    pausedWaitMs = res.pausedWaitMs,
                                    cacheHit = res.cacheHit,
                                    errorCode = res.errorCode,
                                    errorMessage = res.errorMessage,
                                    observationPreview = reg.llmObservation.take(280)
                                )
                            )

                            val title = describeToolCall(inv.toolName, inv.args)
                            val okStatus = res.status == ToolStatus.OK_WITH_DATA || res.status == ToolStatus.OK_EMPTY
                            emit(
                                "progress",
                                JSONObject()
                                    .put("step", stepId)
                                    .put("kind", "tool_item")
                                    .put("item_id", inv.callId)
                                    .put("title", title)
                                    .put("message", if (res.cacheHit) "${reg.summaryBadge} (缓存)" else reg.summaryBadge)
                                    .put("done", true)
                                    .put("active", false)
                            )

                            if (okStatus) {
                                stepSuccessBadges.getOrPut(stepId) { mutableListOf() }.add(reg.summaryBadge)
                            } else {
                                val errSummary = res.errorMessage?.takeIf { it.isNotBlank() }
                                    ?: "${inv.toolName} ${res.errorCode ?: res.status.name}"
                                stepFailures.getOrPut(stepId) { mutableListOf() }.add(errSummary)
                                unverifiedSources.add(formatUnverifiedLabel(inv.toolName, res))
                            }
                        }

                        // Pair any overflow calls (>4 per round) with a clean tool response to keep OpenAI history valid
                        overflowCalls.forEach { tc ->
                            messages.put(
                                JSONObject()
                                    .put("role", "tool")
                                    .put("tool_call_id", tc.id)
                                    .put("name", tc.name)
                                    .put("content", "[单轮并发上限为 $MAX_TOOLS_PER_ROUND，本条调用已跳过，如需可于下一轮发起。]")
                            )
                        }

                        stepGroups.keys.forEach { stepId ->
                            val oks = stepSuccessBadges[stepId].orEmpty()
                            val fails = stepFailures[stepId].orEmpty()
                            if (oks.isNotEmpty()) {
                                val summary = oks.joinToString(" · ") +
                                    if (fails.isNotEmpty()) "（部分降级）" else ""
                                emit(
                                    "step_done",
                                    JSONObject()
                                        .put("step", stepId)
                                        .put("ok", true)
                                        .put("result", summary)
                                )
                            } else {
                                emit(
                                    "step_error",
                                    JSONObject()
                                        .put("step", stepId)
                                        .put("error", fails.firstOrNull() ?: "数据源暂不可用，已降级继续")
                                )
                            }
                        }

                        round += 1
                    }

                    // If loop exhausted without natural final text, force final no-tools synthesis
                    if (!finishedNaturally) {
                        val reason = guardrailReason ?: "已达到最大工具轮次上限（$maxRounds 轮）"
                        if (step1Open) {
                            emit("step_done", JSONObject().put("step", "step1").put("ok", true).put("result", "转入收尾汇总"))
                            step1Open = false
                        }
                        foregroundNotifier?.onStepUpdated("已达护栏上限，正在基于台账生成最终回答…")
                        emit(
                            "step_start",
                            JSONObject()
                                .put("step", "step6")
                                .put("name", "synthesize")
                                .put("kind", "write")
                                .put("label", "基于已有事实台账生成收尾决策报告")
                                .put("target", request.query.take(24))
                                .put("status", "running")
                        )
                        messages.put(
                            JSONObject()
                                .put("role", "user")
                                .put("content", AgentPrompts.buildGuardrailFinalInstruction(reason, unverifiedSources.toList()))
                        )

                        val finalSplitter = DossierStreamSplitter()
                        val forcedResp = llmClient.streamChat(
                            request = LlmStreamRequest(
                                baseUrl = cfg.llmBaseUrl,
                                model = cfg.llmModel,
                                messages = messages,
                                tools = null, // Hard-disable tools on forced closing round
                                temperature = cfg.temperature,
                                includeUsage = true
                            ),
                            onContentDelta = { delta ->
                                val safeVisible = finalSplitter.append(delta)
                                if (safeVisible.isNotEmpty()) {
                                    streamedVisibleSoFar.append(safeVisible)
                                    emit("chunk", JSONObject().put("delta", safeVisible))
                                }
                            }
                        )
                        accumulateUsage(forcedResp.usage)
                        val split = finalSplitter.finish()
                        if (split.trailingFlushDelta.isNotEmpty()) {
                            streamedVisibleSoFar.append(split.trailingFlushDelta)
                            emit("chunk", JSONObject().put("delta", split.trailingFlushDelta))
                        }
                        finalVisibleMarkdown = split.visibleMarkdown.ifBlank { streamedVisibleSoFar.toString().trim() }
                        rawDossierJson = split.rawDossierJson
                    } else {
                        if (step1Open) {
                            emit("step_done", JSONObject().put("step", "step1").put("ok", true).put("result", "直接综合生成回复"))
                            step1Open = false
                        }
                        emit(
                            "step_start",
                            JSONObject()
                                .put("step", "step6")
                                .put("name", "assemble")
                                .put("kind", "write")
                                .put("label", "交叉核验事实台账并生成决策卡片")
                                .put("target", request.query.take(24))
                                .put("status", "running")
                        )
                    }

                    // Deterministic Assembly Phase (D3 grounding + backfill <=8 + 300m dedup + fallback)
                    currentCoroutineContext().ensureActive()
                    foregroundNotifier?.onStepUpdated("正在按事实台账核验坐标与生成卡片…")

                    val assembly = dossierAssembler.assemble(
                        visibleMarkdown = finalVisibleMarkdown,
                        rawDossierJson = rawDossierJson,
                        ledger = ledger,
                        config = cfg,
                        cityHint = "",
                        unverifiedSourcesFromRun = unverifiedSources.toList(),
                        tokenUsage = currentUsage(),
                        nowEpochMs = request.nowEpochMs,
                        timeZoneId = request.timeZoneId,
                        geoResolver = { keyword, city ->
                            val backfillCallId = "bf_${UUID.randomUUID().toString().take(8)}"
                            val args = JSONObject()
                                .put("keyword", keyword)
                                .put("limit", 3)
                                .apply { if (city.isNotBlank()) put("city", city) }
                            val bfCtx = ToolExecutionContext(
                                sessionId = request.sessionId,
                                turnId = request.turnId,
                                callId = backfillCallId,
                                config = cfg,
                                ephemeralGpsWgs84 = null,
                                pinnedShops = request.pinnedShops,
                                nowEpochMs = request.nowEpochMs,
                                timeZoneId = request.timeZoneId
                            )
                            val bfRes = toolExecutor.execute("geo_resolve_location", args, bfCtx)
                            diagnosticSteps.add(
                                DiagnosticStepRecord(
                                    round = completedToolRounds + 1,
                                    toolName = "geo_resolve_location(backfill:$keyword)",
                                    status = bfRes.status.name,
                                    durationMs = bfRes.durationMs,
                                    cacheHit = bfRes.cacheHit,
                                    errorCode = bfRes.errorCode,
                                    errorMessage = bfRes.errorMessage
                                )
                            )
                            bfRes
                        }
                    )
                    AppDebugLogger.i(
                        "DOSSIER",
                        "assembled status=${assembly.dossierStatus} shops=${assembly.resultJson.optJSONArray("restaurants")?.length() ?: 0} " +
                            "hotels=${assembly.resultJson.optJSONArray("hotels")?.length() ?: 0} " +
                            "reviews=${assembly.resultJson.optJSONArray("review_highlights")?.length() ?: 0} " +
                            "markers=${assembly.resultJson.optJSONArray("spatial_markers")?.length() ?: 0} " +
                            "dropped=${assembly.droppedHallucinatedIds.size} backfilled=${assembly.backfilledShopNames.size} " +
                            "merged=${assembly.mergedDuplicatePairs.size} unverified=${assembly.unverifiedSources.size}"
                    )

                    if (assembly.shopProfilesToPersist.isNotEmpty()) {
                        runCatching { shopProfileSink(assembly.shopProfilesToPersist) }
                    }

                    emit(
                        "step_done",
                        JSONObject()
                            .put("step", "step6")
                            .put("ok", true)
                            .put("result", "台账核验完成（${assembly.dossierStatus}）")
                    )

                    emit("result", assembly.resultJson)
                    emit(
                        "done",
                        JSONObject()
                            .put("message", "端侧调研完成")
                            .put("cancelled", false)
                    )

                    val memorySummary = ledger.exportTurnMemorySummary(
                        turnId = request.turnId,
                        userQuery = request.query,
                        answerSummary = assembly.cleanSummary,
                        dossierJson = assembly.dossierJsonNormalized,
                        createdAt = clockMs()
                    )

                    val usageSnapshot = currentUsage()
                    diagnosticStore.record(
                        TurnDiagnosticReport(
                            reportId = reportId,
                            sessionId = request.sessionId,
                            turnId = request.turnId,
                            startedAtMs = startedAtMs,
                            finishedAtMs = clockMs(),
                            model = cfg.llmModel,
                            baseUrlHost = baseUrlHost,
                            rounds = completedToolRounds,
                            dossierStatus = assembly.dossierStatus,
                            droppedHallucinatedIds = assembly.droppedHallucinatedIds,
                            backfilledShopNames = assembly.backfilledShopNames,
                            mergedDuplicatePairs = assembly.mergedDuplicatePairs,
                            unverifiedSources = assembly.unverifiedSources,
                            cancelled = false,
                            errorMessage = null,
                            tokenUsage = usageSnapshot,
                            steps = diagnosticSteps.toList()
                        )
                    )

                    finalOutcome = AgentTurnOutcome(
                        sessionId = request.sessionId,
                        turnId = request.turnId,
                        completed = true,
                        cancelled = false,
                        finalMarkdown = assembly.cleanSummary,
                        resultJson = assembly.resultJson,
                        turnMemory = memorySummary,
                        tokenUsage = usageSnapshot,
                        errorMessage = null,
                        diagnosticReportId = reportId
                    )
                    val completionSnippet = assembly.cleanSummary
                        .replace(Regex("[#*`>\\n]+"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                        .take(80)
                    runCatching {
                        foregroundNotifier?.onTurnCompletedInBackground(request.query, completionSnippet)
                    }
                }
                activeInnerJob = innerJob
                innerJob.join()
            }

            finalOutcome?.let { return it }
            if (manualCancelRequested.get()) {
                return finalizeCancelledTurn()
            }
            return AgentTurnOutcome(
                sessionId = request.sessionId,
                turnId = request.turnId,
                completed = false,
                cancelled = false,
                finalMarkdown = streamedVisibleSoFar.toString().trim(),
                tokenUsage = currentUsage(),
                diagnosticReportId = reportId
            )
        } catch (ce: CancellationException) {
            val outcome = finalizeCancelledTurn()
            if (manualCancelRequested.get() && currentCoroutineContext()[Job]?.isActive == true) {
                return outcome
            }
            throw ce
        } catch (e: Exception) {
            val code = (e as? LlmException)?.category?.name ?: "ENGINE_ERROR"
            val safeMsg = diagnosticStore.scrub(e.message ?: "端侧调研执行异常")
            AppDebugLogger.e("AGENT", "turnError code=$code msg=$safeMsg", e)
            val partialText = streamedVisibleSoFar.toString().trim()
            val usageSnapshot = currentUsage()
            withContext(NonCancellable) {
                emit(
                    "error",
                    JSONObject().put(
                        "error",
                        JSONObject()
                            .put("code", code)
                            .put("message", safeMsg)
                    )
                )
                diagnosticStore.record(
                    TurnDiagnosticReport(
                        reportId = reportId,
                        sessionId = request.sessionId,
                        turnId = request.turnId,
                        startedAtMs = startedAtMs,
                        finishedAtMs = clockMs(),
                        model = cfg.llmModel,
                        baseUrlHost = baseUrlHost,
                        rounds = completedToolRounds,
                        dossierStatus = "error",
                        unverifiedSources = unverifiedSources.toList(),
                        cancelled = false,
                        errorMessage = safeMsg,
                        tokenUsage = usageSnapshot,
                        steps = diagnosticSteps.toList()
                    )
                )
            }
            return AgentTurnOutcome(
                sessionId = request.sessionId,
                turnId = request.turnId,
                completed = false,
                cancelled = false,
                finalMarkdown = partialText,
                tokenUsage = usageSnapshot,
                errorMessage = safeMsg,
                diagnosticReportId = reportId
            )
        } finally {
            activeInnerJob = null
            withContext(NonCancellable) {
                runCatching { foregroundNotifier?.onTurnFinished() }
            }
        }
    }

    private fun buildInitialMessages(
        systemPrompt: String,
        history: List<ChatMessage>,
        currentQuery: String
    ): JSONArray = JSONArray().apply {
        put(JSONObject().put("role", "system").put("content", systemPrompt))
        history.takeLast(8).forEach { msg ->
            if (msg.content.isNotBlank()) {
                val role = if (msg.role == MessageRole.USER) "user" else "assistant"
                put(JSONObject().put("role", role).put("content", msg.content.take(1000)))
            }
        }
        put(JSONObject().put("role", "user").put("content", currentQuery))
    }

    private fun buildAssistantToolCallMessage(resp: LlmStreamResponse): JSONObject = JSONObject().apply {
        put("role", "assistant")
        if (resp.content.isNotEmpty()) {
            put("content", resp.content)
        } else {
            put("content", JSONObject.NULL)
        }
        // Standard DeepSeek reasoner compatibility: echo reasoning_content back within multi-step tool loop
        if (!resp.reasoningContent.isNullOrEmpty()) {
            put("reasoning_content", resp.reasoningContent)
        }
        val tcArr = JSONArray()
        resp.toolCalls.forEach { tc ->
            tcArr.put(
                JSONObject()
                    .put("id", tc.id)
                    .put("type", "function")
                    .put(
                        "function",
                        JSONObject()
                            .put("name", tc.name)
                            .put("arguments", tc.argumentsJson)
                    )
            )
        }
        put("tool_calls", tcArr)
    }

    private fun mapToolToStepId(toolName: String, round: Int): String = when (toolName) {
        "xhs_notes_search", "xhs_note_comments" -> "step2_r$round"
        "dianping_shop_search", "dianping_shop_detail" -> "step5_r$round"
        "ctrip_hotel_search", "ctrip_hotel_detail" -> "step_ctrip_r$round"
        "local_history_search" -> "step_corpus_r$round"
        else -> "step_geo_r$round"
    }

    private fun mapStepMeta(stepId: String, firstToolName: String): Pair<String, String> = when {
        stepId.startsWith("step2") -> "xhs" to "采集小红书真实笔记与食客评论"
        stepId.startsWith("step5") -> "dianping" to "核验大众点评门店事实与人均档案"
        stepId.startsWith("step_ctrip") -> "ctrip" to "检索携程区域酒店价格、年份与住客评价"
        stepId.startsWith("step_corpus") -> "read" to "检索本机历史档案与预选车记忆"
        stepId.startsWith("step_geo") -> "geo" to "调用高德路网测算坐标、通勤与营业时间"
        else -> "think" to "执行端侧工具 ($firstToolName)"
    }

    private fun describeToolCall(toolName: String, args: JSONObject): String {
        val kw = args.optString("keyword").ifBlank { args.optString("city") }
            .ifBlank { args.optString("destination") }
            .ifBlank { args.optString("hotel_id") }
            .ifBlank { args.optString("shop_id") }
            .ifBlank { args.optString("note_id") }
            .take(18)
        val base = when (toolName) {
            "xhs_notes_search" -> "小红书搜索"
            "xhs_note_comments" -> "小红书评论"
            "dianping_shop_search" -> "点评搜店"
            "dianping_shop_detail" -> "点评详情"
            "ctrip_hotel_search" -> "携程酒店检索"
            "ctrip_hotel_detail" -> "携程房型与住客评"
            "geo_resolve_location" -> "高德地点定位"
            "geo_search_around" -> "高德周边探索"
            "geo_route_plan" -> "高德路线规划"
            "geo_distance_matrix" -> "高德距离矩阵"
            "geo_weather" -> "高德天气查询"
            "geo_time_check" -> "时间窗与打烊核验"
            "local_history_search" -> "本地历史检索"
            else -> toolName
        }
        return if (kw.isNotBlank() && kw != "\$current_gps") "$base「$kw」" else base
    }

    private fun formatUnverifiedLabel(toolName: String, res: ToolExecutionResult): String {
        val domain = when {
            toolName.startsWith("xhs_") -> "小红书"
            toolName.startsWith("dianping_") -> "大众点评"
            toolName.startsWith("ctrip_") -> "携程酒店"
            toolName.startsWith("geo_") -> "高德地理路网"
            else -> toolName
        }
        val reason = res.errorCode ?: res.status.name
        return "$domain（$reason）"
    }

    private fun computeEstimatedCost(
        promptTokens: Int,
        completionTokens: Int,
        inputPricePer1M: Double?,
        outputPricePer1M: Double?
    ): Double? {
        if (inputPricePer1M == null && outputPricePer1M == null) return null
        val inCost = (promptTokens / 1_000_000.0) * (inputPricePer1M ?: 0.0)
        val outCost = (completionTokens / 1_000_000.0) * (outputPricePer1M ?: 0.0)
        return (inCost + outCost).coerceAtLeast(0.0)
    }

    companion object {
        const val MAX_TOOLS_PER_ROUND = 4
    }
}
