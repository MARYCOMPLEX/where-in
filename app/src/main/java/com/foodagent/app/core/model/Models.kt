package com.foodagent.app.core.model

import java.security.MessageDigest

enum class MessageRole {
    USER,
    ASSISTANT
}

enum class ToolStepStatus {
    SPAWNING,
    RUNNING,
    COMPLETED,
    FAILED
}

/**
 * Pure on-device configuration persisted in `config.json`.
 * Secret API keys (`llmApiKey`, `amapApiKey`) are NEVER stored here — see `SecretKeyStore`.
 */
data class AppConfig(
    val llmBaseUrl: String = DEFAULT_LLM_BASE_URL,
    val llmModel: String = DEFAULT_LLM_MODEL,
    val temperature: Double = DEFAULT_TEMPERATURE,
    val maxRounds: Int = DEFAULT_MAX_ROUNDS,
    val maxInputTokens: Int = DEFAULT_MAX_INPUT_TOKENS,
    val runTimeoutSec: Int = DEFAULT_RUN_TIMEOUT_SEC,
    val enableXhs: Boolean = true,
    val enableDianping: Boolean = true,
    val enableCtrip: Boolean = true,
    val enableAmap: Boolean = true,
    val dailyWebViewQuota: Int = 0, // 0 = unlimited
    val webViewCooldownMs: Long = 1200L,
    val userPreferences: String = "",
    val attachRequestGpsOnce: Boolean = false,
    val debugModeEnabled: Boolean = false,
    val inputPricePer1MTokensYuan: Double? = null,
    val outputPricePer1MTokensYuan: Double? = null
) {
    companion object {
        const val DEFAULT_LLM_BASE_URL = "https://api.deepseek.com"
        const val DEFAULT_LLM_MODEL = "deepseek-chat"
        const val DEFAULT_TEMPERATURE = 0.3
        const val DEFAULT_MAX_ROUNDS = 6
        const val DEFAULT_MAX_INPUT_TOKENS = 150_000
        const val DEFAULT_RUN_TIMEOUT_SEC = 180
    }
}

data class TurnTokenUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val cachedPromptTokens: Int = 0,
    val totalTokens: Int = promptTokens + completionTokens,
    val rounds: Int = 0,
    val estimatedCostYuan: Double? = null
)

