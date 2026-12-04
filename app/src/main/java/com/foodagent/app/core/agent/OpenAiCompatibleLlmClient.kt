package com.foodagent.app.core.agent

import com.foodagent.app.core.storage.SecretKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class LlmErrorCategory {
    AUTH_INVALID,
    INSUFFICIENT_BALANCE,
    RATE_LIMITED_OR_SERVER,
    NETWORK_UNREACHABLE,
    TOOL_CALLING_UNSUPPORTED,
    TIMEOUT,
    INVALID_CONFIG,
    UNKNOWN
}

class LlmException(
    val category: LlmErrorCategory,
    val httpStatus: Int? = null,
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

data class LlmToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class LlmUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val cachedPromptTokens: Int = 0,
    val totalTokens: Int = promptTokens + completionTokens,
    val estimated: Boolean = false
)

data class LlmStreamRequest(
    val baseUrl: String,
    val model: String,
    val messages: JSONArray,
    val tools: JSONArray? = null,
    val temperature: Double = 0.3,
    val maxTokens: Int? = null,
    val includeUsage: Boolean = true
)

data class LlmStreamResponse(
    val content: String,
    val reasoningContent: String? = null,
    val toolCalls: List<LlmToolCall> = emptyList(),
    val finishReason: String? = null,
    val usage: LlmUsage = LlmUsage()
)

data class LlmCheckResult(
    val ok: Boolean,
    val supportsToolCalling: Boolean,
    val latencyMs: Long,
    val message: String,
    val errorCategory: LlmErrorCategory? = null
)

interface LlmStreamClient {
    suspend fun streamChat(
        request: LlmStreamRequest,
        onContentDelta: suspend (String) -> Unit = {},
        onReasoningDelta: suspend (String) -> Unit = {}
    ): LlmStreamResponse

    suspend fun testConfiguration(
        baseUrl: String,
        model: String,
        temperature: Double? = null
    ): LlmCheckResult

    fun cancelActiveCalls()
}

/**
 * Standard OpenAI-compatible SSE client optimized for DeepSeek (`https://api.deepseek.com` /
 * `deepseek-chat` / `deepseek-reasoner`) and any standard `/v1/chat/completions` endpoint.
 *
 * Security invariants:
 * - Network-level interceptor binds `Authorization: Bearer` strictly to the exact configured origin
 *   (scheme + host + port) and strips it on any cross-host redirect.
 * - Production strictly requires HTTPS; plaintext localhost is allowed only when explicitly enabled
 *   for JVM MockWebServer unit tests.
 * - All surfaced errors pass through `secretRedactor`.
 */
