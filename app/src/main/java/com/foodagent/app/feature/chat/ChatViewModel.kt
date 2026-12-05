package com.foodagent.app.feature.chat

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.foodagent.app.BuildConfig
import com.foodagent.app.core.agent.AgentForegroundNotifier
import com.foodagent.app.core.agent.AgentForegroundService
import com.foodagent.app.core.agent.AgentTurnRequest
import com.foodagent.app.core.agent.AndroidAgentForegroundNotifier
import com.foodagent.app.core.agent.AppDebugLogger
import com.foodagent.app.core.agent.DebugLogStats
import com.foodagent.app.core.agent.DiagnosticReportStore
import com.foodagent.app.core.agent.OnDeviceAgentEngine
import com.foodagent.app.core.agent.OpenAiCompatibleLlmClient
import com.foodagent.app.core.edge.ActiveWebViewChallenge
import com.foodagent.app.core.edge.IsolatedWebViewEngine
import com.foodagent.app.core.edge.PlatformQrLoginController
import com.foodagent.app.core.edge.PlatformQrLoginSession
import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.CacheStats
import com.foodagent.app.core.model.ChatMessage
import com.foodagent.app.core.model.DiagnosticItem
import com.foodagent.app.core.model.DiagnosticStatus
import com.foodagent.app.core.model.HotelCandidate
import com.foodagent.app.core.model.MessageRole
import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.PlatformLoginState
import com.foodagent.app.core.model.RestaurantCard
import com.foodagent.app.core.model.SessionThread
import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.core.model.SpatialMarker
import com.foodagent.app.core.model.SubTaskItem
import com.foodagent.app.core.model.ToolStep
import com.foodagent.app.core.model.ToolStepStatus
import com.foodagent.app.core.model.TurnMemorySummary
import com.foodagent.app.core.model.TurnTokenUsage
import com.foodagent.app.core.network.JsonMappers
import com.foodagent.app.core.network.JsonMappers.optCleanString
import com.foodagent.app.core.network.SseFrame
import com.foodagent.app.core.storage.LocalAgentDatabase
import com.foodagent.app.core.storage.LocalRepository
import com.foodagent.app.core.storage.SecretKeyStore
import com.foodagent.app.core.tools.CoordTransform
import com.foodagent.app.core.tools.OnDeviceToolRegistry
import com.foodagent.app.core.update.ApkDownloadOutcome
import com.foodagent.app.core.update.ApkInstallLaunchOutcome
import com.foodagent.app.core.update.ApkInstaller
import com.foodagent.app.core.update.GithubReleaseInfo
import com.foodagent.app.core.update.GithubReleaseUpdater
import com.foodagent.app.core.update.UpdateCheckResult
import com.foodagent.app.feature.spatial.SpatialMarkerHelper
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID
import kotlin.coroutines.resume

sealed interface UndoBannerEvent {
    data class ArchivedSession(val sessionId: String, val title: String) : UndoBannerEvent
    data class RemovedPin(val shop: PinnedShop) : UndoBannerEvent
}

enum class AppUpdateStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    NO_RELEASES,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    ERROR
}

data class AppUpdateUiState(
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val gitSha: String = BuildConfig.GIT_SHA,
    val repoOwner: String = BuildConfig.GITHUB_OWNER,
    val repoName: String = BuildConfig.GITHUB_REPO,
    val status: AppUpdateStatus = AppUpdateStatus.IDLE,
    val latestRelease: GithubReleaseInfo? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedApkPath: String? = null,
    val verifiedSha256: Boolean = false,
    val statusMessage: String = "点击检查 GitHub Releases 最新版本",
    val lastCheckedAtMs: Long? = null
) {
    val hasUpdateBadge: Boolean
        get() = status == AppUpdateStatus.UPDATE_AVAILABLE || status == AppUpdateStatus.READY_TO_INSTALL
}

