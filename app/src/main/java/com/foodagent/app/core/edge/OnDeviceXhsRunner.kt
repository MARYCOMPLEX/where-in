package com.foodagent.app.core.edge

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

data class XhsNoteAccessToken(
    val token: String,
    val source: String = "pc_search",
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Internal-only store mapping Xiaohongshu `note_id` -> access-bearing `xsec_token` + `xsec_source`.
 * Mirrors desktop `xhs-mcp-service`'s `runtime.note_tokens` design: harvested strictly inside
 * `OnDeviceXhsRunner` during `xhs.notes.search` and consumed internally when building
 * `/explore/<note_id>?xsec_token=...&xsec_source=...` URLs — NEVER leaked to LLM or logs.
 */
interface XhsNoteTokenStore {
    fun put(noteId: String, token: String, source: String = "pc_search", nowMs: Long = System.currentTimeMillis())
    fun get(noteId: String, nowMs: Long = System.currentTimeMillis()): XhsNoteAccessToken?
    fun remove(noteId: String)
}

class InMemoryXhsNoteTokenStore(
    private val ttlMs: Long = DEFAULT_TOKEN_TTL_MS,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES
) : XhsNoteTokenStore {
    private val map = ConcurrentHashMap<String, XhsNoteAccessToken>()

    override fun put(noteId: String, token: String, source: String, nowMs: Long) {
        val cleanId = noteId.trim()
        val cleanToken = token.trim()
        if (cleanId.isEmpty() || cleanToken.isEmpty()) return
        val cleanSource = source.trim().ifBlank { "pc_search" }
        map[cleanId] = XhsNoteAccessToken(cleanToken, cleanSource, nowMs)
        if (map.size > maxEntries) {
            prune(nowMs)
        }
    }

    override fun get(noteId: String, nowMs: Long): XhsNoteAccessToken? {
        val cleanId = noteId.trim()
        if (cleanId.isEmpty()) return null
        val entry = map[cleanId] ?: return null
        if (nowMs - entry.updatedAtMs > ttlMs) {
            map.remove(cleanId, entry)
            return null
        }
        return entry
    }

    override fun remove(noteId: String) {
        map.remove(noteId.trim())
    }

    private fun prune(nowMs: Long) {
        val expiredKeys = map.entries.filter { nowMs - it.value.updatedAtMs > ttlMs }.map { it.key }
        expiredKeys.forEach { map.remove(it) }
        if (map.size > maxEntries) {
            val overflow = map.entries.sortedBy { it.value.updatedAtMs }.take(map.size - maxEntries)
            overflow.forEach { map.remove(it.key) }
        }
    }

    companion object {
        const val DEFAULT_TOKEN_TTL_MS = 72L * 3600L * 1000L
        const val DEFAULT_MAX_ENTRIES = 300
    }
}

class SharedPrefsXhsNoteTokenStore(
    private val prefs: SharedPreferences,
    private val ttlMs: Long = InMemoryXhsNoteTokenStore.DEFAULT_TOKEN_TTL_MS,
    private val maxEntries: Int = InMemoryXhsNoteTokenStore.DEFAULT_MAX_ENTRIES
) : XhsNoteTokenStore {
    private val memory = ConcurrentHashMap<String, XhsNoteAccessToken>()

    init {
        runCatching {
            val now = System.currentTimeMillis()
            val all = prefs.all
            for ((k, v) in all) {
                val raw = v as? String ?: continue
                val parsed = decode(raw) ?: continue
                if (now - parsed.updatedAtMs <= ttlMs) {
                    memory[k] = parsed
                }
            }
        }
    }

    override fun put(noteId: String, token: String, source: String, nowMs: Long) {
        val cleanId = noteId.trim()
        val cleanToken = token.trim()
        if (cleanId.isEmpty() || cleanToken.isEmpty()) return
        val entry = XhsNoteAccessToken(cleanToken, source.trim().ifBlank { "pc_search" }, nowMs)
        memory[cleanId] = entry
        runCatching {
            val editor = prefs.edit().putString(cleanId, encode(entry))
            if (memory.size > maxEntries) {
                val overflow = memory.entries.sortedBy { it.value.updatedAtMs }.take(memory.size - maxEntries)
                overflow.forEach { (k, _) ->
                    memory.remove(k)
                    editor.remove(k)
                }
            }
            editor.apply()
        }
    }

    override fun get(noteId: String, nowMs: Long): XhsNoteAccessToken? {
        val cleanId = noteId.trim()
        if (cleanId.isEmpty()) return null
        val entry = memory[cleanId] ?: runCatching {
            prefs.getString(cleanId, null)?.let { decode(it) }
        }.getOrNull() ?: return null
        if (nowMs - entry.updatedAtMs > ttlMs) {
            remove(cleanId)
            return null
        }
        memory[cleanId] = entry
        return entry
    }

    override fun remove(noteId: String) {
        val cleanId = noteId.trim()
        if (cleanId.isEmpty()) return
        memory.remove(cleanId)
        runCatching { prefs.edit().remove(cleanId).apply() }
    }

    private fun encode(entry: XhsNoteAccessToken): String =
        JSONObject()
            .put("t", entry.token)
            .put("s", entry.source)
            .put("u", entry.updatedAtMs)
            .toString()

    private fun decode(raw: String): XhsNoteAccessToken? = runCatching {
        val obj = JSONObject(raw)
        val t = obj.optString("t", "").trim()
        if (t.isEmpty()) return null
        XhsNoteAccessToken(
            token = t,
            source = obj.optString("s", "pc_search").trim().ifBlank { "pc_search" },
            updatedAtMs = obj.optLong("u", 0L)
        )
    }.getOrNull()
}

/**
 * Abstraction over `IsolatedWebViewEngine` enabling deterministic JVM unit testing
 * of XHS & Dianping runners without Robolectric or headless Chromium.
 *
 * Preserves the original 6-arg `extract(...)` method for existing unit tests while exposing
 * `extractWithLifecycle(...)` with foreground-guard suspension callbacks.
 */
interface WebViewExtractionDriver {
    suspend fun extract(
        callId: String,
        platform: String,
        targetUrl: String,
        extractScriptJs: String,
        onAwaitingUser: suspend (reason: String) -> Unit,
        onResumedRunning: suspend () -> Unit
    ): WebViewExtractionResult

    suspend fun extractWithLifecycle(
        callId: String,
        platform: String,
        targetUrl: String,
        extractScriptJs: String,
        onAwaitingUser: suspend (reason: String) -> Unit,
        onResumedRunning: suspend () -> Unit,
        onBackgroundSuspended: suspend (platformLabel: String) -> Unit = {},
        onBackgroundResumed: suspend () -> Unit = {}
    ): WebViewExtractionResult = extract(
        callId = callId,
        platform = platform,
        targetUrl = targetUrl,
        extractScriptJs = extractScriptJs,
        onAwaitingUser = onAwaitingUser,
        onResumedRunning = onResumedRunning
    )
}

class LiveWebViewExtractionDriver(
    private val engine: IsolatedWebViewEngine
) : WebViewExtractionDriver {
    override suspend fun extract(
        callId: String,
        platform: String,
        targetUrl: String,
        extractScriptJs: String,
        onAwaitingUser: suspend (reason: String) -> Unit,
        onResumedRunning: suspend () -> Unit
    ): WebViewExtractionResult = extractWithLifecycle(
        callId = callId,
        platform = platform,
        targetUrl = targetUrl,
        extractScriptJs = extractScriptJs,
        onAwaitingUser = onAwaitingUser,
        onResumedRunning = onResumedRunning
    )

    override suspend fun extractWithLifecycle(
        callId: String,
        platform: String,
        targetUrl: String,
        extractScriptJs: String,
        onAwaitingUser: suspend (reason: String) -> Unit,
        onResumedRunning: suspend () -> Unit,
        onBackgroundSuspended: suspend (platformLabel: String) -> Unit,
        onBackgroundResumed: suspend () -> Unit
    ): WebViewExtractionResult {
        return engine.runIsolatedExtraction(
            callId = callId,
            platform = platform,
            targetUrl = targetUrl,
            extractScriptJs = extractScriptJs,
            onAwaitingUser = onAwaitingUser,
            onResumedRunning = onResumedRunning,
            onBackgroundSuspended = onBackgroundSuspended,
            onBackgroundResumed = onBackgroundResumed
        )
    }
}

/**
 * First-class on-device Xiaohongshu adapter running inside `IsolatedWebViewEngine` under
 * per-platform serial gentle rate-limiting, dual-path read-only extraction (public rendered
 * `__INITIAL_STATE__` / JSON-LD first, multi-set CSS + 4s SPA hydration fallback), strict
 * public-field whitelist (never touching cookies/tokens/localStorage), honest `ok_empty` vs
 * `unavailable(PARSER_EMPTY)` separation, and interactive login/slider challenge promotion.
 */
class OnDeviceXhsRunner(
    private val driver: WebViewExtractionDriver,
    val rateLimiter: PlatformGentleRateLimiter = PlatformGentleRateLimiter(),
    private val enableInternalCache: Boolean = false,
    private val noteTokenStore: XhsNoteTokenStore = InMemoryXhsNoteTokenStore()
) : EdgeCapabilityRunner {

    override val supportedCapabilities: Set<String> = setOf(
        "xhs.notes.search",
        "xhs.comments.search",
        "xhs_notes_search",
        "xhs_note_comments"
    )

    private data class CacheEntry(
        val resultStatus: String,
        val payload: JSONObject,
        val expiresAtMs: Long
    )

    private val l0Cache = ConcurrentHashMap<String, CacheEntry>()

    /**
     * Checks whether at least one note in a cached `xhs_notes_search` payload has a live internal
     * `xsec_token` stored so subsequent `xhs_note_comments` calls will not hit Xiaohongshu `/404`.
     */
    fun hasCachedTokenForAnyNote(payload: JSONObject): Boolean {
        val notes = payload.optJSONArray("notes") ?: return false
        if (notes.length() == 0) return true
        for (i in 0 until notes.length()) {
            val n = notes.optJSONObject(i) ?: continue
            val nid = optClean(n, "note_id").ifBlank { optClean(n, "id") }
            if (nid.isNotEmpty() && noteTokenStore.get(nid) != null) {
                return true
            }
        }
        return false
    }

    override suspend fun execute(
        capabilityId: String,
        schemaVersion: String,
        args: JSONObject,
        callbacks: EdgeExecutionCallbacks
    ): EdgeToolExecutionOutput {
        val canonicalCap = normalizeCapability(capabilityId)
            ?: return EdgeToolExecutionOutput("unavailable", "EXECUTOR_UNAVAILABLE")

        val cacheKey = "$canonicalCap:$schemaVersion:${args.toString()}"
        if (enableInternalCache) {
            val now = System.currentTimeMillis()
            l0Cache[cacheKey]?.let { cached ->
                if (cached.expiresAtMs > now) {
                    val cloned = JSONObject(cached.payload.toString()).put("edge_l0_cache_hit", true)
                    return EdgeToolExecutionOutput(
                        resultStatus = cached.resultStatus,
                        payload = cloned
                    )
                }
            }
        }

        val targetUrl = buildTargetUrl(canonicalCap, args)
            ?: return EdgeToolExecutionOutput("error", "XHS_MISSING_QUERY_OR_NOTE_ID")
        val resolvedCallId = callbacks.callId.ifBlank { "xhs_${System.currentTimeMillis()}" }
        val script = buildExtractScript(canonicalCap, resolvedCallId)

        val extracted = rateLimiter.withSerialGentlePermit("xhs") {
            driver.extractWithLifecycle(
                callId = resolvedCallId,
                platform = "xhs",
                targetUrl = targetUrl,
                extractScriptJs = script,
                onAwaitingUser = callbacks.onAwaitingUser,
                onResumedRunning = callbacks.onResumedRunning,
                onBackgroundSuspended = callbacks.onBackgroundSuspended,
                onBackgroundResumed = callbacks.onBackgroundResumed
            )
        }

        return when (extracted) {
            is WebViewExtractionResult.CancelledByUser -> EdgeToolExecutionOutput(
                resultStatus = "cancelled",
                errorCode = "USER_CANCELLED",
                pausedWaitMs = extracted.pausedWaitMs
            )
            is WebViewExtractionResult.ChallengeTimeout -> EdgeToolExecutionOutput(
                resultStatus = "timeout",
                errorCode = "USER_CHALLENGE_TIMEOUT",
                pausedWaitMs = extracted.pausedWaitMs
            )
            is WebViewExtractionResult.BackgroundTimeout -> EdgeToolExecutionOutput(
                resultStatus = "timeout",
                errorCode = "BACKGROUND_WAIT_TIMEOUT",
                pausedWaitMs = extracted.pausedWaitMs
            )
            is WebViewExtractionResult.Failed -> EdgeToolExecutionOutput(
                resultStatus = "error",
                errorCode = extracted.errorCode,
                pausedWaitMs = extracted.pausedWaitMs
            )
            is WebViewExtractionResult.Success -> {
                val leaked = EdgePayloadSanitizer.findForbiddenKey(extracted.payload)
                if (leaked != null) {
                    return EdgeToolExecutionOutput(
                        resultStatus = "error",
                        errorCode = "BLOCKED_FORBIDDEN_CREDENTIAL_$leaked",
                        pausedWaitMs = extracted.pausedWaitMs
                    )
                }
                if (canonicalCap == "xhs.notes.search") {
                    harvestInternalNoteTokens(extracted.payload)
                }
                val noteUnavailable = extracted.payload.optBoolean("note_unavailable", false)
                val explicitEmpty = extracted.payload.optBoolean("explicit_empty", false)
                val sanitized = sanitizePublicXhsPayload(canonicalCap, args, extracted.payload)

                if (canonicalCap == "xhs.comments.search" && noteUnavailable) {
                    val noteId = optClean(args, "note_id").ifBlank { optClean(args, "noteId") }
                    if (noteId.isNotEmpty()) {
                        noteTokenStore.remove(noteId)
                    }
                    sanitized.put("note_unavailable", true)
                    return EdgeToolExecutionOutput(
                        resultStatus = "unavailable",
                        errorCode = "XHS_NOTE_UNAVAILABLE",
                        payload = sanitized,
                        pausedWaitMs = extracted.pausedWaitMs
                    )
                }

                val hasData = (sanitized.optJSONArray("notes")?.length() ?: 0) > 0 ||
                    (sanitized.optJSONArray("comments")?.length() ?: 0) > 0

                if (hasData) {
                    if (enableInternalCache) {
                        l0Cache[cacheKey] = CacheEntry(
                            resultStatus = "ok_with_data",
                            payload = JSONObject(sanitized.toString()),
                            expiresAtMs = System.currentTimeMillis() + 5 * 60 * 1000L
                        )
                    }
                    EdgeToolExecutionOutput(
                        resultStatus = "ok_with_data",
                        payload = sanitized,
                        pausedWaitMs = extracted.pausedWaitMs
                    )
                } else if (explicitEmpty) {
                    sanitized.put("explicit_empty", true)
                    if (enableInternalCache) {
                        l0Cache[cacheKey] = CacheEntry(
                            resultStatus = "ok_empty",
                            payload = JSONObject(sanitized.toString()),
                            expiresAtMs = System.currentTimeMillis() + 2 * 60 * 1000L
                        )
                    }
                    EdgeToolExecutionOutput(
                        resultStatus = "ok_empty",
                        payload = sanitized,
                        pausedWaitMs = extracted.pausedWaitMs
                    )
                } else {
                    // Honest parser failure: zero extracted items without explicit platform empty marker.
                    // Never fake ok_empty or poison cache!
                    sanitized.put("parser_empty", true)
                    EdgeToolExecutionOutput(
                        resultStatus = "unavailable",
                        errorCode = "PARSER_EMPTY",
                        payload = sanitized,
                        pausedWaitMs = extracted.pausedWaitMs
                    )
                }
            }
        }
    }

    private fun normalizeCapability(capabilityId: String): String? {
        return when (capabilityId) {
            "xhs.notes.search", "xhs_notes_search" -> "xhs.notes.search"
            "xhs.comments.search", "xhs_note_comments" -> "xhs.comments.search"
            else -> null
        }
    }

    private fun harvestInternalNoteTokens(raw: JSONObject) {
        val rawNotes = raw.optJSONArray("notes") ?: return
        val now = System.currentTimeMillis()
        for (i in 0 until rawNotes.length()) {
            val n = rawNotes.optJSONObject(i) ?: continue
            val noteId = optClean(n, "note_id").ifBlank { optClean(n, "id") }
            val xsec = optClean(n, "nav_xsec")
                .ifBlank { optClean(n, "xsec_token") }
                .ifBlank { optClean(n, "xsecToken") }
            val source = optClean(n, "nav_source")
                .ifBlank { optClean(n, "xsec_source") }
                .ifBlank { "pc_search" }
            if (noteId.isNotEmpty() && xsec.isNotEmpty()) {
                noteTokenStore.put(noteId, xsec, source, now)
            }
        }
    }

    private fun buildTargetUrl(canonicalCap: String, args: JSONObject): String? {
        return when (canonicalCap) {
            "xhs.notes.search" -> {
                val kw = optClean(args, "keyword").ifBlank { optClean(args, "query") }
                if (kw.isEmpty()) return null
                "https://www.xiaohongshu.com/search_result/?keyword=${URLEncoder.encode(kw, "UTF-8")}&source=web_search_result_notes"
            }
            "xhs.comments.search" -> {
                val noteId = optClean(args, "note_id").ifBlank { optClean(args, "noteId") }
                if (noteId.isEmpty()) return null
                val cached = noteTokenStore.get(noteId)
                val xsec = optClean(args, "xsec_token")
                    .ifBlank { optClean(args, "xsecToken") }
                    .ifBlank { cached?.token.orEmpty() }
                val source = optClean(args, "xsec_source")
                    .ifBlank { optClean(args, "xsecSource") }
                    .ifBlank { cached?.source.orEmpty() }
                    .ifBlank { "pc_search" }
                val base = "https://www.xiaohongshu.com/explore/${URLEncoder.encode(noteId, "UTF-8")}"
                if (xsec.isNotEmpty()) {
                    "$base?xsec_token=${URLEncoder.encode(xsec, "UTF-8")}&xsec_source=${URLEncoder.encode(source, "UTF-8")}"
                } else {
                    base
                }
            }
            else -> null
        }
    }

    private fun sanitizePublicXhsPayload(
        canonicalCap: String,
        args: JSONObject,
        raw: JSONObject
    ): JSONObject {
        val collectedAt = Instant.now().toString()
        val city = optClean(args, "city")
        val out = JSONObject().apply {
            put("source_channel", "android_edge_xhs_webview")
            put("collected_at", collectedAt)
            if (city.isNotEmpty()) put("city", city)
        }
        if (canonicalCap == "xhs.notes.search") {
            val maxItems = args.optInt("limit", 10).coerceIn(1, 12)
            val rawNotes = raw.optJSONArray("notes") ?: JSONArray()
            val cleanNotes = JSONArray()
            val seenIds = HashSet<String>()
            for (i in 0 until rawNotes.length()) {
                val n = rawNotes.optJSONObject(i) ?: continue
                val title = optClean(n, "title")
                val text = optClean(n, "sanitized_text")
                    .ifBlank { optClean(n, "excerpt") }
                    .ifBlank { optClean(n, "desc") }
                if (title.isEmpty() && text.isEmpty()) continue
                val noteId = optClean(n, "note_id").ifBlank { optClean(n, "id") }.ifBlank { "xhs_$i" }
                if (!seenIds.add(noteId)) continue
                val author = optClean(n, "author").take(60)
                val likes = parseLikeCount(n.opt("likes") ?: n.opt("like_count"))
                val cleanTitle = title.take(180)
                val cleanExcerpt = text.ifBlank { cleanTitle }.take(1200)
                cleanNotes.put(
                    JSONObject().apply {
                        put("note_id", noteId)
                        put("city", city)
                        put("title", cleanTitle)
                        put("sanitized_text", cleanExcerpt)
                        put("excerpt", cleanExcerpt.take(500))
                        if (author.isNotEmpty()) put("author", author)
                        if (likes != null) put("likes", likes)
                        put("collected_at", collectedAt)
                    }
                )
                if (cleanNotes.length() >= maxItems) break
            }
            out.put("keyword", optClean(args, "keyword").ifBlank { optClean(args, "query") })
            out.put("notes", cleanNotes)
        } else {
            val maxComments = args.optInt("limit", 20).coerceIn(1, 25)
            val rawComments = raw.optJSONArray("comments") ?: JSONArray()
            val cleanComments = JSONArray()
            val seenText = HashSet<String>()
            for (i in 0 until rawComments.length()) {
                val c = rawComments.optJSONObject(i) ?: continue
                val content = optClean(c, "content").take(400)
                if (content.isEmpty() || !seenText.add(content)) continue
                val likes = parseLikeCount(c.opt("likes") ?: c.opt("like_count")) ?: 0
                val author = optClean(c, "author").take(60)
                cleanComments.put(
                    JSONObject().apply {
                        put("content", content)
                        if (author.isNotEmpty()) put("author", author)
                        put("like_count", likes)
                        put("likes", likes)
                        put("collected_at", collectedAt)
                    }
                )
                if (cleanComments.length() >= maxComments) break
            }
            val noteId = optClean(args, "note_id").ifBlank { optClean(args, "noteId") }
            val noteTitle = optClean(raw, "note_title").take(180)
            val noteDesc = optClean(raw, "note_desc").take(1200)
            out.put("note_id", noteId)
            if (noteTitle.isNotEmpty()) out.put("note_title", noteTitle)
            if (noteDesc.isNotEmpty()) out.put("note_desc", noteDesc)
            out.put("comments", cleanComments)
        }
        return out
    }

    private fun optClean(obj: JSONObject, key: String): String {
        if (!obj.has(key) || obj.isNull(key)) return ""
        val raw = obj.opt(key)?.toString()?.trim().orEmpty()
        return if (raw == "null" || raw == "undefined") "" else raw
    }

    private fun parseLikeCount(raw: Any?): Int? {
        if (raw == null || raw == JSONObject.NULL) return null
        if (raw is Number) return raw.toInt().coerceAtLeast(0)
        val s = raw.toString().trim().replace(",", "")
        if (s.isEmpty()) return null
        return runCatching {
            when {
                s.endsWith("万") || s.endsWith("w", ignoreCase = true) -> {
                    val base = s.dropLast(1).trim().toDouble()
                    (base * 10_000.0).toInt().coerceAtLeast(0)
                }
                s.endsWith("千") || s.endsWith("k", ignoreCase = true) -> {
                    val base = s.dropLast(1).trim().toDouble()
                    (base * 1_000.0).toInt().coerceAtLeast(0)
                }
                else -> Regex("\\d+").find(s)?.value?.toInt()
            }
        }.getOrNull()
    }

    companion object {
        /**
         * Dual-path strictly read-only single-shot idempotent extraction probe driven externally
         * by `IsolatedWebViewEngine`'s Kotlin coroutine ticker (ZERO in-page `setTimeout` loops,
         * making it 100% immune to Chromium background JS timer clamping).
         * Path 1: Reads already-rendered public state (`window.__INITIAL_STATE__` / JSON-LD)
         *         whitelisting ONLY public note/comment display fields.
         * Path 2: Falls back to multi-set DOM CSS selectors; posts `parser_empty: true` ONLY when
         *         Kotlin sets `window.__FA_FINAL_PROBE = true`.
         * NEVER touches `document.cookie`, `localStorage`, `sessionStorage`, or auth fields!
         */
        fun buildExtractScript(capabilityId: String, callId: String): String {
            val quotedCallId = JSONObject.quote(callId)
            val isNotesSearch = capabilityId == "xhs.notes.search" || capabilityId == "xhs_notes_search"
            return if (isNotesSearch) {
                """
                (function() {
                  var CALL_ID = $quotedCallId;
                  var bridge = window.${IsolatedWebViewEngine.BRIDGE_NAME};
                  if (!bridge || typeof bridge.postMessage !== 'function') return;
                  var isFinal = !!window.${IsolatedWebViewEngine.FINAL_PROBE_FLAG};
                  function isVisible(el) {
                    if (!el) return false;
                    try {
                      var st = window.getComputedStyle(el);
                      if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.05) return false;
                      var r = el.getBoundingClientRect();
                      return r.width > 8 && r.height > 8;
                    } catch (_) { return false; }
                  }
                  function unwrap(v) {
                    if (!v || typeof v !== 'object') return v;
                    return v._rawValue !== undefined ? v._rawValue : (v.value !== undefined && Object.keys(v).length <= 3 ? v.value : v);
                  }
                  function parseNoteLink(href) {
                    if (!href || href.indexOf('/user/profile/') !== -1) return null;
                    var m = href.match(/\/(?:explore|search_result)\/([a-zA-Z0-9]{16,32})/);
                    if (!m) return null;
                    var tMatch = href.match(/[?&]xsec_token=([^&#]+)/);
                    var sMatch = href.match(/[?&]xsec_source=([^&#]+)/);
                    var tok = '';
                    var src = 'pc_search';
                    try { if (tMatch) tok = decodeURIComponent(tMatch[1]); } catch (_) { tok = tMatch ? tMatch[1] : ''; }
                    try { if (sMatch) src = decodeURIComponent(sMatch[1]); } catch (_) { src = sMatch ? sMatch[1] : 'pc_search'; }
                    return { id: m[1], xsec: tok, source: src || 'pc_search' };
                  }
                  function collectDomNoteTokens() {
                    var map = {};
                    try {
                      var anchors = document.querySelectorAll('a[href*="/explore/"], a[href*="/search_result/"]');
                      for (var i = 0; i < anchors.length; i++) {
                        var parsed = parseNoteLink(anchors[i].getAttribute('href') || '');
                        if (parsed && parsed.id && parsed.xsec && !map[parsed.id]) {
                          map[parsed.id] = { xsec: parsed.xsec, source: parsed.source };
                        }
                      }
                    } catch (_) {}
                    return map;
                  }
                  function pickNoteXsec(item, card) {
                    // Strictly read note-level xsecToken/xsec_token and NEVER descend into
                    // user/author/comments objects (whose xsec_token causes XHS error 300017).
                    var direct = (item && (item.xsecToken || item.xsec_token)) ||
                      (card && (card.xsecToken || card.xsec_token)) || '';
                    if (typeof direct === 'string' && direct.trim().length > 0) return direct.trim();
                    var nested = (item && (item.note || item.noteInfo || item.note_info)) || null;
                    var nestedTok = nested && (nested.xsecToken || nested.xsec_token);
                    return (typeof nestedTok === 'string' && nestedTok.trim().length > 0) ? nestedTok.trim() : '';
                  }
                  function extractFromInitialState(domTokens) {
                    var out = [];
                    try {
                      var st = window.__INITIAL_STATE__;
                      if (st && typeof st === 'object') {
                        var candidates = [];
                        var sr = unwrap(st.search);
                        if (sr) {
                          var sf = unwrap(sr.feeds) || unwrap(sr.notes);
                          if (Array.isArray(sf)) candidates = candidates.concat(sf);
                        }
                        var fd = unwrap(st.feed);
                        if (fd) {
                          var ff = unwrap(fd.feeds);
                          if (Array.isArray(ff)) candidates = candidates.concat(ff);
                        }
                        for (var i = 0; i < candidates.length && out.length < 12; i++) {
                          var item = candidates[i];
                          if (!item || typeof item !== 'object') continue;
                          var card = item.noteCard || item.note_card || item;
                          var nid = String(item.id || item.noteId || card.noteId || card.id || '').trim();
                          var title = String(card.displayTitle || card.title || '').trim();
                          var desc = String(card.desc || card.content || '').trim();
                          if (!title && !desc) continue;
                          var usr = card.user || item.user || {};
                          var inter = card.interactInfo || item.interactInfo || {};
                          var domMeta = (nid && domTokens[nid]) ? domTokens[nid] : null;
                          var xsec = pickNoteXsec(item, card) || (domMeta ? domMeta.xsec : '');
                          var xsrc = (domMeta && domMeta.source) ? domMeta.source : 'pc_search';
                          var row = {
                            note_id: nid || ('xhs_st_' + i),
                            title: (title || desc).slice(0, 180),
                            sanitized_text: (desc || title).slice(0, 600),
                            author: String(usr.nickname || usr.nickName || '').trim().slice(0, 60),
                            likes: inter.likedCount || inter.liked_count || 0
                          };
                          if (xsec) {
                            row.nav_xsec = xsec;
                            row.nav_source = xsrc;
                          }
                          out.push(row);
                        }
                      }
                      if (out.length === 0) {
                        var ldNodes = document.querySelectorAll('script[type="application/ld+json"]');
                        for (var j = 0; j < ldNodes.length && out.length < 12; j++) {
                          try {
                            var obj = JSON.parse(ldNodes[j].textContent || '{}');
                            var arr = Array.isArray(obj) ? obj : (Array.isArray(obj.itemListElement) ? obj.itemListElement : [obj]);
                            for (var k = 0; k < arr.length && out.length < 12; k++) {
                              var e = arr[k] && arr[k].item ? arr[k].item : arr[k];
                              if (e && (e.headline || e.name)) {
                                var ldId = String(e.identifier || ('xhs_ld_' + k));
                                var ldDom = domTokens[ldId] || null;
                                var ldRow = {
                                  note_id: ldId,
                                  title: String(e.headline || e.name || '').trim().slice(0, 180),
                                  sanitized_text: String(e.description || e.articleBody || e.headline || '').trim().slice(0, 600),
                                  author: e.author && e.author.name ? String(e.author.name).slice(0, 60) : ''
                                };
                                if (ldDom && ldDom.xsec) {
                                  ldRow.nav_xsec = ldDom.xsec;
                                  ldRow.nav_source = ldDom.source;
                                }
                                out.push(ldRow);
                              }
                            }
                          } catch (_) {}
                        }
                      }
                    } catch (_) {}
                    return out;
                  }
                  function extractFromDom(domTokens) {
                    var selectors = ['section.note-item', '[data-testid="note-item"]', '.feeds-container section', 'a[href*="/search_result/"]', 'a[href*="/explore/"]'];
                    var cards = [];
                    for (var s = 0; s < selectors.length; s++) {
                      var found = Array.from(document.querySelectorAll(selectors[s]));
                      if (found.length > 0) { cards = found.slice(0, 12); break; }
                    }
                    return cards.map(function(el, idx) {
                      var link = el.tagName === 'A'
                        ? el
                        : (el.querySelector('a[href*="xsec_token="]') || el.querySelector('a[href*="/explore/"], a[href*="/search_result/"]'));
                      var parsed = parseNoteLink(link ? (link.getAttribute('href') || '') : '');
                      var nid = parsed ? parsed.id : ('xhs_dom_' + idx);
                      var domMeta = domTokens[nid] || null;
                      var xsec = (parsed && parsed.xsec) ? parsed.xsec : (domMeta ? domMeta.xsec : '');
                      var xsrc = (parsed && parsed.source) ? parsed.source : (domMeta ? domMeta.source : 'pc_search');
                      var titleEl = el.querySelector('.title, .footer .title, h3, span');
                      var authorEl = el.querySelector('.author .name, .author-wrapper .name, .name');
                      var likeEl = el.querySelector('.like-wrapper .count, .count');
                      var row = {
                        note_id: nid,
                        title: (titleEl ? titleEl.innerText : el.innerText || '').trim().slice(0, 180),
                        sanitized_text: (el.innerText || '').trim().slice(0, 500),
                        author: authorEl ? (authorEl.innerText || '').trim().slice(0, 60) : '',
                        likes: likeEl ? (likeEl.innerText || '').trim() : 0
                      };
                      if (xsec) {
                        row.nav_xsec = xsec;
                        row.nav_source = xsrc;
                      }
                      return row;
                    }).filter(function(n) { return n.title.length > 0; });
                  }
                  try {
                    var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
                    var authEl = document.querySelector('.login-container, .login-modal, [class*="login-modal"], .captcha-container, [class*="captcha-modal"], #yodaBox');
                    var needAuth = isVisible(authEl) ||
                      bodyText.indexOf('登录后查看') !== -1 || bodyText.indexOf('登录后搜索') !== -1 ||
                      bodyText.indexOf('扫码登录') !== -1 || bodyText.indexOf('手机号登录') !== -1 ||
                      bodyText.indexOf('安全验证') !== -1 || bodyText.indexOf('请完成验证') !== -1 ||
                      bodyText.indexOf('拖动滑块') !== -1;
                    if (needAuth) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'challenge_required', reason: '小红书需要登录或完成滑块验证' }));
                      return;
                    }
                    var domTokens = collectDomNoteTokens();
                    var notes = extractFromInitialState(domTokens);
                    if (notes.length === 0) notes = extractFromDom(domTokens);
                    if (notes.length > 0) {
                      var hasAnyXsec = notes.some(function(n) { return !!(n && n.nav_xsec); });
                      var waitKey = '__FA_XHS_WAIT_' + CALL_ID;
                      var waitCount = (window[waitKey] || 0) + 1;
                      window[waitKey] = waitCount;
                      if (!hasAnyXsec && !isFinal && waitCount < 4) {
                        return;
                      }
                      bridge.postMessage(JSON.stringify({
                        callId: CALL_ID,
                        type: 'extraction_result',
                        notes: notes,
                        explicit_empty: false,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      }));
                      return;
                    }
                    var hasEmptyMarker = !!document.querySelector('.empty-container, .no-result, [class*="empty-state"]') ||
                      bodyText.indexOf('没有找到相关笔记') !== -1 || bodyText.indexOf('暂无相关内容') !== -1 || bodyText.indexOf('换个关键词试试') !== -1;
                    if (hasEmptyMarker) {
                      bridge.postMessage(JSON.stringify({
                        callId: CALL_ID,
                        type: 'extraction_result',
                        notes: [],
                        explicit_empty: true,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      }));
                      return;
                    }
                    if (isFinal) {
                      bridge.postMessage(JSON.stringify({
                        callId: CALL_ID,
                        type: 'extraction_result',
                        notes: [],
                        explicit_empty: false,
                        parser_empty: true,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      }));
                    }
                  } catch (e) {}
                })();
                """.trimIndent()
            } else {
                """
                (function() {
                  var CALL_ID = $quotedCallId;
                  var bridge = window.${IsolatedWebViewEngine.BRIDGE_NAME};
                  if (!bridge || typeof bridge.postMessage !== 'function') return;
                  var isFinal = !!window.${IsolatedWebViewEngine.FINAL_PROBE_FLAG};
                  function isVisible(el) {
                    if (!el) return false;
                    try {
                      var st = window.getComputedStyle(el);
                      if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.05) return false;
                      var r = el.getBoundingClientRect();
                      return r.width > 8 && r.height > 8;
                    } catch (_) { return false; }
                  }
                  function unwrap(v) {
                    if (!v || typeof v !== 'object') return v;
                    return v._rawValue !== undefined ? v._rawValue : (v.value !== undefined && Object.keys(v).length <= 3 ? v.value : v);
                  }
                  function extractNoteDetailMeta() {
                    var title = '';
                    var desc = '';
                    try {
                      var st = window.__INITIAL_STATE__;
                      var noteObj = st ? unwrap(st.note) : null;
                      var detailMap = noteObj ? unwrap(noteObj.noteDetailMap) : null;
                      if (detailMap && typeof detailMap === 'object') {
                        var keys = Object.keys(detailMap);
                        for (var i = 0; i < keys.length; i++) {
                          var entry = detailMap[keys[i]];
                          var noteData = entry && entry.note ? unwrap(entry.note) : null;
                          if (noteData && typeof noteData === 'object') {
                            if (!title && noteData.title) title = String(noteData.title).trim();
                            if (!desc && noteData.desc) desc = String(noteData.desc).trim();
                          }
                        }
                      }
                    } catch (_) {}
                    try {
                      if (!title) {
                        var tEl = document.querySelector('#detail-title, .note-content .title');
                        if (tEl) title = (tEl.innerText || '').trim();
                      }
                      if (!desc) {
                        var dEl = document.querySelector('#detail-desc, .note-content .desc');
                        if (dEl) desc = (dEl.innerText || '').trim();
                      }
                    } catch (_) {}
                    return { title: title.slice(0, 180), desc: desc.slice(0, 1200) };
                  }
                  function extractCommentsFromState() {
                    var out = [];
                    var seen = {};
                    try {
                      var st = window.__INITIAL_STATE__;
                      var noteObj = st ? unwrap(st.note) : null;
                      var detailMap = noteObj ? unwrap(noteObj.noteDetailMap) : null;
                      if (detailMap && typeof detailMap === 'object') {
                        var keys = Object.keys(detailMap);
                        for (var i = 0; i < keys.length && out.length < 25; i++) {
                          var entry = detailMap[keys[i]];
                          var cObj = entry && entry.comments ? unwrap(entry.comments) : null;
                          var list = cObj && Array.isArray(cObj.list) ? cObj.list : [];
                          for (var j = 0; j < list.length && out.length < 25; j++) {
                            var cm = list[j];
                            var txt = String((cm && cm.content) || '').trim();
                            if (txt && !seen[txt]) {
                              seen[txt] = true;
                              var u = cm.userInfo || cm.user || {};
                              out.push({
                                content: txt.slice(0, 380),
                                author: String(u.nickname || u.nickName || '').trim().slice(0, 60),
                                like_count: cm.likeCount || cm.like_count || 0
                              });
                            }
                            var subs = cm && Array.isArray(cm.subComments) ? cm.subComments : [];
                            for (var k = 0; k < subs.length && k < 2 && out.length < 25; k++) {
                              var sub = subs[k];
                              var sTxt = String((sub && sub.content) || '').trim();
                              if (sTxt && !seen[sTxt]) {
                                seen[sTxt] = true;
                                var su = sub.userInfo || sub.user || {};
                                out.push({
                                  content: ('回复: ' + sTxt).slice(0, 380),
                                  author: String(su.nickname || su.nickName || '').trim().slice(0, 60),
                                  like_count: sub.likeCount || sub.like_count || 0
                                });
                              }
                            }
                          }
                        }
                      }
                    } catch (_) {}
                    return out;
                  }
                  function extractCommentsFromDom() {
                    var selectors = [
                      '.comments-container .comment-item',
                      '.list-container .comment-item',
                      '.parent-comment .comment-inner-container',
                      '.comments-container .comment-inner-container',
                      '[class*="comment-item"]'
                    ];
                    var items = [];
                    for (var s = 0; s < selectors.length; s++) {
                      var found = Array.from(document.querySelectorAll(selectors[s]));
                      if (found.length > 0) { items = found.slice(0, 30); break; }
                    }
                    var out = [];
                    var seen = {};
                    for (var i = 0; i < items.length && out.length < 25; i++) {
                      var el = items[i];
                      var textEl = el.querySelector('.content .note-text, .content, .note-text, [class*="content"]');
                      var content = textEl ? (textEl.innerText || '').trim() : '';
                      if (!content || seen[content]) continue;
                      seen[content] = true;
                      var authorEl = el.querySelector('.author-wrapper .name, .author .name, .name');
                      var likeEl = el.querySelector('.like-wrapper .count, .like .count, [class*="like"] .count');
                      out.push({
                        content: content.slice(0, 380),
                        author: authorEl ? (authorEl.innerText || '').trim().slice(0, 60) : '',
                        like_count: likeEl ? (likeEl.innerText || '').trim() : 0
                      });
                    }
                    return out;
                  }
                  try {
                    var path = String(location.pathname || '');
                    var host = String(location.hostname || '').toLowerCase();
                    var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';

                    // 1. Check /404 & unavailable note BEFORE auth check so note-share QR pages
                    //    NEVER falsely trigger a login/security challenge popup!
                    var isUnavailable = path.indexOf('/404') !== -1 ||
                      bodyText.indexOf('当前笔记暂时无法浏览') !== -1 ||
                      bodyText.indexOf('请打开小红书App扫码查看') !== -1 ||
                      bodyText.indexOf('你访问的页面不见了') !== -1 ||
                      bodyText.indexOf('笔记不存在') !== -1 ||
                      bodyText.indexOf('该笔记已被删除') !== -1;
                    if (isUnavailable) {
                      bridge.postMessage(JSON.stringify({
                        callId: CALL_ID,
                        type: 'extraction_result',
                        comments: [],
                        explicit_empty: false,
                        note_unavailable: true,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      }));
                      return;
                    }

                    // 2. Check genuine login/captcha gate (never match bare note-share QR nodes!)
                    var authEl = document.querySelector('.login-container, .login-modal, [class*="login-modal"], .captcha-container, [class*="captcha-modal"], #yodaBox');
                    var needAuth = host.indexOf('sec.xiaohongshu') !== -1 ||
                      isVisible(authEl) ||
                      bodyText.indexOf('登录后查看') !== -1 || bodyText.indexOf('扫码登录') !== -1 ||
                      bodyText.indexOf('手机号登录') !== -1 || bodyText.indexOf('安全验证') !== -1 ||
                      bodyText.indexOf('拖动滑块') !== -1 || bodyText.indexOf('访问频次异常') !== -1;
                    if (needAuth) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'challenge_required', reason: '小红书评论区需要登录或安全验证' }));
                      return;
                    }

                    var meta = extractNoteDetailMeta();
                    var comments = extractCommentsFromState();
                    var domComments = extractCommentsFromDom();
                    if (domComments.length > 0) {
                      var seenMerge = {};
                      for (var a = 0; a < comments.length; a++) seenMerge[comments[a].content] = true;
                      for (var b = 0; b < domComments.length && comments.length < 25; b++) {
                        if (!seenMerge[domComments[b].content]) {
                          seenMerge[domComments[b].content] = true;
                          comments.push(domComments[b]);
                        }
                      }
                    }

                    if (comments.length > 0) {
                      bridge.postMessage(JSON.stringify({
                        callId: CALL_ID,
                        type: 'extraction_result',
                        note_title: meta.title,
                        note_desc: meta.desc,
                        comments: comments,
                        explicit_empty: false,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      }));
                      return;
                    }

                    var detailMounted = !!(meta.title || meta.desc || document.querySelector('#detail-desc, .note-content, .comments-container'));
                    var hasEmptyMarker = !!document.querySelector('.no-comments, .no-comments-text, [class*="no-comment"]') ||
                      bodyText.indexOf('还没有评论') !== -1 || bodyText.indexOf('这是一片荒草地') !== -1 ||
                      bodyText.indexOf('暂无评论') !== -1 || bodyText.indexOf('抢沙发') !== -1 ||
                      bodyText.indexOf('共 0 条评论') !== -1 || bodyText.indexOf('共0条评论') !== -1;
                    if (detailMounted && hasEmptyMarker) {
                      bridge.postMessage(JSON.stringify({
                        callId: CALL_ID,
                        type: 'extraction_result',
                        note_title: meta.title,
                        note_desc: meta.desc,
                        comments: [],
                        explicit_empty: true,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      }));
                      return;
                    }

                    // Gently nudge comment container scroll once to trigger lazy hydration
                    if (!isFinal) {
                      try {
                        var scroller = document.querySelector('.note-scroller, .interaction-container .comments-container, .comments-container');
                        if (scroller && scroller.scrollTop < 60) {
                          scroller.scrollTop = 260;
                        }
                      } catch (_) {}
                      return;
                    }

                    bridge.postMessage(JSON.stringify({
                      callId: CALL_ID,
                      type: 'extraction_result',
                      note_title: meta.title,
                      note_desc: meta.desc,
                      comments: [],
                      explicit_empty: false,
                      parser_empty: true,
                      viewport_w: window.innerWidth || 0,
                      viewport_h: window.innerHeight || 0
                    }));
                  } catch (e) {}
                })();
                """.trimIndent()
            }
        }
    }
}
