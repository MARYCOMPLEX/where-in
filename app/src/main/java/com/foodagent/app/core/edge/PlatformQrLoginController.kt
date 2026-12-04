package com.foodagent.app.core.edge

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebView
import com.foodagent.app.core.agent.AppDebugLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

enum class QrLoginStep {
    LOADING_QR,
    READY,
    SCANNED,
    VERIFICATION_REQUIRED,
    SUCCESS,
    EXPIRED,
    FAILED
}

data class QrProbeSnapshot(
    val status: String,
    val qrDataUrl: String? = null,
    val qrImageUrl: String? = null,
    val pageUrl: String = "",
    val challengeUrl: String? = null,
    val reason: String? = null,
    val loggedInDom: Boolean = false
)

data class PlatformQrLoginSession(
    val platform: String,
    val platformLabel: String,
    val appDisplayName: String,
    val step: QrLoginStep = QrLoginStep.LOADING_QR,
    val qrBitmap: Bitmap? = null,
    val qrSourceKey: String? = null,
    val statusMessage: String = "正在连接桌面登录页并获取二维码…",
    val remainingSeconds: Int = DEFAULT_QR_TTL_SECONDS,
    val challengeUrl: String? = null,
    val verificationReason: String? = null,
    val currentPageUrl: String = "",
    val isVerificationWebViewOpen: Boolean = false,
    val activeWebView: WebView? = null,
    val savedToGalleryMessage: String? = null
) {
    companion object {
        const val DEFAULT_QR_TTL_SECONDS = 180
    }
}

/**
 * Pure on-device PC-grade QR login orchestrator backed by `IsolatedWebViewEngine`'s persistent
 * `1280x960` desktop WebView.
 *
 * Key invariants:
 * - Always loads desktop PC login URLs (`https://www.xiaohongshu.com/login` and
 *   `https://account.dianping.com/pclogin`) with Desktop Chrome UA in an offscreen `1280x960`
 *   viewport so neither site detects a mobile screen or forces "Open in App" pages.
 * - Extracts the real QR image (`data:image/...` or HTTPS URL) into a crisp native `Bitmap`
 *   for the Celadon Liquid Glass QR Modal (ZERO `@JavascriptInterface`, ZERO `document.cookie` /
 *   `localStorage` access in JS probes).
 * - Only promotes the live maintained WebView into an interactive popup when the platform
 *   triggers manual verification (slider/captcha/risk challenge) OR the user explicitly taps
 *   「打开验证窗口去验证」; immediately calls `CookieManager.flush()` and returns the WebView
 *   to offscreen background maintenance once verified so new state is preserved.
 */
