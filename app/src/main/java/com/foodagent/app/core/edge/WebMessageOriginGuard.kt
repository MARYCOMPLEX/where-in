package com.foodagent.app.core.edge

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/**
 * Execution result envelope returned by on-device WebView runners (XHS / Dianping).
 */
data class EdgeToolExecutionOutput(
    val resultStatus: String, // "ok_with_data" | "ok_empty" | "unavailable" | "error" | "cancelled" | "timeout"
    val errorCode: String? = null,
    val payload: JSONObject = JSONObject(),
    val pausedWaitMs: Long = 0L
)

/**
 * Lifecycle callbacks for interactive challenge takeover and foreground execution guard.
 */
data class EdgeExecutionCallbacks(
    val callId: String = "",
    val onAwaitingUser: suspend (reason: String) -> Unit = {},
    val onResumedRunning: suspend () -> Unit = {},
    val onBackgroundSuspended: suspend (platformLabel: String) -> Unit = {},
    val onBackgroundResumed: suspend () -> Unit = {}
)

/**
 * Common read-only runner contract implemented by `OnDeviceXhsRunner` and `OnDeviceDianpingRunner`.
 */
interface EdgeCapabilityRunner {
    val supportedCapabilities: Set<String>
    suspend fun execute(
        capabilityId: String,
        schemaVersion: String = "1.0",
        args: JSONObject,
        callbacks: EdgeExecutionCallbacks = EdgeExecutionCallbacks()
    ): EdgeToolExecutionOutput
}

/**
 * Credential & secret leak circuit-breaker for all on-device WebView payloads.
 * Rejects any payload containing cookie/session/token/API-key fields before it leaves the runner.
 */
object EdgePayloadSanitizer {
    private val forbiddenKeys = setOf(
        "cookie",
        "cookies",
        "web_session",
        "dper",
        "token",
        "device_token",
        "authorization",
        "set-cookie",
        "x-s",
        "x-t",
        "a1",
        "amap_key",
        "api_key",
        "llm_api_key",
        "cticket",
        "localstorage",
        "sessionstorage"
    )

    fun findForbiddenKey(obj: Any?): String? {
        when (obj) {
            is JSONObject -> {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val normalized = key.trim().lowercase()
                    if (normalized in forbiddenKeys) return normalized
                    val nested = findForbiddenKey(obj.opt(key))
                    if (nested != null) return nested
                }
            }
            is JSONArray -> {
                for (i in 0 until obj.length()) {
                    val nested = findForbiddenKey(obj.opt(i))
                    if (nested != null) return nested
                }
            }
        }
        return null
    }
}

sealed interface WebMessageGuardDecision {
    data class Accepted(val sourceOrigin: String, val payload: JSONObject) : WebMessageGuardDecision
    data class Rejected(val reason: String) : WebMessageGuardDecision
}

/**
 * Pure, JVM-testable security gate for `WebViewCompat.addWebMessageListener`.
 *
 * Enforces:
 * 1. `isMainFrame == true` MUST hold — messages from same-origin child `<iframe>`s are REJECTED!
 * 2. `sourceOrigin` MUST exactly match an allowlisted business origin (`https://www.xiaohongshu.com`,
 *    `https://m.dianping.com`, `https://www.dianping.com`).
 * 3. Outbound JSON MUST NOT contain any forbidden credential key (`cookie`, `web_session`, `dper`,
 *    `a1`, `x-s`, `x-t`, `token`, `authorization`, `api_key`, etc.).
 * 4. Bridge MUST be suspended (`shouldSuspendBridgeForUrl == true`) on any third-party login or
 *    challenge domain (e.g. `https://verify.meituan.com`).
 */
