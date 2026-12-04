package com.foodagent.app.core.edge

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.foodagent.app.core.agent.AppDebugLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

data class ActiveWebViewChallenge(
    val callId: String,
    val platform: String,
    val platformLabel: String,
    val reason: String,
    val currentUrl: String,
    val bridgeIsolated: Boolean,
    val webView: WebView,
    val isPreviewDemo: Boolean = false
)

sealed interface WebViewExtractionResult {
    val pausedWaitMs: Long

    data class Success(
        val payload: JSONObject,
        override val pausedWaitMs: Long = 0L
    ) : WebViewExtractionResult

    data class CancelledByUser(
        val reason: String = "USER_CANCELLED",
        override val pausedWaitMs: Long = 0L
    ) : WebViewExtractionResult

    data class ChallengeTimeout(
        val reason: String = "USER_CHALLENGE_TIMEOUT",
        override val pausedWaitMs: Long = 0L
    ) : WebViewExtractionResult

    data class BackgroundTimeout(
        val reason: String = "BACKGROUND_WAIT_TIMEOUT",
        override val pausedWaitMs: Long = 0L
    ) : WebViewExtractionResult

    data class Failed(
        val errorCode: String,
        override val pausedWaitMs: Long = 0L
    ) : WebViewExtractionResult
}

/**
 * Dual-state isolated WebView engine for continuous on-device Xiaohongshu & Dianping extraction.
 *
 * Background continuity, security, concurrency & lifecycle invariants:
 * - ZERO `@JavascriptInterface` registrations anywhere.
 * - Uses ONLY `WebViewCompat.addWebMessageListener` mounted ONCE at WebView creation with exact
 *   `allowedOriginRules`, plus double verification of `sourceOrigin` + `isMainFrame == true` in
 *   `WebMessageOriginGuard`.
 * - True continuous background execution (NO artificial foreground suspension):
 *   1. Uses `BackgroundCapableWebView` backed by `applicationContext` that overrides window/view
 *      visibility callbacks to `View.VISIBLE` so Chromium Blink keeps `document.visibilityState == 'visible'`
 *      and SPA hydration alive even while the app is backgrounded or screen-locked.
 *   2. Pins renderer process via `setRendererPriorityPolicy(RENDERER_PRIORITY_IMPORTANT, false)`
 *      (`waivedWhenNotVisible = false`, API 26+) so Android binds the Chromium renderer at the
 *      same importance level as `AgentForegroundService`.
 *   3. Drives single-shot idempotent extraction probes from a native Kotlin coroutine ticker on
 *      `Dispatchers.Main` (`delay(500)` + `evaluateJavascript`) instead of in-page `setTimeout`,
 *      making polling 100% immune to Chromium background JS timer clamping.
 * - Only promotes `PlatformChallengeSheet` (and alerts the user if backgrounded) when a platform
 *   genuinely triggers a human slider/login CAPTCHA. Promotes the EXACT SAME live `WebView`
 *   instance so cookies, TLS/browser fingerprint, and DOM session remain intact across takeover.
 */