data class ChatUiState(
    val isInitialized: Boolean = false,
    val config: AppConfig = AppConfig(),
    val hasLlmApiKey: Boolean = false,
    val llmApiKeyMasked: String = "未配置",
    val hasAmapApiKey: Boolean = false,
    val amapApiKeyMasked: String = "未配置",
    val isKeyStorePersistentEncrypted: Boolean = true,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val xhsLoginState: PlatformLoginState = PlatformLoginState(
        platform = "xhs",
        hasSessionCookies = false,
        statusLabel = "未检测到本机登录态"
    ),
    val dianpingLoginState: PlatformLoginState = PlatformLoginState(
        platform = "dianping",
        hasSessionCookies = false,
        statusLabel = "未检测到本机登录态"
    ),
    val diagnostics: List<DiagnosticItem> = defaultDiagnostics(),
    val isRunningDiagnostics: Boolean = false,
    val cacheStats: CacheStats = CacheStats(),
    val hasDiagnosticReport: Boolean = false,
    val debugLogStats: DebugLogStats = DebugLogStats(),
    val sessions: List<SessionThread> = emptyList(),
    val activeSessionId: String = newDraftId(),
    val isViewingArchivedSession: Boolean = false,
    val activeTurnMemories: List<TurnMemorySummary> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val isStreaming: Boolean = false,
    val pinnedShops: List<PinnedShop> = emptyList(),
    val attachPinboardOnSend: Boolean = true,
    val inspectingShop: RestaurantCard? = null,
    val mapUserLocationGcj02: Pair<Double, Double>? = null,
    val gpsNotice: String? = null,
    val statusNotice: String? = null,
    val undoEvent: UndoBannerEvent? = null,
    val appUpdate: AppUpdateUiState = AppUpdateUiState()
) {
    val activeSessions: List<SessionThread>
        get() = sessions.filter { !it.isArchived }.sortedByDescending { it.updatedAt }

    val archivedSessions: List<SessionThread>
        get() = sessions.filter { it.isArchived }.sortedByDescending { it.archivedAt ?: it.updatedAt }

    val pinnedHotel: PinnedShop?
        get() = pinnedShops.firstOrNull { it.isHotel }

    val pinnedRestaurants: List<PinnedShop>
        get() = pinnedShops.filterNot { it.isHotel }

    companion object {
        fun newDraftId(): String = "draft_${UUID.randomUUID().toString().take(8)}"

        fun newSessionId(): String = "sess_${UUID.randomUUID().toString().replace("-", "").take(12)}"

        fun defaultDiagnostics(): List<DiagnosticItem> = listOf(
            DiagnosticItem(id = "llm", title = "大模型与工具调用", status = DiagnosticStatus.IDLE, message = "点击下方按钮检测 Key、模型与 tool_calls"),
            DiagnosticItem(id = "amap", title = "高德 Web 服务", status = DiagnosticStatus.IDLE, message = "点击检测高德 Key 类型与天气接口"),
            DiagnosticItem(id = "ctrip", title = "携程酒店数据源", status = DiagnosticStatus.IDLE, message = "免 Key · 点击检测城市接口连通性"),
            DiagnosticItem(id = "xhs_dianping", title = "小红书 / 大众点评登录态", status = DiagnosticStatus.IDLE, message = "本机 WebView 沙箱 Cookie 状态")
        )
    }
}

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repo = LocalRepository(appContext)
    private val secretKeyStore = SecretKeyStore(appContext)
    private val agentDb = LocalAgentDatabase(appContext)
    private val webViewEngine = IsolatedWebViewEngine(appContext)
    private val qrLoginController = PlatformQrLoginController(appContext, webViewEngine)
    private val toolRegistry = OnDeviceToolRegistry.createDefault(
        cacheStore = agentDb,
        secretKeyStore = secretKeyStore,
        webViewEngine = webViewEngine
    )
    private val llmClient = OpenAiCompatibleLlmClient(secretKeyStore = secretKeyStore)
    private val diagnosticStore = DiagnosticReportStore(secretRedactor = { secretKeyStore.redact(it) })
    private val releaseUpdater = GithubReleaseUpdater(
        owner = BuildConfig.GITHUB_OWNER,
        repo = BuildConfig.GITHUB_REPO
    )
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null

    private val foregroundNotifier: AgentForegroundNotifier = AndroidAgentForegroundNotifier(
        context = appContext,
        isAppInForegroundProvider = { webViewEngine.isAppInForeground.value }
    )

    private val agentEngine = OnDeviceAgentEngine(
        llmClient = llmClient,
        toolExecutor = toolRegistry,
        shopProfileSink = { records ->
            withContext(Dispatchers.IO) {
                agentDb.upsertShopProfiles(records)
            }
        },
        diagnosticStore = diagnosticStore,
        webViewStopper = { webViewEngine.stopActiveLoading() },
        foregroundNotifier = foregroundNotifier
    )

    val activeChallenge: StateFlow<ActiveWebViewChallenge?> = webViewEngine.activeChallenge
    val qrLoginSession: StateFlow<PlatformQrLoginSession?> = qrLoginController.session

    private val _uiState = MutableStateFlow(
        ChatUiState(isKeyStorePersistentEncrypted = secretKeyStore.isPersistentEncrypted)
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var activeStreamJob: Job? = null

    init {
        AgentForegroundService.onStopRequested = {
            stopStreaming()
        }

        viewModelScope.launch {
            val loadedConfig = repo.loadConfig()
            AppDebugLogger.init(
                appContext = appContext,
                secretRedactor = { secretKeyStore.redact(it) },
                initialEnabled = loadedConfig.debugModeEnabled
            )
            val loadedPins = repo.loadPinnedShops()
            val loadedSessions = repo.loadAllSessions()
            val stats = withContext(Dispatchers.IO) { agentDb.getCacheStats() }
            val xhsState = toolRegistry.checkWebViewLoginState("xhs")
            val dpState = toolRegistry.checkWebViewLoginState("dianping")
            val ignoringBattery = isIgnoringBatteryOptimizations()

            _uiState.update {
                it.copy(
                    isInitialized = true,
                    config = loadedConfig,
                    hasLlmApiKey = secretKeyStore.hasLlmApiKey(),
                    llmApiKeyMasked = secretKeyStore.maskForUiDisplay(secretKeyStore.getLlmApiKey()),
                    hasAmapApiKey = secretKeyStore.hasAmapApiKey(),
                    amapApiKeyMasked = secretKeyStore.maskForUiDisplay(secretKeyStore.getAmapApiKey()),
                    isKeyStorePersistentEncrypted = secretKeyStore.isPersistentEncrypted,
                    isIgnoringBatteryOptimizations = ignoringBattery,
                    xhsLoginState = xhsState,
                    dianpingLoginState = dpState,
                    cacheStats = stats,
                    hasDiagnosticReport = diagnosticStore.hasReport(),
                    debugLogStats = AppDebugLogger.stats(),
                    pinnedShops = loadedPins,
                    sessions = loadedSessions
                )
            }
            // Non-intrusive silent GitHub Release check shortly after startup
            delay(2_500L)
            checkForAppUpdate(silent = true)
        }
    }

    fun repositoryUrl(): String = releaseUpdater.repositoryUrl()
    fun releasesPageUrl(): String = releaseUpdater.releasesPageUrl()
    fun changelogUrl(): String = releaseUpdater.changelogUrl()

    fun checkForAppUpdate(silent: Boolean = false) {
        val curStatus = _uiState.value.appUpdate.status
        if (curStatus == AppUpdateStatus.CHECKING || curStatus == AppUpdateStatus.DOWNLOADING || curStatus == AppUpdateStatus.VERIFYING) {
            return
        }
        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch {
            if (!silent) {
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            status = AppUpdateStatus.CHECKING,
                            statusMessage = "正在从 GitHub 获取最新发布版本…"
                        )
                    )
                }
            }
            val result = releaseUpdater.checkLatestRelease(BuildConfig.VERSION_NAME)
            val nowMs = System.currentTimeMillis()
            _uiState.update { state ->
                val prev = state.appUpdate
                val next = when (result) {
                    is UpdateCheckResult.UpdateAvailable -> prev.copy(
                        status = AppUpdateStatus.UPDATE_AVAILABLE,
                        latestRelease = result.release,
                        downloadedBytes = 0L,
                        totalBytes = result.release.apkSizeBytes,
                        downloadedApkPath = null,
                        verifiedSha256 = false,
                        statusMessage = "发现新版本 ${result.release.tagName}（发布于 ${result.release.publishedAt.ifBlank { "最新" }}）",
                        lastCheckedAtMs = nowMs
                    )
                    is UpdateCheckResult.UpToDate -> {
                        if (silent && prev.status == AppUpdateStatus.IDLE) {
                            prev.copy(
                                status = AppUpdateStatus.UP_TO_DATE,
                                latestRelease = result.latestRelease,
                                statusMessage = "当前已是最新版本 (${result.latestRelease.tagName})",
                                lastCheckedAtMs = nowMs
                            )
                        } else {
                            prev.copy(
                                status = AppUpdateStatus.UP_TO_DATE,
                                latestRelease = result.latestRelease,
                                statusMessage = "当前已是最新版本（GitHub 最新为 ${result.latestRelease.tagName}）",
                                lastCheckedAtMs = nowMs
                            )
                        }
                    }
                    UpdateCheckResult.NoReleasesPublished -> {
                        if (silent) prev else prev.copy(
                            status = AppUpdateStatus.NO_RELEASES,
                            statusMessage = "仓库暂未发布正式 GitHub Release，打 Tag（如 v1.3.0）后将自动触发 CI 发布。",
                            lastCheckedAtMs = nowMs
                        )
                    }
                    is UpdateCheckResult.Error -> {
                        if (silent) prev else prev.copy(
                            status = AppUpdateStatus.ERROR,
                            statusMessage = result.message,
                            lastCheckedAtMs = nowMs
                        )
                    }
                }
                state.copy(appUpdate = next)
            }
        }
    }

    fun startDownloadLatestApk() {
        val release = _uiState.value.appUpdate.latestRelease ?: return
        if (_uiState.value.appUpdate.status == AppUpdateStatus.DOWNLOADING) return
        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    appUpdate = it.appUpdate.copy(
                        status = AppUpdateStatus.DOWNLOADING,
                        downloadedBytes = 0L,
                        totalBytes = release.apkSizeBytes,
                        statusMessage = "正在下载 ${release.apkName ?: release.tagName}…"
                    )
                )
            }
            val updatesDir = File(appContext.cacheDir, "updates")
            val outcome = releaseUpdater.downloadAndVerifyApk(
                release = release,
                updatesDir = updatesDir,
                currentVersionName = BuildConfig.VERSION_NAME,
                onProgress = { dl, total ->
                    _uiState.update { state ->
                        state.copy(
                            appUpdate = state.appUpdate.copy(
                                status = AppUpdateStatus.DOWNLOADING,
                                downloadedBytes = dl,
                                totalBytes = total
                            )
                        )
                    }
                },
                onVerifying = {
                    _uiState.update { state ->
                        state.copy(
                            appUpdate = state.appUpdate.copy(
                                status = AppUpdateStatus.VERIFYING,
                                statusMessage = "下载完成，正在校验 SHA-256 完整性…"
                            )
                        )
                    }
                }
            )

            _uiState.update { state ->
                val next = when (outcome) {
                    is ApkDownloadOutcome.Ready -> state.appUpdate.copy(
                        status = AppUpdateStatus.READY_TO_INSTALL,
                        downloadedApkPath = outcome.apkFile.absolutePath,
                        verifiedSha256 = outcome.verifiedSha256,
                        statusMessage = if (outcome.verifiedSha256) {
                            "安装包已就绪并通过 SHA-256 校验，点击立即安装"
                        } else {
                            "安装包已下载就绪，点击立即安装"
                        }
                    )
                    is ApkDownloadOutcome.Failed -> state.appUpdate.copy(
                        status = AppUpdateStatus.ERROR,
                        statusMessage = outcome.message
                    )
                }
                state.copy(appUpdate = next)
            }
        }
    }

    fun cancelApkDownload() {
        releaseUpdater.cancelActiveDownload()
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiState.update { state ->
            val hasRel = state.appUpdate.latestRelease != null
            state.copy(
                appUpdate = state.appUpdate.copy(
                    status = if (hasRel) AppUpdateStatus.UPDATE_AVAILABLE else AppUpdateStatus.IDLE,
                    downloadedBytes = 0L,
                    statusMessage = "已取消下载"
                )
            )
        }
    }

    fun installDownloadedApk(hostContext: Context): ApkInstallLaunchOutcome {
        val path = _uiState.value.appUpdate.downloadedApkPath ?: return ApkInstallLaunchOutcome.FILE_MISSING
        return ApkInstaller.launchApkInstall(hostContext, File(path))
    }

    fun openUnknownSourcesSettings(hostContext: Context) {
        ApkInstaller.openUnknownSourcesSettings(hostContext)
    }

    fun onAppForegroundChanged(isForeground: Boolean) {
        webViewEngine.setAppForeground(isForeground)
        if (isForeground) {
            AgentForegroundService.clearAttentionNotifications(appContext)
            refreshPlatformLoginStates()
            _uiState.update { it.copy(isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations()) }
        }
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isIgnoringBatteryOptimizations(appContext.packageName) }.getOrDefault(false)
    }

    @SuppressLint("BatteryLife")
    fun openBatteryOptimizationSettings(hostContext: Context) {
        val pkgUri = Uri.parse("package:${appContext.packageName}")
        val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri).apply {
            if (hostContext !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val openedDirect = runCatching {
            hostContext.startActivity(directIntent)
            true
        }.getOrDefault(false)

        if (!openedDirect) {
            val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                if (hostContext !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            val openedList = runCatching {
                hostContext.startActivity(listIntent)
                true
            }.getOrDefault(false)
            if (!openedList) {
                val appDetailIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).apply {
                    if (hostContext !is android.app.Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                runCatching { hostContext.startActivity(appDetailIntent) }
            }
        }
    }

    fun refreshSettingsPanelState() {
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) { agentDb.getCacheStats() }
            val xhsState = toolRegistry.checkWebViewLoginState("xhs")
            val dpState = toolRegistry.checkWebViewLoginState("dianping")
            val ignoringBattery = isIgnoringBatteryOptimizations()
            _uiState.update {
                it.copy(
                    hasLlmApiKey = secretKeyStore.hasLlmApiKey(),
                    llmApiKeyMasked = secretKeyStore.maskForUiDisplay(secretKeyStore.getLlmApiKey()),
                    hasAmapApiKey = secretKeyStore.hasAmapApiKey(),
                    amapApiKeyMasked = secretKeyStore.maskForUiDisplay(secretKeyStore.getAmapApiKey()),
                    isKeyStorePersistentEncrypted = secretKeyStore.isPersistentEncrypted,
                    isIgnoringBatteryOptimizations = ignoringBattery,
                    xhsLoginState = xhsState,
                    dianpingLoginState = dpState,
                    cacheStats = stats,
                    hasDiagnosticReport = diagnosticStore.hasReport(),
                    debugLogStats = AppDebugLogger.stats()
                )
            }
        }
    }

    private fun refreshPlatformLoginStates() {
        val xhsState = toolRegistry.checkWebViewLoginState("xhs")
        val dpState = toolRegistry.checkWebViewLoginState("dianping")
        _uiState.update {
            it.copy(
                xhsLoginState = xhsState,
                dianpingLoginState = dpState
            )
        }
    }

    fun saveAllSettings(
        nextConfig: AppConfig,
        llmApiKeyInput: String? = null,
        amapApiKeyInput: String? = null
    ) {
        val sanitizedUrl = nextConfig.llmBaseUrl.trim().removeSuffix("/")
            .ifEmpty { AppConfig.DEFAULT_LLM_BASE_URL }
        val sanitized = nextConfig.copy(
            llmBaseUrl = sanitizedUrl,
            llmModel = nextConfig.llmModel.trim().ifEmpty { AppConfig.DEFAULT_LLM_MODEL },
            temperature = nextConfig.temperature.coerceIn(0.0, 2.0),
            maxRounds = nextConfig.maxRounds.coerceIn(1, 20),
            maxInputTokens = nextConfig.maxInputTokens.coerceIn(8_000, 1_000_000),
            runTimeoutSec = nextConfig.runTimeoutSec.coerceIn(30, 900),
            dailyWebViewQuota = nextConfig.dailyWebViewQuota.coerceAtLeast(0),
            webViewCooldownMs = nextConfig.webViewCooldownMs.coerceIn(0L, 10_000L),
            userPreferences = nextConfig.userPreferences.trim(),
            inputPricePer1MTokensYuan = nextConfig.inputPricePer1MTokensYuan?.takeIf { it >= 0.0 },
            outputPricePer1MTokensYuan = nextConfig.outputPricePer1MTokensYuan?.takeIf { it >= 0.0 }
        )

        if (!llmApiKeyInput.isNullOrBlank()) {
            secretKeyStore.setLlmApiKey(llmApiKeyInput)
        }
        if (!amapApiKeyInput.isNullOrBlank()) {
            secretKeyStore.setAmapApiKey(amapApiKeyInput)
        }

        // Update UI state synchronously BEFORE launching disk IO so immediate callers
        // such as `runAllDiagnostics()` always read the freshly saved config and key state.
        AppDebugLogger.setEnabled(sanitized.debugModeEnabled)
        _uiState.update {
            it.copy(
                config = sanitized,
                hasLlmApiKey = secretKeyStore.hasLlmApiKey(),
                llmApiKeyMasked = secretKeyStore.maskForUiDisplay(secretKeyStore.getLlmApiKey()),
                hasAmapApiKey = secretKeyStore.hasAmapApiKey(),
                amapApiKeyMasked = secretKeyStore.maskForUiDisplay(secretKeyStore.getAmapApiKey()),
                debugLogStats = AppDebugLogger.stats(),
                gpsNotice = null,
                statusNotice = null
            )
        }

        viewModelScope.launch {
            repo.saveConfig(sanitized)
            val stats = withContext(Dispatchers.IO) { agentDb.getCacheStats() }
            _uiState.update { it.copy(cacheStats = stats) }
        }
    }

    fun clearLlmApiKey() {
        secretKeyStore.setLlmApiKey("")
        _uiState.update {
            it.copy(
                hasLlmApiKey = false,
                llmApiKeyMasked = "未配置"
            )
        }
    }

    fun clearAmapApiKey() {
        secretKeyStore.setAmapApiKey("")
        _uiState.update {
            it.copy(
                hasAmapApiKey = false,
                amapApiKeyMasked = "未配置"
            )
        }
    }

    fun updateDataSourceToggles(
        enableXhs: Boolean? = null,
        enableDianping: Boolean? = null,
        enableCtrip: Boolean? = null,
        enableAmap: Boolean? = null,
        attachRequestGpsOnce: Boolean? = null
    ) {
        viewModelScope.launch {
            val cur = _uiState.value.config
            val next = cur.copy(
                enableXhs = enableXhs ?: cur.enableXhs,
                enableDianping = enableDianping ?: cur.enableDianping,
                enableCtrip = enableCtrip ?: cur.enableCtrip,
                enableAmap = enableAmap ?: cur.enableAmap,
                attachRequestGpsOnce = attachRequestGpsOnce ?: cur.attachRequestGpsOnce
            )
            repo.saveConfig(next)
            _uiState.update { it.copy(config = next, gpsNotice = null) }
        }
    }

    fun runAllDiagnostics() {
        if (_uiState.value.isRunningDiagnostics) return
        val cfg = _uiState.value.config
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunningDiagnostics = true,
                    diagnostics = listOf(
                        DiagnosticItem("llm", "大模型与工具调用", DiagnosticStatus.CHECKING, "正在验证 Key、模型名与 tool_calls…"),
                        DiagnosticItem("amap", "高德 Web 服务", DiagnosticStatus.CHECKING, "正在测试天气接口与 Key 类型…"),
                        DiagnosticItem("ctrip", "携程酒店数据源", DiagnosticStatus.CHECKING, "正在探测携程城市关键词接口…"),
                        DiagnosticItem("xhs_dianping", "小红书 / 大众点评登录态", DiagnosticStatus.CHECKING, "正在检查本机 WebView 沙箱登录态…")
                    )
                )
            }

            val results = coroutineScope {
                val llmDeferred = async(Dispatchers.IO) {
                    runCatching { agentEngine.probeLlm(cfg) }.getOrElse { err ->
                        DiagnosticItem(
                            id = "llm",
                            title = "大模型与工具调用",
                            status = DiagnosticStatus.ERROR,
                            message = secretKeyStore.redact(err.message ?: "检测失败")
                        )
                    }
                }
                val amapDeferred = async(Dispatchers.IO) {
                    runCatching { toolRegistry.probeAmap() }.getOrElse { err ->
                        DiagnosticItem(
                            id = "amap",
                            title = "高德 Web 服务",
                            status = DiagnosticStatus.ERROR,
                            message = secretKeyStore.redact(err.message ?: "高德检测异常")
                        )
                    }
                }
                val ctripDeferred = async(Dispatchers.IO) {
                    runCatching { toolRegistry.probeCtrip() }.getOrElse { err ->
                        DiagnosticItem(
                            id = "ctrip",
                            title = "携程酒店数据源",
                            status = DiagnosticStatus.ERROR,
                            message = secretKeyStore.redact(err.message ?: "携程检测异常")
                        )
                    }
                }
                val webViewDeferred = async(Dispatchers.Main) {
                    val xhs = toolRegistry.checkWebViewLoginState("xhs")
                    val dp = toolRegistry.checkWebViewLoginState("dianping")
                    val status = when {
                        xhs.hasSessionCookies && dp.hasSessionCookies -> DiagnosticStatus.OK
                        xhs.hasSessionCookies || dp.hasSessionCookies -> DiagnosticStatus.WARN
                        else -> DiagnosticStatus.WARN
                    }
                    val item = DiagnosticItem(
                        id = "xhs_dianping",
                        title = "小红书 / 大众点评登录态",
                        status = status,
                        message = "小红书：${xhs.statusLabel} ｜ 大众点评：${dp.statusLabel}"
                    )
                    Triple(item, xhs, dp)
                }

                val (webDiag, xhsState, dpState) = webViewDeferred.await()
                val diagList = listOf(
                    llmDeferred.await(),
                    amapDeferred.await(),
                    ctripDeferred.await(),
                    webDiag
                )
                Triple(diagList, xhsState, dpState)
            }

            results.first.forEach { d ->
                AppDebugLogger.i("DIAG", "${d.id}=${d.status} msg=${d.message}")
            }
            val stats = withContext(Dispatchers.IO) { agentDb.getCacheStats() }
            _uiState.update {
                it.copy(
                    isRunningDiagnostics = false,
                    diagnostics = results.first,
                    xhsLoginState = results.second,
                    dianpingLoginState = results.third,
                    cacheStats = stats,
                    debugLogStats = AppDebugLogger.stats()
                )
            }
        }
    }

    fun clearToolCache() {
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) {
                agentDb.clearToolCache()
                agentDb.getCacheStats()
            }
            _uiState.update {
                it.copy(
                    cacheStats = stats,
                    statusNotice = "已清空本地工具缓存（保留历史店铺档案与预选车）"
                )
            }
        }
    }

    fun clearAllCaches() {
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) {
                agentDb.clearAllCaches()
                agentDb.getCacheStats()
            }
            _uiState.update {
                it.copy(
                    cacheStats = stats,
                    statusNotice = "已清空全部本地工具缓存与历史店铺档案"
                )
            }
        }
    }

    fun getSanitizedDiagnosticReportForCopy(): String {
        return secretKeyStore.redact(diagnosticStore.getLatestSanitizedReport())
    }

    fun setDebugModeEnabled(enabled: Boolean) {
        val next = _uiState.value.config.copy(debugModeEnabled = enabled)
        AppDebugLogger.setEnabled(enabled)
        _uiState.update {
            it.copy(
                config = next,
                debugLogStats = AppDebugLogger.stats()
            )
        }
        viewModelScope.launch {
            repo.saveConfig(next)
        }
    }

    fun clearDebugLogs() {
        AppDebugLogger.clear()
        _uiState.update { it.copy(debugLogStats = AppDebugLogger.stats()) }
    }

    fun getDebugLogTextForViewer(filter: String): String {
        return when (filter) {
            "REPORT" -> getSanitizedDiagnosticReportForCopy()
            "ERROR" -> AppDebugLogger.formatForViewer(categoryFilter = null, errorsOnly = true)
            "ALL" -> AppDebugLogger.formatForViewer(categoryFilter = null, errorsOnly = false)
            else -> AppDebugLogger.formatForViewer(categoryFilter = filter, errorsOnly = false)
        }
    }

    fun suggestedDebugLogFilename(): String = AppDebugLogger.suggestedExportFilename()

    fun shareFullDebugLogs(hostContext: Context, onFeedback: (String) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bundle = buildFullDebugBundleSync()
                    val file = AppDebugLogger.writeExportBundleToCache(appContext, bundle)
                    file to bundle.length
                }
            }
            _uiState.update { it.copy(debugLogStats = AppDebugLogger.stats()) }
            result.onSuccess { (file, chars) ->
                val launched = AppDebugLogger.shareExportedFile(hostContext, file)
                val kb = String.format(java.util.Locale.US, "%.1f", file.length() / 1024.0)
                onFeedback(
                    if (launched) {
                        "已生成脱敏日志包（$kb KB / $chars 字），请在分享面板选择微信或文件保存"
                    } else {
                        "日志已写入 ${file.name}（$kb KB），但系统分享面板未能唤起，可点「保存到手机」"
                    }
                )
            }.onFailure { err ->
                AppDebugLogger.e("DEBUG", "shareFullDebugLogs failed", err)
                onFeedback("导出日志失败：${err.message?.take(60) ?: "未知异常"}")
            }
        }
    }

    fun saveFullDebugLogsToUri(uri: Uri, onFeedback: (String) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bundle = buildFullDebugBundleSync()
                    val bytes = bundle.toByteArray(Charsets.UTF_8)
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: error("无法打开目标文件输出流")
                    bytes.size
                }
            }
            _uiState.update { it.copy(debugLogStats = AppDebugLogger.stats()) }
            result.onSuccess { sizeBytes ->
                val kb = String.format(java.util.Locale.US, "%.1f", sizeBytes / 1024.0)
                onFeedback("已保存完整脱敏调试日志到手机（$kb KB），可直接发送给我排查问题")
            }.onFailure { err ->
                AppDebugLogger.e("DEBUG", "saveFullDebugLogsToUri failed", err)
                onFeedback("保存日志失败：${err.message?.take(60) ?: "未知异常"}")
            }
        }
    }

    private fun buildFullDebugBundleSync(): String {
        val state = _uiState.value
        val stats = runCatching { agentDb.getCacheStats() }.getOrDefault(state.cacheStats)
        return AppDebugLogger.buildFullDiagnosticBundle(
            context = appContext,
            config = state.config,
            hasLlmKey = state.hasLlmApiKey,
            llmKeyMasked = state.llmApiKeyMasked,
            hasAmapKey = state.hasAmapApiKey,
            amapKeyMasked = state.amapApiKeyMasked,
            isKeyStoreEncrypted = state.isKeyStorePersistentEncrypted,
            isIgnoringBattery = state.isIgnoringBatteryOptimizations,
            xhsLogin = state.xhsLoginState,
            dianpingLogin = state.dianpingLoginState,
            cacheStats = stats,
            diagnosticStore = diagnosticStore,
            activeSessionId = state.activeSessionId,
            messages = state.messages,
            includeProcessLogcat = true
        )
    }

    fun dismissStatusNotice() {
        _uiState.update { it.copy(statusNotice = null, gpsNotice = null) }
    }

    fun openPlatformChallengePreview(platform: String) {
        openPlatformQrLogin(platform)
    }

    fun openPlatformQrLogin(platform: String) {
        val norm = PlatformQrLoginController.normalizePlatform(platform)
        val started = qrLoginController.start(
            scope = viewModelScope,
            platform = norm,
            onLoginConfirmed = { handleQrLoginConfirmed(norm) }
        )
        if (!started) {
            _uiState.update {
                it.copy(statusNotice = "小红书正在执行端侧采集，请先在验证窗口完成或等待当前步骤结束")
            }
        }
    }

    fun refreshPlatformQrLogin() {
        val norm = qrLoginSession.value?.platform ?: return
        qrLoginController.refreshQr(
            scope = viewModelScope,
            onLoginConfirmed = { handleQrLoginConfirmed(norm) }
        )
    }

    fun openQrVerificationWebView() {
        qrLoginController.openVerificationWebView(viewModelScope)
    }

    fun reloadQrVerificationWebView() {
        qrLoginController.reloadVerificationWebView(viewModelScope)
    }

    fun finishQrVerificationWebViewAndResume() {
        val norm = qrLoginSession.value?.platform ?: return
        qrLoginController.finishVerificationWebViewAndResume(
            scope = viewModelScope,
            onLoginConfirmed = { handleQrLoginConfirmed(norm) }
        )
        scheduleLoginStateRefresh()
    }

    fun saveActiveQrToGallery() {
        viewModelScope.launch {
            qrLoginController.saveCurrentQrToGallery()
        }
    }

    fun dismissPlatformQrLogin() {
        qrLoginController.dismiss()
        scheduleLoginStateRefresh()
    }

    private fun handleQrLoginConfirmed(normPlatform: String) {
        viewModelScope.launch {
            refreshPlatformLoginStates()
            val label = PlatformQrLoginController.platformLabel(normPlatform)
            _uiState.update {
                it.copy(statusNotice = "${label}扫码登录成功，登录态已保存到本机沙箱")
            }
            delay(1_150L)
            qrLoginController.dismiss()
            // If a mid-research challenge for this platform is waiting, auto-resume it with the fresh session
            val waitingChallenge = webViewEngine.activeChallenge.value
            if (waitingChallenge != null &&
                PlatformQrLoginController.normalizePlatform(waitingChallenge.platform) == normPlatform
            ) {
                webViewEngine.notifyUserContinue()
            }
        }
    }

    fun onChallengeContinue() {
        webViewEngine.notifyUserContinue()
        scheduleLoginStateRefresh()
    }

    fun onChallengeRetry() {
        webViewEngine.notifyUserRetry()
    }

    fun onChallengeCancel() {
        webViewEngine.notifyUserCancelled()
        scheduleLoginStateRefresh()
    }

    private fun scheduleLoginStateRefresh() {
        viewModelScope.launch {
            delay(250L)
            refreshPlatformLoginStates()
        }
    }

    fun hasLocationPermission(): Boolean {
        val fineGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fineGranted || coarseGranted
    }

    fun onLocationPermissionResult(granted: Boolean, fromMapLocate: Boolean = false) {
        viewModelScope.launch {
            if (!fromMapLocate) {
                val cur = _uiState.value.config
                val next = cur.copy(attachRequestGpsOnce = granted)
                repo.saveConfig(next)
                _uiState.update {
                    it.copy(
                        config = next,
                        gpsNotice = if (granted) {
                            "已授予手机定位权限：仅在提问时读取 2 分钟内新鲜 WGS84 坐标并本机转 GCJ-02 供高德算路，绝不落盘、绝不发给 LLM。"
                        } else {
                            "未授予手机定位权限，请在输入框直接说明出发地或酒店名。"
                        }
                    )
                }
            } else if (!granted) {
                _uiState.update {
                    it.copy(gpsNotice = "未授予手机定位权限，地图暂无法显示「我的位置」蓝点。")
                }
            }
            if (granted) {
                refreshMapUserLocation(silent = !fromMapLocate)
            }
        }
    }

    /**
     * Reads on-device GPS into ephemeral RAM-only GCJ-02 coordinates for displaying the
     * "我的位置" blue dot on the local WebView map. Never persisted to disk or sent to LLM.
     */
    @SuppressLint("MissingPermission")
    fun refreshMapUserLocation(silent: Boolean = false) {
        viewModelScope.launch {
            if (!hasLocationPermission()) {
                if (!silent) {
                    _uiState.update {
                        it.copy(gpsNotice = "未开启手机定位权限，请在授权后查看地图上的「我的位置」。")
                    }
                }
                return@launch
            }
            val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@launch
            val nowMs = System.currentTimeMillis()
            val cached = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            ).mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
                .filter { loc -> loc.latitude != 0.0 || loc.longitude != 0.0 }
                .maxByOrNull { it.time }

            val fix = if (cached != null && cached.time > 0L && (nowMs - cached.time) <= MAP_GPS_CACHE_AGE_MS) {
                cached
            } else {
                val provider = when {
                    runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                        LocationManager.GPS_PROVIDER
                    runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                        LocationManager.NETWORK_PROVIDER
                    else -> null
                }
                val fresh = if (provider != null) requestFreshOneShotLocation(lm, provider) else null
                fresh ?: cached
            }

            if (fix != null) {
                val gcj = CoordTransform.wgs84ToGcj02(fix.latitude, fix.longitude)
                _uiState.update { it.copy(mapUserLocationGcj02 = gcj) }
            } else if (!silent) {
                _uiState.update {
                    it.copy(gpsNotice = "暂未获取到手机定位信号，请确认系统定位开关已开启。")
                }
            }
        }
    }

    private var undoAutoDismissJob: Job? = null

    private fun showUndoEvent(event: UndoBannerEvent) {
        undoAutoDismissJob?.cancel()
        _uiState.update { it.copy(undoEvent = event) }
        undoAutoDismissJob = viewModelScope.launch {
            delay(5_000L)
            _uiState.update { state ->
                if (state.undoEvent == event) state.copy(undoEvent = null) else state
            }
        }
    }

    fun dismissUndoEvent() {
        undoAutoDismissJob?.cancel()
        _uiState.update { it.copy(undoEvent = null) }
    }

    fun undoLastAction() {
        val event = _uiState.value.undoEvent ?: return
        dismissUndoEvent()
        when (event) {
            is UndoBannerEvent.ArchivedSession -> restoreSession(event.sessionId, selectAfterRestore = false)
            is UndoBannerEvent.RemovedPin -> {
                val current = _uiState.value.pinnedShops.toMutableList()
                val norm = ShopHashUtils.normalizeDedupKey(event.shop.name)
                if (event.shop.isHotel) {
                    current.removeAll { it.isHotel }
                    current.add(0, event.shop)
                } else if (current.none { it.id == event.shop.id || ShopHashUtils.normalizeDedupKey(it.name) == norm }) {
                    current.add(0, event.shop)
                }
                _uiState.update { it.copy(pinnedShops = current) }
                viewModelScope.launch { repo.savePinnedShops(current) }
            }
        }
    }

    fun togglePinMarker(marker: SpatialMarker) {
        val current = _uiState.value.pinnedShops.toMutableList()
        val normName = ShopHashUtils.normalizeDedupKey(marker.name)
        val existingIdx = current.indexOfFirst {
            it.id == marker.id || (normName.isNotEmpty() && ShopHashUtils.normalizeDedupKey(it.name) == normName)
        }
        val isHotelMarker = SpatialMarkerHelper.normalizeKind(marker.kind) == "hotel"
        if (existingIdx >= 0) {
            val removed = current.removeAt(existingIdx)
            _uiState.update { it.copy(pinnedShops = current) }
            showUndoEvent(UndoBannerEvent.RemovedPin(removed))
        } else {
            val newPin = SpatialMarkerHelper.toPinnedShop(marker)
            if (isHotelMarker) {
                current.removeAll { it.isHotel }
            }
            current.add(0, newPin)
            _uiState.update { it.copy(pinnedShops = current) }
        }
        viewModelScope.launch {
            repo.savePinnedShops(current)
        }
    }

    override fun onCleared() {
        streamChunkFlushJob?.cancel()
        qrLoginController.dismiss()
        releaseUpdater.cancelActiveDownload()
        updateCheckJob?.cancel()
        updateDownloadJob?.cancel()
        if (AgentForegroundService.onStopRequested != null) {
            AgentForegroundService.onStopRequested = null
        }
        agentEngine.cancelActiveTurn()
        webViewEngine.setOnBackgroundSuspendedListener(null)
        webViewEngine.destroyAll()
        runCatching { AgentForegroundService.stop(appContext) }
        runCatching { agentDb.close() }
        super.onCleared()
    }

    @SuppressLint("MissingPermission")
    private suspend fun tryReadOneShotWgs84Gps(): Pair<Double, Double>? {
        if (!hasLocationPermission()) {
            _uiState.update {
                it.copy(gpsNotice = "未开启手机定位权限，请在输入框直接输入出发地或酒店名。")
            }
            return null
        }
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val nowMs = System.currentTimeMillis()
        val freshCached = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            .filter { loc -> loc.time > 0L && (nowMs - loc.time) <= MAX_GPS_FIX_AGE_MS }
            .maxByOrNull { it.time }
        if (freshCached != null) {
            return freshCached.latitude to freshCached.longitude
        }

        val provider = when {
            runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                LocationManager.GPS_PROVIDER
            runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                LocationManager.NETWORK_PROVIDER
            else -> null
        } ?: run {
            _uiState.update {
                it.copy(gpsNotice = "手机定位服务未开启或暂无可用定位，本次已按无起点模式继续。")
            }
            return null
        }

        val liveLoc = requestFreshOneShotLocation(lm, provider)
        if (liveLoc != null) {
            return liveLoc.latitude to liveLoc.longitude
        }

        _uiState.update {
            it.copy(gpsNotice = "暂未获取到 2 分钟内的新鲜 GPS 定位，本次已按无起点模式继续。")
        }
        return null
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private suspend fun requestFreshOneShotLocation(
        lm: LocationManager,
        provider: String
    ): Location? {
        return withTimeoutOrNull(ONE_SHOT_GPS_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { runCatching { signal.cancel() } }
                    runCatching {
                        lm.getCurrentLocation(provider, signal, appContext.mainExecutor) { loc ->
                            if (cont.isActive) cont.resume(loc)
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                } else {
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            runCatching { lm.removeUpdates(this) }
                            if (cont.isActive) cont.resume(location)
                        }

                        override fun onProviderDisabled(provider: String) {
                            runCatching { lm.removeUpdates(this) }
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                    cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
                    runCatching {
                        lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }
    }

    fun toggleAttachPinboard(enabled: Boolean) {
        _uiState.update { it.copy(attachPinboardOnSend = enabled) }
    }

    fun openShopDetail(shop: RestaurantCard?) {
        _uiState.update { it.copy(inspectingShop = shop) }
    }

    fun isShopPinned(shopId: String, shopName: String): Boolean {
        val normName = ShopHashUtils.normalizeDedupKey(shopName)
        return _uiState.value.pinnedShops.any {
            it.id == shopId || ShopHashUtils.normalizeDedupKey(it.name) == normName
        }
    }

    fun isHotelPinned(hotel: HotelCandidate): Boolean {
        val normName = ShopHashUtils.normalizeDedupKey(hotel.name)
        return _uiState.value.pinnedHotel?.let { cur ->
            (hotel.hotelId.isNotBlank() && cur.id == hotel.hotelId) ||
                (normName.isNotEmpty() && ShopHashUtils.normalizeDedupKey(cur.name) == normName)
        } ?: false
    }

    /**
     * Pins or unpins a hotel into Pinboard's dedicated origin hotel slot (NEVER fires an LLM turn).
     * When swapping an already-pinned different hotel, UI should confirm via LiquidGlassConfirmDialog
     * before invoking this method.
     */
    fun pinOrToggleHotel(hotel: HotelCandidate) {
        val current = _uiState.value.pinnedShops.toMutableList()
        val normName = ShopHashUtils.normalizeDedupKey(hotel.name)
        val existingIdx = current.indexOfFirst {
            it.isHotel && (
                (hotel.hotelId.isNotBlank() && it.id == hotel.hotelId) ||
                    (normName.isNotEmpty() && ShopHashUtils.normalizeDedupKey(it.name) == normName)
                )
        }
        if (existingIdx >= 0) {
            val removed = current.removeAt(existingIdx)
            _uiState.update { it.copy(pinnedShops = current) }
            showUndoEvent(UndoBannerEvent.RemovedPin(removed))
        } else {
            current.removeAll { it.isHotel }
            current.add(0, hotel.toPinnedShop())
            _uiState.update { it.copy(pinnedShops = current) }
        }
        viewModelScope.launch {
            repo.savePinnedShops(current)
        }
    }

    fun togglePinShop(card: RestaurantCard) {
        val current = _uiState.value.pinnedShops.toMutableList()
        val normName = ShopHashUtils.normalizeDedupKey(card.name)
        val existingIdx = current.indexOfFirst {
            !it.isHotel && (it.id == card.id || ShopHashUtils.normalizeDedupKey(it.name) == normName)
        }
        if (existingIdx >= 0) {
            val removed = current.removeAt(existingIdx)
            _uiState.update { it.copy(pinnedShops = current) }
            showUndoEvent(UndoBannerEvent.RemovedPin(removed))
        } else {
            current.add(0, card.toPinnedShop())
            _uiState.update { it.copy(pinnedShops = current) }
        }
        viewModelScope.launch {
            repo.savePinnedShops(current)
        }
    }

    fun ensureShopPinned(card: RestaurantCard) {
        if (isShopPinned(card.id, card.name)) return
        val current = _uiState.value.pinnedShops.toMutableList()
        current.add(0, card.toPinnedShop())
        _uiState.update { it.copy(pinnedShops = current) }
        viewModelScope.launch {
            repo.savePinnedShops(current)
        }
    }

    fun removePinnedShop(shopId: String) {
        val current = _uiState.value.pinnedShops.toMutableList()
        val idx = current.indexOfFirst { it.id == shopId }
        if (idx < 0) return
        val removed = current.removeAt(idx)
        _uiState.update { it.copy(pinnedShops = current) }
        showUndoEvent(UndoBannerEvent.RemovedPin(removed))
        viewModelScope.launch {
            repo.savePinnedShops(current)
        }
    }

    fun clearPinboard() {
        _uiState.update { it.copy(pinnedShops = emptyList()) }
        viewModelScope.launch {
            repo.savePinnedShops(emptyList())
        }
    }

    fun startNewSession() {
        stopStreaming()
        _uiState.update {
            it.copy(
                activeSessionId = ChatUiState.newDraftId(),
                isViewingArchivedSession = false,
                activeTurnMemories = emptyList(),
                messages = emptyList(),
                isStreaming = false
            )
        }
    }

    fun selectSession(sessionId: String) {
        val target = _uiState.value.sessions.firstOrNull { it.sessionId == sessionId } ?: return
        stopStreaming()
        _uiState.update {
            it.copy(
                activeSessionId = target.sessionId,
                isViewingArchivedSession = target.isArchived,
                activeTurnMemories = target.turnMemories.takeLast(LocalRepository.MAX_PERSISTED_TURN_MEMORIES),
                messages = target.messages,
                isStreaming = false
            )
        }
    }

    fun previewArchivedSession(sessionId: String) {
        val target = _uiState.value.sessions.firstOrNull { it.sessionId == sessionId && it.isArchived } ?: return
        stopStreaming()
        _uiState.update {
            it.copy(
                activeSessionId = target.sessionId,
                isViewingArchivedSession = true,
                activeTurnMemories = target.turnMemories.takeLast(LocalRepository.MAX_PERSISTED_TURN_MEMORIES),
                messages = target.messages,
                isStreaming = false
            )
        }
    }

    /**
     * Soft-archives a session instead of permanently deleting it. Recoverable anytime from
     * Settings -> 归档 tab or via the immediate Undo bar.
     */
    fun archiveSession(sessionId: String) {
        val target = _uiState.value.sessions.firstOrNull { it.sessionId == sessionId } ?: return
        if (target.isArchived) return
        val archivedThread = target.copy(archivedAt = System.currentTimeMillis())
        val wasActive = _uiState.value.activeSessionId == sessionId
        val nextSessions = _uiState.value.sessions.map {
            if (it.sessionId == sessionId) archivedThread else it
        }
        if (wasActive) stopStreaming()
        _uiState.update {
            it.copy(
                sessions = nextSessions,
                activeSessionId = if (wasActive) ChatUiState.newDraftId() else it.activeSessionId,
                isViewingArchivedSession = if (wasActive) false else it.isViewingArchivedSession,
                activeTurnMemories = if (wasActive) emptyList() else it.activeTurnMemories,
                messages = if (wasActive) emptyList() else it.messages
            )
        }
        showUndoEvent(UndoBannerEvent.ArchivedSession(sessionId = target.sessionId, title = target.title))
        viewModelScope.launch {
            repo.saveSession(archivedThread)
        }
    }

    fun restoreSession(sessionId: String, selectAfterRestore: Boolean = true) {
        val target = _uiState.value.sessions.firstOrNull { it.sessionId == sessionId } ?: return
        val restored = target.copy(archivedAt = null, updatedAt = System.currentTimeMillis())
        val nextSessions = _uiState.value.sessions.map {
            if (it.sessionId == sessionId) restored else it
        }.sortedByDescending { it.updatedAt }
        _uiState.update { state ->
            val shouldActivate = selectAfterRestore || state.activeSessionId == sessionId
            state.copy(
                sessions = nextSessions,
                activeSessionId = if (shouldActivate) restored.sessionId else state.activeSessionId,
                isViewingArchivedSession = if (shouldActivate) false else state.isViewingArchivedSession,
                activeTurnMemories = if (shouldActivate) restored.turnMemories.takeLast(LocalRepository.MAX_PERSISTED_TURN_MEMORIES) else state.activeTurnMemories,
                messages = if (shouldActivate) restored.messages else state.messages
            )
        }
        viewModelScope.launch {
            repo.saveSession(restored)
        }
    }

    fun purgeSessionPermanently(sessionId: String) {
        viewModelScope.launch {
            repo.deleteSession(sessionId)
            val remaining = _uiState.value.sessions.filterNot { it.sessionId == sessionId }
            val wasActive = _uiState.value.activeSessionId == sessionId
            _uiState.update {
                it.copy(
                    sessions = remaining,
                    activeSessionId = if (wasActive) ChatUiState.newDraftId() else it.activeSessionId,
                    isViewingArchivedSession = if (wasActive) false else it.isViewingArchivedSession,
                    activeTurnMemories = if (wasActive) emptyList() else it.activeTurnMemories,
                    messages = if (wasActive) emptyList() else it.messages
                )
            }
        }
    }

    fun purgeAllArchivedSessions() {
        val toPurge = _uiState.value.archivedSessions.map { it.sessionId }
        if (toPurge.isEmpty()) return
        val purgeSet = toPurge.toHashSet()
        viewModelScope.launch {
            toPurge.forEach { repo.deleteSession(it) }
            val remaining = _uiState.value.sessions.filterNot { it.sessionId in purgeSet }
            val wasActive = _uiState.value.activeSessionId in purgeSet
            _uiState.update {
                it.copy(
                    sessions = remaining,
                    activeSessionId = if (wasActive) ChatUiState.newDraftId() else it.activeSessionId,
                    isViewingArchivedSession = if (wasActive) false else it.isViewingArchivedSession,
                    activeTurnMemories = if (wasActive) emptyList() else it.activeTurnMemories,
                    messages = if (wasActive) emptyList() else it.messages
                )
            }
        }
    }

    fun deleteSession(sessionId: String) {
        archiveSession(sessionId)
    }

    fun stopStreaming() {
        agentEngine.cancelActiveTurn()
        webViewEngine.stopActiveLoading()
        activeStreamJob?.cancel()
        activeStreamJob = null
        runCatching { AgentForegroundService.stop(appContext) }
        finalizeAssistantStreamingState(persist = true, cancelled = true)
    }

    fun sendMessage(rawQuery: String, forcePins: List<PinnedShop>? = null) {
        val query = rawQuery.trim()
        if (query.isEmpty() || _uiState.value.isStreaming || _uiState.value.isViewingArchivedSession) return

        if (!secretKeyStore.hasLlmApiKey()) {
            _uiState.update {
                it.copy(statusNotice = "请先在配置页填写 LLM API Key（默认支持 DeepSeek 标准接口）后再开始端侧调研。")
            }
            return
        }

        val snapshot = _uiState.value
        val cfg = snapshot.config
        val priorHistory = snapshot.messages
        val priorMemories = snapshot.activeTurnMemories.takeLast(LocalRepository.MAX_PERSISTED_TURN_MEMORIES)
        val pinsToSend = forcePins ?: if (snapshot.attachPinboardOnSend) snapshot.pinnedShops else emptyList()

        // Always allocate a persistent local sessionId before starting the engine
        val resolvedSessionId = if (snapshot.activeSessionId.startsWith("draft_")) {
            ChatUiState.newSessionId()
        } else {
            snapshot.activeSessionId
        }

        val userMsg = ChatMessage(
            id = "usr_${UUID.randomUUID()}",
            role = MessageRole.USER,
            content = query
        )
        val assistantId = "ast_${UUID.randomUUID()}"
        val assistantPlaceholder = ChatMessage(
            id = assistantId,
            role = MessageRole.ASSISTANT,
            content = "",
            isStreaming = true
        )

        _uiState.update {
            it.copy(
                activeSessionId = resolvedSessionId,
                messages = it.messages + userMsg + assistantPlaceholder,
                isStreaming = true,
                statusNotice = null
            )
        }

        activeStreamJob = viewModelScope.launch {
            try {
                persistCurrentThread(resolvedSessionId, firstQueryFallback = query)

                val oneShotGps = if (cfg.attachRequestGpsOnce) tryReadOneShotWgs84Gps() else null
                if (oneShotGps != null) {
                    val gcj = CoordTransform.wgs84ToGcj02(oneShotGps.first, oneShotGps.second)
                    _uiState.update { it.copy(mapUserLocationGcj02 = gcj) }
                }

                val request = AgentTurnRequest(
                    sessionId = resolvedSessionId,
                    query = query,
                    config = cfg,
                    history = priorHistory,
                    priorTurnMemories = priorMemories,
                    pinnedShops = pinsToSend,
                    ephemeralGpsWgs84 = oneShotGps
                )

                val outcome = agentEngine.runTurn(
                    request = request,
                    onFrame = { frame ->
                        handleSseFrame(assistantId, query, frame)
                    },
                    onUsageUpdate = { usage ->
                        if (usage.totalTokens > 0 || usage.promptTokens > 0) {
                            mutateAssistant(assistantId) { msg -> msg.copy(tokenUsage = usage) }
                        }
                    }
                )

                flushPendingStreamChunks()
                mutateAssistant(assistantId) { msg ->
                    val nextUsage = if (outcome.tokenUsage.totalTokens > 0 || outcome.tokenUsage.promptTokens > 0) {
                        outcome.tokenUsage
                    } else {
                        msg.tokenUsage
                    }
                    val nextContent = if (msg.content.isBlank() && outcome.finalMarkdown.isNotBlank()) {
                        outcome.finalMarkdown
                    } else {
                        msg.content
                    }
                    val nextError = when {
                        outcome.cancelled -> msg.error ?: "已停止本次调研"
                        !outcome.completed && !outcome.errorMessage.isNullOrBlank() ->
                            secretKeyStore.redact(outcome.errorMessage)
                        else -> msg.error
                    }
                    msg.copy(
                        content = nextContent,
                        tokenUsage = nextUsage,
                        error = nextError
                    )
                }

                outcome.turnMemory?.let { mem ->
                    _uiState.update { state ->
                        if (state.activeSessionId != resolvedSessionId) state
                        else state.copy(
                            activeTurnMemories = (state.activeTurnMemories + mem)
                                .takeLast(LocalRepository.MAX_PERSISTED_TURN_MEMORIES)
                        )
                    }
                }

                finalizeAssistantStreamingState(persist = true, cancelled = outcome.cancelled)
            } catch (ce: CancellationException) {
                finalizeAssistantStreamingState(persist = true, cancelled = true)
                throw ce
            } catch (e: Exception) {
                val safeErr = secretKeyStore.redact(e.message ?: "端侧调研调用异常")
                mutateAssistant(assistantId) { msg ->
                    msg.copy(
                        isStreaming = false,
                        error = safeErr,
                        tools = msg.tools.map { t ->
                            if (t.status == ToolStepStatus.RUNNING || t.status == ToolStepStatus.SPAWNING) {
                                t.copy(
                                    status = ToolStepStatus.FAILED,
                                    error = safeErr,
                                    completedAt = System.currentTimeMillis()
                                )
                            } else t
                        }
                    )
                }
                _uiState.update { it.copy(isStreaming = false) }
                persistCurrentThread(resolvedSessionId, firstQueryFallback = query)
            } finally {
                activeStreamJob = null
                runCatching { AgentForegroundService.stop(appContext) }
                val stats = runCatching {
                    withContext(Dispatchers.IO) { agentDb.getCacheStats() }
                }.getOrNull()
                val xhsState = runCatching { toolRegistry.checkWebViewLoginState("xhs") }.getOrNull()
                val dpState = runCatching { toolRegistry.checkWebViewLoginState("dianping") }.getOrNull()
                _uiState.update { state ->
                    state.copy(
                        cacheStats = stats ?: state.cacheStats,
                        xhsLoginState = xhsState ?: state.xhsLoginState,
                        dianpingLoginState = dpState ?: state.dianpingLoginState,
                        hasDiagnosticReport = diagnosticStore.hasReport()
                    )
                }
            }
        }
    }

    private val streamChunkLock = Any()
    private var pendingChunkAssistantId: String? = null
    private val pendingChunkBuffer = StringBuilder()
    private var streamChunkFlushJob: Job? = null

    private fun enqueueStreamChunk(assistantId: String, delta: String) {
        if (delta.isEmpty()) return
        var shouldSchedule = false
        synchronized(streamChunkLock) {
            if (pendingChunkAssistantId != null && pendingChunkAssistantId != assistantId) {
                val prevId = pendingChunkAssistantId!!
                val prevText = pendingChunkBuffer.toString()
                pendingChunkBuffer.setLength(0)
                if (prevText.isNotEmpty()) {
                    mutateAssistant(prevId) { msg -> msg.copy(content = msg.content + prevText) }
                }
            }
            pendingChunkAssistantId = assistantId
            pendingChunkBuffer.append(delta)
            if (streamChunkFlushJob == null || streamChunkFlushJob?.isActive != true) {
                shouldSchedule = true
            }
        }
        if (shouldSchedule) {
            streamChunkFlushJob = viewModelScope.launch {
                delay(STREAM_CHUNK_COALESCE_MS)
                flushPendingStreamChunks()
            }
        }
    }

    private fun flushPendingStreamChunks() {
        val (targetId, text) = synchronized(streamChunkLock) {
            streamChunkFlushJob?.cancel()
            streamChunkFlushJob = null
            val id = pendingChunkAssistantId
            val chunk = pendingChunkBuffer.toString()
            pendingChunkBuffer.setLength(0)
            id to chunk
        }
        if (targetId != null && text.isNotEmpty()) {
            mutateAssistant(targetId) { msg -> msg.copy(content = msg.content + text) }
        }
    }

    private fun handleSseFrame(assistantId: String, userQuery: String, frame: SseFrame) {
        val data = frame.json
        when (frame.event) {
            "chunk", "text_chunk", "text_delta" -> {
                val delta = if (data != null) {
                    data.optRawString("delta", "text", "chunk", "content")
                } else {
                    frame.rawData
                }
                if (delta.isNotEmpty()) {
                    enqueueStreamChunk(assistantId, delta)
                }
            }

            "step_start", "tool_start", "tool_call_start" -> {
                flushPendingStreamChunks()
                if (data == null) return
                val stepId = data.optCleanString("step", "id").ifEmpty { "step_${System.currentTimeMillis()}" }
                val (defaultKind, defaultLabel) = JsonMappers.defaultStepMeta(stepId)
                val dynLabel = JsonMappers.cleanStepLabel(data.optCleanString("label", "message"))
                val label = dynLabel.ifEmpty { defaultLabel }
                val kind = data.optCleanString("kind").ifEmpty { defaultKind }
                val status = when (data.optCleanString("status").lowercase()) {
                    "spawning" -> ToolStepStatus.SPAWNING
                    "completed" -> ToolStepStatus.COMPLETED
                    "failed" -> ToolStepStatus.FAILED
                    else -> ToolStepStatus.RUNNING
                }
                val parsedTasks = JsonMappers.parseSubTasks(data.optJSONArray("tasks"))

                mutateAssistant(assistantId) { msg ->
                    val list = msg.tools.toMutableList()
                    val idx = list.indexOfFirst { it.id == stepId }
                    if (idx >= 0) {
                        val prev = list[idx]
                        list[idx] = prev.copy(
                            label = dynLabel.ifEmpty { prev.label },
                            status = status,
                            tasks = if (parsedTasks.isNotEmpty()) parsedTasks else prev.tasks
                        )
                    } else {
                        list.add(
                            ToolStep(
                                id = stepId,
                                name = data.optCleanString("name").ifEmpty { stepId },
                                kind = kind,
                                label = label,
                                target = data.optCleanString("target").ifEmpty { userQuery.take(24) },
                                status = status,
                                tasks = parsedTasks
                            )
                        )
                    }
                    msg.copy(tools = list)
                }
            }

            "progress", "tool_update", "tool_call_update" -> {
                if (data == null) return
                val targetStep = data.optCleanString("step", "stepId", "id")
                val detailMsg = data.optCleanString("message", "detail", "output")
                val isToolItem = data.optCleanString("kind") == "tool_item" || data.has("item_id")
                val itemTitle = data.optCleanString("title")

                mutateAssistant(assistantId) { msg ->
                    val list = msg.tools.toMutableList()
                    if (targetStep.isNotEmpty() && isToolItem && list.none { it.id == targetStep }) {
                        val (k, lbl) = JsonMappers.defaultStepMeta(targetStep)
                        list.add(
                            ToolStep(
                                id = targetStep,
                                name = targetStep,
                                kind = k,
                                label = lbl,
                                target = userQuery.take(24),
                                status = ToolStepStatus.RUNNING
                            )
                        )
                    }
                    val updated = list.map { t ->
                        val match = if (targetStep.isNotEmpty()) t.id == targetStep else t.status == ToolStepStatus.RUNNING
                        if (!match) return@map t

                        var nextTasks = JsonMappers.parseSubTasks(data.optJSONArray("tasks")).ifEmpty { t.tasks }
                        if (isToolItem && itemTitle.isNotEmpty()) {
                            val itemId = data.optCleanString("item_id", "note_id", "shop_name")
                                .ifEmpty { "item_${nextTasks.size}" }
                            val mutableTasks = nextTasks.toMutableList()
                            val existingIdx = mutableTasks.indexOfFirst { it.id == itemId }
                            val sub = SubTaskItem(
                                id = itemId,
                                title = itemTitle,
                                done = data.optBoolean("done", false),
                                active = data.optBoolean("active", false)
                            )
                            if (existingIdx >= 0) mutableTasks[existingIdx] = sub else mutableTasks.add(sub)
                            nextTasks = mutableTasks.takeLast(12)
                        }
                        t.copy(
                            result = detailMsg.ifEmpty { t.result },
                            tasks = nextTasks
                        )
                    }
                    msg.copy(tools = updated)
                }
            }

            "step_done", "tool_result" -> {
                if (data == null) return
                val stepId = data.optCleanString("step", "id")
                val ok = !data.has("ok") || data.optBoolean("ok", true)
                mutateAssistant(assistantId) { msg ->
                    msg.copy(
                        tools = msg.tools.map { t ->
                            if (t.id != stepId) t
                            else t.copy(
                                status = if (ok) ToolStepStatus.COMPLETED else ToolStepStatus.FAILED,
                                result = data.optCleanString("result", "message").ifEmpty { t.result.ifEmpty { "已完成" } },
                                error = if (!ok) secretKeyStore.redact(data.optCleanString("error", "message").ifEmpty { "步骤执行失败" }) else null,
                                tasks = t.tasks.map { sub -> sub.copy(done = true, active = false) },
                                completedAt = System.currentTimeMillis()
                            )
                        }
                    )
                }
            }

            "step_error" -> {
                if (data == null) return
                val stepId = data.optCleanString("step", "id")
                val errMsg = secretKeyStore.redact(data.optCleanString("error", "message").ifEmpty { "步骤执行异常" })
                mutateAssistant(assistantId) { msg ->
                    val exists = msg.tools.any { it.id == stepId }
                    val nextTools = if (exists) {
                        msg.tools.map { t ->
                            if (t.id == stepId) {
                                t.copy(
                                    status = ToolStepStatus.FAILED,
                                    error = errMsg,
                                    completedAt = System.currentTimeMillis()
                                )
                            } else t
                        }
                    } else {
                        val (k, lbl) = JsonMappers.defaultStepMeta(stepId)
                        msg.tools + ToolStep(
                            id = stepId.ifEmpty { "err_${System.currentTimeMillis()}" },
                            name = stepId,
                            kind = k,
                            label = lbl,
                            status = ToolStepStatus.FAILED,
                            error = errMsg,
                            completedAt = System.currentTimeMillis()
                        )
                    }
                    msg.copy(tools = nextTools)
                }
            }

            "restaurant" -> {
                if (data == null) return
                val itemObj = data.optJSONObject("restaurant") ?: data
                mutateAssistant(assistantId) { msg ->
                    val parsed = JsonMappers.parseRestaurantCard(itemObj, msg.restaurants.size) ?: return@mutateAssistant msg
                    val key = ShopHashUtils.normalizeDedupKey(parsed.name)
                    val list = msg.restaurants.toMutableList()
                    val existingIdx = list.indexOfFirst { ShopHashUtils.normalizeDedupKey(it.name) == key }
                    if (existingIdx >= 0) {
                        val prev = list[existingIdx]
                        list[existingIdx] = parsed.copy(rank = prev.rank)
                    } else {
                        list.add(parsed.copy(rank = list.size + 1))
                    }
                    msg.copy(
                        restaurants = list,
                        controversies = JsonMappers.parseControversies(null, list),
                        evidence = JsonMappers.parseEvidence(null, list)
                    )
                }
            }

            "result" -> {
                flushPendingStreamChunks()
                if (data == null) return
                val parsedUsage = parseUsageJson(data.optJSONObject("usage"))
                mutateAssistant(assistantId) { msg ->
                    val nextSummary = data.optCleanString("summary")
                    val finalContent = if (
                        nextSummary.isNotEmpty() &&
                        (msg.content.isBlank() || nextSummary.length >= msg.content.trim().length)
                    ) {
                        nextSummary
                    } else {
                        msg.content
                    }

                    val recArr = data.optJSONArray("restaurants")
                        ?.takeIf { it.length() > 0 }
                        ?: data.optJSONArray("recommendations")
                    val restaurants = if (recArr != null && recArr.length() > 0) {
                        JsonMappers.parseRestaurantList(recArr)
                    } else {
                        msg.restaurants
                    }

                    val spatialPlan = JsonMappers.parseSpatialPlan(data.optJSONObject("spatialPlan"))
                        ?: msg.spatialPlan
                    val controversies = JsonMappers.parseControversies(
                        data.optJSONArray("controversies"),
                        restaurants
                    )
                    val evidence = JsonMappers.parseEvidence(
                        data.optJSONArray("evidence"),
                        restaurants
                    )

                    msg.copy(
                        content = finalContent,
                        restaurants = restaurants,
                        spatialPlan = spatialPlan,
                        controversies = controversies,
                        evidence = evidence,
                        tokenUsage = parsedUsage ?: msg.tokenUsage
                    )
                }
            }

            "done" -> {
                val cancelled = data?.optBoolean("cancelled", false) == true
                parseUsageJson(data?.optJSONObject("usage"))?.let { u ->
                    mutateAssistant(assistantId) { msg -> msg.copy(tokenUsage = u) }
                }
                finalizeAssistantStreamingState(persist = true, cancelled = cancelled)
            }

            "error" -> {
                val rawErr = data?.optJSONObject("error")?.optCleanString("message")
                    ?.ifEmpty { data.optCleanString("error", "message") }
                    ?: "任务执行中断"
                val errText = secretKeyStore.redact(rawErr)
                mutateAssistant(assistantId) { msg ->
                    msg.copy(
                        isStreaming = false,
                        error = errText,
                        tools = msg.tools.map { t ->
                            if (t.status == ToolStepStatus.RUNNING || t.status == ToolStepStatus.SPAWNING) {
                                t.copy(
                                    status = ToolStepStatus.FAILED,
                                    error = errText,
                                    completedAt = System.currentTimeMillis()
                                )
                            } else t
                        }
                    )
                }
                _uiState.update { it.copy(isStreaming = false) }
            }
        }
    }

    /**
     * Reads raw streamed delta strings WITHOUT `.trim()` so pure whitespace/newline
     * Markdown tokens (`"\n"`, `" "`, list indentation) are preserved intact.
     */
    private fun JSONObject.optRawString(vararg keys: String): String {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val value = optString(key, "")
            if (value.isNotEmpty()) return value
        }
        return ""
    }

    private fun parseUsageJson(obj: JSONObject?): TurnTokenUsage? {
        if (obj == null) return null
        val prompt = obj.optInt("promptTokens", obj.optInt("prompt_tokens", 0))
        val completion = obj.optInt("completionTokens", obj.optInt("completion_tokens", 0))
        val cached = obj.optInt("cachedPromptTokens", obj.optInt("cached_prompt_tokens", 0))
        val total = obj.optInt("totalTokens", obj.optInt("total_tokens", prompt + completion))
        val rounds = obj.optInt("rounds", 0)
        val cost = when {
            obj.has("estimatedCostYuan") && !obj.isNull("estimatedCostYuan") ->
                obj.optDouble("estimatedCostYuan").takeIf { !it.isNaN() && !it.isInfinite() }
            obj.has("estimated_cost_yuan") && !obj.isNull("estimated_cost_yuan") ->
                obj.optDouble("estimated_cost_yuan").takeIf { !it.isNaN() && !it.isInfinite() }
            else -> null
        }
        if (total <= 0 && prompt <= 0 && completion <= 0) return null
        return TurnTokenUsage(
            promptTokens = prompt,
            completionTokens = completion,
            cachedPromptTokens = cached,
            totalTokens = total,
            rounds = rounds,
            estimatedCostYuan = cost
        )
    }

    private fun mutateAssistant(assistantId: String, transform: (ChatMessage) -> ChatMessage) {
        _uiState.update { state ->
            val idx = state.messages.indexOfLast { it.id == assistantId }
            if (idx < 0) return@update state
            val updatedList = state.messages.toMutableList()
            updatedList[idx] = transform(updatedList[idx])
            state.copy(messages = updatedList)
        }
    }

    private fun finalizeAssistantStreamingState(persist: Boolean, cancelled: Boolean = false) {
        flushPendingStreamChunks()
        _uiState.update { state ->
            val nextMsgs = state.messages.map { m ->
                if (m.role == MessageRole.ASSISTANT && m.isStreaming) {
                    m.copy(
                        isStreaming = false,
                        error = if (cancelled) (m.error ?: "已停止本次调研") else m.error,
                        tools = m.tools.map { t ->
                            if (t.status == ToolStepStatus.RUNNING || t.status == ToolStepStatus.SPAWNING) {
                                t.copy(
                                    status = if (cancelled) ToolStepStatus.FAILED else ToolStepStatus.COMPLETED,
                                    error = if (cancelled) (t.error ?: "已停止") else t.error,
                                    completedAt = System.currentTimeMillis()
                                )
                            } else t
                        }
                    )
                } else m
            }
            state.copy(messages = nextMsgs, isStreaming = false)
        }
        if (persist) {
            val snapshot = _uiState.value
            if (!snapshot.activeSessionId.startsWith("draft_")) {
                viewModelScope.launch {
                    persistCurrentThread(snapshot.activeSessionId, firstQueryFallback = null)
                }
            }
        }
    }

    private suspend fun persistCurrentThread(sessionId: String, firstQueryFallback: String?) {
        if (sessionId.isBlank() || sessionId.startsWith("draft_")) return
        val snapshot = _uiState.value
        val existing = snapshot.sessions.firstOrNull { it.sessionId == sessionId }
        val firstUserText = snapshot.messages.firstOrNull { it.role == MessageRole.USER }?.content
            ?: firstQueryFallback
            ?: "探店调研对话"
        val title = existing?.title?.takeIf { it.isNotBlank() && it != "新探店对话" }
            ?: firstUserText.take(26)

        val thread = SessionThread(
            sessionId = sessionId,
            title = title,
            updatedAt = System.currentTimeMillis(),
            restaurantCount = snapshot.messages.sumOf { it.restaurants.size },
            messages = snapshot.messages,
            turnMemories = snapshot.activeTurnMemories.takeLast(LocalRepository.MAX_PERSISTED_TURN_MEMORIES),
            archivedAt = existing?.archivedAt
        )
        repo.saveSession(thread)
        val updatedSessions = (listOf(thread) + snapshot.sessions.filterNot { it.sessionId == sessionId })
            .sortedByDescending { it.updatedAt }
        _uiState.update { it.copy(sessions = updatedSessions) }
    }

    companion object {
        private const val MAX_GPS_FIX_AGE_MS = 120_000L
        private const val MAP_GPS_CACHE_AGE_MS = 600_000L
        private const val ONE_SHOT_GPS_TIMEOUT_MS = 4_000L
        private const val STREAM_CHUNK_COALESCE_MS = 60L
    }
}
