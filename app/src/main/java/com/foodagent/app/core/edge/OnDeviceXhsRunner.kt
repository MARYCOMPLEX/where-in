package com.foodagent.app.core.edge

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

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
    private val enableInternalCache: Boolean = false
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
                val explicitEmpty = extracted.payload.optBoolean("explicit_empty", false)
                val sanitized = sanitizePublicXhsPayload(canonicalCap, args, extracted.payload)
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
                "https://www.xiaohongshu.com/explore/${URLEncoder.encode(noteId, "UTF-8")}"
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
                cleanComments.put(
                    JSONObject().apply {
                        put("content", content)
                        put("like_count", likes)
                        put("likes", likes)
                        put("collected_at", collectedAt)
                    }
                )
                if (cleanComments.length() >= maxComments) break
            }
            val noteId = optClean(args, "note_id").ifBlank { optClean(args, "noteId") }
            out.put("note_id", noteId)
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
                  function unwrap(v) {
                    if (!v || typeof v !== 'object') return v;
                    return v._rawValue !== undefined ? v._rawValue : (v.value !== undefined && Object.keys(v).length <= 3 ? v.value : v);
                  }
                  function extractFromInitialState() {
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
                          out.push({
                            note_id: nid || ('xhs_st_' + i),
                            title: (title || desc).slice(0, 180),
                            sanitized_text: (desc || title).slice(0, 600),
                            author: String(usr.nickname || usr.nickName || '').trim().slice(0, 60),
                            likes: inter.likedCount || inter.liked_count || 0
                          });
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
                                out.push({
                                  note_id: String(e.identifier || ('xhs_ld_' + k)),
                                  title: String(e.headline || e.name || '').trim().slice(0, 180),
                                  sanitized_text: String(e.description || e.articleBody || e.headline || '').trim().slice(0, 600),
                                  author: e.author && e.author.name ? String(e.author.name).slice(0, 60) : ''
                                });
                              }
                            }
                          } catch (_) {}
                        }
                      }
                    } catch (_) {}
                    return out;
                  }
                  function extractFromDom() {
                    var selectors = ['section.note-item', '[data-testid="note-item"]', '.feeds-container section', 'a[href*="/explore/"]'];
                    var cards = [];
                    for (var s = 0; s < selectors.length; s++) {
                      var found = Array.from(document.querySelectorAll(selectors[s]));
                      if (found.length > 0) { cards = found.slice(0, 12); break; }
                    }
                    return cards.map(function(el, idx) {
                      var link = el.tagName === 'A' ? el : el.querySelector('a[href*="/explore/"]');
                      var href = link ? (link.getAttribute('href') || '') : '';
                      var m = href.match(/explore\/([a-zA-Z0-9]+)/);
                      var titleEl = el.querySelector('.title, .footer .title, h3, span');
                      var authorEl = el.querySelector('.author .name, .author-wrapper .name, .name');
                      var likeEl = el.querySelector('.like-wrapper .count, .count');
                      return {
                        note_id: m ? m[1] : ('xhs_dom_' + idx),
                        title: (titleEl ? titleEl.innerText : el.innerText || '').trim().slice(0, 180),
                        sanitized_text: (el.innerText || '').trim().slice(0, 500),
                        author: authorEl ? (authorEl.innerText || '').trim().slice(0, 60) : '',
                        likes: likeEl ? (likeEl.innerText || '').trim() : 0
                      };
                    }).filter(function(n) { return n.title.length > 0; });
                  }
                  try {
                    var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
                    var needAuth = !!document.querySelector('.login-container, .login-modal, [class*="login-modal"], .qrcode-img, .captcha-container, [class*="captcha"]') ||
                      bodyText.indexOf('登录后查看') !== -1 || bodyText.indexOf('登录后搜索') !== -1 ||
                      bodyText.indexOf('扫码登录') !== -1 || bodyText.indexOf('手机号登录') !== -1 ||
                      bodyText.indexOf('安全验证') !== -1 || bodyText.indexOf('请完成验证') !== -1;
                    if (needAuth) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'challenge_required', reason: '小红书需要登录或完成滑块验证' }));
                      return;
                    }
                    var notes = extractFromInitialState();
                    if (notes.length === 0) notes = extractFromDom();
                    if (notes.length > 0) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'extraction_result', notes: notes, explicit_empty: false }));
                      return;
                    }
                    var hasEmptyMarker = !!document.querySelector('.empty-container, .no-result, [class*="empty-state"]') ||
                      bodyText.indexOf('没有找到相关笔记') !== -1 || bodyText.indexOf('暂无相关内容') !== -1 || bodyText.indexOf('换个关键词试试') !== -1;
                    if (hasEmptyMarker) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'extraction_result', notes: [], explicit_empty: true }));
                      return;
                    }
                    if (isFinal) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'extraction_result', notes: [], explicit_empty: false, parser_empty: true }));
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
                  function unwrap(v) {
                    if (!v || typeof v !== 'object') return v;
                    return v._rawValue !== undefined ? v._rawValue : (v.value !== undefined && Object.keys(v).length <= 3 ? v.value : v);
                  }
                  function extractCommentsFromState() {
                    var out = [];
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
                            if (txt) {
                              out.push({ content: txt.slice(0, 380), like_count: cm.likeCount || cm.like_count || 0 });
                            }
                          }
                        }
                      }
                    } catch (_) {}
                    return out;
                  }
                  function extractCommentsFromDom() {
                    var selectors = ['.comment-item', '.list-container .comment-inner-container', '[class*="comment-item"]', '[class*="comment"] .content'];
                    var items = [];
                    for (var s = 0; s < selectors.length; s++) {
                      var found = Array.from(document.querySelectorAll(selectors[s]));
                      if (found.length > 0) { items = found.slice(0, 25); break; }
                    }
                    return items.map(function(el) {
                      var textEl = el.querySelector('.content, .note-text, [class*="content"]') || el;
                      var likeEl = el.querySelector('.like .count, [class*="like"] .count');
                      return {
                        content: (textEl.innerText || '').trim().slice(0, 380),
                        like_count: likeEl ? (likeEl.innerText || '').trim() : 0
                      };
                    }).filter(function(c) { return c.content.length > 0; });
                  }
                  try {
                    var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
                    var needAuth = !!document.querySelector('.login-container, .login-modal, [class*="login-modal"], .qrcode-img, .captcha-container, [class*="captcha"]') ||
                      bodyText.indexOf('登录后查看') !== -1 || bodyText.indexOf('扫码登录') !== -1 ||
                      bodyText.indexOf('手机号登录') !== -1 || bodyText.indexOf('安全验证') !== -1;
                    if (needAuth) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'challenge_required', reason: '小红书评论区需要登录或安全验证' }));
                      return;
                    }
                    var comments = extractCommentsFromState();
                    if (comments.length === 0) comments = extractCommentsFromDom();
                    if (comments.length > 0) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'extraction_result', comments: comments, explicit_empty: false }));
                      return;
                    }
                    var hasEmptyMarker = !!document.querySelector('.no-comments, .empty-container, [class*="no-comment"]') ||
                      bodyText.indexOf('还没有评论') !== -1 || bodyText.indexOf('暂无评论') !== -1 || bodyText.indexOf('抢沙发') !== -1;
                    if (hasEmptyMarker) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'extraction_result', comments: [], explicit_empty: true }));
                      return;
                    }
                    if (isFinal) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'extraction_result', comments: [], explicit_empty: false, parser_empty: true }));
                    }
                  } catch (e) {}
                })();
                """.trimIndent()
            }
        }
    }
}
