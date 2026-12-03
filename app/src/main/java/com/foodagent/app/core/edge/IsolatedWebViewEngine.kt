package com.foodagent.app.core.edge

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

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
 * Dual-state isolated WebView engine for on-device Xiaohongshu & Dianping extraction.
 *
 * Security, concurrency & lifecycle invariants:
 * - ZERO `@JavascriptInterface` registrations anywhere.
 * - Uses ONLY `WebViewCompat.addWebMessageListener` mounted ONCE at WebView creation with exact
 *   `allowedOriginRules`, plus double verification of `sourceOrigin` + `isMainFrame == true` in
 *   `WebMessageOriginGuard`.
 * - Per-platform `Mutex` serializes calls within each platform WebView while allowing XHS and
 *   Dianping to execute concurrently with per-`callId` message routing and a challenge UI queue.
 * - Foreground Execution Guard: never runs WebView loads/scripts while the app is backgrounded
 *   (both pre-load and mid-load backgrounding suspend cleanly, notify the foreground service,
 *   share the 75s human wait budget, and auto-resume upon returning to foreground).
 * - Promotes the EXACT SAME live `WebView` instance into `PlatformChallengeSheet` so cookies,
 *   TLS/browser fingerprint, and DOM session remain intact across human slider takeover.
 */