class WebMessageOriginGuard(
    val allowedMainOrigins: Set<String>
) {
    private val normalizedAllowed: Set<String> = allowedMainOrigins.map { normalizeOrigin(it) }.toSet()

    private val _acceptedMainFrameCount = AtomicInteger(0)
    private val _rejectedSubframeCount = AtomicInteger(0)
    private val _rejectedOriginCount = AtomicInteger(0)
    private val _rejectedCredentialLeakCount = AtomicInteger(0)

    val acceptedMainFrameCount: Int get() = _acceptedMainFrameCount.get()
    val rejectedSubframeCount: Int get() = _rejectedSubframeCount.get()
    val rejectedOriginCount: Int get() = _rejectedOriginCount.get()
    val rejectedCredentialLeakCount: Int get() = _rejectedCredentialLeakCount.get()

    fun evaluateMessage(
        sourceOrigin: String,
        isMainFrame: Boolean,
        rawMessage: String
    ): WebMessageGuardDecision {
        // Check 1: Strictly reject any non-main-frame message (including same-origin child iframes!)
        if (!isMainFrame) {
            _rejectedSubframeCount.incrementAndGet()
            return WebMessageGuardDecision.Rejected("SUBFRAME_MESSAGE_REJECTED")
        }

        // Check 2: Exact scheme+host(+port) allowlist match
        val normalized = normalizeOrigin(sourceOrigin)
        if (normalized.isEmpty() || normalized !in normalizedAllowed) {
            _rejectedOriginCount.incrementAndGet()
            return WebMessageGuardDecision.Rejected("DISALLOWED_SOURCE_ORIGIN:$normalized")
        }

        // Check 3: Parse JSON & enforce zero credential leak circuit-breaker
        val parsed = runCatching { JSONObject(rawMessage) }.getOrNull()
            ?: return WebMessageGuardDecision.Rejected("INVALID_JSON_PAYLOAD")

        val leakedKey = EdgePayloadSanitizer.findForbiddenKey(parsed)
        if (leakedKey != null) {
            _rejectedCredentialLeakCount.incrementAndGet()
            return WebMessageGuardDecision.Rejected("FORBIDDEN_CREDENTIAL_KEY:$leakedKey")
        }

        _acceptedMainFrameCount.incrementAndGet()
        return WebMessageGuardDecision.Accepted(sourceOrigin = normalized, payload = parsed)
    }

    /**
     * Returns true when WebView has navigated away from allowlisted business origins
     * (e.g. to `https://verify.meituan.com` or OAuth login).
     */
    fun shouldSuspendBridgeForUrl(url: String): Boolean {
        val origin = extractOriginFromUrl(url)
        return origin.isEmpty() || origin !in normalizedAllowed
    }

    companion object {
        val XHS_ALLOWED_ORIGINS: Set<String> = setOf("https://www.xiaohongshu.com")
        val DIANPING_ALLOWED_ORIGINS: Set<String> = setOf(
            "https://m.dianping.com",
            "https://www.dianping.com"
        )

        fun forPlatform(platform: String): WebMessageOriginGuard {
            return when (platform.lowercase()) {
                "xhs", "xhs_pc" -> WebMessageOriginGuard(XHS_ALLOWED_ORIGINS)
                "dianping" -> WebMessageOriginGuard(DIANPING_ALLOWED_ORIGINS)
                else -> WebMessageOriginGuard(emptySet())
            }
        }

        fun normalizeOrigin(raw: String): String {
            return extractOriginFromUrl(raw)
        }

        fun extractOriginFromUrl(url: String): String {
            val trimmed = url.trim()
            if (trimmed.isEmpty()) return ""
            return runCatching {
                val uri = URI(trimmed)
                val scheme = uri.scheme?.lowercase() ?: return ""
                val host = uri.host?.lowercase() ?: return ""
                if (scheme != "https" && scheme != "http") return ""
                val portPart = when {
                    uri.port <= 0 -> ""
                    scheme == "https" && uri.port == 443 -> ""
                    scheme == "http" && uri.port == 80 -> ""
                    else -> ":${uri.port}"
                }
                "$scheme://$host$portPart"
            }.getOrDefault("")
        }

        fun isChallengeUrl(platform: String, url: String): Boolean {
            val low = url.lowercase()
            if (low.isBlank() || low == "about:blank") return false
            val commonChallengeMarkers = listOf(
                "verify.meituan.com",
                "passport.meituan.com",
                "account.dianping.com",
                "maccount.dianping.com",
                "mlogin.dianping.com",
                "passport.dianping.com",
                "smslogin",
                "pclogin",
                "captcha",
                "website-login",
                "login.xiaohongshu.com",
                "sec.xiaohongshu.com",
                "yoda",
                "verifycode",
                "slider"
            )
            if (commonChallengeMarkers.any { it in low }) return true
            return when (platform.lowercase()) {
                "xhs", "xhs_pc" -> "/login" in low || "error_code=471" in low
                "dianping" -> "/login" in low || "verify" in low
                else -> false
            }
        }
    }
}

/**
 * Per-platform gentle serial rate-limiter (`maxConcurrency = 1` for XHS / Dianping).
 * Ensures WebView page loads run strictly serially per platform with lightweight configurable
 * random cooldown jitter to prevent SPA freeze/throttling.
 */
class PlatformGentleRateLimiter(
    minCooldownMs: Long = 800L,
    maxCooldownMs: Long = 1800L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val minCooldownRef = AtomicLong(minCooldownMs.coerceAtLeast(0L))
    private val maxCooldownRef = AtomicLong(maxOf(minCooldownMs, maxCooldownMs).coerceAtLeast(0L))
    private val mutexByPlatform = ConcurrentHashMap<String, Mutex>()
    private val lastFinishedMs = ConcurrentHashMap<String, Long>()

    /**
     * Dynamically adjusts cooldown window based on `AppConfig.webViewCooldownMs`.
     * Passing `0L` disables artificial cooldown delay while keeping strict per-platform serialization.
     */
    fun updateCooldownMs(baseCooldownMs: Long) {
        val safeBase = baseCooldownMs.coerceAtLeast(0L)
        if (safeBase == 0L) {
            minCooldownRef.set(0L)
            maxCooldownRef.set(0L)
        } else {
            val low = (safeBase * 0.7).toLong().coerceAtLeast(100L)
            val high = (safeBase * 1.4).toLong().coerceAtLeast(low)
            minCooldownRef.set(low)
            maxCooldownRef.set(high)
        }
    }

    suspend fun <T> withSerialGentlePermit(platform: String, block: suspend () -> T): T {
        val key = platform.lowercase()
        val mutex = mutexByPlatform.computeIfAbsent(key) { Mutex() }
        return mutex.withLock {
            val minDelay = minCooldownRef.get()
            val maxDelay = maxCooldownRef.get()
            val prev = lastFinishedMs[key]
            if (prev != null && maxDelay > 0L) {
                val targetDelay = if (maxDelay > minDelay) {
                    Random.nextLong(minDelay, maxDelay + 1L)
                } else {
                    minDelay
                }
                val elapsed = clockMs() - prev
                val remaining = targetDelay - elapsed
                if (remaining > 0L) {
                    delay(remaining)
                }
            }
            try {
                block()
            } finally {
                lastFinishedMs[key] = clockMs()
            }
        }
    }
}