class OpenAiCompatibleLlmClient(
    private val keyLookupForUrl: (requestUrl: String, configuredBaseUrl: String) -> String?,
    private val secretRedactor: (String) -> String = { it },
    private val allowInsecureLocalhostForTest: Boolean = false,
    private val retryDelaysMs: LongArray = longArrayOf(1_000L, 2_500L),
    baseClient: OkHttpClient? = null
) : LlmStreamClient {

    constructor(
        secretKeyStore: SecretKeyStore,
        allowInsecureLocalhostForTest: Boolean = false
    ) : this(
        keyLookupForUrl = { requestUrl, configuredBaseUrl ->
            secretKeyStore.getLlmApiKeyForUrl(requestUrl, configuredBaseUrl)
        },
        secretRedactor = { secretKeyStore.redact(it) },
        allowInsecureLocalhostForTest = allowInsecureLocalhostForTest
    )

    private data class RequestAuthTarget(val configuredBaseUrl: String)

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val activeCalls = ConcurrentHashMap.newKeySet<Call>()

    private val hostScopedAuthInterceptor = Interceptor { chain ->
        val original = chain.request()
        val strippedBuilder = original.newBuilder().removeHeader("Authorization")
        val target = original.tag(RequestAuthTarget::class.java)
        if (target != null) {
            val configured = target.configuredBaseUrl.toHttpUrlOrNull()
            val reqUrl = original.url
            val sameOrigin = configured != null &&
                reqUrl.scheme.equals(configured.scheme, ignoreCase = true) &&
                reqUrl.host.equals(configured.host, ignoreCase = true) &&
                reqUrl.port == configured.port
            val schemeAllowed = reqUrl.scheme.equals("https", ignoreCase = true) ||
                (allowInsecureLocalhostForTest && isLocalhostHost(reqUrl.host))
            if (sameOrigin && schemeAllowed) {
                val key = keyLookupForUrl(reqUrl.toString(), target.configuredBaseUrl)?.trim().orEmpty()
                if (key.isNotEmpty()) {
                    strippedBuilder.header("Authorization", "Bearer $key")
                }
            }
        }
        chain.proceed(strippedBuilder.build())
    }

    private val streamHttpClient: OkHttpClient = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addNetworkInterceptor(hostScopedAuthInterceptor)
        .build()

    private val probeHttpClient: OkHttpClient = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .addNetworkInterceptor(hostScopedAuthInterceptor)
        .build()

    override fun cancelActiveCalls() {
        val snapshot = activeCalls.toList()
        activeCalls.clear()
        snapshot.forEach { call -> runCatching { call.cancel() } }
    }

    override suspend fun streamChat(
        request: LlmStreamRequest,
        onContentDelta: suspend (String) -> Unit,
        onReasoningDelta: suspend (String) -> Unit
    ): LlmStreamResponse = withContext(Dispatchers.IO) {
        val model = request.model.trim()
        if (model.isEmpty()) {
            throw LlmException(LlmErrorCategory.INVALID_CONFIG, null, "未配置模型名称，请前往设置页填写（如 deepseek-chat）。")
        }
        val endpointUrl = resolveCompletionsUrl(request.baseUrl, allowInsecureLocalhostForTest)
        val preflightKey = keyLookupForUrl(endpointUrl, request.baseUrl)?.trim().orEmpty()
        if (preflightKey.isEmpty()) {
            throw LlmException(LlmErrorCategory.AUTH_INVALID, null, "未配置大模型 API Key，请前往设置页填写后再试。")
        }

        var includeUsageOption = request.includeUsage
        var attempt = 0
        var retriedWithoutStreamOptions = false

        while (true) {
            currentCoroutineContext().ensureActive()
            val payload = buildChatPayload(request, stream = true, includeUsageOption = includeUsageOption)
            val payloadText = payload.toString()
            val httpReq = Request.Builder()
                .url(endpointUrl)
                .tag(RequestAuthTarget::class.java, RequestAuthTarget(request.baseUrl.trim()))
                .header("Accept", "text/event-stream")
                .header("Cache-Control", "no-cache")
                .post(payloadText.toRequestBody(jsonMediaType))
                .build()

            val call = streamHttpClient.newCall(httpReq)
            activeCalls.add(call)
            var emittedAnyContent = false

            var retryNow = false
            var retryDelayMs: Long? = null
            try {
                val streamResult: LlmStreamResponse? = call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errBody = resp.body?.string().orEmpty()
                        val retryAfterHeader = resp.header("Retry-After")
                        if (resp.code == 400 && includeUsageOption && !retriedWithoutStreamOptions &&
                            errBody.contains("stream_options", ignoreCase = true)
                        ) {
                            includeUsageOption = false
                            retriedWithoutStreamOptions = true
                            retryNow = true
                            return@use null
                        }
                        val mapped = classifyHttpError(resp.code, errBody)
                        AppDebugLogger.w(
                            "LLM",
                            "httpError status=${resp.code} category=${mapped.category.name} attempt=$attempt msg=${mapped.message}"
                        )
                        if (mapped.category == LlmErrorCategory.RATE_LIMITED_OR_SERVER && attempt < retryDelaysMs.size) {
                            retryDelayMs = parseRetryAfterMs(retryAfterHeader) ?: retryDelaysMs[attempt]
                            attempt += 1
                            retryNow = true
                            return@use null
                        }
                        throw mapped
                    }

                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    if (contentType.contains("application/json") && !contentType.contains("event-stream")) {
                        val rawJson = resp.body?.string().orEmpty()
                        val nonStreamResp = parseNonStreamingJsonResponse(rawJson, payloadText)
                        if (!nonStreamResp.reasoningContent.isNullOrEmpty()) {
                            onReasoningDelta(nonStreamResp.reasoningContent)
                        }
                        if (nonStreamResp.content.isNotEmpty()) {
                            onContentDelta(nonStreamResp.content)
                        }
                        return@use nonStreamResp
                    }

                    val source = resp.body?.source()
                        ?: throw LlmException(LlmErrorCategory.RATE_LIMITED_OR_SERVER, resp.code, "大模型返回空响应体。")

                    val contentBuf = StringBuilder()
                    val reasoningBuf = StringBuilder()
                    val toolAccs = LinkedHashMap<Int, ToolCallAccumulator>()
                    var lastToolIdx = 0
                    var finishReason: String? = null
                    var parsedUsage: LlmUsage? = null
                    val dataLines = mutableListOf<String>()

                    suspend fun flushSseEvent(): Boolean {
                        if (dataLines.isEmpty()) return false
                        val rawPayload = dataLines.joinToString("\n").trim()
                        dataLines.clear()
                        if (rawPayload.isEmpty()) return false
                        if (rawPayload == "[DONE]") return true

                        val chunkObj = runCatching { JSONObject(rawPayload) }.getOrNull() ?: return false

                        // Check inline error payload inside SSE stream
                        chunkObj.optJSONObject("error")?.let { errObj ->
                            throw classifyHttpError(500, errObj.toString())
                        }

                        parseUsage(chunkObj.optJSONObject("usage"))?.let { parsedUsage = it }

                        val choices = chunkObj.optJSONArray("choices")
                        if (choices != null && choices.length() > 0) {
                            val choice0 = choices.optJSONObject(0)
                            if (choice0 != null) {
                                val fr = choice0.optString("finish_reason").takeIf {
                                    it.isNotBlank() && it != "null"
                                }
                                if (fr != null) finishReason = fr

                                val delta = choice0.optJSONObject("delta")
                                if (delta != null) {
                                    val reasoningDelta = extractOptionalString(delta, "reasoning_content")
                                        ?: extractOptionalString(delta, "reasoning")
                                    if (!reasoningDelta.isNullOrEmpty()) {
                                        reasoningBuf.append(reasoningDelta)
                                        onReasoningDelta(reasoningDelta)
                                    }

                                    val textDelta = extractOptionalString(delta, "content")
                                    if (!textDelta.isNullOrEmpty()) {
                                        emittedAnyContent = true
                                        contentBuf.append(textDelta)
                                        onContentDelta(textDelta)
                                    }

                                    val tcArr = delta.optJSONArray("tool_calls")
                                    if (tcArr != null) {
                                        for (i in 0 until tcArr.length()) {
                                            val tc = tcArr.optJSONObject(i) ?: continue
                                            val idx = if (tc.has("index") && !tc.isNull("index")) {
                                                tc.optInt("index", lastToolIdx)
                                            } else {
                                                lastToolIdx
                                            }
                                            lastToolIdx = idx
                                            val acc = toolAccs.getOrPut(idx) { ToolCallAccumulator() }
                                            extractOptionalString(tc, "id")?.let { idPart ->
                                                if (idPart.isNotEmpty()) acc.id.append(idPart)
                                            }
                                            val fn = tc.optJSONObject("function")
                                            if (fn != null) {
                                                extractOptionalString(fn, "name")?.let { namePart ->
                                                    if (namePart.isNotEmpty()) acc.name.append(namePart)
                                                }
                                                extractOptionalString(fn, "arguments")?.let { argPart ->
                                                    acc.arguments.append(argPart)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        return false
                    }

                    while (!source.exhausted()) {
                        currentCoroutineContext().ensureActive()
                        val line = source.readUtf8Line() ?: break
                        if (line.isEmpty()) {
                            if (flushSseEvent()) break
                            continue
                        }
                        if (line.startsWith(":")) continue
                        if (line.startsWith("data:")) {
                            val after = line.substring(5)
                            dataLines.add(if (after.startsWith(" ")) after.substring(1) else after)
                        }
                    }
                    flushSseEvent()

                    val finalTools = toolAccs.entries
                        .sortedBy { it.key }
                        .mapIndexedNotNull { pos, (_, acc) ->
                            val name = acc.name.toString().trim()
                            if (name.isEmpty()) return@mapIndexedNotNull null
                            val id = acc.id.toString().trim().ifEmpty { "call_${pos + 1}" }
                            val args = acc.arguments.toString().ifBlank { "{}" }
                            LlmToolCall(id = id, name = name, argumentsJson = args)
                        }

                    val finalContent = contentBuf.toString()
                    val finalReasoning = reasoningBuf.toString().takeIf { it.isNotEmpty() }
                    val finalUsage = parsedUsage ?: estimateUsage(payloadText, finalContent, finalReasoning, finalTools)

                    LlmStreamResponse(
                        content = finalContent,
                        reasoningContent = finalReasoning,
                        toolCalls = finalTools,
                        finishReason = finishReason,
                        usage = finalUsage
                    )
                }
                if (streamResult != null) {
                    return@withContext streamResult
                }
                val waitMs = retryDelayMs
                if (waitMs != null) {
                    delay(waitMs)
                }
                if (retryNow) {
                    continue
                }
                throw LlmException(LlmErrorCategory.UNKNOWN, null, "大模型调用未返回有效响应。")
            } catch (ce: CancellationException) {
                call.cancel()
                throw ce
            } catch (le: LlmException) {
                throw le
            } catch (e: IOException) {
                if (call.isCanceled()) {
                    throw CancellationException("LLM request cancelled")
                }
                val classified = classifyIoException(e)
                if (!emittedAnyContent &&
                    classified.category == LlmErrorCategory.RATE_LIMITED_OR_SERVER &&
                    attempt < retryDelaysMs.size
                ) {
                    delay(retryDelaysMs[attempt])
                    attempt += 1
                    continue
                }
                throw classified
            } finally {
                activeCalls.remove(call)
            }
        }
        @Suppress("UNREACHABLE_CODE")
        throw LlmException(LlmErrorCategory.UNKNOWN, null, "大模型调用意外结束。")
    }

    override suspend fun testConfiguration(
        baseUrl: String,
        model: String,
        temperature: Double?
    ): LlmCheckResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val cleanModel = model.trim()
        if (cleanModel.isEmpty()) {
            return@withContext LlmCheckResult(
                ok = false,
                supportsToolCalling = false,
                latencyMs = 0L,
                message = "请先填写模型名称（如 deepseek-chat）。",
                errorCategory = LlmErrorCategory.INVALID_CONFIG
            )
        }
        val endpointUrl = try {
            resolveCompletionsUrl(baseUrl, allowInsecureLocalhostForTest)
        } catch (e: LlmException) {
            return@withContext LlmCheckResult(
                ok = false,
                supportsToolCalling = false,
                latencyMs = System.currentTimeMillis() - started,
                message = e.message ?: "LLM Base URL 格式无效。",
                errorCategory = e.category
            )
        }
        val key = keyLookupForUrl(endpointUrl, baseUrl)?.trim().orEmpty()
        if (key.isEmpty()) {
            return@withContext LlmCheckResult(
                ok = false,
                supportsToolCalling = false,
                latencyMs = System.currentTimeMillis() - started,
                message = "未填写大模型 API Key。",
                errorCategory = LlmErrorCategory.AUTH_INVALID
            )
        }

        val probeTool = JSONObject().apply {
            put("type", "function")
            put(
                "function",
                JSONObject().apply {
                    put("name", "ping_probe")
                    put("description", "Connectivity and tool calling capability check")
                    put(
                        "parameters",
                        JSONObject().apply {
                            put("type", "object")
                            put(
                                "properties",
                                JSONObject().put(
                                    "text",
                                    JSONObject().put("type", "string").put("description", "Echo token")
                                )
                            )
                            put("required", JSONArray().put("text"))
                        }
                    )
                }
            )
        }
        val messages = JSONArray().apply {
            put(
                JSONObject()
                    .put("role", "user")
                    .put("content", "请立即调用 ping_probe 工具并将 text 参数设为 ok，不要直接输出纯文本。")
            )
        }
        val payload = JSONObject().apply {
            put("model", cleanModel)
            put("messages", messages)
            put("tools", JSONArray().put(probeTool))
            put("tool_choice", "auto")
            put("stream", false)
            put("max_tokens", 64)
            if (temperature != null) {
                put("temperature", temperature.coerceIn(0.0, 2.0))
            }
        }

        val httpReq = Request.Builder()
            .url(endpointUrl)
            .tag(RequestAuthTarget::class.java, RequestAuthTarget(baseUrl.trim()))
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val call = probeHttpClient.newCall(httpReq)
        activeCalls.add(call)
        try {
            call.execute().use { resp ->
                val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val err = classifyHttpError(resp.code, bodyStr)
                    return@withContext LlmCheckResult(
                        ok = false,
                        supportsToolCalling = false,
                        latencyMs = latency,
                        message = err.message ?: "检测失败 (HTTP ${resp.code})",
                        errorCategory = err.category
                    )
                }
                val parsed = parseNonStreamingJsonResponse(bodyStr, payload.toString())
                if (parsed.toolCalls.isNotEmpty()) {
                    LlmCheckResult(
                        ok = true,
                        supportsToolCalling = true,
                        latencyMs = latency,
                        message = "已连通 · $cleanModel 支持工具调用 (${latency}ms)"
                    )
                } else {
                    LlmCheckResult(
                        ok = false,
                        supportsToolCalling = false,
                        latencyMs = latency,
                        message = "接口可连通，但模型 $cleanModel 未触发 tool_calls，可能不支持工具调用，建议更换为 deepseek-chat。",
                        errorCategory = LlmErrorCategory.TOOL_CALLING_UNSUPPORTED
                    )
                }
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            val err = when (e) {
                is LlmException -> e
                is IOException -> classifyIoException(e)
                else -> LlmException(LlmErrorCategory.UNKNOWN, null, "检测异常: ${sanitizeError(e.message.orEmpty())}", e)
            }
            LlmCheckResult(
                ok = false,
                supportsToolCalling = false,
                latencyMs = latency,
                message = err.message ?: "检测失败",
                errorCategory = err.category
            )
        } finally {
            activeCalls.remove(call)
        }
    }

    private fun buildChatPayload(
        request: LlmStreamRequest,
        stream: Boolean,
        includeUsageOption: Boolean
    ): JSONObject = JSONObject().apply {
        put("model", request.model.trim())
        put("messages", request.messages)
        put("stream", stream)
        if (stream && includeUsageOption) {
            put("stream_options", JSONObject().put("include_usage", true))
        }
        if (request.tools != null && request.tools.length() > 0) {
            put("tools", request.tools)
            put("tool_choice", "auto")
        }
        put("temperature", request.temperature.coerceIn(0.0, 2.0))
        request.maxTokens?.let { if (it > 0) put("max_tokens", it) }
    }

    private fun parseNonStreamingJsonResponse(rawJson: String, requestPayloadText: String): LlmStreamResponse {
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: throw LlmException(LlmErrorCategory.UNKNOWN, null, "大模型返回了无法解析的非 JSON 响应。")
        root.optJSONObject("error")?.let { errObj ->
            throw classifyHttpError(500, errObj.toString())
        }
        val choice0 = root.optJSONArray("choices")?.optJSONObject(0)
        val message = choice0?.optJSONObject("message")
        val content = message?.let { extractOptionalString(it, "content") }.orEmpty()
        val reasoning = message?.let {
            extractOptionalString(it, "reasoning_content") ?: extractOptionalString(it, "reasoning")
        }?.takeIf { it.isNotEmpty() }
        val tools = mutableListOf<LlmToolCall>()
        val tcArr = message?.optJSONArray("tool_calls")
        if (tcArr != null) {
            for (i in 0 until tcArr.length()) {
                val tc = tcArr.optJSONObject(i) ?: continue
                val fn = tc.optJSONObject("function") ?: continue
                val name = extractOptionalString(fn, "name")?.trim().orEmpty()
                if (name.isEmpty()) continue
                val id = extractOptionalString(tc, "id")?.trim().orEmpty().ifEmpty { "call_${i + 1}" }
                val args = extractOptionalString(fn, "arguments").orEmpty().ifBlank { "{}" }
                tools.add(LlmToolCall(id = id, name = name, argumentsJson = args))
            }
        }
        val usage = parseUsage(root.optJSONObject("usage"))
            ?: estimateUsage(requestPayloadText, content, reasoning, tools)
        return LlmStreamResponse(
            content = content,
            reasoningContent = reasoning,
            toolCalls = tools,
            finishReason = choice0?.optString("finish_reason")?.takeIf { it.isNotBlank() && it != "null" },
            usage = usage
        )
    }

    private fun parseUsage(usageObj: JSONObject?): LlmUsage? {
        if (usageObj == null) return null
        val prompt = usageObj.optInt("prompt_tokens", -1)
        val completion = usageObj.optInt("completion_tokens", -1)
        val total = usageObj.optInt("total_tokens", -1)
        if (prompt < 0 && completion < 0 && total < 0) return null
        val safePrompt = prompt.coerceAtLeast(0)
        val safeCompletion = completion.coerceAtLeast(0)
        val cached = when {
            usageObj.has("prompt_cache_hit_tokens") && !usageObj.isNull("prompt_cache_hit_tokens") ->
                usageObj.optInt("prompt_cache_hit_tokens", 0)
            usageObj.optJSONObject("prompt_tokens_details") != null ->
                usageObj.optJSONObject("prompt_tokens_details")?.optInt("cached_tokens", 0) ?: 0
            else -> 0
        }.coerceAtLeast(0)
        val safeTotal = if (total > 0) total else safePrompt + safeCompletion
        return LlmUsage(
            promptTokens = safePrompt,
            completionTokens = safeCompletion,
            cachedPromptTokens = cached,
            totalTokens = safeTotal,
            estimated = false
        )
    }

    private fun estimateUsage(
        requestPayload: String,
        content: String,
        reasoning: String?,
        toolCalls: List<LlmToolCall>
    ): LlmUsage {
        val promptEst = (requestPayload.length / 2.6).toInt().coerceAtLeast(1)
        val toolChars = toolCalls.sumOf { it.name.length + it.argumentsJson.length }
        val completionEst = ((content.length + (reasoning?.length ?: 0) + toolChars) / 2.6).toInt().coerceAtLeast(1)
        return LlmUsage(
            promptTokens = promptEst,
            completionTokens = completionEst,
            cachedPromptTokens = 0,
            totalTokens = promptEst + completionEst,
            estimated = true
        )
    }

    private fun classifyHttpError(code: Int, rawBody: String): LlmException {
        val cleaned = sanitizeError(extractApiErrorMessage(rawBody))
        val lower = (rawBody + " " + cleaned).lowercase()
        val isBalance = code == 402 ||
            "insufficient_balance" in lower ||
            "insufficient balance" in lower ||
            "balance is insufficient" in lower ||
            "insufficient_quota" in lower ||
            "quota_exceeded" in lower ||
            "arrears" in lower ||
            "余额不足" in lower

        if (isBalance) {
            return LlmException(
                category = LlmErrorCategory.INSUFFICIENT_BALANCE,
                httpStatus = code,
                message = "大模型账户余额不足或额度耗尽（HTTP $code），请充值或更换可用 API Key。"
            )
        }
        if (code == 401 || code == 403) {
            return LlmException(
                category = LlmErrorCategory.AUTH_INVALID,
                httpStatus = code,
                message = "大模型 API Key 无效或无权限（HTTP $code），请前往设置页核对 Key 与模型名称。"
            )
        }
        if (code == 400 && (("tool" in lower || "function" in lower) && ("not support" in lower || "unsupported" in lower || "does not support" in lower))) {
            return LlmException(
                category = LlmErrorCategory.TOOL_CALLING_UNSUPPORTED,
                httpStatus = code,
                message = "当前模型不支持工具调用（Function Calling），请更换支持工具调用的模型（推荐 deepseek-chat）。"
            )
        }
        if (code == 429 || code in 500..599) {
            val hint = if (code == 429) "请求过于频繁被限流" else "大模型服务暂时异常"
            return LlmException(
                category = LlmErrorCategory.RATE_LIMITED_OR_SERVER,
                httpStatus = code,
                message = "$hint（HTTP $code）：${cleaned.ifBlank { "请稍后重试" }}"
            )
        }
        return LlmException(
            category = LlmErrorCategory.UNKNOWN,
            httpStatus = code,
            message = "大模型请求失败（HTTP $code）：${cleaned.ifBlank { "请检查模型与接口地址配置" }}"
        )
    }

    private fun classifyIoException(e: IOException): LlmException {
        return when (e) {
            is UnknownHostException, is ConnectException, is NoRouteToHostException -> LlmException(
                category = LlmErrorCategory.NETWORK_UNREACHABLE,
                httpStatus = null,
                message = "无法连接大模型接口，请检查手机网络或代理设置。",
                cause = e
            )
            is SocketTimeoutException -> LlmException(
                category = LlmErrorCategory.TIMEOUT,
                httpStatus = null,
                message = "大模型响应超时，请稍后重试。",
                cause = e
            )
            else -> LlmException(
                category = LlmErrorCategory.RATE_LIMITED_OR_SERVER,
                httpStatus = null,
                message = "网络流传输中断：${sanitizeError(e.message.orEmpty()).ifBlank { e.javaClass.simpleName }}",
                cause = e
            )
        }
    }

    private fun extractApiErrorMessage(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        val parsed = runCatching { JSONObject(rawBody) }.getOrNull() ?: return rawBody.take(180)
        val errObj = parsed.optJSONObject("error")
        val msg = errObj?.optString("message")?.takeIf { it.isNotBlank() && it != "null" }
            ?: parsed.optString("message").takeIf { it.isNotBlank() && it != "null" }
            ?: rawBody
        return msg.take(180)
    }

    private fun sanitizeError(raw: String): String {
        if (raw.isBlank()) return ""
        var out = secretRedactor(raw)
        out = out.replace(Regex("(?i)Bearer\\s+[A-Za-z0-9._\\-+/=]{6,}"), "Bearer [REDACTED]")
        out = out.replace(Regex("\\bsk-[A-Za-z0-9_\\-]{8,}"), "sk-[REDACTED]")
        return out.take(220)
    }

    private fun parseRetryAfterMs(header: String?): Long? {
        val seconds = header?.trim()?.toLongOrNull() ?: return null
        return (seconds * 1000L).coerceIn(500L, 5_000L)
    }

    private fun extractOptionalString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val v = obj.opt(key) ?: return null
        return if (v is String) v else v.toString()
    }

    private class ToolCallAccumulator {
        val id = StringBuilder()
        val name = StringBuilder()
        val arguments = StringBuilder()
    }

    companion object {
        fun resolveCompletionsUrl(
            rawBaseUrl: String,
            allowInsecureLocalhost: Boolean = false
        ): String {
            val trimmed = rawBaseUrl.trim().trimEnd('/')
            if (trimmed.isEmpty()) {
                throw LlmException(LlmErrorCategory.INVALID_CONFIG, null, "LLM 接口地址不能为空。")
            }
            val parsed = trimmed.toHttpUrlOrNull()
                ?: throw LlmException(LlmErrorCategory.INVALID_CONFIG, null, "LLM 接口地址格式无效，请以 https:// 开头。")
            val isHttps = parsed.scheme.equals("https", ignoreCase = true)
            val isAllowedTestLocalhost = allowInsecureLocalhost &&
                parsed.scheme.equals("http", ignoreCase = true) &&
                isLocalhostHost(parsed.host)
            if (!isHttps && !isAllowedTestLocalhost) {
                throw LlmException(
                    LlmErrorCategory.INVALID_CONFIG,
                    null,
                    "出于密钥安全考虑，LLM 接口仅支持 HTTPS（请使用 https://api.deepseek.com 或 HTTPS 代理）。"
                )
            }

            val lowerPath = parsed.encodedPath.trimEnd('/').lowercase()
            return when {
                lowerPath.endsWith("/chat/completions") -> trimmed
                lowerPath.endsWith("/v1") -> "$trimmed/chat/completions"
                else -> "$trimmed/v1/chat/completions"
            }
        }

        private fun isLocalhostHost(host: String): Boolean {
            val h = host.lowercase()
            if (h == "127.0.0.1" || h == "localhost" || h == "::1" || h == "[::1]") return true
            return runCatching {
                val loopbackName = java.net.InetAddress.getByName("localhost").hostName.lowercase()
                h == loopbackName || java.net.InetAddress.getByName(host).isLoopbackAddress
            }.getOrDefault(false)
        }
    }
}