class IsolatedWebViewEngine(
    private val appContext: Context
) {
    /**
     * Application-scoped WebView subclass that keeps Blink's visibility state active when detached
     * or when the hosting app moves to background, while allowing clean teardown during `destroy()`.
     */
    private class BackgroundCapableWebView(context: Context) : WebView(context) {
        @Volatile
        var allowHideForDestroy: Boolean = false

        override fun onWindowVisibilityChanged(visibility: Int) {
            val effective = if (allowHideForDestroy) visibility else View.VISIBLE
            super.onWindowVisibilityChanged(effective)
        }

        override fun onVisibilityChanged(changedView: View, visibility: Int) {
            val effective = if (allowHideForDestroy) visibility else View.VISIBLE
            super.onVisibilityChanged(changedView, effective)
        }

        fun keepActiveInBackground() {
            if (!allowHideForDestroy) {
                runCatching { super.onWindowVisibilityChanged(View.VISIBLE) }
            }
            runCatching { onResume() }
            runCatching { resumeTimers() }
        }
    }

    private val webViewsByPlatform = ConcurrentHashMap<String, BackgroundCapableWebView>()
    private val guardsByPlatform = ConcurrentHashMap<String, WebMessageOriginGuard>()
    private val bridgeAttachedByPlatform = ConcurrentHashMap<String, Boolean>()
    private val platformMutexes = ConcurrentHashMap<String, Mutex>()

    // Per-call message routing so concurrent XHS & Dianping calls never clobber each other
    private val receiversByCallId = ConcurrentHashMap<String, (JSONObject) -> Unit>()
    private val activeCallIdByPlatform = ConcurrentHashMap<String, String>()
    private val pageEventHandlersByPlatform = ConcurrentHashMap<String, (url: String, isChallengeRedirect: Boolean, isPageFinished: Boolean) -> Unit>()
    private val pageProgressHandlersByPlatform = ConcurrentHashMap<String, (progress: Int) -> Unit>()

    private val challengeLock = Any()
    private val challengeQueue = ArrayDeque<QueuedChallenge>()
    private var currentQueuedChallenge: QueuedChallenge? = null

    private val _activeChallenge = MutableStateFlow<ActiveWebViewChallenge?>(null)
    val activeChallenge: StateFlow<ActiveWebViewChallenge?> = _activeChallenge.asStateFlow()

    private val _isAppInForeground = MutableStateFlow(true)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    @Volatile
    private var onBackgroundSuspendedListener: ((platform: String, platformLabel: String) -> Unit)? = null

    private data class QueuedChallenge(
        val uiModel: ActiveWebViewChallenge,
        val resumeSignal: CompletableDeferred<ChallengeUserAction>?
    )

    private enum class ExtractionPhase {
        LOADING_INITIAL,
        AWAITING_CHALLENGE,
        RESUMING_EXTRACTION,
        FINISHED
    }

    private enum class ChallengeUserAction {
        RESOLVED_RETURNED_TO_ORIGIN,
        USER_CLICKED_CONTINUE,
        USER_CLICKED_RETRY,
        USER_CANCELLED
    }

    private sealed interface PhaseWaitOutcome {
        data class GotResult(val payload: JSONObject) : PhaseWaitOutcome
        data class GotChallenge(val reason: String) : PhaseWaitOutcome
        data object ExecTimeout : PhaseWaitOutcome
    }

    fun setAppForeground(isForeground: Boolean) {
        _isAppInForeground.value = isForeground
    }

    /**
     * Kept for source compatibility; continuous background mode no longer suspends normal loads.
     */
    fun setOnBackgroundSuspendedListener(listener: ((platform: String, platformLabel: String) -> Unit)?) {
        onBackgroundSuspendedListener = listener
    }

    /**
     * Checks whether the platform has an authentic logged-in session cookie in the local WebView
     * sandbox (e.g. XHS `web_session`, Dianping `dper`), ignoring anonymous visitor tracking cookies
     * (`a1`, `_lxsdk`) as well as XHS anonymous guest `web_session` cookies recorded on `/login`.
     * Never returns or logs raw cookie values.
     */
    fun hasLoginCookies(platform: String): Boolean {
        val norm = platform.lowercase()
        val hasRaw = hasRawAuthCookies(norm)
        if (!hasRaw) return false
        if (norm.startsWith("xhs")) {
            val fp = authCookieFingerprint(norm)
            if (fp.isNotEmpty()) {
                val prefs = authMetaPrefs()
                val guestFp = prefs.getString(KEY_XHS_GUEST_FP, null)
                val verifiedFp = prefs.getString(KEY_XHS_VERIFIED_FP, null)
                if (fp == guestFp && fp != verifiedFp) {
                    return false
                }
            }
        }
        return true
    }

    /**
     * Checks raw auth cookie presence without guest-fingerprint filtering (used internally by
     * `PlatformQrLoginController` together with verified logged-in DOM checks).
     */
    fun hasRawAuthCookies(platform: String): Boolean {
        val norm = platform.lowercase()
        val origins = when (norm) {
            "xhs", "xhs_pc", "xhs_qr" -> listOf("https://www.xiaohongshu.com")
            "dianping", "dianping_qr" -> listOf("https://www.dianping.com", "https://m.dianping.com", "https://account.dianping.com")
            else -> return false
        }
        return runCatching {
            val cm = CookieManager.getInstance()
            origins.any { origin ->
                val rawHeader = cm.getCookie(origin)
                hasAuthCookieInHeader(norm, rawHeader)
            }
        }.getOrDefault(false)
    }

    fun markXhsCurrentCookieAsGuest() {
        val fp = authCookieFingerprint("xhs")
        if (fp.isEmpty()) return
        val prefs = authMetaPrefs()
        if (prefs.getString(KEY_XHS_VERIFIED_FP, null) != fp) {
            prefs.edit().putString(KEY_XHS_GUEST_FP, fp).apply()
        }
    }

    fun markXhsCurrentCookieAsVerified() {
        val fp = authCookieFingerprint("xhs")
        if (fp.isEmpty()) return
        authMetaPrefs().edit()
            .putString(KEY_XHS_VERIFIED_FP, fp)
            .remove(KEY_XHS_GUEST_FP)
            .apply()
    }

    private fun authMetaPrefs() =
        appContext.getSharedPreferences(AUTH_META_PREFS, Context.MODE_PRIVATE)

    /**
     * Creates an on-device private persistent store for internal XHS per-note `xsec_token`
     * navigation parameters so cached `xhs_notes_search` note IDs remain accessible across app
     * restarts. Never serialized to LLM payloads or logs.
     */
    fun createXhsNoteTokenStore(): XhsNoteTokenStore {
        return SharedPrefsXhsNoteTokenStore(
            appContext.getSharedPreferences(XHS_NOTE_TOKEN_PREFS, Context.MODE_PRIVATE)
        )
    }

    /**
     * Returns an opaque SHA-256 fingerprint of the current auth cookie values for `platform`
     * (NEVER returns raw cookie strings) so QR login polling can detect a fresh post-scan session
     * even when a platform pre-populates an anonymous guest session cookie.
     */
    fun authCookieFingerprint(platform: String): String {
        val norm = platform.lowercase()
        val origins = when (norm) {
            "xhs", "xhs_pc", "xhs_qr" -> listOf("https://www.xiaohongshu.com")
            "dianping", "dianping_qr" -> listOf("https://www.dianping.com", "https://m.dianping.com", "https://account.dianping.com")
            else -> return ""
        }
        return runCatching {
            val cm = CookieManager.getInstance()
            val combined = origins.joinToString("|") { origin ->
                extractAuthCookieTokensForHash(norm, cm.getCookie(origin))
            }
            if (combined.replace("|", "").isEmpty()) {
                ""
            } else {
                val md = java.security.MessageDigest.getInstance("SHA-256")
                md.digest(combined.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
            }
        }.getOrDefault("")
    }

    /**
     * Persists all in-memory WebView cookies to disk immediately so authenticated or verified
     * sessions survive app restarts and are shared across all same-process WebViews.
     */
    fun flushCookies() {
        runCatching { CookieManager.getInstance().flush() }
    }

    /**
     * Returns whether an active crawl extraction is currently occupying `platform`'s WebView.
     */
    fun isExtractionBusy(platform: String): Boolean {
        val norm = if (platform.lowercase().startsWith("xhs")) "xhs" else "dianping"
        return activeCallIdByPlatform.containsKey(norm)
    }

    /**
     * Returns a persistent desktop-class (`1280x900`, Desktop Chrome UA) background-maintained
     * WebView for QR login & on-demand verification:
     * - For Xiaohongshu (`xhs`), reuses the exact same `xhs` WebView so cookies, localStorage,
     *   and browser fingerprint stay unified across login and extraction.
     * - For Dianping (`dianping`), maintains a dedicated desktop `dianping_qr` WebView so
     *   `account.dianping.com/pclogin` is NEVER detected as a mobile page while `.dianping.com`
     *   cookies flush directly into shared `CookieManager` for all crawlers.
     */
    suspend fun acquireDesktopQrWebView(platform: String): WebView {
        val key = desktopQrPoolKey(platform)
        val guard = guardFor(if (platform.lowercase().startsWith("xhs")) "xhs" else "dianping")
        return withContext(Dispatchers.Main) {
            getOrCreateWebViewOnMain(key, guard).also { wv ->
                wv.keepActiveInBackground()
                if (wv.parent == null) {
                    ensureOffscreenViewport(wv, key)
                }
            }
        }
    }

    /**
     * Returns a QR/verification WebView cleanly back to offscreen `1280x900` desktop background
     * maintenance while flushing its updated cookies to disk (never destroys the WebView).
     */
    fun parkWebViewInBackground(webView: WebView, platform: String) {
        val key = desktopQrPoolKey(platform)
        flushCookies()
        runOnMainThread {
            runCatching {
                detachFromParent(webView)
                ensureOffscreenViewport(webView, key)
                (webView as? BackgroundCapableWebView)?.keepActiveInBackground()
            }
        }
    }

    fun guardFor(platform: String): WebMessageOriginGuard {
        return guardsByPlatform.computeIfAbsent(platform.lowercase()) {
            WebMessageOriginGuard.forPlatform(it)
        }
    }

    private fun mutexFor(platform: String): Mutex {
        return platformMutexes.computeIfAbsent(platform.lowercase()) { Mutex() }
    }

    /**
     * Loads `targetUrl` in the persistent isolated `BackgroundCapableWebView` for `platform`,
     * continuously runs idempotent single-shot `extractScriptJs` probes via Kotlin coroutine ticks
     * on an allowlisted main frame (whether foreground OR background), and seamlessly promotes
     * the same WebView to `PlatformChallengeSheet` ONLY if a real slider/login challenge triggers.
     */
    suspend fun runIsolatedExtraction(
        callId: String,
        platform: String,
        targetUrl: String,
        extractScriptJs: String,
        execTimeoutMs: Long = DEFAULT_EXEC_TIMEOUT_MS,
        challengeTimeoutMs: Long = DEFAULT_HUMAN_WAIT_TIMEOUT_MS,
        onAwaitingUser: suspend (reason: String) -> Unit,
        onResumedRunning: suspend () -> Unit,
        @Suppress("UNUSED_PARAMETER")
        onBackgroundSuspended: suspend (platformLabel: String) -> Unit = {},
        @Suppress("UNUSED_PARAMETER")
        onBackgroundResumed: suspend () -> Unit = {}
    ): WebViewExtractionResult {
        val normPlatform = platform.lowercase()
        val platformLabel = platformDisplayLabel(normPlatform)
        val guard = guardFor(normPlatform)

        return mutexFor(normPlatform).withLock {
            activeCallIdByPlatform[normPlatform] = callId
            var phase = ExtractionPhase.LOADING_INITIAL
            val resultDeferred = CompletableDeferred<JSONObject>()
            val challengeDetected = CompletableDeferred<String>()
            val resumedDeferred = CompletableDeferred<JSONObject>()
            val resumeSignal = CompletableDeferred<ChallengeUserAction>()

            val pageFinishedSeen = AtomicBoolean(false)
            val navigationStarted = AtomicBoolean(false)
            val previousUrlRef = AtomicReference("")
            val latestProgress = AtomicInteger(0)
            val challengeEnteredOnRedirectUrl = AtomicBoolean(false)

            val remainingHumanWaitBudgetMs = challengeTimeoutMs.coerceAtLeast(1_000L)
            var totalPausedWaitMs = 0L

            receiversByCallId[callId] = { json ->
                val msgType = json.optString("type")
                val msgSummary = "[$normPlatform] msg type=$msgType notes=${json.optJSONArray("notes")?.length() ?: -1} " +
                    "comments=${json.optJSONArray("comments")?.length() ?: -1} " +
                    "shops=${json.optJSONArray("shops")?.length() ?: -1} " +
                    "hasName=${json.optString("name").isNotBlank()} " +
                    "unavail=${json.optBoolean("note_unavailable", false)} " +
                    "empty=${json.optBoolean("explicit_empty", false)} " +
                    "parserEmpty=${json.optBoolean("parser_empty", false)} " +
                    "vw=${json.optInt("viewport_w", -1)} vh=${json.optInt("viewport_h", -1)}"
                Log.d(TAG, msgSummary)
                AppDebugLogger.d("WEBVIEW", msgSummary)
                if (AppDebugLogger.isEnabled() && (
                        msgType == "challenge_required" ||
                            json.optBoolean("parser_empty", false) ||
                            json.optBoolean("note_unavailable", false)
                        )
                ) {
                    webViewsByPlatform[normPlatform]?.let { activeWv ->
                        captureDomDiagnosticSnapshotOnMain(normPlatform, activeWv, msgType)
                    }
                }
                when (msgType) {
                    "challenge_required" -> {
                        if (phase == ExtractionPhase.LOADING_INITIAL && !challengeDetected.isCompleted) {
                            val reason = json.optString("reason").ifBlank { "检测到平台登录或安全验证" }
                            AppDebugLogger.w("WEBVIEW", "[$normPlatform] challenge_required reason=$reason")
                            challengeDetected.complete(reason)
                        }
                    }
                    "extraction_result" -> {
                        if (phase == ExtractionPhase.LOADING_INITIAL && !resultDeferred.isCompleted) {
                            resultDeferred.complete(json)
                        } else if (phase == ExtractionPhase.RESUMING_EXTRACTION && !resumedDeferred.isCompleted) {
                            resumedDeferred.complete(json)
                        }
                    }
                }
            }

            try {
                val webView = withContext(Dispatchers.Main) {
                    pageProgressHandlersByPlatform[normPlatform] = { progress ->
                        latestProgress.set(progress.coerceIn(0, 100))
                    }
                    pageEventHandlersByPlatform[normPlatform] = { url, isRedirectChallenge, isPageFinished ->
                        val isolated = guard.shouldSuspendBridgeForUrl(url)
                        updateChallengeUrlIfMatching(callId, url, isolated)

                        if (!isPageFinished && url.startsWith("https://")) {
                            navigationStarted.set(true)
                            pageFinishedSeen.set(false)
                            val msg = "[$normPlatform] pageStarted ${redactUrlForLog(url)} challenge=$isRedirectChallenge"
                            Log.d(TAG, msg)
                            AppDebugLogger.d("WEBVIEW", msg)
                        }

                        val isFreshNavigationFinish = isPageFinished &&
                            url.startsWith("https://") &&
                            (navigationStarted.get() || url != previousUrlRef.get())

                        if (isFreshNavigationFinish) {
                            pageFinishedSeen.set(true)
                            latestProgress.set(100)
                            val msg = "[$normPlatform] pageFinished ${redactUrlForLog(url)} challenge=$isRedirectChallenge isolated=$isolated"
                            Log.d(TAG, msg)
                            AppDebugLogger.d("WEBVIEW", msg)
                        }

                        when (phase) {
                            ExtractionPhase.LOADING_INITIAL -> {
                                if (isRedirectChallenge && !challengeDetected.isCompleted) {
                                    challengeDetected.complete(
                                        "平台触发安全验证 (${WebMessageOriginGuard.extractOriginFromUrl(url)})"
                                    )
                                } else if (isFreshNavigationFinish && !isolated && !resultDeferred.isCompleted) {
                                    webViewsByPlatform[normPlatform]?.let { activeWv ->
                                        activeWv.keepActiveInBackground()
                                        activeWv.evaluateJavascript(
                                            wrapProbeInvocation(extractScriptJs, isFinalProbe = false),
                                            null
                                        )
                                    }
                                }
                            }
                            ExtractionPhase.AWAITING_CHALLENGE -> {
                                // Auto-resume ONLY when the challenge originally redirected to an isolated/challenge URL
                                // and the page has now navigated back to an allowlisted business origin (avoiding premature
                                // auto-resume from a delayed `onPageFinished` on a same-page login modal like XHS).
                                if (isPageFinished &&
                                    challengeEnteredOnRedirectUrl.get() &&
                                    !isolated &&
                                    !WebMessageOriginGuard.isChallengeUrl(normPlatform, url)
                                ) {
                                    resumeSignal.complete(ChallengeUserAction.RESOLVED_RETURNED_TO_ORIGIN)
                                }
                            }
                            ExtractionPhase.RESUMING_EXTRACTION -> {
                                if (isFreshNavigationFinish && !isolated && !resumedDeferred.isCompleted) {
                                    webViewsByPlatform[normPlatform]?.let { activeWv ->
                                        activeWv.keepActiveInBackground()
                                        activeWv.evaluateJavascript(
                                            wrapProbeInvocation(extractScriptJs, isFinalProbe = false),
                                            null
                                        )
                                    }
                                }
                            }
                            ExtractionPhase.FINISHED -> Unit
                        }
                    }

                    getOrCreateWebViewOnMain(normPlatform, guard).also { wv ->
                        wv.keepActiveInBackground()
                        if (wv.parent == null) {
                            ensureOffscreenViewport(wv, normPlatform)
                        }
                        previousUrlRef.set(wv.url.orEmpty())
                        navigationStarted.set(false)
                        pageFinishedSeen.set(false)
                        latestProgress.set(0)
                        val loadMsg = "[$normPlatform] loadUrl ${redactUrlForLog(targetUrl)} hasQuery=${targetUrl.contains('?')}"
                        Log.d(TAG, loadMsg)
                        AppDebugLogger.i("WEBVIEW", loadMsg)
                        loadUrlWithPlatformHeaders(wv, normPlatform, targetUrl)
                    }
                }

                // Phase 1: Continuous foreground/background load & Kotlin-driven external probing
                val phase1Outcome = runContinuousExtractionPhase(
                    normPlatform = normPlatform,
                    targetUrl = targetUrl,
                    guard = guard,
                    webView = webView,
                    extractScriptJs = extractScriptJs,
                    execTimeoutMs = execTimeoutMs,
                    pageFinishedSeen = pageFinishedSeen,
                    navigationStarted = navigationStarted,
                    previousUrlRef = previousUrlRef,
                    latestProgress = latestProgress,
                    targetResult = resultDeferred,
                    targetChallenge = challengeDetected
                )

                val challengeReason = when (phase1Outcome) {
                    is PhaseWaitOutcome.GotResult -> {
                        phase = ExtractionPhase.FINISHED
                        return@withLock WebViewExtractionResult.Success(
                            payload = phase1Outcome.payload,
                            pausedWaitMs = totalPausedWaitMs
                        )
                    }
                    is PhaseWaitOutcome.ExecTimeout -> {
                        phase = ExtractionPhase.FINISHED
                        AppDebugLogger.w("WEBVIEW", "[$normPlatform] WEBVIEW_EXEC_TIMEOUT after ${execTimeoutMs}ms url=${redactUrlForLog(webView.url.orEmpty())}")
                        if (AppDebugLogger.isEnabled()) {
                            withContext(Dispatchers.Main) {
                                captureDomDiagnosticSnapshotOnMain(normPlatform, webView, "exec_timeout")
                            }
                        }
                        return@withLock WebViewExtractionResult.Failed(
                            errorCode = "WEBVIEW_EXEC_TIMEOUT",
                            pausedWaitMs = totalPausedWaitMs
                        )
                    }
                    is PhaseWaitOutcome.GotChallenge -> phase1Outcome.reason
                }

                // Phase 2: Real slider/login CAPTCHA detected -> Promote EXACT SAME live WebView!
                // If app is currently backgrounded, `onAwaitingUser` notifies the user via high-priority alert
                // and `PlatformChallengeSheet` is already queued and visible the moment they tap back in.
                phase = ExtractionPhase.AWAITING_CHALLENGE
                onAwaitingUser(challengeReason)

                withContext(Dispatchers.Main) {
                    val curUrl = webView.url ?: targetUrl
                    val isolated = guard.shouldSuspendBridgeForUrl(curUrl)
                    challengeEnteredOnRedirectUrl.set(
                        isolated || WebMessageOriginGuard.isChallengeUrl(normPlatform, curUrl)
                    )
                    enqueueChallengeOnMain(
                        QueuedChallenge(
                            uiModel = ActiveWebViewChallenge(
                                callId = callId,
                                platform = normPlatform,
                                platformLabel = platformLabel,
                                reason = challengeReason,
                                currentUrl = curUrl,
                                bridgeIsolated = isolated,
                                webView = webView,
                                isPreviewDemo = false
                            ),
                            resumeSignal = resumeSignal
                        )
                    )
                }

                val challengeWaitStart = System.currentTimeMillis()
                val userAction = try {
                    withTimeout(remainingHumanWaitBudgetMs) { resumeSignal.await() }
                } catch (_: TimeoutCancellationException) {
                    null
                }
                val challengeElapsed = (System.currentTimeMillis() - challengeWaitStart).coerceAtLeast(0L)
                totalPausedWaitMs += challengeElapsed

                if (userAction == null) {
                    dismissChallengeForCallOnMain(callId)
                    phase = ExtractionPhase.FINISHED
                    return@withLock WebViewExtractionResult.ChallengeTimeout(
                        reason = "USER_CHALLENGE_TIMEOUT",
                        pausedWaitMs = totalPausedWaitMs
                    )
                }

                dismissChallengeForCallOnMain(callId)
                if (userAction == ChallengeUserAction.USER_CANCELLED) {
                    phase = ExtractionPhase.FINISHED
                    return@withLock WebViewExtractionResult.CancelledByUser(
                        reason = "USER_CANCELLED",
                        pausedWaitMs = totalPausedWaitMs
                    )
                }

                // Phase 3: Human verification passed -> resume continuous extraction in place
                // (continues cleanly even if the user immediately switches back to another app!)
                phase = ExtractionPhase.RESUMING_EXTRACTION
                onResumedRunning()
                runCatching { CookieManager.getInstance().flush() }

                withContext(Dispatchers.Main) {
                    webView.keepActiveInBackground()
                    if (webView.parent == null) {
                        ensureOffscreenViewport(webView, normPlatform)
                    }
                    val currentUrl = webView.url.orEmpty()
                    if (userAction == ChallengeUserAction.USER_CLICKED_RETRY || guard.shouldSuspendBridgeForUrl(currentUrl)) {
                        previousUrlRef.set(currentUrl)
                        navigationStarted.set(false)
                        pageFinishedSeen.set(false)
                        latestProgress.set(0)
                        loadUrlWithPlatformHeaders(webView, normPlatform, targetUrl)
                    } else {
                        navigationStarted.set(true)
                        pageFinishedSeen.set(true)
                        latestProgress.set(100)
                        webView.evaluateJavascript(
                            wrapProbeInvocation(extractScriptJs, isFinalProbe = false),
                            null
                        )
                    }
                }

                val phase3Outcome = runContinuousExtractionPhase(
                    normPlatform = normPlatform,
                    targetUrl = targetUrl,
                    guard = guard,
                    webView = webView,
                    extractScriptJs = extractScriptJs,
                    execTimeoutMs = execTimeoutMs,
                    pageFinishedSeen = pageFinishedSeen,
                    navigationStarted = navigationStarted,
                    previousUrlRef = previousUrlRef,
                    latestProgress = latestProgress,
                    targetResult = resumedDeferred,
                    targetChallenge = null
                )

                phase = ExtractionPhase.FINISHED
                return@withLock when (phase3Outcome) {
                    is PhaseWaitOutcome.GotResult -> WebViewExtractionResult.Success(
                        payload = phase3Outcome.payload,
                        pausedWaitMs = totalPausedWaitMs
                    )
                    is PhaseWaitOutcome.ExecTimeout, is PhaseWaitOutcome.GotChallenge -> WebViewExtractionResult.Failed(
                        errorCode = "WEBVIEW_POST_CHALLENGE_TIMEOUT",
                        pausedWaitMs = totalPausedWaitMs
                    )
                }
            } catch (ce: CancellationException) {
                phase = ExtractionPhase.FINISHED
                throw ce
            } finally {
                phase = ExtractionPhase.FINISHED
                receiversByCallId.remove(callId)
                activeCallIdByPlatform.remove(normPlatform, callId)
                pageEventHandlersByPlatform.remove(normPlatform)
                pageProgressHandlersByPlatform.remove(normPlatform)
                withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) {
                    dismissChallengeImmediate(callId)
                }
            }
        }
    }

    /**
     * Drives single-shot extraction probes from Kotlin coroutines instead of relying on Chromium's
     * in-page `setTimeout` timers, avoiding background JS timer clamping and slow third-party
     * tracker delays on `onPageFinished`.
     */
    private suspend fun runContinuousExtractionPhase(
        normPlatform: String,
        targetUrl: String,
        guard: WebMessageOriginGuard,
        webView: BackgroundCapableWebView,
        extractScriptJs: String,
        execTimeoutMs: Long,
        pageFinishedSeen: AtomicBoolean,
        navigationStarted: AtomicBoolean,
        previousUrlRef: AtomicReference<String>,
        latestProgress: AtomicInteger,
        targetResult: CompletableDeferred<JSONObject>,
        targetChallenge: CompletableDeferred<String>?
    ): PhaseWaitOutcome {
        return coroutineScope {
            val pollJob = launch {
                val phaseStartMs = System.currentTimeMillis()
                var totalProbeTicks = 0
                var postReadyTicks = 0
                var offOriginTicks = 0
                var retriedBlankLoad = false

                delay(INITIAL_POLL_DELAY_MS)
                while (isActive && !targetResult.isCompleted && (targetChallenge == null || !targetChallenge.isCompleted)) {
                    withContext(Dispatchers.Main) {
                        if (targetResult.isCompleted || (targetChallenge != null && targetChallenge.isCompleted)) {
                            return@withContext
                        }
                        webView.keepActiveInBackground()
                        if (webView.parent == null && (webView.width == 0 || webView.height == 0)) {
                            ensureOffscreenViewport(webView, normPlatform)
                        }

                        val curUrl = webView.url.orEmpty()
                        val elapsedMs = (System.currentTimeMillis() - phaseStartMs).coerceAtLeast(0L)

                        when {
                            curUrl.isBlank() || curUrl == "about:blank" -> {
                                if (!retriedBlankLoad && elapsedMs >= BLANK_URL_RETRY_MS) {
                                    retriedBlankLoad = true
                                    loadUrlWithPlatformHeaders(webView, normPlatform, targetUrl)
                                }
                            }
                            targetChallenge != null && WebMessageOriginGuard.isChallengeUrl(normPlatform, curUrl) -> {
                                Log.d(TAG, "[$normPlatform] challenge URL detected origin=${WebMessageOriginGuard.extractOriginFromUrl(curUrl)} bg=${!_isAppInForeground.value}")
                                if (!targetChallenge.isCompleted) {
                                    targetChallenge.complete(
                                        "平台触发安全验证 (${WebMessageOriginGuard.extractOriginFromUrl(curUrl)})"
                                    )
                                }
                            }
                            curUrl.startsWith("https://") && guard.shouldSuspendBridgeForUrl(curUrl) -> {
                                // Unexpected redirect to an off-origin login/SSO/verification domain:
                                // promote to interactive challenge instead of waiting 35s for exec timeout.
                                offOriginTicks += 1
                                if (targetChallenge != null && offOriginTicks >= OFF_ORIGIN_CHALLENGE_TICKS && !targetChallenge.isCompleted) {
                                    val offOrigin = WebMessageOriginGuard.extractOriginFromUrl(curUrl)
                                    Log.d(TAG, "[$normPlatform] off-origin redirect promoted to challenge origin=$offOrigin bg=${!_isAppInForeground.value}")
                                    targetChallenge.complete("平台跳转至验证/登录域 ($offOrigin)")
                                }
                            }
                            curUrl.startsWith("https://") && !guard.shouldSuspendBridgeForUrl(curUrl) -> {
                                offOriginTicks = 0
                                val navCommitted = navigationStarted.get() ||
                                    curUrl != previousUrlRef.get() ||
                                    elapsedMs >= EARLY_PROBE_FALLBACK_MS
                                val readyToProbe = navCommitted && (
                                    pageFinishedSeen.get() ||
                                        latestProgress.get() >= READY_PROGRESS_THRESHOLD ||
                                        elapsedMs >= EARLY_PROBE_FALLBACK_MS
                                    )
                                if (readyToProbe) {
                                    totalProbeTicks += 1
                                    if (pageFinishedSeen.get() || elapsedMs >= POST_READY_COUNT_START_MS) {
                                        postReadyTicks += 1
                                    }
                                    val isFinalProbe = postReadyTicks >= MAX_POST_LOAD_POLL_TICKS ||
                                        totalProbeTicks >= MAX_TOTAL_POLL_TICKS
                                    if (totalProbeTicks == 1 || isFinalProbe) {
                                        Log.d(
                                            TAG,
                                            "[$normPlatform] probe tick=$totalProbeTicks postReady=$postReadyTicks final=$isFinalProbe progress=${latestProgress.get()} finished=${pageFinishedSeen.get()} url=${redactUrlForLog(curUrl)} bg=${!_isAppInForeground.value}"
                                        )
                                    }
                                    webView.evaluateJavascript(
                                        wrapProbeInvocation(extractScriptJs, isFinalProbe = isFinalProbe),
                                        null
                                    )
                                }
                            }
                        }
                    }
                    delay(POLL_INTERVAL_MS)
                }
            }

            try {
                withTimeout(execTimeoutMs.coerceAtLeast(1_000L)) {
                    select<PhaseWaitOutcome> {
                        targetResult.onAwait { PhaseWaitOutcome.GotResult(it) }
                        if (targetChallenge != null) {
                            targetChallenge.onAwait { PhaseWaitOutcome.GotChallenge(it) }
                        }
                    }
                }
            } catch (_: TimeoutCancellationException) {
                PhaseWaitOutcome.ExecTimeout
            } finally {
                pollJob.cancel()
            }
        }
    }

    /**
     * Opens a real live WebView inside `PlatformChallengeSheet` for pre-login warm-up
     * so the user can pre-authenticate Xiaohongshu or Dianping inside the local sandbox.
     */
    suspend fun openInteractiveSessionSheet(platform: String, initialUrl: String): Boolean {
        val normPlatform = platform.lowercase()
        if (activeCallIdByPlatform.containsKey(normPlatform)) {
            return false
        }
        val guard = guardFor(normPlatform)
        val demoCallId = "preview_${normPlatform}_${System.currentTimeMillis()}"
        withContext(Dispatchers.Main) {
            if (activeCallIdByPlatform.containsKey(normPlatform)) return@withContext
            pageEventHandlersByPlatform[normPlatform] = { url, _, _ ->
                val isolated = guard.shouldSuspendBridgeForUrl(url)
                updateChallengeUrlIfMatching(demoCallId, url, isolated)
            }
            val wv = getOrCreateWebViewOnMain(normPlatform, guard)
            wv.keepActiveInBackground()
            val isolated = guard.shouldSuspendBridgeForUrl(initialUrl)
            wv.loadUrl(initialUrl)
            enqueueChallengeOnMain(
                QueuedChallenge(
                    uiModel = ActiveWebViewChallenge(
                        callId = demoCallId,
                        platform = normPlatform,
                        platformLabel = platformDisplayLabel(normPlatform),
                        reason = "可在此登录账号或完成滑块验证，凭证仅保存在本机 WebView 沙箱，绝不离开手机",
                        currentUrl = initialUrl,
                        bridgeIsolated = isolated,
                        webView = wv,
                        isPreviewDemo = true
                    ),
                    resumeSignal = null
                )
            )
        }
        return true
    }

    /**
     * Stops all active WebView page loads and dismisses any active/queued challenge sheets
     * without destroying pooled WebViews (preserving local login cookies for subsequent turns).
     */
    fun stopActiveLoading() {
        synchronized(challengeLock) {
            currentQueuedChallenge?.let { cur ->
                cur.resumeSignal?.complete(ChallengeUserAction.USER_CANCELLED)
            }
            currentQueuedChallenge = null
            while (challengeQueue.isNotEmpty()) {
                challengeQueue.removeFirst().resumeSignal?.complete(ChallengeUserAction.USER_CANCELLED)
            }
            _activeChallenge.value = null
        }

        val snapshot = webViewsByPlatform.entries.toList()
        val stopAction = {
            snapshot.forEach { (platformKey, wv) ->
                runCatching {
                    wv.stopLoading()
                    detachFromParent(wv)
                    ensureOffscreenViewport(wv, platformKey)
                }
            }
        }
        runOnMainThread(stopAction)
    }

    /** Alias aligned with `OnDeviceAgentEngine` stopper naming. */
    fun stopAllAndDismissChallenges() = stopActiveLoading()

    fun notifyUserContinue() {
        val active = synchronized(challengeLock) { currentQueuedChallenge } ?: return
        runCatching { CookieManager.getInstance().flush() }
        if (active.uiModel.isPreviewDemo) {
            dismissChallengeImmediate(active.uiModel.callId)
            return
        }
        active.resumeSignal?.complete(ChallengeUserAction.USER_CLICKED_CONTINUE)
    }

    fun notifyUserRetry() {
        val active = synchronized(challengeLock) { currentQueuedChallenge } ?: return
        if (active.uiModel.isPreviewDemo) {
            active.uiModel.webView.reload()
            return
        }
        active.resumeSignal?.complete(ChallengeUserAction.USER_CLICKED_RETRY)
    }

    fun notifyUserCancelled() {
        val active = synchronized(challengeLock) { currentQueuedChallenge } ?: return
        if (active.uiModel.isPreviewDemo) {
            dismissChallengeImmediate(active.uiModel.callId)
            return
        }
        active.resumeSignal?.complete(ChallengeUserAction.USER_CANCELLED)
    }

    /**
     * Releases all pooled WebViews and detaches `WebMessageListener` cleanly when ViewModel clears.
     */
    fun destroyAll() {
        synchronized(challengeLock) {
            currentQueuedChallenge?.resumeSignal?.complete(ChallengeUserAction.USER_CANCELLED)
            currentQueuedChallenge = null
            while (challengeQueue.isNotEmpty()) {
                challengeQueue.removeFirst().resumeSignal?.complete(ChallengeUserAction.USER_CANCELLED)
            }
            _activeChallenge.value = null
        }
        receiversByCallId.clear()
        activeCallIdByPlatform.clear()
        pageEventHandlersByPlatform.clear()
        pageProgressHandlersByPlatform.clear()
        onBackgroundSuspendedListener = null

        val snapshot = webViewsByPlatform.entries.toList()
        webViewsByPlatform.clear()
        bridgeAttachedByPlatform.clear()

        runOnMainThread {
            snapshot.forEach { (_, wv) ->
                runCatching {
                    wv.allowHideForDestroy = true
                    wv.stopLoading()
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                        WebViewCompat.removeWebMessageListener(wv, BRIDGE_NAME)
                    }
                    detachFromParent(wv)
                    wv.destroy()
                }
            }
        }
    }

    private fun runOnMainThread(block: () -> Unit) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            block()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post(block)
        }
    }

    private fun enqueueChallengeOnMain(entry: QueuedChallenge) {
        synchronized(challengeLock) {
            if (currentQueuedChallenge == null) {
                currentQueuedChallenge = entry
                _activeChallenge.value = entry.uiModel
            } else {
                val cur = currentQueuedChallenge
                if (cur != null && cur.uiModel.isPreviewDemo && !entry.uiModel.isPreviewDemo) {
                    detachFromParent(cur.uiModel.webView)
                    currentQueuedChallenge = entry
                    _activeChallenge.value = entry.uiModel
                } else {
                    challengeQueue.addLast(entry)
                }
            }
        }
    }

    private fun updateChallengeUrlIfMatching(callId: String, url: String, isolated: Boolean) {
        synchronized(challengeLock) {
            val cur = currentQueuedChallenge
            if (cur != null && cur.uiModel.callId == callId) {
                val updated = cur.uiModel.copy(currentUrl = url, bridgeIsolated = isolated)
                currentQueuedChallenge = cur.copy(uiModel = updated)
                _activeChallenge.value = updated
            }
        }
    }

    private suspend fun dismissChallengeForCallOnMain(callId: String) {
        withContext(Dispatchers.Main) {
            dismissChallengeImmediate(callId)
        }
    }

    private fun dismissChallengeImmediate(callId: String) {
        synchronized(challengeLock) {
            val cur = currentQueuedChallenge
            if (cur != null && cur.uiModel.callId == callId) {
                detachFromParent(cur.uiModel.webView)
                ensureOffscreenViewport(cur.uiModel.webView, cur.uiModel.platform)
                (cur.uiModel.webView as? BackgroundCapableWebView)?.keepActiveInBackground()
                if (cur.uiModel.isPreviewDemo && !activeCallIdByPlatform.containsKey(cur.uiModel.platform)) {
                    pageEventHandlersByPlatform.remove(cur.uiModel.platform)
                }
                val next = if (challengeQueue.isNotEmpty()) challengeQueue.removeFirst() else null
                currentQueuedChallenge = next
                _activeChallenge.value = next?.uiModel
            } else {
                challengeQueue.removeAll { it.uiModel.callId == callId }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateWebViewOnMain(
        platform: String,
        guard: WebMessageOriginGuard
    ): BackgroundCapableWebView {
        val existing = webViewsByPlatform[platform]
        if (existing != null) {
            attachBridgeOnceOnMain(platform, existing, guard)
            if (existing.parent == null && (existing.width == 0 || existing.height == 0)) {
                ensureOffscreenViewport(existing, platform)
            }
            existing.keepActiveInBackground()
            return existing
        }

        val isDesktopPlatform = isDesktopPoolKey(platform)
        val wv = BackgroundCapableWebView(appContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.mediaPlaybackRequiresUserGesture = true
            settings.userAgentString = if (isDesktopPlatform) {
                // Desktop Chrome UA ensures xiaohongshu.com and account.dianping.com/pclogin render
                // full PC two-column/QR-login SPAs instead of mobile H5 / "Open in App" screens.
                DESKTOP_CHROME_USER_AGENT
            } else {
                // Clean Mobile Chrome UA (without `; wv`) avoids embedded-webview H5 blocks on Dianping H5.
                DIANPING_MOBILE_USER_AGENT
            }
            // Strip Android WebView's `X-Requested-With: <package>` header so sites do not treat
            // this browser as an embedded mobile WebView.
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                runCatching {
                    WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
                }
            }
            // Send genuine Desktop Chrome Client Hints (`Sec-CH-UA-Mobile: ?0`,
            // `Sec-CH-UA-Platform: "Windows"`) so Xiaohongshu & Dianping PC pages never detect Android!
            if (isDesktopPlatform && WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
                runCatching {
                    val desktopMeta = UserAgentMetadata.Builder()
                        .setBrandVersionList(
                            listOf(
                                UserAgentMetadata.BrandVersion.Builder()
                                    .setBrand("Google Chrome")
                                    .setMajorVersion("131")
                                    .setFullVersion("131.0.6778.200")
                                    .build(),
                                UserAgentMetadata.BrandVersion.Builder()
                                    .setBrand("Chromium")
                                    .setMajorVersion("131")
                                    .setFullVersion("131.0.6778.200")
                                    .build(),
                                UserAgentMetadata.BrandVersion.Builder()
                                    .setBrand("Not_A Brand")
                                    .setMajorVersion("24")
                                    .setFullVersion("24.0.0.0")
                                    .build()
                            )
                        )
                        .setFullVersion("131.0.6778.200")
                        .setPlatform("Windows")
                        .setPlatformVersion("15.0.0")
                        .setArchitecture("x86")
                        .setBitness(64)
                        .setModel("")
                        .setMobile(false)
                        .setWow64(false)
                        .build()
                    WebSettingsCompat.setUserAgentMetadata(settings, desktopMeta)
                }
            }
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // Keep Chromium renderer process pinned at foreground-service importance when offscreen/backgrounded
                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    pageProgressHandlersByPlatform[platform]?.invoke(newProgress)
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url?.toString().orEmpty()
                    if (url.isEmpty()) return false
                    // Auto-upgrade server-side http:// redirects (e.g. XHS trailing-slash 301) to https://
                    // while strictly preserving global cleartextTrafficPermitted="false".
                    if (url.startsWith("http://", ignoreCase = true)) {
                        if (request?.isForMainFrame != false) {
                            view?.loadUrl(upgradeHttpToHttps(url))
                        }
                        return true
                    }
                    // Block custom app scheme hijacks (xhsdiscover://, dianping://) inside sandboxed WebView
                    if (!url.startsWith("https://", ignoreCase = true)) {
                        return true
                    }
                    return false
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    val u = url.orEmpty()
                    if (u.isNotBlank()) {
                        val isChallenge = WebMessageOriginGuard.isChallengeUrl(platform, u)
                        pageEventHandlersByPlatform[platform]?.invoke(u, isChallenge, false)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val u = url.orEmpty()
                    val isChallenge = WebMessageOriginGuard.isChallengeUrl(platform, u)
                    pageEventHandlersByPlatform[platform]?.invoke(u, isChallenge, true)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        AppDebugLogger.w(
                            "WEBVIEW",
                            "[$platform] mainFrameError code=${error?.errorCode} desc=${error?.description} url=${redactUrlForLog(request.url?.toString().orEmpty())}"
                        )
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?
                ) {
                    if (request?.isForMainFrame == true) {
                        AppDebugLogger.w(
                            "WEBVIEW",
                            "[$platform] mainFrameHttpError status=${errorResponse?.statusCode} url=${redactUrlForLog(request.url?.toString().orEmpty())}"
                        )
                    }
                }
            }
        }

        if (isDesktopPlatform && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            runCatching {
                WebViewCompat.addDocumentStartJavaScript(
                    wv,
                    DESKTOP_VIEWPORT_SHIM_JS,
                    DESKTOP_SHIM_ORIGINS
                )
            }
        }
        ensureOffscreenViewport(wv, platform)
        wv.keepActiveInBackground()
        webViewsByPlatform[platform] = wv
        attachBridgeOnceOnMain(platform, wv, guard)
        return wv
    }

    private fun ensureOffscreenViewport(webView: WebView, platform: String = "") {
        runCatching {
            val isDesktop = isDesktopPoolKey(platform)
            val density = appContext.resources.displayMetrics.density.coerceAtLeast(1f)
            val (viewportWidth, viewportHeight) = if (isDesktop) {
                // Scale desktop CSS viewport (1440x960) by display density so `window.innerWidth`
                // stays >= 1280 CSS px on high-DPI phones & emulators (never dropping below XHS's
                // mobile responsive breakpoint!).
                val physW = (OFFSCREEN_DESKTOP_CSS_WIDTH * density).toInt()
                    .coerceIn(OFFSCREEN_DESKTOP_CSS_WIDTH, MAX_OFFSCREEN_DESKTOP_PHYS_WIDTH)
                val physH = (OFFSCREEN_DESKTOP_CSS_HEIGHT * density).toInt()
                    .coerceIn(OFFSCREEN_DESKTOP_CSS_HEIGHT, MAX_OFFSCREEN_DESKTOP_PHYS_HEIGHT)
                physW to physH
            } else {
                OFFSCREEN_VIEWPORT_WIDTH to OFFSCREEN_VIEWPORT_HEIGHT
            }
            val widthSpec = View.MeasureSpec.makeMeasureSpec(viewportWidth, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(viewportHeight, View.MeasureSpec.EXACTLY)
            webView.measure(widthSpec, heightSpec)
            webView.layout(0, 0, viewportWidth, viewportHeight)
        }
    }

    private fun attachBridgeOnceOnMain(platform: String, wv: WebView, guard: WebMessageOriginGuard) {
        if (bridgeAttachedByPlatform[platform] == true) return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return

        runCatching {
            WebViewCompat.addWebMessageListener(
                wv,
                BRIDGE_NAME,
                guard.allowedMainOrigins
            ) { _: WebView, message: WebMessageCompat, sourceOrigin: Uri, isMainFrame: Boolean, _: JavaScriptReplyProxy ->
                val raw = message.data ?: return@addWebMessageListener
                when (val decision = guard.evaluateMessage(sourceOrigin.toString(), isMainFrame, raw)) {
                    is WebMessageGuardDecision.Accepted -> {
                        val payloadCallId = decision.payload.optString("callId").trim()
                        val targetCallId = payloadCallId.ifBlank { activeCallIdByPlatform[platform].orEmpty() }
                        if (targetCallId.isNotBlank()) {
                            receiversByCallId[targetCallId]?.invoke(decision.payload)
                        }
                    }
                    is WebMessageGuardDecision.Rejected -> {
                        AppDebugLogger.w("WEBVIEW", "[$platform] bridge rejected reason=${decision.reason} origin=${redactUrlForLog(sourceOrigin.toString())} mainFrame=$isMainFrame")
                    }
                }
            }
            bridgeAttachedByPlatform[platform] = true
        }
    }

    /**
     * When Debug Mode is enabled and an extraction fails, times out, or hits a challenge/404 page,
     * captures a strictly read-only structural DOM snapshot (ZERO cookies/storage) to help
     * diagnose selector drift or unexpected platform redirects on real phones.
     */
    private fun captureDomDiagnosticSnapshotOnMain(platform: String, webView: WebView, trigger: String) {
        if (!AppDebugLogger.isEnabled()) return
        runOnMainThread {
            runCatching {
                webView.evaluateJavascript(DOM_DIAGNOSTIC_SNAPSHOT_JS) { raw ->
                    if (!raw.isNullOrBlank() && raw != "null") {
                        AppDebugLogger.i("WEBVIEW", "[$platform] domSnapshot($trigger): ${raw.take(800)}")
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "WhereInWebView"
        private const val AUTH_META_PREFS = "wherein_platform_auth_meta"
        private const val XHS_NOTE_TOKEN_PREFS = "wherein_xhs_note_tokens"
        private const val KEY_XHS_GUEST_FP = "xhs_guest_fp"
        private const val KEY_XHS_VERIFIED_FP = "xhs_verified_fp"
        const val BRIDGE_NAME = "FoodAgentEdgeBridge"
        const val FINAL_PROBE_FLAG = "__FA_FINAL_PROBE"
        const val DEFAULT_EXEC_TIMEOUT_MS = 35_000L
        const val DEFAULT_HUMAN_WAIT_TIMEOUT_MS = 120_000L

        const val DESKTOP_CHROME_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val DIANPING_MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val DESKTOP_SHIM_ORIGINS: Set<String> = setOf(
            "https://www.xiaohongshu.com",
            "https://account.dianping.com",
            "https://www.dianping.com"
        )

        /**
         * Lightweight desktop-mode shim installed at document-start ONLY on desktop pool origins.
         * Keeps `navigator.platform` as `Win32` and forces `<meta name="viewport">` to `width=1280`
         * so Xiaohongshu / Dianping PC pages stay in genuine two-column desktop layout even when
         * re-parented inside the verification dialog on narrow phone screens.
         */
        private val DESKTOP_VIEWPORT_SHIM_JS = """
            (function() {
              try {
                Object.defineProperty(navigator, 'platform', {
                  get: function() { return 'Win32'; },
                  configurable: true
                });
              } catch (_) {}
              function enforceDesktopViewport() {
                try {
                  var head = document.head || document.documentElement;
                  if (!head) return;
                  var meta = document.querySelector('meta[name="viewport"]');
                  if (!meta) {
                    meta = document.createElement('meta');
                    meta.name = 'viewport';
                    head.appendChild(meta);
                  }
                  var target = 'width=1280, user-scalable=yes';
                  if (meta.getAttribute('content') !== target) {
                    meta.setAttribute('content', target);
                  }
                } catch (_) {}
              }
              enforceDesktopViewport();
              document.addEventListener('DOMContentLoaded', enforceDesktopViewport, { once: true });
            })();
        """.trimIndent()

        private const val INITIAL_POLL_DELAY_MS = 700L
        private const val POLL_INTERVAL_MS = 500L
        private const val BLANK_URL_RETRY_MS = 3_500L
        private const val READY_PROGRESS_THRESHOLD = 65
        private const val EARLY_PROBE_FALLBACK_MS = 2_500L
        private const val POST_READY_COUNT_START_MS = 5_000L
        private const val OFF_ORIGIN_CHALLENGE_TICKS = 6
        private const val MAX_POST_LOAD_POLL_TICKS = 14
        private const val MAX_TOTAL_POLL_TICKS = 44

        private const val OFFSCREEN_VIEWPORT_WIDTH = 1080
        private const val OFFSCREEN_VIEWPORT_HEIGHT = 1920
        private const val OFFSCREEN_DESKTOP_CSS_WIDTH = 1440
        private const val OFFSCREEN_DESKTOP_CSS_HEIGHT = 960
        private const val MAX_OFFSCREEN_DESKTOP_PHYS_WIDTH = 3840
        private const val MAX_OFFSCREEN_DESKTOP_PHYS_HEIGHT = 2400

        private val DOM_DIAGNOSTIC_SNAPSHOT_JS = """
            (function() {
              try {
                var body = (document.body && document.body.innerText) ? document.body.innerText.replace(/\s+/g, ' ').trim() : '';
                return JSON.stringify({
                  path: String(location.origin || '') + String(location.pathname || ''),
                  title: String(document.title || '').slice(0, 80),
                  ready: String(document.readyState || ''),
                  vw: window.innerWidth || 0,
                  vh: window.innerHeight || 0,
                  dpr: window.devicePixelRatio || 1,
                  bodyLen: body.length,
                  dpShops: document.querySelectorAll('#shop-all-list li').length,
                  xhsNotes: document.querySelectorAll('section.note-item').length,
                  xhsComments: document.querySelectorAll('.comment-item, .comment-inner-container').length,
                  hasInitialState: typeof window.__INITIAL_STATE__ === 'object' && !!window.__INITIAL_STATE__,
                  hasXhrCache: typeof window.__xhrCache__ === 'object' && !!window.__xhrCache__,
                  textPreview: body.slice(0, 220)
                });
              } catch (e) {
                return JSON.stringify({ err: String(e && e.message || e) });
              }
            })();
        """.trimIndent()

        /**
         * Redacts URLs for debug logs by stripping query parameters and fragments (preventing
         * search keywords, `xsec_token`, or session params from ever reaching logcat).
         */
        fun redactUrlForLog(url: String): String {
            if (url.isBlank()) return ""
            return runCatching {
                val uri = java.net.URI(url)
                val origin = listOfNotNull(uri.scheme, uri.host?.let { "://$it" }).joinToString("")
                val path = uri.rawPath.orEmpty().take(96)
                "$origin$path"
            }.getOrDefault(url.substringBefore('?').substringBefore('#').take(120))
        }

        private val XHS_AUTH_COOKIE_KEYS = setOf("web_session", "id_token", "customer-sso-sid")
        private val DIANPING_AUTH_COOKIE_KEYS = setOf("dper", "token")

        fun desktopQrPoolKey(platform: String): String {
            return if (platform.lowercase().startsWith("xhs")) "xhs_qr" else "dianping_qr"
        }

        fun isDesktopPoolKey(key: String): Boolean {
            val low = key.lowercase()
            return low.startsWith("xhs") || low.startsWith("dianping") || low.endsWith("_qr")
        }

        private fun loadUrlWithPlatformHeaders(webView: WebView, normPlatform: String, url: String) {
            if (normPlatform.startsWith("dianping")) {
                webView.loadUrl(url, mapOf("Referer" to "https://www.dianping.com/"))
            } else {
                webView.loadUrl(url)
            }
        }

        fun wrapProbeInvocation(extractScriptJs: String, isFinalProbe: Boolean): String {
            return "window.$FINAL_PROBE_FLAG=$isFinalProbe;\n$extractScriptJs"
        }

        fun upgradeHttpToHttps(url: String): String {
            return if (url.startsWith("http://", ignoreCase = true)) {
                "https://" + url.substring(7)
            } else {
                url
            }
        }

        fun platformDisplayLabel(platform: String): String {
            return if (platform.lowercase().startsWith("xhs")) "小红书" else "大众点评"
        }

        /**
         * Pure JVM-testable parser verifying authentic login cookies while rejecting anonymous
         * tracking cookies (`a1`, `webId`, `gid`, `_lxsdk`, `_hc.v`, `cy`).
         */
        fun hasAuthCookieInHeader(platform: String, cookieHeader: String?): Boolean {
            if (cookieHeader.isNullOrBlank()) return false
            val expectedKeys = when (platform.lowercase()) {
                "xhs", "xhs_pc", "xhs_qr" -> XHS_AUTH_COOKIE_KEYS
                "dianping", "dianping_qr" -> DIANPING_AUTH_COOKIE_KEYS
                else -> return false
            }
            return cookieHeader.split(';').any { pair ->
                val eq = pair.indexOf('=')
                if (eq <= 0) return@any false
                val key = pair.substring(0, eq).trim().lowercase()
                val value = pair.substring(eq + 1).trim()
                key in expectedKeys && value.isNotEmpty() && !value.equals("deleted", ignoreCase = true)
            }
        }

        internal fun extractAuthCookieTokensForHash(platform: String, cookieHeader: String?): String {
            if (cookieHeader.isNullOrBlank()) return ""
            val expectedKeys = when (platform.lowercase()) {
                "xhs", "xhs_pc", "xhs_qr" -> XHS_AUTH_COOKIE_KEYS
                "dianping", "dianping_qr" -> DIANPING_AUTH_COOKIE_KEYS
                else -> return ""
            }
            return cookieHeader.split(';')
                .mapNotNull { pair ->
                    val eq = pair.indexOf('=')
                    if (eq <= 0) return@mapNotNull null
                    val key = pair.substring(0, eq).trim().lowercase()
                    val value = pair.substring(eq + 1).trim()
                    if (key in expectedKeys && value.isNotEmpty() && !value.equals("deleted", ignoreCase = true)) {
                        "$key=$value"
                    } else {
                        null
                    }
                }
                .sorted()
                .joinToString(";")
        }

        fun detachFromParent(webView: WebView) {
            (webView.parent as? ViewGroup)?.removeView(webView)
        }
    }
}
