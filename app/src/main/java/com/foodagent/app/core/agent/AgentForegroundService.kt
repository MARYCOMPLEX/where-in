package com.foodagent.app.core.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.foodagent.app.MainActivity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * JVM-testable foreground notification contract used by `OnDeviceAgentEngine`.
 */
interface AgentForegroundNotifier {
    fun onTurnStarted(queryTitle: String, stepText: String)
    fun onStepUpdated(stepText: String)
    fun onWebViewPausedInBackground(platformLabel: String)
    fun onChallengeNeedsUser(platformLabel: String, reason: String) {}
    fun onChallengeCleared() {}
    fun onTurnCompletedInBackground(queryTitle: String, summary: String) {}
    fun onTurnFinished()
}

/**
 * Android implementation bridging `OnDeviceAgentEngine` lifecycle events to `AgentForegroundService`.
 *
 * Keeps Xiaohongshu / Dianping WebView extraction running continuously in the background without
 * pausing; only fires high-priority attention alerts when a genuine human slider/login CAPTCHA
 * is triggered while backgrounded, or when the turn finishes in the background.
 */
class AndroidAgentForegroundNotifier(
    private val context: Context,
    private val isAppInForegroundProvider: () -> Boolean = { true }
) : AgentForegroundNotifier {
    private val appContext = context.applicationContext

    override fun onTurnStarted(queryTitle: String, stepText: String) {
        AgentForegroundService.clearAttentionNotifications(appContext)
        AgentForegroundService.start(
            context = appContext,
            stepTitle = queryTitle.ifBlank { "食途端侧调研中" },
            stepDetail = stepText
        )
    }

    override fun onStepUpdated(stepText: String) {
        AgentForegroundService.updateProgress(
            context = appContext,
            stepTitle = "食途后台持续调研中",
            stepDetail = stepText,
            needsReturnToApp = false
        )
    }

    override fun onWebViewPausedInBackground(platformLabel: String) {
        val label = platformLabel.ifBlank { "小红书/点评" }
        AgentForegroundService.updateProgress(
            context = appContext,
            stepTitle = "食途正在后台继续采集$label",
            stepDetail = "无需切回前台，完成后将通知提醒",
            needsReturnToApp = false
        )
    }

    override fun onChallengeNeedsUser(platformLabel: String, reason: String) {
        val label = platformLabel.ifBlank { "小红书/点评" }
        val detail = reason.ifBlank { "平台触发安全验证或登录，请点此返回完成" }
        AgentForegroundService.updateProgress(
            context = appContext,
            stepTitle = "${label}触发安全验证",
            stepDetail = detail,
            needsReturnToApp = true
        )
        if (!isAppInForegroundProvider()) {
            AgentForegroundService.showChallengeAttentionNotification(
                context = appContext,
                platformLabel = label,
                reason = detail
            )
        }
    }

    override fun onChallengeCleared() {
        AgentForegroundService.clearChallengeAttentionNotification(appContext)
    }

    override fun onTurnCompletedInBackground(queryTitle: String, summary: String) {
        AgentForegroundService.clearChallengeAttentionNotification(appContext)
        if (!isAppInForegroundProvider()) {
            AgentForegroundService.showTurnCompletedNotification(
                context = appContext,
                queryTitle = queryTitle,
                summary = summary
            )
        }
    }

    override fun onTurnFinished() {
        AgentForegroundService.clearChallengeAttentionNotification(appContext)
        AgentForegroundService.stop(appContext)
    }
}

/**
 * Ephemeral `dataSync` foreground service + bounded `PARTIAL_WAKE_LOCK` keeping on-device
 * research AND offscreen Xiaohongshu / Dianping WebView extraction continuously alive even when
 * the user switches to WeChat, presses Home, or locks the screen.
 *
 * Releases its wake lock and calls `stopSelf()` immediately when the turn finishes or is stopped.
 */
class AgentForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels(this)
        val action = intent?.action

        if (action == ACTION_STOP_FROM_NOTIFICATION) {
            _stopRequests.tryEmit(Unit)
            runCatching { onStopRequested?.invoke() }
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        val title = intent?.getStringExtra(EXTRA_STEP_TITLE)?.takeIf { it.isNotBlank() }
            ?: "食途后台持续调研中"
        val detail = intent?.getStringExtra(EXTRA_STEP_DETAIL).orEmpty()
        val needsReturn = intent?.getBooleanExtra(EXTRA_NEEDS_RETURN, false) ?: false

        val notification = buildOngoingNotification(
            stepTitle = title,
            stepDetail = detail,
            needsReturnToApp = needsReturn
        )
        // Always promote immediately on API 29+/34+ with FOREGROUND_SERVICE_TYPE_DATA_SYNC to prevent 5s crash
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
            acquireBoundedWakeLock()
        }.onFailure {
            releaseWakeLock()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    internal fun updateNotification(stepTitle: String, stepDetail: String, needsReturnToApp: Boolean) {
        runCatching {
            ensureChannels(this)
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(NOTIFICATION_ID, buildOngoingNotification(stepTitle, stepDetail, needsReturnToApp))
        }
    }

    internal fun stopForegroundAndSelf() {
        releaseWakeLock()
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        runCatching { stopSelf() }
    }

    private fun acquireBoundedWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val existing = wakeLock
            if (existing != null && existing.isHeld) {
                return
            }
            val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                setReferenceCounted(false)
            }
            lock.acquire(WAKE_LOCK_MAX_TIMEOUT_MS)
            wakeLock = lock
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.let { lock ->
                if (lock.isHeld) {
                    lock.release()
                }
            }
        }
        wakeLock = null
    }

    private fun buildOngoingNotification(
        stepTitle: String,
        stepDetail: String,
        needsReturnToApp: Boolean
    ): Notification {
        val contentPi = createOpenAppPendingIntent(this, REQ_OPEN_APP)

        val stopIntent = Intent(this, AgentForegroundService::class.java).apply {
            action = ACTION_STOP_FROM_NOTIFICATION
        }
        val stopPi = PendingIntent.getService(
            this,
            REQ_STOP_ACTION,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val smallIcon = applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.ic_menu_compass
        val effectiveTitle = if (needsReturnToApp) {
            stepTitle.ifBlank { "平台触发安全验证，点此返回处理" }
        } else {
            stepTitle.ifBlank { "食途后台持续调研中" }
        }
        val effectiveDetail = stepDetail.ifBlank {
            if (needsReturnToApp) {
                "完成滑块或登录后，食途将继续后台完成调研"
            } else {
                "小红书 / 点评 / 携程 / 高德正在后台自动采集，切屏不中断"
            }
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle(effectiveTitle)
            .setContentText(effectiveDetail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(effectiveDetail))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止", stopPi)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "food_agent_research_channel"
        const val CHANNEL_ATTENTION_ID = "food_agent_attention_channel"

        const val NOTIFICATION_ID = 4101
        const val NOTIFICATION_DONE_ID = 4102
        const val NOTIFICATION_CHALLENGE_ID = 4103

        const val ACTION_START = "com.foodagent.app.action.AGENT_START"
        const val ACTION_UPDATE = "com.foodagent.app.action.AGENT_UPDATE"
        const val ACTION_STOP_FROM_NOTIFICATION = "com.foodagent.app.action.AGENT_STOP"

        private const val EXTRA_STEP_TITLE = "extra_step_title"
        private const val EXTRA_STEP_DETAIL = "extra_step_detail"
        private const val EXTRA_NEEDS_RETURN = "extra_needs_return"

        private const val REQ_OPEN_APP = 4101
        private const val REQ_STOP_ACTION = 4102
        private const val REQ_OPEN_DONE = 4103
        private const val REQ_OPEN_CHALLENGE = 4104

        private const val WAKE_LOCK_TAG = "WhereIn:AgentResearchWakeLock"
        private const val WAKE_LOCK_MAX_TIMEOUT_MS = 15L * 60L * 1000L // Hard 15-min safety ceiling

        private val _stopRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val stopRequests: SharedFlow<Unit> = _stopRequests.asSharedFlow()

        @Volatile
        var onStopRequested: (() -> Unit)? = null

        @Volatile
        private var activeInstance: AgentForegroundService? = null

        fun setOnStopListener(listener: (() -> Unit)?) {
            onStopRequested = listener
        }

        fun ensureChannels(context: Context) {
            val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val progressChannel = NotificationChannel(
                    CHANNEL_ID,
                    "食途后台调研进度",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "保持美食与行程在后台持续采集，展示实时进度并支持一键停止"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(progressChannel)
            }
            if (nm.getNotificationChannel(CHANNEL_ATTENTION_ID) == null) {
                val attentionChannel = NotificationChannel(
                    CHANNEL_ATTENTION_ID,
                    "调研完成与安全验证提醒",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "仅在后台调研完成或平台触发滑块/登录验证时提醒"
                    setShowBadge(true)
                }
                nm.createNotificationChannel(attentionChannel)
            }
        }

        private fun createOpenAppPendingIntent(context: Context, requestCode: Int): PendingIntent {
            val openAppIntent = Intent(context.applicationContext, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return PendingIntent.getActivity(
                context.applicationContext,
                requestCode,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun start(context: Context, stepTitle: String, stepDetail: String = "") {
            val appCtx = context.applicationContext
            val existing = activeInstance
            if (existing != null) {
                existing.updateNotification(stepTitle, stepDetail, needsReturnToApp = false)
                return
            }
            val intent = Intent(appCtx, AgentForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_STEP_TITLE, stepTitle)
                putExtra(EXTRA_STEP_DETAIL, stepDetail)
                putExtra(EXTRA_NEEDS_RETURN, false)
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }
        }

        fun updateProgress(
            context: Context,
            stepTitle: String,
            stepDetail: String = "",
            needsReturnToApp: Boolean = false
        ) {
            val existing = activeInstance
            if (existing != null) {
                existing.updateNotification(stepTitle, stepDetail, needsReturnToApp)
                return
            }
            // Do not invoke startForegroundService while backgrounded; only notify if already running
            if (!needsReturnToApp) {
                start(context, stepTitle, stepDetail)
            }
        }

        /**
         * High-priority alert shown ONLY when a platform genuinely requires human slider/login
         * verification while the app is running in the background.
         */
        fun showChallengeAttentionNotification(
            context: Context,
            platformLabel: String,
            reason: String
        ) {
            val appCtx = context.applicationContext
            runCatching {
                ensureChannels(appCtx)
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val smallIcon = appCtx.applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.ic_dialog_alert
                val title = "${platformLabel}触发安全验证，点此处理"
                val detail = reason.ifBlank { "点击返回食途完成滑块或登录，完成后自动继续调研" }
                val notification = NotificationCompat.Builder(appCtx, CHANNEL_ATTENTION_ID)
                    .setSmallIcon(smallIcon)
                    .setContentTitle(title)
                    .setContentText(detail)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setContentIntent(createOpenAppPendingIntent(appCtx, REQ_OPEN_CHALLENGE))
                    .build()
                nm.notify(NOTIFICATION_CHALLENGE_ID, notification)
            }
        }

        /**
         * High-priority auto-cancel notification posted when a research turn finishes silently
         * in the background so the user can return and view the completed dossier & map.
         */
        fun showTurnCompletedNotification(
            context: Context,
            queryTitle: String,
            summary: String
        ) {
            val appCtx = context.applicationContext
            runCatching {
                ensureChannels(appCtx)
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val smallIcon = appCtx.applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.ic_menu_compass
                val shortQuery = queryTitle.trim().take(24)
                val title = if (shortQuery.isNotEmpty()) "食途调研已完成 · $shortQuery" else "食途调研已完成"
                val detail = summary.trim().takeIf { it.isNotEmpty() }
                    ?: "已整合小红书/点评口碑与点位地图，点击查看推荐方案"
                val notification = NotificationCompat.Builder(appCtx, CHANNEL_ATTENTION_ID)
                    .setSmallIcon(smallIcon)
                    .setContentTitle(title)
                    .setContentText(detail)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setContentIntent(createOpenAppPendingIntent(appCtx, REQ_OPEN_DONE))
                    .build()
                nm.notify(NOTIFICATION_DONE_ID, notification)
            }
        }

        fun clearChallengeAttentionNotification(context: Context) {
            runCatching {
                val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                nm.cancel(NOTIFICATION_CHALLENGE_ID)
            }
        }

        fun clearAttentionNotifications(context: Context) {
            runCatching {
                val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                nm.cancel(NOTIFICATION_CHALLENGE_ID)
                nm.cancel(NOTIFICATION_DONE_ID)
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            activeInstance?.stopForegroundAndSelf()
            // Strictly use stopService (never startForegroundService) to avoid API 29+/34+ 5s crash
            runCatching {
                appCtx.stopService(Intent(appCtx, AgentForegroundService::class.java))
            }
        }
    }
}
