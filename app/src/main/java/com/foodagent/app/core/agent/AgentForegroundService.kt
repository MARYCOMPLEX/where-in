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
    fun onTurnFinished()
}

/**
 * Android implementation bridging `OnDeviceAgentEngine` lifecycle events to `AgentForegroundService`.
 */
class AndroidAgentForegroundNotifier(
    private val context: Context
) : AgentForegroundNotifier {
    private val appContext = context.applicationContext

    override fun onTurnStarted(queryTitle: String, stepText: String) {
        AgentForegroundService.start(
            context = appContext,
            stepTitle = queryTitle.ifBlank { "食途端侧调研中" },
            stepDetail = stepText
        )
    }

    override fun onStepUpdated(stepText: String) {
        AgentForegroundService.updateProgress(
            context = appContext,
            stepTitle = "食途端侧调研中",
            stepDetail = stepText,
            needsReturnToApp = false
        )
    }

    override fun onWebViewPausedInBackground(platformLabel: String) {
        val label = platformLabel.ifBlank { "小红书/点评" }
        AgentForegroundService.updateProgress(
            context = appContext,
            stepTitle = "需要回到食途继续采集$label",
            stepDetail = "点击通知返回食途后将自动恢复采集",
            needsReturnToApp = true
        )
    }

    override fun onTurnFinished() {
        AgentForegroundService.stop(appContext)
    }
}

/**
 * Ephemeral `dataSync` foreground service keeping on-device research alive while the user
 * briefly switches apps, showing live progress, a "停止" cancel action, and a return-to-app
 * prompt whenever a WebView step pauses in the background. Immediately calls `stopSelf()` on turn end.
 */
class AgentForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val action = intent?.action

        if (action == ACTION_STOP_FROM_NOTIFICATION) {
            _stopRequests.tryEmit(Unit)
            runCatching { onStopRequested?.invoke() }
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        val title = intent?.getStringExtra(EXTRA_STEP_TITLE)?.takeIf { it.isNotBlank() }
            ?: "食途端侧调研中"
        val detail = intent?.getStringExtra(EXTRA_STEP_DETAIL).orEmpty()
        val needsReturn = intent?.getBooleanExtra(EXTRA_NEEDS_RETURN, false) ?: false

        val notification = buildNotification(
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
        }.onFailure {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    internal fun updateNotification(stepTitle: String, stepDetail: String, needsReturnToApp: Boolean) {
        runCatching {
            ensureChannel()
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(NOTIFICATION_ID, buildNotification(stepTitle, stepDetail, needsReturnToApp))
        }
    }

    internal fun stopForegroundAndSelf() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        runCatching { stopSelf() }
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "食途端侧调研进度",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "展示当前美食与行程调研步骤，支持一键停止或回到应用继续采集"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        stepTitle: String,
        stepDetail: String,
        needsReturnToApp: Boolean
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val contentPi = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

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
            stepTitle.ifBlank { "需要回到食途继续采集小红书/点评" }
        } else {
            stepTitle.ifBlank { "食途端侧调研中" }
        }
        val effectiveDetail = stepDetail.ifBlank {
            if (needsReturnToApp) "点击通知返回食途即可继续" else "正在本地调度多源口碑与地理路网"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle(effectiveTitle)
            .setContentText(effectiveDetail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(effectiveDetail))
            .setOngoing(true)
            .setOnlyAlertOnce(!needsReturnToApp)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(if (needsReturnToApp) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止", stopPi)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "food_agent_research_channel"
        const val NOTIFICATION_ID = 4101

        const val ACTION_START = "com.foodagent.app.action.AGENT_START"
        const val ACTION_UPDATE = "com.foodagent.app.action.AGENT_UPDATE"
        const val ACTION_STOP_FROM_NOTIFICATION = "com.foodagent.app.action.AGENT_STOP"

        private const val EXTRA_STEP_TITLE = "extra_step_title"
        private const val EXTRA_STEP_DETAIL = "extra_step_detail"
        private const val EXTRA_NEEDS_RETURN = "extra_needs_return"

        private const val REQ_OPEN_APP = 4101
        private const val REQ_STOP_ACTION = 4102

        private val _stopRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val stopRequests: SharedFlow<Unit> = _stopRequests.asSharedFlow()

        @Volatile
        var onStopRequested: (() -> Unit)? = null

        @Volatile
        private var activeInstance: AgentForegroundService? = null

        fun setOnStopListener(listener: (() -> Unit)?) {
            onStopRequested = listener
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
            // Do not invoke startForegroundService while backgrounded; only notify if already foreground-eligible
            if (!needsReturnToApp) {
                start(context, stepTitle, stepDetail)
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
