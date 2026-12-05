package com.foodagent.app.core.tools

import com.foodagent.app.core.agent.AppDebugLogger
import com.foodagent.app.core.edge.EdgeExecutionCallbacks
import com.foodagent.app.core.edge.EdgePayloadSanitizer
import com.foodagent.app.core.edge.EdgeToolExecutionOutput
import com.foodagent.app.core.edge.IsolatedWebViewEngine
import com.foodagent.app.core.edge.LiveWebViewExtractionDriver
import com.foodagent.app.core.edge.OnDeviceDianpingRunner
import com.foodagent.app.core.edge.OnDeviceXhsRunner
import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.DiagnosticItem
import com.foodagent.app.core.model.PlatformLoginState
import com.foodagent.app.core.storage.AgentCacheStore
import com.foodagent.app.core.storage.SecretKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Unified on-device tool registry & dispatcher covering all 13 tools:
 * - AMap (6): `geo_resolve_location`, `geo_search_around`, `geo_route_plan`,
 *   `geo_distance_matrix`, `geo_weather`, `geo_time_check`
 * - Ctrip (2): `ctrip_hotel_search`, `ctrip_hotel_detail`
 * - Xiaohongshu (2): `xhs_notes_search`, `xhs_note_comments`
 * - Dianping (2): `dianping_shop_search`, `dianping_shop_detail`
 * - Local history (1): `local_history_search`
 *
 * Enforces batch concurrency (max 4), per-platform WebView serialization, configurable optional
 * daily quota (`0 = unlimited`), TTL disk caching (strictly bypassing `$current_gps` and
 * `PARSER_EMPTY`/errors), per-family timeouts, cancellation, and config diagnostics.
 */