class IsolatedWebViewEngine(
    private val appContext: Context
) {
    private val webViewsByPlatform = ConcurrentHashMap<String, WebView>()
    private val guardsByPlatform = ConcurrentHashMap<String, WebMessageOriginGuard>()
    private val bridgeAttachedByPlatform = ConcurrentHashMap<String, Boolean>()
    private val platformMutexes = ConcurrentHashMap<String, Mutex>()

    // Per-call message routing so concurrent XHS & Dianping calls never clobber each other
    private val receiversByCallId = ConcurrentHashMap<String, (JSONObject) -> Unit>()
    private val activeCallIdByPlatform = ConcurrentHashMap<String, String>()
    private val pageEventHandlersByPlatform = ConcurrentHashMap<String, (url: String, isChallengeRedirect: Boolean) -> Unit>()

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
        data object BackgroundTimeout : PhaseWaitOutcome
    }

    fun setAppForeground(isForeground: Boolean) {
        _isAppInForeground.value = isForeground
    }

    fun setOnBackgroundSuspendedListener(listener: ((platform: String, platformLabel: String) -> Unit)?) {
        onBackgroundSuspendedListener = listener
    }

    /**
     * Checks whether the platform has an authentic logged-in session cookie in the local WebView
     * sandbox (e.g. XHS `web_session`, Dianping `dper`), ignoring anonymous visitor tracking cookies
     * such as `a1` or `_lxsdk`. Never returns or logs raw cookie values.
     */
    fun hasLoginCookies(platform: String): Boolean {
        val norm = platform.lowercase()
        val origins = when (norm) {
            "xhs", "xhs_pc" -> listOf("https://www.xiaohongshu.com")
            "dianping" -> listOf("https://m.dianping.com", "https://www.dianping.com")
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

    fun guardFor(platform: String): WebMessageOriginGuard {
        return guardsByPlatform.computeIfAbsent(platform.lowercase()) {
            WebMessageOriginGuard.forPlatform(it)
        }
    }

    private fun mutexFor(platform: String): Mutex {
        return platformMutexes.computeIfAbsent(platform.lowercase()) { Mutex() }
    }

    /**
     * Loads `targetUrl` in the persistent isolated WebView for `platform`, runs `extractScriptJs`
     * ONLY on an allowlisted main frame while the app is in the foreground, and seamlessly promotes
     * the same WebView to `PlatformChallengeSheet` if a slider/login challenge is encountered.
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
        onBackgroundSuspended: suspend (platformLabel: String) -> Unit = {},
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

            var remainingHumanWaitBudgetMs = challengeTimeoutMs.coerceAtLeast(1_000L)
            var totalPausedWaitMs = 0L

            suspend fun awaitForegroundIfBackground(): Boolean {
                if (_isAppInForeground.value) return true
                if (remainingHumanWaitBudgetMs <= 0L) return false
                val waitStart = System.currentTimeMillis()
                onBackgroundSuspended(platformLabel)
                onBackgroundSuspendedListener?.invoke(normPlatform, platformLabel)
                return try {
                    withTimeout(remainingHumanWaitBudgetMs) {
                        _isAppInForeground.first { it }
                    }
                    val elapsed = (System.currentTimeMillis() - waitStart).coerceAtLeast(0L)
                    totalPausedWaitMs += elapsed
                    remainingHumanWaitBudgetMs = (remainingHumanWaitBudgetMs - elapsed).coerceAtLeast(0L)
                    onBackgroundResumed()
                    true
                } catch (_: TimeoutCancellationException) {
                    val elapsed = (System.currentTimeMillis() - waitStart).coerceAtLeast(0L)
                    totalPausedWaitMs += elapsed
                    remainingHumanWaitBudgetMs = 0L
                    false
                }
            }

            suspend fun awaitPhaseForegroundAware(
                targetResult: CompletableDeferred<JSONObject>,
                targetChallenge: CompletableDeferred<String>?,
                onForegroundRecovered: suspend () -> Unit
            ): PhaseWaitOutcome {
                var remainingExecMs = execTimeoutMs.coerceAtLeast(1_000L)
                while (true) {
                    if (!awaitForegroundIfBackground()) {
                        return PhaseWaitOutcome.BackgroundTimeout
                    }
                    if (targetResult.isCompleted) {
                        return PhaseWaitOutcome.GotResult(targetResult.await())
                    }
                    if (targetChallenge != null && targetChallenge.isCompleted) {
                        return PhaseWaitOutcome.GotChallenge(targetChallenge.await())
                    }
                    val sliceStart = System.currentTimeMillis()
                    val signal = try {
                        coroutineScope {
                            val bgWatcher = async {
                                _isAppInForeground.first { !it }
                                "background"
                            }
                            try {
                                withTimeout(remainingExecMs) {
                                    select<String> {
                                        targetResult.onAwait { "result" }
                                        if (targetChallenge != null) {
                                            targetChallenge.onAwait { "challenge" }
                                        }
                                        bgWatcher.onAwait { "background" }
                                    }
                                }
                            } finally {
                                bgWatcher.cancel()
                            }
                        }
                    } catch (_: TimeoutCancellationException) {
                        return PhaseWaitOutcome.ExecTimeout
                    }

                    when (signal) {
                        "result" -> return PhaseWaitOutcome.GotResult(targetResult.await())
                        "challenge" -> return PhaseWaitOutcome.GotChallenge(targetChallenge!!.await())
                        "background" -> {
                            val activeElapsed = (System.currentTimeMillis() - sliceStart).coerceAtLeast(0L)
                            remainingExecMs = (remainingExecMs - activeElapsed).coerceAtLeast(MIN_RESUME_EXEC_MS)
                            if (!awaitForegroundIfBackground()) {
                                return PhaseWaitOutcome.BackgroundTimeout
                            }
                            if (!targetResult.isCompleted && (targetChallenge == null || !targetChallenge.isCompleted)) {
                                onForegroundRecovered()
                            }
                        }
                    }
                }
            }

            receiversByCallId[callId] = { json ->
                val msgType = json.optString("type")
                when (msgType) {
                    "challenge_required" -> {
                        if (phase == ExtractionPhase.LOADING_INITIAL && !challengeDetected.isCompleted) {
                            val reason = json.optString("reason").ifBlank { "检测到平台登录或安全验证" }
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
                // Pre-load Foreground Guard: never initiate WebView load while app is backgrounded
                if (!awaitForegroundIfBackground()) {
                    phase = ExtractionPhase.FINISHED
                    return@withLock WebViewExtractionResult.BackgroundTimeout(
                        reason = "BACKGROUND_WAIT_TIMEOUT",
                        pausedWaitMs = totalPausedWaitMs
                    )
                }

                val webView = withContext(Dispatchers.Main) {
                    pageEventHandlersByPlatform[normPlatform] = { url, isRedirectChallenge ->
                        val isolated = guard.shouldSuspendBridgeForUrl(url)
                        updateChallengeUrlIfMatching(callId, url, isolated)

                        when (phase) {
                            ExtractionPhase.LOADING_INITIAL -> {
                                if (isRedirectChallenge && !challengeDetected.isCompleted) {
                                    challengeDetected.complete(
                                        "平台触发安全验证 (${WebMessageOriginGuard.extractOriginFromUrl(url)})"
                                    )
                                } else if (!isolated && !resultDeferred.isCompleted && _isAppInForeground.value) {
                                    webViewsByPlatform[normPlatform]?.evaluateJavascript(extractScriptJs, null)
                                }
                            }
                            ExtractionPhase.AWAITING_CHALLENGE -> {
                                if (!isolated && !WebMessageOriginGuard.isChallengeUrl(normPlatform, url)) {
                                    resumeSignal.complete(ChallengeUserAction.RESOLVED_RETURNED_TO_ORIGIN)
                                }
                            }
                            ExtractionPhase.RESUMING_EXTRACTION -> {
                                if (!isolated && !resumedDeferred.isCompleted && _isAppInForeground.value) {
                                    webViewsByPlatform[normPlatform]?.evaluateJavascript(extractScriptJs, null)
                                }
                            }
                            ExtractionPhase.FINISHED -> Unit
                        }
                    }

                    getOrCreateWebViewOnMain(normPlatform, guard).also { wv ->
                        wv.loadUrl(targetUrl)
                    }
                }

                // Phase 1: Foreground-aware wait for extraction result OR challenge detection
                val phase1Outcome = awaitPhaseForegroundAware(
                    targetResult = resultDeferred,
                    targetChallenge = challengeDetected,
                    onForegroundRecovered = {
                        withContext(Dispatchers.Main) {
                            val currentUrl = webView.url.orEmpty()
                            when {
                                currentUrl.isBlank() || currentUrl == "about:blank" -> webView.loadUrl(targetUrl)
                                WebMessageOriginGuard.isChallengeUrl(normPlatform, currentUrl) -> {
                                    if (!challengeDetected.isCompleted) {
                                        challengeDetected.complete(
                                            "平台触发安全验证 (${WebMessageOriginGuard.extractOriginFromUrl(currentUrl)})"
                                        )
                                    }
                                }
                                !guard.shouldSuspendBridgeForUrl(currentUrl) -> {
                                    webView.evaluateJavascript(extractScriptJs, null)
                                }
                            }
                        }
                    }
                )

                val challengeReason = when (phase1Outcome) {
                    is PhaseWaitOutcome.GotResult -> {
                        phase = ExtractionPhase.FINISHED
                        return@withLock WebViewExtractionResult.Success(
                            payload = phase1Outcome.payload,
                            pausedWaitMs = totalPausedWaitMs
                        )
                    }
                    is PhaseWaitOutcome.BackgroundTimeout -> {
                        phase = ExtractionPhase.FINISHED
                        return@withLock WebViewExtractionResult.BackgroundTimeout(
                            reason = "BACKGROUND_WAIT_TIMEOUT",
                            pausedWaitMs = totalPausedWaitMs
                        )
                    }
                    is PhaseWaitOutcome.ExecTimeout -> {
                        phase = ExtractionPhase.FINISHED
                        return@withLock WebViewExtractionResult.Failed(
                            errorCode = "WEBVIEW_EXEC_TIMEOUT",
                            pausedWaitMs = totalPausedWaitMs
                        )
                    }
                    is PhaseWaitOutcome.GotChallenge -> phase1Outcome.reason
                }

                // Phase 2: Challenge detected -> Promote EXACT SAME live WebView to foreground PlatformChallengeSheet!
                phase = ExtractionPhase.AWAITING_CHALLENGE
                onAwaitingUser(challengeReason)

                withContext(Dispatchers.Main) {
                    val curUrl = webView.url ?: targetUrl
                    val isolated = guard.shouldSuspendBridgeForUrl(curUrl)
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
                val userAction = if (remainingHumanWaitBudgetMs <= 0L) {
                    null
                } else {
                    try {
                        withTimeout(remainingHumanWaitBudgetMs) { resumeSignal.await() }
                    } catch (_: TimeoutCancellationException) {
                        null
                    }
                }
                if (userAction == null) {
                    val elapsed = (System.currentTimeMillis() - challengeWaitStart).coerceAtLeast(0L)
                    totalPausedWaitMs += elapsed
                    dismissChallengeForCallOnMain(callId)
                    phase = ExtractionPhase.FINISHED
                    return@withLock WebViewExtractionResult.ChallengeTimeout(
                        reason = "USER_CHALLENGE_TIMEOUT",
                        pausedWaitMs = totalPausedWaitMs
                    )
                }
                val challengeElapsed = (System.currentTimeMillis() - challengeWaitStart).coerceAtLeast(0L)
                totalPausedWaitMs += challengeElapsed
                remainingHumanWaitBudgetMs = (remainingHumanWaitBudgetMs - challengeElapsed).coerceAtLeast(0L)

                dismissChallengeForCallOnMain(callId)
                if (userAction == ChallengeUserAction.USER_CANCELLED) {
                    phase = ExtractionPhase.FINISHED
                    return@withLock WebViewExtractionResult.CancelledByUser(
                        reason = "USER_CANCELLED",
                        pausedWaitMs = totalPausedWaitMs
                    )
                }

                // Phase 3: User completed verification -> transition back to RUNNING & resume extraction in place!
                phase = ExtractionPhase.RESUMING_EXTRACTION
                onResumedRunning()

                if (!awaitForegroundIfBackground()) {
                    phase = ExtractionPhase.FINISHED
                    return@withLock WebViewExtractionResult.BackgroundTimeout(
                        reason = "BACKGROUND_WAIT_TIMEOUT",
                        pausedWaitMs = totalPausedWaitMs
                    )
                }

                withContext(Dispatchers.Main) {
                    val currentUrl = webView.url.orEmpty()
                    if (userAction == ChallengeUserAction.USER_CLICKED_RETRY || guard.shouldSuspendBridgeForUrl(currentUrl)) {
                        webView.loadUrl(targetUrl)
                    } else {
                        webView.evaluateJavascript(extractScriptJs, null)
                    }
                }

                val phase3Outcome = awaitPhaseForegroundAware(
                    targetResult = resumedDeferred,
                    targetChallenge = null,
                    onForegroundRecovered = {
                        withContext(Dispatchers.Main) {
                            val currentUrl = webView.url.orEmpty()
                            if (currentUrl.isBlank() || guard.shouldSuspendBridgeForUrl(currentUrl)) {
                                webView.loadUrl(targetUrl)
                            } else {
                                webView.evaluateJavascript(extractScriptJs, null)
                            }
                        }
                    }
                )

                phase = ExtractionPhase.FINISHED
                return@withLock when (phase3Outcome) {
                    is PhaseWaitOutcome.GotResult -> WebViewExtractionResult.Success(
                        payload = phase3Outcome.payload,
                        pausedWaitMs = totalPausedWaitMs
                    )
                    is PhaseWaitOutcome.BackgroundTimeout -> WebViewExtractionResult.BackgroundTimeout(
                        reason = "BACKGROUND_WAIT_TIMEOUT",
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
                withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) {
                    dismissChallengeImmediate(callId)
                }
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
            pageEventHandlersByPlatform[normPlatform] = { url, _ ->
                val isolated = guard.shouldSuspendBridgeForUrl(url)
                updateChallengeUrlIfMatching(demoCallId, url, isolated)
            }
            val wv = getOrCreateWebViewOnMain(normPlatform, guard)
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

        val snapshot = webViewsByPlatform.values.toList()
        val stopAction = {
            snapshot.forEach { wv ->
                runCatching {
                    wv.stopLoading()
                    detachFromParent(wv)
                    ensureOffscreenViewport(wv)
                }
            }
        }
        runOnMainThread(stopAction)
    }

    /** Alias aligned with `OnDeviceAgentEngine` stopper naming. */
    fun stopAllAndDismissChallenges() = stopActiveLoading()

    fun notifyUserContinue() {
        val active = synchronized(challengeLock) { currentQueuedChallenge } ?: return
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
        onBackgroundSuspendedListener = null

        val snapshot = webViewsByPlatform.entries.toList()
        webViewsByPlatform.clear()
        bridgeAttachedByPlatform.clear()

        runOnMainThread {
            snapshot.forEach { (_, wv) ->
                runCatching {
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
                ensureOffscreenViewport(cur.uiModel.webView)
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
    ): WebView {
        val existing = webViewsByPlatform[platform]
        if (existing != null) {
            attachBridgeOnceOnMain(platform, existing, guard)
            if (existing.parent == null && (existing.width == 0 || existing.height == 0)) {
                ensureOffscreenViewport(existing)
            }
            return existing
        }

        val wv = WebView(appContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url?.toString().orEmpty()
                    // Block custom app scheme hijacks (xhsdiscover://, dianping://) inside sandboxed WebView
                    if (url.isNotEmpty() && !url.startsWith("https://") && !url.startsWith("http://")) {
                        return true
                    }
                    return false
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val u = url.orEmpty()
                    val isChallenge = WebMessageOriginGuard.isChallengeUrl(platform, u)
                    pageEventHandlersByPlatform[platform]?.invoke(u, isChallenge)
                }
            }
        }

        ensureOffscreenViewport(wv)
        webViewsByPlatform[platform] = wv
        attachBridgeOnceOnMain(platform, wv, guard)
        return wv
    }

    private fun ensureOffscreenViewport(webView: WebView) {
        runCatching {
            val widthSpec = View.MeasureSpec.makeMeasureSpec(OFFSCREEN_VIEWPORT_WIDTH, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(OFFSCREEN_VIEWPORT_HEIGHT, View.MeasureSpec.EXACTLY)
            webView.measure(widthSpec, heightSpec)
            webView.layout(0, 0, OFFSCREEN_VIEWPORT_WIDTH, OFFSCREEN_VIEWPORT_HEIGHT)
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
                        // Silently dropped & counted by WebMessageOriginGuard
                    }
                }
            }
            bridgeAttachedByPlatform[platform] = true
        }
    }

    companion object {
        const val BRIDGE_NAME = "FoodAgentEdgeBridge"
        const val DEFAULT_EXEC_TIMEOUT_MS = 35_000L
        const val DEFAULT_HUMAN_WAIT_TIMEOUT_MS = 75_000L
        private const val MIN_RESUME_EXEC_MS = 5_000L
        private const val OFFSCREEN_VIEWPORT_WIDTH = 1080
        private const val OFFSCREEN_VIEWPORT_HEIGHT = 1920

        private val XHS_AUTH_COOKIE_KEYS = setOf("web_session", "id_token", "customer-sso-sid")
        private val DIANPING_AUTH_COOKIE_KEYS = setOf("dper", "token")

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
                "xhs", "xhs_pc" -> XHS_AUTH_COOKIE_KEYS
                "dianping" -> DIANPING_AUTH_COOKIE_KEYS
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

        fun detachFromParent(webView: WebView) {
            (webView.parent as? ViewGroup)?.removeView(webView)
        }
    }
}
