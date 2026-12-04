package com.foodagent.app.core.storage

import android.content.Context
import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.SessionThread
import com.foodagent.app.core.model.TurnMemorySummary
import com.foodagent.app.core.model.TurnTokenUsage
import com.foodagent.app.core.network.JsonMappers
import com.foodagent.app.core.network.JsonMappers.optCleanString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Pure on-device JSON file repository for non-secret `AppConfig`, `pinboard.json`, and
 * `sessions/` JSON files (including multi-turn `TurnMemorySummary` capped at the latest 3 turns and
 * per-message `TurnTokenUsage`).
 *
 * Secret API keys are NEVER written here — see `SecretKeyStore`.
 */
class LocalRepository(
    private val rootDir: File
) {
    constructor(context: Context) : this(File(context.filesDir, "food_agent_store"))

    private val sessionsDir = File(rootDir, "sessions").apply { mkdirs() }
    private val configFile = File(rootDir, "config.json")
    private val pinboardFile = File(rootDir, "pinboard.json")

    private val ioMutex = Mutex()

    init {
        rootDir.mkdirs()
        sessionsDir.mkdirs()
    }

    suspend fun loadConfig(): AppConfig = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            if (configFile.exists()) {
                val parsed = runCatching {
                    val obj = JSONObject(configFile.readText(Charsets.UTF_8))
                    // Intentionally ignore legacy cloud gateway `baseUrl` / `deviceId`
                    val llmBaseUrl = obj.optCleanString("llmBaseUrl")
                        .ifEmpty { AppConfig.DEFAULT_LLM_BASE_URL }
                    val llmModel = obj.optCleanString("llmModel")
                        .ifEmpty { AppConfig.DEFAULT_LLM_MODEL }
                    val temperature = if (obj.has("temperature") && !obj.isNull("temperature")) {
                        obj.optDouble("temperature", AppConfig.DEFAULT_TEMPERATURE)
                            .takeIf { !it.isNaN() && !it.isInfinite() }
                            ?.coerceIn(0.0, 2.0)
                            ?: AppConfig.DEFAULT_TEMPERATURE
                    } else {
                        AppConfig.DEFAULT_TEMPERATURE
                    }
                    val maxRounds = obj.optInt("maxRounds", AppConfig.DEFAULT_MAX_ROUNDS).coerceIn(1, 20)
                    val maxInputTokens = obj.optInt("maxInputTokens", AppConfig.DEFAULT_MAX_INPUT_TOKENS)
                        .coerceIn(8_000, 1_000_000)
                    val runTimeoutSec = obj.optInt("runTimeoutSec", AppConfig.DEFAULT_RUN_TIMEOUT_SEC)
                        .coerceIn(30, 900)
                    val enableXhs = when {
                        obj.has("enableXhs") -> obj.optBoolean("enableXhs", true)
                        obj.has("enableEdgeXhs") -> obj.optBoolean("enableEdgeXhs", true)
                        else -> true
                    }
                    val enableDianping = when {
                        obj.has("enableDianping") -> obj.optBoolean("enableDianping", true)
                        obj.has("enableEdgeDianping") -> obj.optBoolean("enableEdgeDianping", true)
                        else -> true
                    }
                    val enableCtrip = when {
                        obj.has("enableCtrip") -> obj.optBoolean("enableCtrip", true)
                        obj.has("enableEdgeCtrip") -> obj.optBoolean("enableEdgeCtrip", true)
                        else -> true
                    }
                    val enableAmap = obj.optBoolean("enableAmap", true)
                    val dailyQuota = obj.optInt("dailyWebViewQuota", 0).coerceAtLeast(0)
                    val cooldownMs = obj.optLong("webViewCooldownMs", 1200L).coerceIn(0L, 10_000L)
                    val inputPrice = obj.optNullableNonNegativeDouble("inputPricePer1MTokensYuan")
                    val outputPrice = obj.optNullableNonNegativeDouble("outputPricePer1MTokensYuan")

                    AppConfig(
                        llmBaseUrl = llmBaseUrl,
                        llmModel = llmModel,
                        temperature = temperature,
                        maxRounds = maxRounds,
                        maxInputTokens = maxInputTokens,
                        runTimeoutSec = runTimeoutSec,
                        enableXhs = enableXhs,
                        enableDianping = enableDianping,
                        enableCtrip = enableCtrip,
                        enableAmap = enableAmap,
                        dailyWebViewQuota = dailyQuota,
                        webViewCooldownMs = cooldownMs,
                        userPreferences = obj.optString("userPreferences", "").trim(),
                        attachRequestGpsOnce = obj.optBoolean("attachRequestGpsOnce", false),
                        debugModeEnabled = obj.optBoolean("debugModeEnabled", false),
                        inputPricePer1MTokensYuan = inputPrice,
                        outputPricePer1MTokensYuan = outputPrice
                    )
                }.getOrNull()
                if (parsed != null) return@withLock parsed
            }
            val initial = AppConfig()
            writeConfigInternal(initial)
            initial
        }
    }

    suspend fun saveConfig(config: AppConfig) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            writeConfigInternal(config)
        }
    }

    private fun writeConfigInternal(config: AppConfig) {
        rootDir.mkdirs()
        val obj = JSONObject().apply {
            put("llmBaseUrl", config.llmBaseUrl.trim().removeSuffix("/").ifEmpty { AppConfig.DEFAULT_LLM_BASE_URL })
            put("llmModel", config.llmModel.trim().ifEmpty { AppConfig.DEFAULT_LLM_MODEL })
            put("temperature", config.temperature.coerceIn(0.0, 2.0))
            put("maxRounds", config.maxRounds.coerceIn(1, 20))
            put("maxInputTokens", config.maxInputTokens.coerceIn(8_000, 1_000_000))
            put("runTimeoutSec", config.runTimeoutSec.coerceIn(30, 900))
            put("enableXhs", config.enableXhs)
            put("enableDianping", config.enableDianping)
            put("enableCtrip", config.enableCtrip)
            put("enableAmap", config.enableAmap)
            put("dailyWebViewQuota", config.dailyWebViewQuota.coerceAtLeast(0))
            put("webViewCooldownMs", config.webViewCooldownMs.coerceIn(0L, 10_000L))
            put("userPreferences", config.userPreferences.trim())
            put("attachRequestGpsOnce", config.attachRequestGpsOnce)
            put("debugModeEnabled", config.debugModeEnabled)
            config.inputPricePer1MTokensYuan?.let { put("inputPricePer1MTokensYuan", it) }
            config.outputPricePer1MTokensYuan?.let { put("outputPricePer1MTokensYuan", it) }
        }
        configFile.writeText(obj.toString(), Charsets.UTF_8)
    }

    suspend fun loadPinnedShops(): List<PinnedShop> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            if (!pinboardFile.exists()) return@withLock emptyList()
            runCatching {
                val arr = JSONArray(pinboardFile.readText(Charsets.UTF_8))
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        JsonMappers.pinnedShopFromJson(obj)?.let { add(it) }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }

    suspend fun savePinnedShops(shops: List<PinnedShop>) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            rootDir.mkdirs()
            val arr = JSONArray()
            shops.forEach { arr.put(JsonMappers.pinnedShopToJson(it)) }
            pinboardFile.writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    suspend fun loadAllSessions(): List<SessionThread> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val files = sessionsDir.listFiles { f -> f.extension == "json" } ?: return@withLock emptyList()
            files.mapNotNull { file ->
                runCatching {
                    val obj = JSONObject(file.readText(Charsets.UTF_8))
                    val base = JsonMappers.sessionFromJson(obj) ?: return@runCatching null
                    val usageByMsgId = extractMessageTokenUsages(obj.optJSONArray("messages"))
                    val hydratedMsgs = base.messages.map { m ->
                        val usage = usageByMsgId[m.id]
                        if (usage != null) m.copy(tokenUsage = usage) else m
                    }
                    val memories = parseTurnMemories(obj.optJSONArray("turnMemories"))
                        .takeLast(MAX_PERSISTED_TURN_MEMORIES)
                    base.copy(
                        messages = hydratedMsgs,
                        turnMemories = memories
                    )
                }.getOrNull()
            }.sortedByDescending { it.updatedAt }
        }
    }

    suspend fun saveSession(thread: SessionThread) = withContext(Dispatchers.IO) {
        if (thread.sessionId.isBlank() || thread.sessionId.startsWith("draft_")) return@withContext
        ioMutex.withLock {
            sessionsDir.mkdirs()
            val cappedThread = thread.copy(
                turnMemories = thread.turnMemories.takeLast(MAX_PERSISTED_TURN_MEMORIES)
            )
            val rootObj = JsonMappers.sessionToJson(cappedThread)
            val usageByMsgId = cappedThread.messages.mapNotNull { m ->
                m.tokenUsage?.let { m.id to it }
            }.toMap()
            val msgArr = rootObj.optJSONArray("messages")
            if (msgArr != null && usageByMsgId.isNotEmpty()) {
                for (i in 0 until msgArr.length()) {
                    val mObj = msgArr.optJSONObject(i) ?: continue
                    val id = mObj.optString("id")
                    val usage = usageByMsgId[id] ?: continue
                    mObj.put("tokenUsage", tokenUsageToJson(usage))
                }
            }
            if (cappedThread.turnMemories.isNotEmpty()) {
                val memArr = JSONArray()
                cappedThread.turnMemories.forEach { mem ->
                    memArr.put(turnMemoryToJson(mem))
                }
                rootObj.put("turnMemories", memArr)
            }
            val safeName = cappedThread.sessionId.replace(Regex("[^A-Za-z0-9_.-]"), "_")
            val target = File(sessionsDir, "$safeName.json")
            target.writeText(rootObj.toString(), Charsets.UTF_8)
        }
    }

    suspend fun deleteSession(sessionId: String) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val safeName = sessionId.replace(Regex("[^A-Za-z0-9_.-]"), "_")
            File(sessionsDir, "$safeName.json").delete()
        }
    }

    private fun JSONObject.optNullableNonNegativeDouble(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val v = optDouble(key, Double.NaN)
        if (v.isNaN() || v.isInfinite() || v < 0.0) return null
        return v
    }

    private fun tokenUsageToJson(usage: TurnTokenUsage): JSONObject = JSONObject().apply {
        put("promptTokens", usage.promptTokens)
        put("completionTokens", usage.completionTokens)
        put("cachedPromptTokens", usage.cachedPromptTokens)
        put("totalTokens", usage.totalTokens)
        put("rounds", usage.rounds)
        usage.estimatedCostYuan?.let { put("estimatedCostYuan", it) }
    }

    private fun tokenUsageFromJson(obj: JSONObject): TurnTokenUsage {
        val prompt = obj.optInt("promptTokens", 0)
        val completion = obj.optInt("completionTokens", 0)
        val cached = obj.optInt("cachedPromptTokens", 0)
        val total = obj.optInt("totalTokens", prompt + completion)
        val rounds = obj.optInt("rounds", 0)
        val cost = if (obj.has("estimatedCostYuan") && !obj.isNull("estimatedCostYuan")) {
            obj.optDouble("estimatedCostYuan").takeIf { !it.isNaN() && !it.isInfinite() }
        } else null
        return TurnTokenUsage(
            promptTokens = prompt,
            completionTokens = completion,
            cachedPromptTokens = cached,
            totalTokens = total,
            rounds = rounds,
            estimatedCostYuan = cost
        )
    }

    private fun extractMessageTokenUsages(msgArr: JSONArray?): Map<String, TurnTokenUsage> {
        if (msgArr == null) return emptyMap()
        val map = LinkedHashMap<String, TurnTokenUsage>()
        for (i in 0 until msgArr.length()) {
            val mObj = msgArr.optJSONObject(i) ?: continue
            val id = mObj.optString("id")
            val usageObj = mObj.optJSONObject("tokenUsage") ?: continue
            if (id.isNotBlank()) {
                map[id] = tokenUsageFromJson(usageObj)
            }
        }
        return map
    }

    private fun turnMemoryToJson(memory: TurnMemorySummary): JSONObject = JSONObject().apply {
        put("turnId", memory.turnId)
        put("userQuery", memory.userQuery)
        put("answerSummary", memory.answerSummary)
        put("dossierJson", memory.dossierJson)
        put("ledgerPromptSummary", memory.ledgerPromptSummary)
        put("ledgerSnapshotJson", memory.ledgerSnapshotJson)
        put("createdAt", memory.createdAt)
    }

    private fun parseTurnMemories(arr: JSONArray?): List<TurnMemorySummary> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val turnId = obj.optCleanString("turnId")
                val userQuery = obj.optCleanString("userQuery")
                if (turnId.isEmpty() && userQuery.isEmpty()) continue
                add(
                    TurnMemorySummary(
                        turnId = turnId.ifEmpty { "turn_$i" },
                        userQuery = userQuery,
                        answerSummary = obj.optString("answerSummary", ""),
                        dossierJson = obj.optString("dossierJson", ""),
                        ledgerPromptSummary = obj.optString("ledgerPromptSummary", ""),
                        ledgerSnapshotJson = obj.optString("ledgerSnapshotJson", ""),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    companion object {
        const val MAX_PERSISTED_TURN_MEMORIES = 3
    }
}