class OnDeviceToolRegistry(
    private val cacheStore: AgentCacheStore,
    private val amapClient: AmapClient,
    private val timeEngine: LocalTimeEngine = LocalTimeEngine(),
    private val ctripClient: CtripClient,
    private val xhsRunner: OnDeviceXhsRunner,
    private val dianpingRunner: OnDeviceDianpingRunner,
    private val localHistoryTool: LocalHistoryTool,
    private val webViewEngine: IsolatedWebViewEngine? = null,
    private val secretRedactor: (String) -> String = { it },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val maxBatchConcurrency: Int = DEFAULT_MAX_BATCH_CONCURRENCY,
    private val webViewLoginChecker: (String) -> Boolean = { platform ->
        webViewEngine?.hasLoginCookies(platform) ?: false
    }
) : OnDeviceToolExecutor {

    override fun enabledToolNames(config: AppConfig): Set<String> {
        val enabled = LinkedHashSet<String>()
        if (config.enableXhs) enabled.addAll(ToolNames.XHS_TOOLS)
        if (config.enableDianping) enabled.addAll(ToolNames.DIANPING_TOOLS)
        if (config.enableAmap) enabled.addAll(ToolNames.AMAP_NETWORK_TOOLS)
        enabled.add(ToolNames.GEO_TIME_CHECK) // Pure local clock/business-hours check
        if (config.enableCtrip) enabled.addAll(ToolNames.CTRIP_TOOLS)
        enabled.add(ToolNames.LOCAL_HISTORY_SEARCH) // Pure local archive/pinboard check
        return enabled
    }

    override fun openAiToolsFor(config: AppConfig): JSONArray {
        return ToolCatalog.openAiToolsFor(enabledToolNames(config))
    }

    override suspend fun executeBatch(
        calls: List<ToolCallInvocation>,
        contextFactory: (callId: String) -> ToolExecutionContext
    ): List<Pair<ToolCallInvocation, ToolExecutionResult>> {
        if (calls.isEmpty()) return emptyList()
        val semaphore = Semaphore(maxBatchConcurrency.coerceAtLeast(1))
        return coroutineScope {
            calls.map { call ->
                async {
                    semaphore.withPermit {
                        val ctx = contextFactory(call.callId)
                        call to execute(call.toolName, call.args, ctx)
                    }
                }
            }.awaitAll()
        }
    }

    override suspend fun execute(
        toolName: String,
        args: JSONObject,
        context: ToolExecutionContext
    ): ToolExecutionResult {
        val startMs = clockMs()
        val normName = toolName.trim()
        AppDebugLogger.d("TOOL", "start $normName callId=${context.callId} args=${AppDebugLogger.formatArgsSafely(args)}")

        if (normName !in ToolNames.ALL_ORDERED) {
            return buildResult(
                toolName = normName,
                status = ToolStatus.ERROR,
                errorCode = ToolErrorCode.TOOL_NOT_FOUND.name,
                errorMessage = "未知端侧工具：$normName",
                startMs = startMs
            )
        }

        val enabled = enabledToolNames(context.config)
        if (normName !in enabled) {
            return buildResult(
                toolName = normName,
                status = ToolStatus.UNAVAILABLE,
                errorCode = ToolErrorCode.TOOL_DISABLED.name,
                errorMessage = "该数据源已在设置页关闭（$normName）",
                startMs = startMs
            )
        }

        val usedCurrentGps = AmapClient.argsContainCurrentGps(args)
        val baseTtlMs = cacheTtlFor(normName)
        val skipCache = usedCurrentGps || baseTtlMs <= 0L
        val cacheKey = if (!skipCache) {
            cacheStore.buildCacheKey(normName, canonicalizeArgsForCache(normName, args))
        } else {
            ""
        }

        // 1. Check disk/memory cache (never for $current_gps or local real-time tools)
        if (!skipCache && cacheKey.isNotEmpty()) {
            val cachedRaw = cacheStore.getToolCache(cacheKey, nowMs = clockMs())
            if (!cachedRaw.isNullOrBlank()) {
                val restored = runCatching { JSONObject(cachedRaw) }.getOrNull()
                if (restored != null) {
                    val cachedStatus = runCatching {
                        ToolStatus.valueOf(restored.optString("status", ToolStatus.OK_WITH_DATA.name))
                    }.getOrDefault(ToolStatus.OK_WITH_DATA)
                    val cachedFacts = restored.optJSONObject("factPayload") ?: JSONObject()
                    val cachedSchema = restored.optInt("xhs_token_schema", 0)
                    val stalePreTokenCache = normName == ToolNames.XHS_NOTES_SEARCH &&
                        cachedStatus == ToolStatus.OK_WITH_DATA &&
                        cachedSchema < XHS_SEARCH_TOKEN_CACHE_SCHEMA
                    val cachedPhotoSchema = restored.optInt("shop_photo_schema", 0)
                    val stalePrePhotoCache = (normName in ToolNames.DIANPING_TOOLS ||
                        normName == ToolNames.GEO_RESOLVE_LOCATION ||
                        normName == ToolNames.GEO_SEARCH_AROUND) &&
                        cachedStatus == ToolStatus.OK_WITH_DATA &&
                        cachedPhotoSchema < SHOP_PHOTO_CACHE_SCHEMA
                    if (!stalePreTokenCache && !stalePrePhotoCache) {
                        context.onProgress(ToolProgressEvent.Info("命中本地缓存：$normName"))
                        return buildResult(
                            toolName = normName,
                            status = cachedStatus,
                            factPayload = cachedFacts,
                            cacheHit = true,
                            usedCurrentGps = false,
                            startMs = startMs
                        )
                    }
                }
            }
        }

        // 2. Execute live tool with family-appropriate timeout, quota, and error handling
        val liveResult = try {
            when (normName) {
                in ToolNames.AMAP_NETWORK_TOOLS -> executeAmapTool(normName, args, context, usedCurrentGps, startMs)
                ToolNames.GEO_TIME_CHECK -> executeTimeCheckTool(args, context, startMs)
                in ToolNames.CTRIP_TOOLS -> executeCtripTool(normName, args, context, startMs)
                in ToolNames.XHS_TOOLS -> executeWebViewTool(
                    toolName = normName,
                    platform = "xhs",
                    platformLabel = "小红书",
                    args = args,
                    context = context,
                    startMs = startMs
                )
                in ToolNames.DIANPING_TOOLS -> executeWebViewTool(
                    toolName = normName,
                    platform = "dianping",
                    platformLabel = "大众点评",
                    args = args,
                    context = context,
                    startMs = startMs
                )
                ToolNames.LOCAL_HISTORY_SEARCH -> executeLocalHistoryTool(args, context, startMs)
                else -> buildResult(
                    toolName = normName,
                    status = ToolStatus.ERROR,
                    errorCode = ToolErrorCode.TOOL_NOT_FOUND.name,
                    errorMessage = "未注册的工具：$normName",
                    startMs = startMs
                )
            }
        } catch (ce: CancellationException) {
            if (ce is TimeoutCancellationException) {
                buildResult(
                    toolName = normName,
                    status = ToolStatus.TIMEOUT,
                    errorCode = ToolErrorCode.TIMEOUT.name,
                    errorMessage = "工具 $normName 执行超时",
                    usedCurrentGps = usedCurrentGps,
                    startMs = startMs
                )
            } else {
                throw ce
            }
        } catch (e: Exception) {
            buildResult(
                toolName = normName,
                status = ToolStatus.ERROR,
                errorCode = ToolErrorCode.INTERNAL_ERROR.name,
                errorMessage = secretRedactor("工具 $normName 执行异常：${e.message ?: e.javaClass.simpleName}"),
                usedCurrentGps = usedCurrentGps,
                startMs = startMs
            )
        }

        // 3. Persist valid cacheable results (NEVER cache $current_gps, PARSER_EMPTY, errors, or secrets)
        if (!skipCache && cacheKey.isNotEmpty() && isCacheableResult(liveResult)) {
            val effectiveTtl = if (
                (normName in ToolNames.XHS_TOOLS || normName in ToolNames.DIANPING_TOOLS) &&
                liveResult.status == ToolStatus.OK_EMPTY
            ) {
                TTL_WEBVIEW_EXPLICIT_EMPTY_MS
            } else {
                baseTtlMs
            }
            if (EdgePayloadSanitizer.findForbiddenKey(liveResult.factPayload) == null) {
                val envelope = JSONObject().apply {
                    put("status", liveResult.status.name)
                    put("factPayload", liveResult.factPayload)
                    if (normName == ToolNames.XHS_NOTES_SEARCH) {
                        put("xhs_token_schema", XHS_SEARCH_TOKEN_CACHE_SCHEMA)
                    }
                    if (normName in ToolNames.DIANPING_TOOLS ||
                        normName == ToolNames.GEO_RESOLVE_LOCATION ||
                        normName == ToolNames.GEO_SEARCH_AROUND
                    ) {
                        put("shop_photo_schema", SHOP_PHOTO_CACHE_SCHEMA)
                    }
                }
                cacheStore.putToolCache(
                    cacheKey = cacheKey,
                    toolName = normName,
                    payloadJson = envelope.toString(),
                    ttlMs = effectiveTtl,
                    nowMs = clockMs()
                )
            }
        }

        return liveResult
    }

    override fun cancelActiveTools() {
        amapClient.cancelActiveCalls()
        ctripClient.cancelActiveCalls()
        webViewEngine?.stopActiveLoading()
    }

    suspend fun probeAmap(): DiagnosticItem = amapClient.probeConnectivity()

    suspend fun probeCtrip(): DiagnosticItem = ctripClient.probeConnectivity()

    fun checkWebViewLoginState(platform: String): PlatformLoginState {
        val norm = if (platform.lowercase().startsWith("xhs")) "xhs" else "dianping"
        val label = if (norm == "xhs") "小红书" else "大众点评"
        val loggedIn = runCatching { webViewLoginChecker(norm) }.getOrDefault(false)
        return PlatformLoginState(
            platform = norm,
            hasSessionCookies = loggedIn,
            statusLabel = if (loggedIn) {
                "${label}本机已登录（Cookie 仅存本机沙箱）"
            } else {
                "${label}未检测到登录态（可点预登录或在采集时自动弹出）"
            }
        )
    }

    private suspend fun executeAmapTool(
        toolName: String,
        args: JSONObject,
        context: ToolExecutionContext,
        usedCurrentGps: Boolean,
        startMs: Long
    ): ToolExecutionResult {
        return try {
            val factJson = withTimeout(AMAP_TIMEOUT_MS) {
                when (toolName) {
                    ToolNames.GEO_RESOLVE_LOCATION -> amapClient.resolveLocation(
                        keyword = optClean(args, "keyword"),
                        city = optClean(args, "city").ifBlank { null },
                        limit = args.optInt("limit", 5),
                        ephemeralGpsWgs84 = context.ephemeralGpsWgs84
                    )
                    ToolNames.GEO_SEARCH_AROUND -> amapClient.searchAround(
                        location = optClean(args, "location"),
                        keyword = optClean(args, "keyword"),
                        types = optClean(args, "types").ifBlank { null },
                        city = optClean(args, "city").ifBlank { null },
                        radiusM = args.optInt("radius_m", 2000),
                        limit = args.optInt("limit", 8),
                        ephemeralGpsWgs84 = context.ephemeralGpsWgs84
                    )
                    ToolNames.GEO_ROUTE_PLAN -> amapClient.routePlan(
                        origin = optClean(args, "origin"),
                        destination = optClean(args, "destination"),
                        city = optClean(args, "city").ifBlank { null },
                        mode = optClean(args, "mode").ifBlank { "driving" },
                        waypoints = optStringList(args, "waypoints").takeIf { it.isNotEmpty() },
                        label = optClean(args, "label").ifBlank { null },
                        ephemeralGpsWgs84 = context.ephemeralGpsWgs84
                    )
                    ToolNames.GEO_DISTANCE_MATRIX -> amapClient.distanceMatrix(
                        origins = optStringList(args, "origins"),
                        destinations = optStringList(args, "destinations"),
                        city = optClean(args, "city").ifBlank { null },
                        mode = optClean(args, "mode").ifBlank { "driving" },
                        ephemeralGpsWgs84 = context.ephemeralGpsWgs84
                    )
                    ToolNames.GEO_WEATHER -> amapClient.weather(
                        city = optClean(args, "city")
                    )
                    else -> throw AmapApiException(ToolErrorCode.TOOL_NOT_FOUND, "未知高德工具：$toolName", ToolStatus.ERROR)
                }
            }
            val isEmpty = when (toolName) {
                ToolNames.GEO_RESOLVE_LOCATION, ToolNames.GEO_SEARCH_AROUND ->
                    (factJson.optJSONArray("pois")?.length() ?: 0) == 0
                ToolNames.GEO_DISTANCE_MATRIX ->
                    (factJson.optJSONArray("cells")?.length() ?: 0) == 0
                else -> false
            }
            buildResult(
                toolName = toolName,
                status = if (isEmpty) ToolStatus.OK_EMPTY else ToolStatus.OK_WITH_DATA,
                factPayload = factJson,
                usedCurrentGps = usedCurrentGps,
                startMs = startMs
            )
        } catch (e: AmapApiException) {
            buildResult(
                toolName = toolName,
                status = e.status,
                errorCode = e.errorCode.name,
                errorMessage = secretRedactor(e.userMessage),
                usedCurrentGps = usedCurrentGps,
                startMs = startMs
            )
        } catch (_: TimeoutCancellationException) {
            buildResult(
                toolName = toolName,
                status = ToolStatus.TIMEOUT,
                errorCode = ToolErrorCode.TIMEOUT.name,
                errorMessage = "高德地理接口请求超过 15 秒超时",
                usedCurrentGps = usedCurrentGps,
                startMs = startMs
            )
        }
    }

    private suspend fun executeTimeCheckTool(
        args: JSONObject,
        context: ToolExecutionContext,
        startMs: Long
    ): ToolExecutionResult {
        return withTimeout(LOCAL_TIMEOUT_MS) {
            try {
                val payload = timeEngine.evaluateFromArgs(args, tzOverride = context.timeZoneId)
                buildResult(
                    toolName = ToolNames.GEO_TIME_CHECK,
                    status = ToolStatus.OK_WITH_DATA,
                    factPayload = payload,
                    startMs = startMs
                )
            } catch (e: IllegalArgumentException) {
                buildResult(
                    toolName = ToolNames.GEO_TIME_CHECK,
                    status = ToolStatus.ERROR,
                    errorCode = ToolErrorCode.INVALID_ARGUMENTS.name,
                    errorMessage = e.message ?: "时间参数格式无效",
                    startMs = startMs
                )
            }
        }
    }

    private suspend fun executeCtripTool(
        toolName: String,
        args: JSONObject,
        context: ToolExecutionContext,
        startMs: Long
    ): ToolExecutionResult {
        return try {
            val factJson = withTimeout(CTRIP_TIMEOUT_MS) {
                when (toolName) {
                    ToolNames.CTRIP_HOTEL_SEARCH -> ctripClient.searchHotels(
                        city = optClean(args, "city"),
                        checkIn = optClean(args, "check_in").ifBlank { "明天" },
                        checkOut = optClean(args, "check_out").ifBlank { null },
                        keyword = optClean(args, "keyword"),
                        area = optClean(args, "area"),
                        brands = parseBrandsArg(args),
                        maxPrice = optDoubleOrNull(args, "max_price"),
                        minOpenOrRenovationYear = optIntOrNull(args, "min_open_or_renovation_year"),
                        bedPreference = optClean(args, "bed_preference"),
                        limit = args.optInt("limit", 8)
                    )
                    ToolNames.CTRIP_HOTEL_DETAIL -> ctripClient.getHotelDetail(
                        hotelId = optClean(args, "hotel_id"),
                        city = optClean(args, "city"),
                        cityId = optIntOrNull(args, "city_id"),
                        checkIn = optClean(args, "check_in").ifBlank { "明天" },
                        checkOut = optClean(args, "check_out").ifBlank { null }
                    )
                    else -> throw CtripApiException(ToolErrorCode.TOOL_NOT_FOUND, "未知携程工具：$toolName", ToolStatus.ERROR)
                }
            }
            val isEmpty = toolName == ToolNames.CTRIP_HOTEL_SEARCH &&
                (factJson.optJSONArray("hotels")?.length() ?: 0) == 0
            buildResult(
                toolName = toolName,
                status = if (isEmpty) ToolStatus.OK_EMPTY else ToolStatus.OK_WITH_DATA,
                factPayload = factJson,
                startMs = startMs
            )
        } catch (e: CtripApiException) {
            buildResult(
                toolName = toolName,
                status = e.status,
                errorCode = e.errorCode.name,
                errorMessage = secretRedactor(e.userMessage),
                startMs = startMs
            )
        } catch (_: TimeoutCancellationException) {
            buildResult(
                toolName = toolName,
                status = ToolStatus.TIMEOUT,
                errorCode = ToolErrorCode.TIMEOUT.name,
                errorMessage = "携程酒店接口请求超过 20 秒超时",
                startMs = startMs
            )
        }
    }

    private suspend fun executeWebViewTool(
        toolName: String,
        platform: String,
        platformLabel: String,
        args: JSONObject,
        context: ToolExecutionContext,
        startMs: Long
    ): ToolExecutionResult {
        // Sync lightweight random cooldown with user config (does not run on cache hits)
        val cooldownMs = context.config.webViewCooldownMs.coerceAtLeast(0L)
        if (platform == "xhs") {
            xhsRunner.rateLimiter.updateCooldownMs(cooldownMs)
        } else {
            dianpingRunner.rateLimiter.updateCooldownMs(cooldownMs)
        }

        // Enforce optional user-configured daily quota (default 0 = unlimited!)
        val quotaLimit = context.config.dailyWebViewQuota
        val permitted = cacheStore.tryConsumePlatformQuota(
            platform = platform,
            dailyLimit = quotaLimit,
            nowMs = clockMs()
        )
        if (!permitted) {
            return buildResult(
                toolName = toolName,
                status = ToolStatus.UNAVAILABLE,
                errorCode = ToolErrorCode.DAILY_QUOTA.name,
                errorMessage = "今日${platformLabel}抓取已达自定义上限（$quotaLimit 次），可在设置页调整为 0 取消限制",
                startMs = startMs
            )
        }

        val edgeCallbacks = EdgeExecutionCallbacks(
            callId = context.callId,
            onAwaitingUser = { reason ->
                context.onProgress(ToolProgressEvent.AwaitingHumanChallenge(platform, platformLabel, reason))
            },
            onResumedRunning = {
                context.onProgress(ToolProgressEvent.ResumedFromWait(platform, platformLabel))
            },
            onBackgroundSuspended = { label ->
                context.onProgress(ToolProgressEvent.PausedInBackground(platform, label))
            },
            onBackgroundResumed = {
                context.onProgress(ToolProgressEvent.ResumedFromWait(platform, platformLabel))
            }
        )

        val edgeOutput: EdgeToolExecutionOutput = withTimeout(WEBVIEW_OUTER_SAFETY_TIMEOUT_MS) {
            if (platform == "xhs") {
                xhsRunner.execute(toolName, "1.0", args, edgeCallbacks)
            } else {
                dianpingRunner.execute(toolName, "1.0", args, edgeCallbacks)
            }
        }

        return mapWebViewOutput(toolName, platformLabel, edgeOutput, startMs)
    }

    private fun mapWebViewOutput(
        toolName: String,
        platformLabel: String,
        output: EdgeToolExecutionOutput,
        startMs: Long
    ): ToolExecutionResult {
        val factPayload = JSONObject(output.payload.toString())
        // Ensure xhs_note_comments exposes both top-level `comments` and `notes: [{note_id, comments}]`
        if (toolName == ToolNames.XHS_NOTE_COMMENTS && output.resultStatus == "ok_with_data") {
            val noteId = factPayload.optString("note_id")
            val comments = factPayload.optJSONArray("comments") ?: JSONArray()
            val noteTitle = factPayload.optString("note_title").trim()
            val noteDesc = factPayload.optString("note_desc").trim()
            if (!factPayload.has("notes")) {
                factPayload.put(
                    "notes",
                    JSONArray().put(
                        JSONObject().apply {
                            put("note_id", noteId)
                            if (noteTitle.isNotEmpty()) put("title", noteTitle)
                            if (noteDesc.isNotEmpty()) put("sanitized_text", noteDesc)
                            put("comments", comments)
                        }
                    )
                )
            }
        }

        return when (output.resultStatus) {
            "ok_with_data" -> buildResult(
                toolName = toolName,
                status = ToolStatus.OK_WITH_DATA,
                factPayload = factPayload,
                pausedWaitMs = output.pausedWaitMs,
                startMs = startMs
            )
            "ok_empty" -> buildResult(
                toolName = toolName,
                status = ToolStatus.OK_EMPTY,
                factPayload = factPayload,
                pausedWaitMs = output.pausedWaitMs,
                startMs = startMs
            )
            "cancelled" -> buildResult(
                toolName = toolName,
                status = ToolStatus.CANCELLED,
                errorCode = ToolErrorCode.USER_CANCELLED.name,
                errorMessage = "用户已取消${platformLabel}验证或采集",
                pausedWaitMs = output.pausedWaitMs,
                startMs = startMs
            )
            "timeout" -> {
                val isBg = output.errorCode == "BACKGROUND_WAIT_TIMEOUT"
                val code = if (isBg) ToolErrorCode.BACKGROUND_WAIT_TIMEOUT else ToolErrorCode.USER_CHALLENGE_TIMEOUT
                val msg = if (isBg) {
                    "${platformLabel}后台等待超时"
                } else {
                    "${platformLabel}人工验证等待超过 120 秒已超时"
                }
                buildResult(
                    toolName = toolName,
                    status = ToolStatus.TIMEOUT,
                    errorCode = code.name,
                    errorMessage = msg,
                    pausedWaitMs = output.pausedWaitMs,
                    startMs = startMs
                )
            }
            "unavailable" -> {
                val isParserEmpty = output.errorCode == "PARSER_EMPTY"
                val isNoteUnavailable = output.errorCode == "XHS_NOTE_UNAVAILABLE"
                buildResult(
                    toolName = toolName,
                    status = ToolStatus.UNAVAILABLE,
                    factPayload = factPayload,
                    errorCode = if (isParserEmpty) ToolErrorCode.PARSER_EMPTY.name else output.errorCode,
                    errorMessage = when {
                        isNoteUnavailable -> "${platformLabel}该笔记当前不可浏览或访问令牌已失效（请换一篇笔记重试，未写入缓存）"
                        isParserEmpty -> "${platformLabel}页面未提取到公开内容（可能改版或加载未就绪，未写入缓存）"
                        else -> "${platformLabel}暂不可用（${output.errorCode ?: "UNAVAILABLE"}）"
                    },
                    pausedWaitMs = output.pausedWaitMs,
                    startMs = startMs
                )
            }
            else -> {
                val rawErr = output.errorCode.orEmpty()
                val mappedCode = when {
                    rawErr.startsWith("BLOCKED_FORBIDDEN_CREDENTIAL") -> ToolErrorCode.CREDENTIAL_LEAK_BLOCKED.name
                    rawErr.contains("TIMEOUT") -> ToolErrorCode.WEBVIEW_TIMEOUT.name
                    else -> ToolErrorCode.WEBVIEW_ERROR.name
                }
                val errMsg = when (mappedCode) {
                    ToolErrorCode.CREDENTIAL_LEAK_BLOCKED.name -> "${platformLabel}返回异常凭证字段，已被本地安全熔断拦截"
                    ToolErrorCode.WEBVIEW_TIMEOUT.name -> "${platformLabel}页面加载超时（35s）"
                    else -> "${platformLabel}采集失败（${rawErr.ifBlank { "WEBVIEW_ERROR" }}）"
                }
                buildResult(
                    toolName = toolName,
                    status = if (mappedCode == ToolErrorCode.WEBVIEW_TIMEOUT.name) ToolStatus.TIMEOUT else ToolStatus.ERROR,
                    errorCode = mappedCode,
                    errorMessage = secretRedactor(errMsg),
                    pausedWaitMs = output.pausedWaitMs,
                    startMs = startMs
                )
            }
        }
    }

    private suspend fun executeLocalHistoryTool(
        args: JSONObject,
        context: ToolExecutionContext,
        startMs: Long
    ): ToolExecutionResult {
        return withTimeout(LOCAL_TIMEOUT_MS) {
            val payload = localHistoryTool.search(
                keyword = optClean(args, "keyword"),
                city = optClean(args, "city"),
                pinnedShops = context.pinnedShops,
                limit = args.optInt("limit", 10),
                nowMs = clockMs()
            )
            val isEmpty = (payload.optJSONArray("shops")?.length() ?: 0) == 0
            buildResult(
                toolName = ToolNames.LOCAL_HISTORY_SEARCH,
                status = if (isEmpty) ToolStatus.OK_EMPTY else ToolStatus.OK_WITH_DATA,
                factPayload = payload,
                startMs = startMs
            )
        }
    }

    private fun buildResult(
        toolName: String,
        status: ToolStatus,
        factPayload: JSONObject = JSONObject(),
        errorCode: String? = null,
        errorMessage: String? = null,
        cacheHit: Boolean = false,
        pausedWaitMs: Long = 0L,
        usedCurrentGps: Boolean = false,
        startMs: Long
    ): ToolExecutionResult {
        val elapsed = (clockMs() - startMs).coerceAtLeast(0L)
        val safeError = errorMessage?.let { secretRedactor(it) }
        val observation = ToolObservationFormatter.format(
            toolName = toolName,
            status = status,
            factPayload = factPayload,
            errorCode = errorCode,
            errorMessage = safeError,
            usedCurrentGps = usedCurrentGps
        )
        val resultSummary = "done $toolName status=${status.name} elapsed=${elapsed}ms cache=$cacheHit wait=${pausedWaitMs}ms" +
            (errorCode?.let { " errCode=$it" } ?: "") +
            (safeError?.let { " errMsg=$it" } ?: "")
        if (status == ToolStatus.ERROR || status == ToolStatus.TIMEOUT || status == ToolStatus.UNAVAILABLE) {
            AppDebugLogger.w("TOOL", resultSummary)
        } else {
            val obsPreview = if (AppDebugLogger.isEnabled()) " | obs=${observation.replace("\n", " / ").take(360)}" else ""
            AppDebugLogger.i("TOOL", resultSummary + obsPreview)
        }
        return ToolExecutionResult(
            toolName = toolName,
            status = status,
            factPayload = factPayload,
            errorCode = errorCode,
            errorMessage = safeError,
            cacheHit = cacheHit,
            durationMs = elapsed,
            pausedWaitMs = pausedWaitMs,
            trimmedObservation = observation
        )
    }

    private fun isCacheableResult(result: ToolExecutionResult): Boolean {
        return result.status == ToolStatus.OK_WITH_DATA || result.status == ToolStatus.OK_EMPTY
    }

    private fun cacheTtlFor(toolName: String): Long = when (toolName) {
        ToolNames.GEO_RESOLVE_LOCATION, ToolNames.GEO_SEARCH_AROUND -> TTL_AMAP_POI_MS
        ToolNames.GEO_ROUTE_PLAN, ToolNames.GEO_DISTANCE_MATRIX -> TTL_AMAP_ROUTE_MS
        ToolNames.GEO_WEATHER -> TTL_AMAP_WEATHER_MS
        ToolNames.CTRIP_HOTEL_SEARCH -> TTL_CTRIP_SEARCH_MS
        ToolNames.CTRIP_HOTEL_DETAIL -> TTL_CTRIP_DETAIL_MS
        ToolNames.XHS_NOTES_SEARCH, ToolNames.XHS_NOTE_COMMENTS,
        ToolNames.DIANPING_SHOP_SEARCH, ToolNames.DIANPING_SHOP_DETAIL -> TTL_WEBVIEW_DATA_MS
        else -> 0L
    }

    private fun canonicalizeArgsForCache(toolName: String, args: JSONObject): String {
        val copy = JSONObject()
        val sortedKeys = buildList {
            val iter = args.keys()
            while (iter.hasNext()) add(iter.next())
        }.sorted()

        for (k in sortedKeys) {
            val v = args.opt(k) ?: continue
            if (v == JSONObject.NULL) continue
            when (v) {
                is String -> {
                    val trimmed = v.trim()
                    if (trimmed.isNotEmpty()) copy.put(k, trimmed)
                }
                is JSONArray -> {
                    val normArr = JSONArray()
                    for (i in 0 until v.length()) {
                        val el = v.opt(i)
                        if (el is String) normArr.put(el.trim()) else normArr.put(el)
                    }
                    copy.put(k, normArr)
                }
                else -> copy.put(k, v)
            }
        }
        if (toolName == ToolNames.CTRIP_HOTEL_SEARCH || toolName == ToolNames.CTRIP_HOTEL_DETAIL) {
            val (ci, co) = ctripClient.resolveHotelDates(
                optClean(args, "check_in").ifBlank { "明天" },
                optClean(args, "check_out").ifBlank { null }
            )
            copy.put("check_in", ci)
            copy.put("check_out", co)
        }
        return copy.toString()
    }

    private fun parseBrandsArg(args: JSONObject): List<String> {
        if (!args.has("brands") || args.isNull("brands")) return emptyList()
        return when (val v = args.opt("brands")) {
            is JSONArray -> (0 until v.length()).mapNotNull { v.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
            is String -> v.trim().takeIf { it.isNotEmpty() }?.let { listOf(it) } ?: emptyList()
            else -> emptyList()
        }
    }

    private fun optClean(obj: JSONObject, key: String): String {
        if (!obj.has(key) || obj.isNull(key)) return ""
        val raw = obj.opt(key)?.toString()?.trim().orEmpty()
        return if (raw == "null" || raw == "undefined") "" else raw
    }

    private fun optStringList(obj: JSONObject, key: String): List<String> {
        val arr = obj.optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty() && s != "null") s else null
        }
    }

    private fun optDoubleOrNull(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return when (val v = obj.opt(key)) {
            is Number -> v.toDouble().takeIf { !it.isNaN() && !it.isInfinite() }
            is String -> v.trim().toDoubleOrNull()
            else -> null
        }
    }

    private fun optIntOrNull(obj: JSONObject, key: String): Int? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return when (val v = obj.opt(key)) {
            is Number -> v.toInt()
            is String -> v.trim().toIntOrNull()
            else -> null
        }
    }

    companion object {
        const val DEFAULT_MAX_BATCH_CONCURRENCY = 4
        const val AMAP_TIMEOUT_MS = 15_000L
        const val CTRIP_TIMEOUT_MS = 20_000L
        const val LOCAL_TIMEOUT_MS = 5_000L
        private const val WEBVIEW_OUTER_SAFETY_TIMEOUT_MS = 195_000L

        const val TTL_AMAP_POI_MS = 7L * 24L * 3600L * 1000L       // 7 days
        const val TTL_AMAP_ROUTE_MS = 6L * 3600L * 1000L           // 6 hours
        const val TTL_AMAP_WEATHER_MS = 30L * 60L * 1000L          // 30 minutes
        const val TTL_CTRIP_SEARCH_MS = 15L * 60L * 1000L          // 15 minutes
        const val TTL_CTRIP_DETAIL_MS = 6L * 3600L * 1000L         // 6 hours
        const val TTL_WEBVIEW_DATA_MS = 3L * 24L * 3600L * 1000L   // 3 days
        const val TTL_WEBVIEW_EXPLICIT_EMPTY_MS = 2L * 3600L * 1000L // 2 hours
        private const val XHS_SEARCH_TOKEN_CACHE_SCHEMA = 2
        private const val SHOP_PHOTO_CACHE_SCHEMA = 2

        fun createDefault(
            cacheStore: AgentCacheStore,
            secretKeyStore: SecretKeyStore,
            webViewEngine: IsolatedWebViewEngine
        ): OnDeviceToolRegistry {
            val driver = LiveWebViewExtractionDriver(webViewEngine)
            return OnDeviceToolRegistry(
                cacheStore = cacheStore,
                amapClient = AmapClient(secretKeyStore = secretKeyStore),
                timeEngine = LocalTimeEngine(),
                ctripClient = CtripClient(),
                xhsRunner = OnDeviceXhsRunner(
                    driver = driver,
                    enableInternalCache = false,
                    noteTokenStore = webViewEngine.createXhsNoteTokenStore()
                ),
                dianpingRunner = OnDeviceDianpingRunner(driver = driver, enableInternalCache = false),
                localHistoryTool = LocalHistoryTool(cacheStore = cacheStore),
                webViewEngine = webViewEngine,
                secretRedactor = { secretKeyStore.redact(it) }
            )
        }
    }
}