data class TurnMemorySummary(
    val turnId: String,
    val userQuery: String,
    val answerSummary: String = "",
    val dossierJson: String = "",
    val ledgerPromptSummary: String = "",
    val ledgerSnapshotJson: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class ShopProfileRecord(
    val profileKey: String,
    val name: String,
    val normalizedName: String,
    val city: String = "",
    val kind: String = "restaurant", // "restaurant" | "hotel"
    val category: String = "",
    val district: String = "",
    val address: String = "",
    val rating: Double? = null,
    val averagePrice: String = "",
    val openingHours: String = "",
    val tel: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val sources: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val summary: String = "",
    val lastAccessedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class CacheStats(
    val toolCacheCount: Int = 0,
    val shopProfileCount: Int = 0,
    val xhsDailyCount: Int = 0,
    val dianpingDailyCount: Int = 0,
    val dbSizeBytes: Long = 0L
)

enum class DiagnosticStatus {
    IDLE,
    CHECKING,
    OK,
    WARN,
    ERROR
}

data class DiagnosticItem(
    val id: String,
    val title: String,
    val status: DiagnosticStatus = DiagnosticStatus.IDLE,
    val message: String = "未检测"
)

data class PlatformLoginState(
    val platform: String, // "xhs" | "dianping"
    val hasSessionCookies: Boolean,
    val statusLabel: String
)

/**
 * Retained for zero-edit source compatibility with `JsonMappers.kt`.
 */
data class ConnectorBadge(
    val serviceId: String,
    val name: String,
    val platform: String,
    val online: Boolean,
    val authenticated: Boolean,
    val toolsCount: Int,
    val statusText: String
)

data class SubTaskItem(
    val id: String,
    val title: String,
    val done: Boolean = false,
    val active: Boolean = false
)

data class ToolStep(
    val id: String,
    val name: String,
    val kind: String,
    val label: String,
    val target: String = "",
    val status: ToolStepStatus = ToolStepStatus.RUNNING,
    val result: String = "",
    val error: String? = null,
    val tasks: List<SubTaskItem> = emptyList(),
    val startedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
)

data class ControversySide(
    val label: String,
    val summary: String
)

data class ControversyItem(
    val id: String,
    val topic: String,
    val summary: String,
    val status: String = "unresolved",
    val sides: List<ControversySide> = emptyList()
)

data class EvidenceSnippet(
    val id: String,
    val source: String,
    val title: String,
    val excerpt: String,
    val stance: String = "positive"
)

data class RestaurantCard(
    val id: String,
    val rank: Int,
    val name: String,
    val category: String = "",
    val rating: Double? = null,
    val averagePrice: String? = null,
    val district: String = "",
    val address: String = "",
    val openingHours: String = "",
    val tel: String = "",
    val coverUrl: String? = null,
    val photoUrls: List<String> = emptyList(),
    val oneLiner: String = "",
    val dishes: List<String> = emptyList(),
    val pros: List<String> = emptyList(),
    val cons: List<String> = emptyList(),
    val locationNote: String = "",
    val lat: Double? = null,
    val lng: Double? = null
) {
    val effectivePhotos: List<String>
        get() = ShopPhotoUrlUtils.deduplicatePhotos(
            primaryCover = coverUrl,
            photoUrls,
            maxCount = 10
        )

    fun toPinnedShop(): PinnedShop = PinnedShop(
        id = id,
        name = name,
        category = category,
        rating = rating,
        averagePrice = averagePrice,
        district = district,
        address = address,
        openingHours = openingHours,
        lat = lat,
        lng = lng,
        kind = "restaurant",
        tel = tel,
        coverUrl = effectivePhotos.firstOrNull()
    )
}

data class PinnedShop(
    val id: String,
    val name: String,
    val category: String = "",
    val rating: Double? = null,
    val averagePrice: String? = null,
    val district: String = "",
    val address: String = "",
    val openingHours: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val pinnedAt: Long = System.currentTimeMillis(),
    val kind: String = "restaurant", // "restaurant" | "hotel"
    val tel: String = "",
    val brand: String = "",
    val yearLabel: String = "",
    val coverUrl: String? = null
) {
    val isHotel: Boolean
        get() = kind.equals("hotel", ignoreCase = true)
}

data class SpatialMarker(
    val id: String,
    val order: Int? = null,
    val name: String,
    val kind: String,
    val lng: Double,
    val lat: Double,
    val address: String = "",
    val openingHours: String = "",
    val rating: Double? = null,
    val price: String = "",
    val queueStatus: String = "",
    val badge: String = "",
    val turnIndex: Int = 1,
    val turnLabel: String = "",
    val turnPrompt: String = "",
    val turnTimestampMs: Long = 0L,
    val tel: String = ""
)

data class SpatialRouteLeg(
    val id: String,
    val label: String,
    val mode: String,
    val distanceKm: Double,
    val durationMin: Int,
    val taxiCostYuan: Double? = null,
    val walkingDistanceM: Int? = null,
    val summary: String = "",
    val originName: String = "",
    val destinationName: String = "",
    val steps: List<String> = emptyList()
)

data class CommuteCell(
    val originName: String,
    val destinationName: String,
    val distanceKm: Double,
    val durationMin: Int
)

data class SpatialTimelineItem(
    val time: String,
    val title: String,
    val detail: String,
    val riskLevel: String = "info"
)

data class HotelCandidate(
    val hotelId: String,
    val name: String,
    val brand: String = "",
    val rating: Double? = null,
    val reviewCount: Int? = null,
    val price: Int? = null,
    val withinBudget: Boolean? = null,
    val yearLabel: String = "",
    val zone: String = "",
    val address: String = "",
    val lng: Double? = null,
    val lat: Double? = null,
    val hasKingBed: Boolean = false,
    val hasTwinBed: Boolean = false,
    val reviewPros: List<String> = emptyList(),
    val reviewCaveats: List<String> = emptyList()
) {
    fun toPinnedShop(): PinnedShop = PinnedShop(
        id = hotelId.ifBlank { ShopHashUtils.computeRestaurantHash32(name) },
        name = name,
        category = brand.ifBlank { "连锁酒店" },
        rating = rating,
        averagePrice = price?.let { "¥$it/晚" },
        district = zone,
        address = address,
        openingHours = "24h 前台",
        lat = lat,
        lng = lng,
        kind = "hotel",
        brand = brand,
        yearLabel = yearLabel
    )
}

data class WeatherBadge(
    val city: String = "",
    val weather: String = "",
    val temperatureC: Int? = null,
    val wind: String = ""
)

data class SpatialPlan(
    val clockDisplay: String? = null,
    val weather: WeatherBadge? = null,
    val timeline: List<SpatialTimelineItem> = emptyList(),
    val routes: List<SpatialRouteLeg> = emptyList(),
    val matrixCells: List<CommuteCell> = emptyList(),
    val hotelCandidates: List<HotelCandidate> = emptyList(),
    val markers: List<SpatialMarker> = emptyList()
) {
    val hasContent: Boolean
        get() = timeline.isNotEmpty() ||
            routes.isNotEmpty() ||
            matrixCells.isNotEmpty() ||
            hotelCandidates.isNotEmpty() ||
            markers.isNotEmpty()
}

data class ChatMessage(
    val id: String,
    val role: MessageRole,
    val content: String,
    val tools: List<ToolStep> = emptyList(),
    val restaurants: List<RestaurantCard> = emptyList(),
    val controversies: List<ControversyItem> = emptyList(),
    val evidence: List<EvidenceSnippet> = emptyList(),
    val spatialPlan: SpatialPlan? = null,
    val isStreaming: Boolean = false,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val tokenUsage: TurnTokenUsage? = null
)

data class SessionThread(
    val sessionId: String,
    val title: String,
    val updatedAt: Long = System.currentTimeMillis(),
    val restaurantCount: Int = 0,
    val messages: List<ChatMessage> = emptyList(),
    val turnMemories: List<TurnMemorySummary> = emptyList(),
    val archivedAt: Long? = null
) {
    val isArchived: Boolean
        get() = archivedAt != null
}

object ShopHashUtils {
    private val recPattern = Regex("^rec_\\d+$", RegexOption.IGNORE_CASE)

    fun normalizeDedupKey(raw: String): String {
        return raw
            .replace("（", "(")
            .replace("）", ")")
            .replace(Regex("\\(\\s*\\)"), "")
            .replace(Regex("[\\s·\\-_/、，。！!？?]+"), "")
            .lowercase()
            .trim()
    }

    /**
     * Deterministic UTF-8 SHA-256[:32] shop identifier hash.
     */
    fun computeRestaurantHash32(name: String, tel: String? = null): String {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return ""
        val cleanTel = tel?.trim().orEmpty()
        val raw = if (cleanTel.isNotEmpty()) "$cleanName:$cleanTel" else cleanName
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return buildString(32) {
            for (i in 0 until 16) {
                append(String.format("%02x", digest[i]))
            }
        }
    }

    fun isRealMerchantId(value: String?): Boolean {
        val trimmed = value?.trim().orEmpty()
        return trimmed.isNotEmpty() && !recPattern.matches(trimmed)
    }
}

/**
 * Shared normalizer & anti-garbage filter for real merchant cover & album photo URLs
 * (Dianping `p0/p1.meituan.net`, `qcloud.dpfile.com`, `img.meituan.net`, AMap `store.is.autonavi.com`, etc.).
 *
 * Guarantees HTTPS-only compatibility with Android `cleartextTrafficPermitted="false"`,
 * rejects icons/avatars/placeholders/SVGs/GIFs, and deduplicates thumbnail vs full-res variants
 * of the same asset without breaking signed CDN query parameters.
 */
object ShopPhotoUrlUtils {
    private val blockedSubstrings = listOf(
        "blank.",
        "placeholder",
        "default_avatar",
        "default-avatar",
        "userface",
        "/avatar",
        "headimg",
        "/icon",
        "favicon",
        "logo.",
        "_logo",
        "sprite",
        "loading",
        "captcha",
        "verify.",
        "qrcode",
        "watermark",
        "vip_",
        "medal",
        "level_",
        "star_",
        "badge",
        "miniprogram",
        "spacer.gif",
        "pixel.gif",
        "transparent.png"
    )

    private val tinyDimensionRegex = Regex("""(?:@|%40|/|_)(?:[1-7]?\d)w_(?:[1-7]?\d)h|(?:^|[/_-])(?:16|24|30|32|36|40|48|50|60|64)x(?:16|24|30|32|36|40|48|50|60|64)(?:[._/-]|$)""", RegexOption.IGNORE_CASE)

    fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var s = raw.trim()
            .removePrefix("\"")
            .removeSuffix("\"")
            .removePrefix("'")
            .removeSuffix("'")
            .replace("&amp;", "&")
            .trim()
        if (s.isEmpty() || s.equals("null", ignoreCase = true) || s.equals("undefined", ignoreCase = true)) {
            return null
        }
        if (s.startsWith("data:", ignoreCase = true) || s.startsWith("blob:", ignoreCase = true)) {
            return null
        }
        s = when {
            s.startsWith("//") -> "https:$s"
            s.startsWith("http://", ignoreCase = true) -> "https://${s.substring(7)}"
            s.startsWith("https://", ignoreCase = true) -> s
            else -> return null
        }
        if (s.length < 16 || s.length > 1200) return null
        val lower = s.lowercase()
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        if (pathOnly.endsWith(".svg") || pathOnly.endsWith(".gif") || pathOnly.endsWith(".ico")) {
            return null
        }
        if (blockedSubstrings.any { it in lower }) return null
        if (tinyDimensionRegex.containsMatchIn(lower)) return null
        return s
    }

    /**
     * Canonical key stripping CDN resize suffixes (`@240w_180h...`, `%40...`) and query params
     * so identical Dianping assets at different resolutions deduplicate cleanly without mutating
     * signed CDN URLs.
     */
    fun canonicalDedupKey(normalizedUrl: String): String {
        val noQuery = normalizedUrl.substringBefore('?').substringBefore('#')
        return noQuery
            .substringBefore('@')
            .substringBefore("%40")
            .lowercase()
    }

    /**
     * Merges a primary cover (strictly preserved at index 0 when valid) with ordered photo lists,
     * keeping the highest-priority valid URL per canonical asset up to [maxCount].
     */
    fun deduplicatePhotos(
        primaryCover: String?,
        vararg lists: List<String>,
        maxCount: Int = 10
    ): List<String> {
        val out = ArrayList<String>(maxCount)
        val seenKeys = HashSet<String>()

        fun tryAdd(candidate: String?) {
            if (out.size >= maxCount) return
            val norm = normalize(candidate) ?: return
            val key = canonicalDedupKey(norm)
            if (seenKeys.add(key)) {
                out.add(norm)
            }
        }

        tryAdd(primaryCover)
        for (list in lists) {
            for (item in list) {
                tryAdd(item)
                if (out.size >= maxCount) return out
            }
        }
        return out
    }
}