class PlatformQrLoginController(
    private val appContext: Context,
    private val webViewEngine: IsolatedWebViewEngine,
    private val httpClient: OkHttpClient = defaultQrHttpClient()
) {
    private val _session = MutableStateFlow<PlatformQrLoginSession?>(null)
    val session: StateFlow<PlatformQrLoginSession?> = _session.asStateFlow()

    private var pollJob: Job? = null
    private var countdownJob: Job? = null
    private var activePlatform: String? = null
    private var activeWebView: WebView? = null
    private var baselineCookieFingerprint: String = ""
    private var hadCookiesBeforeStart: Boolean = false
    private var qrLoadedOnce: Boolean = false
    private var lastDecodedKey: String? = null
    private var verificationWebViewOpenedForChallenge: Boolean = false

    fun start(
        scope: CoroutineScope,
        platform: String,
        onLoginConfirmed: () -> Unit
    ): Boolean {
        val norm = normalizePlatform(platform)
        stopJobsOnly()
        activePlatform = norm
        qrLoadedOnce = false
        lastDecodedKey = null
        verificationWebViewOpenedForChallenge = false
        hadCookiesBeforeStart = webViewEngine.hasLoginCookies(norm)
        baselineCookieFingerprint = webViewEngine.authCookieFingerprint(norm)

        val loginUrl = desktopLoginUrl(norm)
        AppDebugLogger.i("QR", "start platform=$norm hadCookiesBefore=$hadCookiesBeforeStart url=$loginUrl")
        _session.value = PlatformQrLoginSession(
            platform = norm,
            platformLabel = platformLabel(norm),
            appDisplayName = appDisplayName(norm),
            step = QrLoginStep.LOADING_QR,
            statusMessage = "正在后台桌面视图加载${platformLabel(norm)}登录二维码…",
            remainingSeconds = PlatformQrLoginSession.DEFAULT_QR_TTL_SECONDS,
            currentPageUrl = loginUrl
        )

        pollJob = scope.launch {
            try {
                val wv = webViewEngine.acquireDesktopQrWebView(norm)
                activeWebView = wv
                _session.update { it?.copy(activeWebView = wv) }

                withContext(Dispatchers.Main) {
                    wv.loadUrl(loginUrl)
                }

                runPollLoop(scope, norm, wv, loginUrl, onLoginConfirmed)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _session.update {
                    it?.copy(
                        step = QrLoginStep.FAILED,
                        statusMessage = "初始化桌面扫码会话失败：${e.message?.take(60) ?: "未知异常"}"
                    )
                }
            }
        }
        return true
    }

    fun refreshQr(scope: CoroutineScope, onLoginConfirmed: () -> Unit) {
        val norm = activePlatform ?: return
        val wv = activeWebView
        val loginUrl = desktopLoginUrl(norm)
        AppDebugLogger.i("QR", "start platform=$norm hadCookiesBefore=$hadCookiesBeforeStart url=$loginUrl")
        stopJobsOnly()
        qrLoadedOnce = false
        lastDecodedKey = null
        verificationWebViewOpenedForChallenge = false
        baselineCookieFingerprint = webViewEngine.authCookieFingerprint(norm)

        _session.update {
            it?.copy(
                step = QrLoginStep.LOADING_QR,
                qrBitmap = null,
                qrSourceKey = null,
                challengeUrl = null,
                verificationReason = null,
                isVerificationWebViewOpen = false,
                savedToGalleryMessage = null,
                remainingSeconds = PlatformQrLoginSession.DEFAULT_QR_TTL_SECONDS,
                statusMessage = "正在刷新${platformLabel(norm)}登录二维码…"
            )
        }

        pollJob = scope.launch {
            val targetWv = wv ?: webViewEngine.acquireDesktopQrWebView(norm).also { activeWebView = it }
            _session.update { it?.copy(activeWebView = targetWv) }
            withContext(Dispatchers.Main) {
                IsolatedWebViewEngine.detachFromParent(targetWv)
                webViewEngine.parkWebViewInBackground(targetWv, norm)
                targetWv.loadUrl(loginUrl)
            }
            runPollLoop(scope, norm, targetWv, loginUrl, onLoginConfirmed)
        }
    }

    /**
     * Opens the interactive verification WebView modal hosting the EXACT SAME live maintained
     * WebView instance (preserving cookies, fingerprint, and challenge tokens).
     */
    fun openVerificationWebView(scope: CoroutineScope) {
        val cur = _session.value ?: return
        val wv = activeWebView ?: return
        val targetChallengeUrl = cur.challengeUrl?.trim().orEmpty()
        verificationWebViewOpenedForChallenge = cur.step == QrLoginStep.VERIFICATION_REQUIRED ||
            targetChallengeUrl.isNotEmpty()

        scope.launch(Dispatchers.Main) {
            val curUrl = wv.url.orEmpty()
            if (targetChallengeUrl.startsWith("https://") && curUrl != targetChallengeUrl &&
                !WebMessageOriginGuard.isChallengeUrl(cur.platform, curUrl)
            ) {
                wv.loadUrl(targetChallengeUrl)
            }
            _session.update {
                it?.copy(
                    isVerificationWebViewOpen = true,
                    activeWebView = wv,
                    currentPageUrl = wv.url.orEmpty().ifBlank { targetChallengeUrl.ifBlank { it.currentPageUrl } }
                )
            }
        }
    }

    /**
     * Reloads the active verification WebView in place.
     */
    fun reloadVerificationWebView(scope: CoroutineScope) {
        val wv = activeWebView ?: return
        scope.launch(Dispatchers.Main) {
            wv.reload()
        }
    }

    /**
     * Closes the interactive verification WebView popup, flushes all newly acquired verification
     * cookies to disk, parks the maintained WebView cleanly in offscreen `1280x960` background
     * maintenance, and immediately resumes QR / login detection.
     */
    fun finishVerificationWebViewAndResume(
        scope: CoroutineScope,
        onLoginConfirmed: () -> Unit
    ) {
        val norm = activePlatform ?: return
        val wv = activeWebView ?: return
        verificationWebViewOpenedForChallenge = false
        webViewEngine.parkWebViewInBackground(wv, norm)

        val nowHasLogin = isFreshLoginDetected(norm, loggedInDom = false)
        if (nowHasLogin) {
            markSuccess(norm, onLoginConfirmed)
            return
        }

        _session.update {
            it?.copy(
                isVerificationWebViewOpen = false,
                step = if (it.qrBitmap != null && it.step == QrLoginStep.READY) QrLoginStep.READY else QrLoginStep.LOADING_QR,
                statusMessage = "已保存验证状态，正在同步${platformLabel(norm)}二维码与登录态…"
            )
        }

        // If verification finished on a non-login page (e.g. homepage without login), reload desktop login URL
        scope.launch(Dispatchers.Main) {
            val curUrl = wv.url.orEmpty()
            if (curUrl.isBlank() || curUrl == "about:blank") {
                wv.loadUrl(desktopLoginUrl(norm))
            }
        }
    }

    fun dismiss() {
        val norm = activePlatform
        val wv = activeWebView
        stopJobsOnly()
        if (norm != null && wv != null) {
            webViewEngine.parkWebViewInBackground(wv, norm)
        }
        activePlatform = null
        activeWebView = null
        _session.value = null
    }

    fun clearSavedGalleryMessage() {
        _session.update { it?.copy(savedToGalleryMessage = null) }
    }

    suspend fun saveCurrentQrToGallery(): String {
        val cur = _session.value ?: return "当前暂无可保存的二维码"
        val bmp = cur.qrBitmap ?: return "二维码尚未生成，请稍候"
        val msg = withContext(Dispatchers.IO) {
            saveQrBitmapToGallery(appContext, bmp, cur.platform)
        }
        _session.update { it?.copy(savedToGalleryMessage = msg) }
        return msg
    }

    private suspend fun runPollLoop(
        scope: CoroutineScope,
        normPlatform: String,
        webView: WebView,
        loginUrl: String,
        onLoginConfirmed: () -> Unit
    ) {
        val startedAtMs = System.currentTimeMillis()
        var blankRetried = false
        var tick = 0

        delay(1_100L)
        while (scope.isActive && _session.value != null && activePlatform == normPlatform) {
            tick += 1
            val currentState = _session.value ?: break
            if (currentState.step == QrLoginStep.SUCCESS) break

            val (pageUrl, rawEval) = withContext(Dispatchers.Main) {
                val u = webView.url.orEmpty()
                val probeResult = evaluateJavascriptSuspend(webView, buildQrProbeScript(normPlatform))
                u to probeResult
            }

            if (pageUrl.isNotBlank()) {
                _session.update { it?.copy(currentPageUrl = pageUrl) }
            }

            val elapsedMs = System.currentTimeMillis() - startedAtMs
            if ((pageUrl.isBlank() || pageUrl == "about:blank") && !blankRetried && elapsedMs > 4_000L) {
                blankRetried = true
                withContext(Dispatchers.Main) { webView.loadUrl(loginUrl) }
                delay(POLL_INTERVAL_MS)
                continue
            }

            val snapshot = parseQrProbeJson(rawEval, fallbackUrl = pageUrl)

            // Record XHS anonymous guest web_session fingerprint while still on /login so Settings
            // never misreports an unauthenticated guest cookie as logged in.
            if (normPlatform == "xhs" && !snapshot.loggedInDom &&
                (snapshot.status == "qr_ready" || snapshot.status == "loading" || pageUrl.contains("/login"))
            ) {
                webViewEngine.markXhsCurrentCookieAsGuest()
            }

            // 1. Check login success first (new session cookie OR verified logged-in DOM state + cookie)
            if (isFreshLoginDetected(normPlatform, snapshot.loggedInDom)) {
                markSuccess(normPlatform, onLoginConfirmed)
                break
            }

            // 2. Check verification/captcha challenge
            val effectiveChallengeUrl = snapshot.challengeUrl?.takeIf { it.startsWith("https://") }
                ?: pageUrl.takeIf { isManualVerificationUrl(normPlatform, it) }

            if (snapshot.status == "verification_required" || effectiveChallengeUrl != null) {
                val reason = snapshot.reason?.takeIf { it.isNotBlank() }
                    ?: "检测到${platformLabel(normPlatform)}安全验证，请点击下方按钮打开验证窗口完成验证"
                _session.update {
                    it?.copy(
                        step = QrLoginStep.VERIFICATION_REQUIRED,
                        challengeUrl = effectiveChallengeUrl ?: pageUrl.ifBlank { loginUrl },
                        verificationReason = reason,
                        statusMessage = reason
                    )
                }
                delay(POLL_INTERVAL_MS)
                continue
            }

            // Auto-close the interactive verification WebView ONLY if it was opened to resolve a
            // manual captcha/risk challenge and the page has now cleanly returned to a QR-ready page.
            // If the user explicitly opened 「弹出验证 / 网页窗」 from a normal QR modal, keep it open
            // until login succeeds or the user clicks 「我已完成验证，保存状态并返回」.
            if (currentState.isVerificationWebViewOpen &&
                verificationWebViewOpenedForChallenge &&
                !isManualVerificationUrl(normPlatform, pageUrl) &&
                snapshot.status == "qr_ready"
            ) {
                verificationWebViewOpenedForChallenge = false
                webViewEngine.parkWebViewInBackground(webView, normPlatform)
                _session.update {
                    it?.copy(
                        isVerificationWebViewOpen = false,
                        challengeUrl = null,
                        verificationReason = null
                    )
                }
            }

            // 3. Handle QR states
            when (snapshot.status) {
                "scanned" -> {
                    _session.update {
                        it?.copy(
                            step = QrLoginStep.SCANNED,
                            statusMessage = "已扫码！请在手机「${appDisplayName(normPlatform)}」上点击确认登录"
                        )
                    }
                }
                "expired" -> {
                    countdownJob?.cancel()
                    _session.update {
                        it?.copy(
                            step = QrLoginStep.EXPIRED,
                            remainingSeconds = 0,
                            statusMessage = "二维码已过期，点击刷新重新获取"
                        )
                    }
                }
                "qr_ready" -> {
                    val sourceKey = snapshot.qrDataUrl?.take(120) ?: snapshot.qrImageUrl
                    if (!sourceKey.isNullOrBlank() && sourceKey != lastDecodedKey) {
                        val decoded = decodeQrBitmap(
                            dataUrl = snapshot.qrDataUrl,
                            imageUrl = snapshot.qrImageUrl,
                            refererUrl = pageUrl.ifBlank { loginUrl }
                        )
                        if (decoded != null) {
                            lastDecodedKey = sourceKey
                            val firstLoad = !qrLoadedOnce
                            qrLoadedOnce = true
                            _session.update {
                                it?.copy(
                                    step = QrLoginStep.READY,
                                    qrBitmap = decoded,
                                    qrSourceKey = sourceKey,
                                    challengeUrl = null,
                                    verificationReason = null,
                                    remainingSeconds = if (firstLoad) PlatformQrLoginSession.DEFAULT_QR_TTL_SECONDS else it.remainingSeconds,
                                    statusMessage = "请使用「${appDisplayName(normPlatform)}」扫码，或保存到相册后打开 App 扫一扫"
                                )
                            }
                            if (firstLoad) {
                                startCountdown(scope, normPlatform)
                            }
                        }
                    } else if (currentState.step == QrLoginStep.LOADING_QR && currentState.qrBitmap != null) {
                        _session.update {
                            it?.copy(
                                step = QrLoginStep.READY,
                                statusMessage = "请使用「${appDisplayName(normPlatform)}」扫码，或保存到相册后打开 App 扫一扫"
                            )
                        }
                    }
                }
                else -> {
                    if (!qrLoadedOnce && elapsedMs > QR_LOAD_TIMEOUT_MS && !currentState.isVerificationWebViewOpen) {
                        _session.update {
                            it?.copy(
                                step = QrLoginStep.VERIFICATION_REQUIRED,
                                challengeUrl = pageUrl.ifBlank { loginUrl },
                                verificationReason = "未能自动提取桌面二维码（可能触发安全拦截或网络较慢），请点击打开内置验证窗口直接操作",
                                statusMessage = "自动提取二维码超时，可重试或打开内置验证窗口"
                            )
                        }
                    }
                }
            }

            delay(POLL_INTERVAL_MS)
        }
    }

    private fun startCountdown(scope: CoroutineScope, normPlatform: String) {
        countdownJob?.cancel()
        countdownJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val cur = _session.value ?: break
                if (cur.platform != normPlatform) break
                if (cur.step == QrLoginStep.SUCCESS || cur.step == QrLoginStep.EXPIRED) break
                val nextSec = (cur.remainingSeconds - 1).coerceAtLeast(0)
                if (nextSec == 0) {
                    _session.update {
                        it?.copy(
                            remainingSeconds = 0,
                            step = QrLoginStep.EXPIRED,
                            statusMessage = "二维码已过期，点击刷新重新获取"
                        )
                    }
                    break
                } else {
                    _session.update { it?.copy(remainingSeconds = nextSec) }
                }
            }
        }
    }

    private fun isFreshLoginDetected(normPlatform: String, loggedInDom: Boolean): Boolean {
        val hasRawCookiesNow = webViewEngine.hasRawAuthCookies(normPlatform)
        if (!hasRawCookiesNow) return false
        val fpNow = webViewEngine.authCookieFingerprint(normPlatform)
        val cookieChanged = fpNow.isNotEmpty() && fpNow != baselineCookieFingerprint

        return when (normPlatform) {
            // Dianping sets `dper`/`token` strictly upon real login (never anonymous guest)
            "dianping" -> (!hadCookiesBeforeStart && hasRawCookiesNow) || cookieChanged || loggedInDom
            // XHS ALWAYS issues an anonymous guest `web_session` immediately on `/login`;
            // strictly require verified logged-in DOM (left `/login`, QR modal gone, profile/loggedIn true)
            else -> loggedInDom
        }
    }

    private fun markSuccess(normPlatform: String, onLoginConfirmed: () -> Unit) {
        AppDebugLogger.i("QR", "loginConfirmed platform=$normPlatform")
        stopJobsOnly()
        if (normPlatform == "xhs") {
            webViewEngine.markXhsCurrentCookieAsVerified()
        }
        activeWebView?.let { webViewEngine.parkWebViewInBackground(it, normPlatform) }
        webViewEngine.flushCookies()
        _session.update {
            it?.copy(
                step = QrLoginStep.SUCCESS,
                isVerificationWebViewOpen = false,
                challengeUrl = null,
                verificationReason = null,
                statusMessage = "${platformLabel(normPlatform)}登录成功！会话凭证已持久化至本机沙箱"
            )
        }
        onLoginConfirmed()
    }

    private suspend fun decodeQrBitmap(
        dataUrl: String?,
        imageUrl: String?,
        refererUrl: String
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (!dataUrl.isNullOrBlank() && dataUrl.startsWith("data:image/", ignoreCase = true)) {
            val comma = dataUrl.indexOf(',')
            if (comma > 0) {
                val b64 = dataUrl.substring(comma + 1)
                val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                    if (bmp != null && bmp.width >= 60 && bmp.height >= 60) {
                        return@withContext bmp
                    }
                }
            }
        }

        val cleanUrl = imageUrl?.trim().orEmpty()
        if (cleanUrl.startsWith("https://", ignoreCase = true)) {
            val reqBuilder = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", IsolatedWebViewEngine.DESKTOP_CHROME_USER_AGENT)
                .header("Referer", refererUrl)
                .get()
            val cookie = runCatching { CookieManager.getInstance().getCookie(cleanUrl) }.getOrNull()
            if (!cookie.isNullOrBlank()) {
                reqBuilder.header("Cookie", cookie)
            }
            val bytes = runCatching {
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.bytes() else null
                }
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                if (bmp != null && bmp.width >= 60 && bmp.height >= 60) {
                    return@withContext bmp
                }
            }
        }
        null
    }

    private suspend fun evaluateJavascriptSuspend(webView: WebView, script: String): String? {
        return suspendCancellableCoroutine { cont ->
            runCatching {
                webView.evaluateJavascript(script) { value ->
                    if (cont.isActive) cont.resume(value)
                }
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun stopJobsOnly() {
        pollJob?.cancel()
        pollJob = null
        countdownJob?.cancel()
        countdownJob = null
    }

    companion object {
        private const val POLL_INTERVAL_MS = 950L
        private const val QR_LOAD_TIMEOUT_MS = 18_000L

        const val XHS_DESKTOP_LOGIN_URL = "https://www.xiaohongshu.com/login"
        const val DIANPING_DESKTOP_LOGIN_URL = "https://account.dianping.com/pclogin"

        fun normalizePlatform(platform: String): String {
            return if (platform.lowercase().startsWith("xhs")) "xhs" else "dianping"
        }

        fun desktopLoginUrl(platform: String): String {
            return if (normalizePlatform(platform) == "xhs") {
                XHS_DESKTOP_LOGIN_URL
            } else {
                DIANPING_DESKTOP_LOGIN_URL
            }
        }

        fun platformLabel(platform: String): String {
            return if (normalizePlatform(platform) == "xhs") "小红书" else "大众点评"
        }

        fun appDisplayName(platform: String): String {
            return if (normalizePlatform(platform) == "xhs") "小红书 App" else "大众点评 App"
        }

        /**
         * Distinguishes actual security/slider verification URLs from normal desktop QR login URLs
         * (`xiaohongshu.com/login` and `account.dianping.com/pclogin` are EXPECTED during QR login!).
         */
        fun isManualVerificationUrl(platform: String, url: String): Boolean {
            val low = url.lowercase().trim()
            if (low.isBlank() || low == "about:blank") return false
            if (low.startsWith("https://www.xiaohongshu.com/login") &&
                "captcha" !in low && "error_code=471" !in low && "error_code=461" !in low
            ) {
                return false
            }
            if (low.startsWith("https://account.dianping.com/pclogin") && "verify" !in low && "captcha" !in low) {
                return false
            }
            val verifyMarkers = listOf(
                "verify.meituan.com",
                "sec.xiaohongshu.com",
                "website-login/captcha",
                "spiderindefence",
                "yoda",
                "captcha",
                "verifycode",
                "slider",
                "error_code=471",
                "error_code=461"
            )
            return verifyMarkers.any { it in low }
        }

        /**
         * Detects whether an active mid-crawl `ActiveWebViewChallenge` is primarily a login prompt
         * (so the challenge card can also offer a one-tap「改用扫码登录」button).
         */
        fun isLoginChallenge(reason: String, url: String): Boolean {
            val combined = "${reason.lowercase()} ${url.lowercase()}"
            return listOf("登录", "/login", "pclogin", "smslogin", "passport", "account.dianping").any {
                it in combined
            }
        }

        /**
         * Parses `WebView.evaluateJavascript()` JSON output (handling double-encoded JSON strings).
         * Pure JVM-testable.
         */
        fun parseQrProbeJson(rawEval: String?, fallbackUrl: String = ""): QrProbeSnapshot {
            if (rawEval.isNullOrBlank() || rawEval == "null") {
                return QrProbeSnapshot(status = "loading", pageUrl = fallbackUrl)
            }
            val parsedObj: JSONObject = runCatching {
                val first = JSONTokener(rawEval.trim()).nextValue()
                when (first) {
                    is JSONObject -> first
                    is String -> JSONObject(first)
                    else -> null
                }
            }.getOrNull() ?: return QrProbeSnapshot(status = "loading", pageUrl = fallbackUrl)

            fun optNonBlank(key: String): String? {
                if (!parsedObj.has(key) || parsedObj.isNull(key)) return null
                val v = parsedObj.optString(key, "").trim()
                return if (v.isEmpty() || v == "null" || v == "undefined") null else v
            }

            return QrProbeSnapshot(
                status = optNonBlank("status") ?: "loading",
                qrDataUrl = optNonBlank("qrDataUrl"),
                qrImageUrl = optNonBlank("qrImageUrl"),
                pageUrl = optNonBlank("pageUrl") ?: fallbackUrl,
                challengeUrl = optNonBlank("challengeUrl"),
                reason = optNonBlank("reason"),
                loggedInDom = parsedObj.optBoolean("loggedInDom", false)
            )
        }

        /**
         * Single-shot read-only DOM probe for extracting desktop QR code image & status from
         * `www.xiaohongshu.com/login` or `account.dianping.com/pclogin`.
         *
         * Strictly zero `setTimeout`/`setInterval`, zero `document.cookie`/`localStorage`/`sessionStorage`.
         */
        fun buildQrProbeScript(platform: String): String {
            val isXhs = normalizePlatform(platform) == "xhs"
            return """
                (function() {
                  var IS_XHS = ${if (isXhs) "true" else "false"};
                  var href = String(location.href || '');
                  var host = String(location.hostname || '').toLowerCase();
                  var text = (document.body && document.body.innerText) ? document.body.innerText : '';

                  function isVisible(el) {
                    if (!el) return false;
                    try {
                      var st = window.getComputedStyle(el);
                      if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.05) return false;
                      var r = el.getBoundingClientRect();
                      return r.width > 12 && r.height > 12;
                    } catch (_) { return false; }
                  }

                  function imgToDataUrl(img) {
                    if (!img) return { dataUrl: '', imgUrl: '' };
                    var src = String(img.getAttribute('src') || img.currentSrc || '').trim();
                    if (src.indexOf('data:image/') === 0) {
                      return { dataUrl: src, imgUrl: '' };
                    }
                    var absUrl = '';
                    if (src.indexOf('//') === 0) absUrl = 'https:' + src;
                    else if (src.indexOf('https://') === 0) absUrl = src;
                    if (img.complete && img.naturalWidth >= 60 && img.naturalHeight >= 60) {
                      try {
                        var c = document.createElement('canvas');
                        c.width = img.naturalWidth;
                        c.height = img.naturalHeight;
                        var ctx = c.getContext('2d');
                        ctx.fillStyle = '#ffffff';
                        ctx.fillRect(0, 0, c.width, c.height);
                        ctx.drawImage(img, 0, 0);
                        var d = c.toDataURL('image/png');
                        if (d && d.indexOf('data:image/png;base64,') === 0 && d.length > 200) {
                          return { dataUrl: d, imgUrl: absUrl };
                        }
                      } catch (_) {}
                    }
                    return { dataUrl: '', imgUrl: absUrl };
                  }

                  function findQrFromDom() {
                    var imgSelectors = IS_XHS
                      ? ['img.qrcode-img', '.qrcode-img', '.qrcode img', '[class*="qrcode"] img', '[class*="qr-code"] img', 'img[alt*="二维码"]', '.login-container img', 'img[src^="data:image/"]']
                      : ['.scan-side img.qrcode-img', 'img.qrcode-img', '.scan-side img', '[class*="qrcode"] img', 'img[alt*="二维码"]'];
                    for (var i = 0; i < imgSelectors.length; i++) {
                      var imgs = document.querySelectorAll(imgSelectors[i]);
                      for (var j = 0; j < imgs.length; j++) {
                        var el = imgs[j];
                        if (!isVisible(el)) continue;
                        var r = el.getBoundingClientRect();
                        var ratio = r.width / Math.max(1, r.height);
                        if (r.width >= 70 && r.width <= 380 && ratio >= 0.7 && ratio <= 1.45) {
                          var extracted = imgToDataUrl(el);
                          if (extracted.dataUrl || extracted.imgUrl) return extracted;
                        }
                      }
                    }
                    var canvases = document.querySelectorAll('[class*="qrcode"] canvas, [class*="qr-code"] canvas, .scan-side canvas, .login-container canvas, canvas');
                    for (var k = 0; k < canvases.length; k++) {
                      var cv = canvases[k];
                      if (!isVisible(cv)) continue;
                      var cr = cv.getBoundingClientRect();
                      var cRatio = cr.width / Math.max(1, cr.height);
                      if (cv.width >= 70 && cv.height >= 70 && cr.width >= 70 && cr.width <= 380 && cRatio >= 0.75 && cRatio <= 1.35) {
                        try {
                          var cd = cv.toDataURL('image/png');
                          if (cd && cd.length > 200) return { dataUrl: cd, imgUrl: '' };
                        } catch (_) {}
                      }
                    }
                    return null;
                  }

                  // 1. Check security verification / captcha redirects or overlays first
                  var verifyFrame = document.querySelector('iframe[src*="verify"], iframe[src*="captcha"], iframe[src*="yoda"]');
                  var riskCover = !IS_XHS ? document.querySelector('.qrcode-risk-cover') : null;
                  var captchaNode = document.querySelector('.captcha-container, [class*="captcha-modal"], [class*="slider-verify"], #yodaBox');
                  var hasChallengeText = text.indexOf('拖动滑块') !== -1 || text.indexOf('向右滑动') !== -1 ||
                    text.indexOf('请完成安全验证') !== -1 || text.indexOf('人机验证') !== -1 || text.indexOf('旋转图片') !== -1;

                  if (host.indexOf('verify.') !== -1 || host.indexOf('sec.xiaohongshu') !== -1 ||
                      href.indexOf('captcha') !== -1 || href.indexOf('spiderindefence') !== -1 ||
                      isVisible(riskCover) || isVisible(captchaNode) || (verifyFrame && isVisible(verifyFrame)) || hasChallengeText) {
                    var cUrl = (verifyFrame && verifyFrame.src && verifyFrame.src.indexOf('https://') === 0) ? verifyFrame.src : href;
                    var reason = isVisible(riskCover)
                      ? '大众点评触发扫码风控拦截，请打开验证窗口完成验证或使用账号登录'
                      : (IS_XHS ? '小红书触发人机/滑块安全验证，请点击打开验证窗口完成验证' : '大众点评触发美团风控滑块验证，请点击打开验证窗口完成验证');
                    return JSON.stringify({ status: 'verification_required', pageUrl: href, challengeUrl: cUrl, reason: reason, loggedInDom: false });
                  }

                  // 2. Check logged-in DOM indicators
                  if (IS_XHS) {
                    var onLoginPath = href.indexOf('/login') !== -1;
                    var hasLoginModal = isVisible(document.querySelector('.login-modal, .login-container, [class*="login-modal"], img.qrcode-img'));
                    var stLogged = false;
                    try {
                      var st = window.__INITIAL_STATE__;
                      var usr = st && st.user ? (st.user._rawValue || st.user.value || st.user) : null;
                      stLogged = !!(usr && (usr.loggedIn === true || (usr.userInfo && usr.userInfo.userId)));
                    } catch (_) {}
                    var domProfile = !!document.querySelector('a[href*="/user/profile/"], .side-bar .user.side-bar-component img');
                    if (!onLoginPath && !hasLoginModal && (stLogged || domProfile)) {
                      return JSON.stringify({ status: 'logged_in', pageUrl: href, loggedInDom: true });
                    }
                  } else {
                    var onDpLogin = host.indexOf('account.dianping') !== -1 || href.indexOf('pclogin') !== -1 || href.indexOf('mlogin') !== -1;
                    if (!onDpLogin && (host.indexOf('dianping.com') !== -1)) {
                      return JSON.stringify({ status: 'logged_in', pageUrl: href, loggedInDom: true });
                    }
                  }

                  // 3. Check expired & scanned states
                  var dpInvalid = !IS_XHS ? document.querySelector('.qrcode-invalid-cover') : null;
                  if (isVisible(dpInvalid) || text.indexOf('二维码已失效') !== -1 || text.indexOf('二维码已过期') !== -1) {
                    return JSON.stringify({ status: 'expired', pageUrl: href, loggedInDom: false });
                  }
                  if (text.indexOf('已扫码') !== -1 || text.indexOf('扫描成功') !== -1 || text.indexOf('请在手机上确认') !== -1 || text.indexOf('请在手机确认') !== -1) {
                    return JSON.stringify({ status: 'scanned', pageUrl: href, loggedInDom: false });
                  }

                  // 4. Extract visible QR code image
                  var qr = findQrFromDom();
                  if (qr && (qr.dataUrl || qr.imgUrl)) {
                    return JSON.stringify({
                      status: 'qr_ready',
                      qrDataUrl: qr.dataUrl,
                      qrImageUrl: qr.imgUrl,
                      pageUrl: href,
                      loggedInDom: false
                    });
                  }

                  // 5. Gently trigger login modal or QR tab switch at most once if page defaulted to explore/SMS tab
                  if (IS_XHS && !window.__FA_XHS_LOGIN_CLICKED) {
                    var loginBtn = document.querySelector('#login-btn, .login-btn, button[class*="login"]');
                    if (isVisible(loginBtn)) {
                      window.__FA_XHS_LOGIN_CLICKED = true;
                      try { loginBtn.click(); } catch (_) {}
                    }
                  }
                  if (!window.__FA_QR_SWITCH_CLICKED) {
                    var qrSwitch = document.querySelector('.qrcode-switch, .icon-qrcode, [class*="qr-switch"], [class*="scan-switch"]');
                    if (isVisible(qrSwitch)) {
                      window.__FA_QR_SWITCH_CLICKED = true;
                      try { qrSwitch.click(); } catch (_) {}
                    }
                  }

                  return JSON.stringify({ status: 'loading', pageUrl: href, loggedInDom: false });
                })();
            """.trimIndent()
        }

        /**
         * Saves a crisp white-bordered PNG of the login QR code to `Pictures/WhereIn` using
         * scoped `MediaStore` (zero runtime storage permissions on Android 10–15).
         */
        fun saveQrBitmapToGallery(context: Context, qrBitmap: Bitmap, platform: String): String {
            return runCatching {
                val outSize = 640
                val pad = 56
                val padded = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(padded)
                canvas.drawColor(Color.WHITE)
                val dst = Rect(pad, pad, outSize - pad, outSize - pad)
                canvas.drawBitmap(qrBitmap, null, dst, null)

                val fileName = "wherein_${normalizePlatform(platform)}_qr_${System.currentTimeMillis()}.png"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/WhereIn")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return "保存相册失败，请直接截图扫码"
                resolver.openOutputStream(uri)?.use { os ->
                    padded.compress(Bitmap.CompressFormat.PNG, 100, os)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                padded.recycle()
                "二维码已保存至相册 Pictures/WhereIn，打开${appDisplayName(platform)}扫一扫→相册即可"
            }.getOrElse {
                "保存失败，可直接手机截图后用${appDisplayName(platform)}扫一扫"
            }
        }

        private fun defaultQrHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
