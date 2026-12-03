package com.foodagent.app.feature.chat

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Hotel
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foodagent.app.core.model.ChatMessage
import com.foodagent.app.core.model.MessageRole
import com.foodagent.app.core.model.SessionThread
import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.core.model.TurnTokenUsage
import com.foodagent.app.feature.chat.components.MarkdownText
import com.foodagent.app.feature.chat.components.PinboardBottomSheet
import com.foodagent.app.feature.chat.components.PlatformChallengeSheet
import com.foodagent.app.feature.chat.components.RestaurantCardsSection
import com.foodagent.app.feature.chat.components.SettingsBottomSheet
import com.foodagent.app.feature.chat.components.ShopDetailBottomSheet
import com.foodagent.app.feature.chat.components.TurnActivitySection
import com.foodagent.app.feature.spatial.SpatialItinerarySection
import com.foodagent.app.feature.spatial.SpatialMarkerHelper
import com.foodagent.app.feature.spatial.WebViewSpatialMapRenderer
import com.foodagent.app.ui.theme.AccentAmber
import com.foodagent.app.ui.theme.AccentAmberSoft
import com.foodagent.app.ui.theme.AccentBlue
import com.foodagent.app.ui.theme.AccentBlueSoft
import com.foodagent.app.ui.theme.AccentGreen
import com.foodagent.app.ui.theme.AccentGreenSoft
import com.foodagent.app.ui.theme.AccentOrange
import com.foodagent.app.ui.theme.AccentOrangeSoft
import com.foodagent.app.ui.theme.AccentRed
import com.foodagent.app.ui.theme.AccentRedSoft
import com.foodagent.app.ui.theme.AccentViolet
import com.foodagent.app.ui.theme.AccentVioletSoft
import com.foodagent.app.ui.theme.BorderGray
import com.foodagent.app.ui.theme.BrandCharcoal
import com.foodagent.app.ui.theme.CanvasGray
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.SurfaceGray100
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(viewModel: ChatViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val activeChallenge by viewModel.activeChallenge.collectAsState()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var showPinboardSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    val openSettings = {
        viewModel.refreshSettingsPanelState()
        showSettingsSheet = true
    }

    var pendingMapLocatePermission by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val fromMap = pendingMapLocatePermission
        pendingMapLocatePermission = false
        viewModel.onLocationPermissionResult(granted, fromMapLocate = fromMap)
    }

    val requestMapUserLocation = {
        if (viewModel.hasLocationPermission()) {
            viewModel.refreshMapUserLocation(silent = false)
        } else {
            pendingMapLocatePermission = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
        }
    }

    LaunchedEffect(uiState.isInitialized) {
        if (uiState.isInitialized && viewModel.hasLocationPermission()) {
            viewModel.refreshMapUserLocation(silent = true)
        }
    }

    val lastMsgContentLen = uiState.messages.lastOrNull()?.content?.length ?: 0
    val lastMsgToolCount = uiState.messages.lastOrNull()?.tools?.size ?: 0
    LaunchedEffect(uiState.messages.size, lastMsgContentLen, lastMsgToolCount) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    val activeTitle = uiState.sessions.firstOrNull { it.sessionId == uiState.activeSessionId }?.title
        ?: "食途 · Where-In"
    val modelStatusSubtext = if (uiState.hasLlmApiKey) {
        "${uiState.config.llmModel} · 端侧直连"
    } else {
        "待配置 LLM Key · 点击设置"
    }

    val mainContent: @Composable (Boolean) -> Unit = { isWideLayout ->
        Scaffold(
            containerColor = CanvasGray,
            topBar = {
                ChatTopBar(
                    activeTitle = activeTitle,
                    modelReady = uiState.hasLlmApiKey,
                    statusSubtext = modelStatusSubtext,
                    pinCount = uiState.pinnedShops.size,
                    showMenuButton = !isWideLayout,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onNewSession = { viewModel.startNewSession() },
                    onOpenPinboard = { showPinboardSheet = true },
                    onOpenSettings = openSettings
                )
            },
            bottomBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PureWhite),
                    contentAlignment = Alignment.Center
                ) {
                    ComposerBar(
                        text = inputText,
                        onTextChange = { inputText = it },
                        isStreaming = uiState.isStreaming,
                        pinCount = uiState.pinnedShops.size,
                        attachPinboard = uiState.attachPinboardOnSend,
                        onOpenPinboard = { showPinboardSheet = true },
                        onAppendChip = { chip ->
                            inputText = if (inputText.isBlank()) chip else "$inputText $chip"
                        },
                        onSend = {
                            val q = inputText.trim()
                            if (q.isNotEmpty()) {
                                if (!uiState.hasLlmApiKey) {
                                    openSettings()
                                } else {
                                    inputText = ""
                                    viewModel.sendMessage(q)
                                }
                            }
                        },
                        onStop = { viewModel.stopStreaming() },
                        modifier = if (isWideLayout) Modifier.widthIn(max = 600.dp) else Modifier.fillMaxWidth()
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                val columnMod = if (isWideLayout) {
                    Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxHeight()
                } else {
                    Modifier.fillMaxSize()
                }

                Column(modifier = columnMod) {
                    val showMissingKeyGuide = uiState.isInitialized && !uiState.hasLlmApiKey
                    if (showMissingKeyGuide || !uiState.gpsNotice.isNullOrBlank() || !uiState.statusNotice.isNullOrBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (showMissingKeyGuide) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(PureWhite)
                                        .border(1.dp, AccentAmber.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                        .clickable(onClick = openSettings)
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = "尚未配置 LLM API Key",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = InkPrimary
                                        )
                                        Text(
                                            text = "默认支持 DeepSeek 标准 OpenAI 接口，填入 Key 即可纯手机端零部署开跑",
                                            fontSize = 11.sp,
                                            color = InkSecondary
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(BrandCharcoal)
                                            .padding(horizontal = 11.dp, vertical = 6.dp)
                                    ) {
                                        Text("去配置 →", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                                    }
                                }
                            }

                            uiState.gpsNotice?.let { notice ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(AccentBlueSoft)
                                        .clickable { viewModel.dismissStatusNotice() }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(notice, fontSize = 12.sp, color = AccentBlue)
                                }
                            }

                            uiState.statusNotice?.let { notice ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(AccentAmberSoft)
                                        .clickable { viewModel.dismissStatusNotice() }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(notice, fontSize = 12.sp, color = AccentAmber)
                                }
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (uiState.messages.isEmpty()) {
                            EmptyWelcomeState(
                                modelReady = uiState.hasLlmApiKey,
                                statusText = modelStatusSubtext,
                                latestSession = uiState.sessions.firstOrNull(),
                                onOpenSettings = openSettings,
                                onResumeSession = { sid -> viewModel.selectSession(sid) },
                                onPromptSelected = { prompt ->
                                    if (!uiState.hasLlmApiKey) {
                                        openSettings()
                                    } else {
                                        viewModel.sendMessage(prompt)
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(uiState.messages, key = { it.id }) { message ->
                                    if (message.role == MessageRole.USER) {
                                        UserMessageBubble(message.content)
                                    } else {
                                        AssistantTurnBlock(
                                            message = message,
                                            pinnedShops = uiState.pinnedShops,
                                            userLocationGcj02 = uiState.mapUserLocationGcj02,
                                            onRequestUserLocation = requestMapUserLocation,
                                            onTogglePin = { viewModel.togglePinShop(it) },
                                            onTogglePinMarker = { viewModel.togglePinMarker(it) },
                                            onInspectShop = { viewModel.openShopDetail(it) },
                                            onAskFollowUp = { followUp ->
                                                if (!uiState.hasLlmApiKey) openSettings()
                                                else viewModel.sendMessage(followUp)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideTablet = maxWidth >= 720.dp
        if (isWideTablet) {
            Row(modifier = Modifier.fillMaxSize().background(CanvasGray)) {
                Surface(
                    color = PureWhite,
                    modifier = Modifier.width(272.dp).fillMaxHeight()
                ) {
                    SessionHistoryDrawerContent(
                        sessions = uiState.sessions,
                        activeSessionId = uiState.activeSessionId,
                        modelReady = uiState.hasLlmApiKey,
                        statusText = modelStatusSubtext,
                        onNewChat = { viewModel.startNewSession() },
                        onSelectSession = { sid -> viewModel.selectSession(sid) },
                        onDeleteSession = { sid -> viewModel.deleteSession(sid) }
                    )
                }
                VerticalDivider(color = BorderGray)
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    mainContent(true)
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = PureWhite,
                        modifier = Modifier.width(300.dp)
                    ) {
                        SessionHistoryDrawerContent(
                            sessions = uiState.sessions,
                            activeSessionId = uiState.activeSessionId,
                            modelReady = uiState.hasLlmApiKey,
                            statusText = modelStatusSubtext,
                            onNewChat = {
                                viewModel.startNewSession()
                                scope.launch { drawerState.close() }
                            },
                            onSelectSession = { sid ->
                                viewModel.selectSession(sid)
                                scope.launch { drawerState.close() }
                            },
                            onDeleteSession = { sid -> viewModel.deleteSession(sid) }
                        )
                    }
                }
            ) {
                mainContent(false)
            }
        }
    }

    // Screen 03: Shop Dossier Red/Black List ModalBottomSheet
    val inspecting = uiState.inspectingShop
    if (inspecting != null) {
        val allControversies = uiState.messages.flatMap { it.controversies }
        val isPinned = uiState.pinnedShops.any {
            it.id == inspecting.id ||
                ShopHashUtils.normalizeDedupKey(it.name) == ShopHashUtils.normalizeDedupKey(inspecting.name)
        }
        ShopDetailBottomSheet(
            shop = inspecting,
            controversies = allControversies,
            isPinned = isPinned,
            onTogglePin = { viewModel.togglePinShop(inspecting) },
            onAskAboutShop = { prompt ->
                if (!uiState.hasLlmApiKey) openSettings()
                else viewModel.sendMessage(prompt)
            },
            onDismiss = { viewModel.openShopDetail(null) }
        )
    }

    // Screen 05: Pinboard & Fuzzy Itinerary BottomSheet
    if (showPinboardSheet) {
        PinboardBottomSheet(
            pinnedShops = uiState.pinnedShops,
            attachPinboardOnSend = uiState.attachPinboardOnSend,
            onToggleAttach = { viewModel.toggleAttachPinboard(it) },
            onRemoveShop = { viewModel.removePinnedShop(it) },
            onClearAll = { viewModel.clearPinboard() },
            onDispatchScenario = { prompt, pins ->
                if (!uiState.hasLlmApiKey) openSettings()
                else viewModel.sendMessage(prompt, forcePins = pins)
            },
            onDismiss = { showPinboardSheet = false }
        )
    }

    if (showSettingsSheet) {
        val hostContext = LocalContext.current
        SettingsBottomSheet(
            config = uiState.config,
            hasLlmApiKey = uiState.hasLlmApiKey,
            llmApiKeyMasked = uiState.llmApiKeyMasked,
            hasAmapApiKey = uiState.hasAmapApiKey,
            amapApiKeyMasked = uiState.amapApiKeyMasked,
            isKeyStorePersistentEncrypted = uiState.isKeyStorePersistentEncrypted,
            isIgnoringBatteryOptimizations = uiState.isIgnoringBatteryOptimizations,
            xhsLoginState = uiState.xhsLoginState,
            dianpingLoginState = uiState.dianpingLoginState,
            diagnostics = uiState.diagnostics,
            isRunningDiagnostics = uiState.isRunningDiagnostics,
            cacheStats = uiState.cacheStats,
            hasDiagnosticReport = uiState.hasDiagnosticReport,
            onSaveSettings = { nextConfig, llmKeyInput, amapKeyInput ->
                viewModel.saveAllSettings(nextConfig, llmKeyInput, amapKeyInput)
            },
            onClearLlmKey = { viewModel.clearLlmApiKey() },
            onClearAmapKey = { viewModel.clearAmapApiKey() },
            onToggleXhs = { viewModel.updateDataSourceToggles(enableXhs = it) },
            onToggleDianping = { viewModel.updateDataSourceToggles(enableDianping = it) },
            onToggleCtrip = { viewModel.updateDataSourceToggles(enableCtrip = it) },
            onToggleAmap = { viewModel.updateDataSourceToggles(enableAmap = it) },
            onToggleAttachGps = { enabled ->
                if (enabled && !viewModel.hasLocationPermission()) {
                    locationPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                } else {
                    viewModel.updateDataSourceToggles(attachRequestGpsOnce = enabled)
                }
            },
            onOpenPlatformAuthSheet = { platform ->
                showSettingsSheet = false
                viewModel.openPlatformChallengePreview(platform)
            },
            onRequestIgnoreBatteryOptimizations = {
                viewModel.openBatteryOptimizationSettings(hostContext)
            },
            onRunDiagnostics = { viewModel.runAllDiagnostics() },
            onClearToolCache = { viewModel.clearToolCache() },
            onClearAllCaches = { viewModel.clearAllCaches() },
            onGetDiagnosticLogText = { viewModel.getSanitizedDiagnosticReportForCopy() },
            onDismiss = { showSettingsSheet = false }
        )
    }

    // Foreground WebView Challenge Promotion Drawer (same live WebView instance)
    val challenge = activeChallenge
    if (challenge != null) {
        PlatformChallengeSheet(
            challenge = challenge,
            onContinue = { viewModel.onChallengeContinue() },
            onRetry = { viewModel.onChallengeRetry() },
            onCancel = { viewModel.onChallengeCancel() }
        )
    }
}

@Composable
private fun ChatTopBar(
    activeTitle: String,
    modelReady: Boolean,
    statusSubtext: String,
    pinCount: Int,
    showMenuButton: Boolean,
    onOpenDrawer: () -> Unit,
    onNewSession: () -> Unit,
    onOpenPinboard: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PureWhite)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (showMenuButton) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CanvasGray)
                            .clickable(onClick = onOpenDrawer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Menu,
                            contentDescription = "历史会话",
                            tint = InkPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = !modelReady, onClick = onOpenSettings)
                ) {
                    Text(
                        text = activeTitle,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (modelReady) AccentGreen else AccentAmber)
                        )
                        Text(
                            text = statusSubtext,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (modelReady) AccentGreen else AccentAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Dark Charcoal Pinboard Pill
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (pinCount > 0) BrandCharcoal else SurfaceGray100)
                        .clickable(onClick = onOpenPinboard)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ShoppingBag,
                        contentDescription = "预选车",
                        tint = if (pinCount > 0) PureWhite else InkPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (pinCount > 0) "预选车 $pinCount" else "预选车",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (pinCount > 0) PureWhite else InkPrimary
                    )
                }

                if (showMenuButton) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CanvasGray)
                            .clickable(onClick = onNewSession),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "新对话",
                            tint = InkPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (modelReady) CanvasGray else AccentAmberSoft)
                        .clickable(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "模型与数据源配置",
                        tint = if (modelReady) InkSecondary else AccentAmber,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = BorderGray)
    }
}

@Composable
private fun EmptyWelcomeState(
    modelReady: Boolean,
    statusText: String,
    latestSession: SessionThread?,
    onOpenSettings: () -> Unit,
    onResumeSession: (String) -> Unit,
    onPromptSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Pure On-Device Runtime Context Capsule
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenSettings),
            shape = RoundedCornerShape(12.dp),
            color = PureWhite,
            shadowElevation = 1.5.dp,
            tonalElevation = 0.dp,
            border = BorderStroke(1.dp, BorderGray)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocationOn,
                    contentDescription = null,
                    tint = if (modelReady) AccentBlue else AccentAmber,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "纯端侧探店与出行工作台",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary
                )
                Text(
                    text = "· $statusText",
                    fontSize = 11.sp,
                    color = if (modelReady) InkMuted else AccentAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Editorial Hero Title Block
        Column(
            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "去哪吃，怎么排行程？",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = InkPrimary,
                letterSpacing = (-0.5).sp
            )
            Text(
                text = "本机直连小红书食客真评、大众点评红黑榜、携程酒店口碑与高德实测路网，零部署自主推理吃住行方案。",
                fontSize = 13.sp,
                color = InkSecondary,
                lineHeight = 19.sp
            )
        }

        // 3 Elevated Tactile Scenario Discovery Cards
        ScenarioDiscoveryCard(
            title = "本地早茶与地道小吃",
            badge = "多源核验",
            badgeBg = AccentOrangeSoft,
            badgeFg = AccentOrange,
            promptPreview = "“泰州本地人常去的早茶和特色小吃有哪些？”",
            icon = Icons.Outlined.LocalCafe,
            onClick = { onPromptSelected("泰州本地人常去的早茶和特色小吃有哪些？") }
        )

        ScenarioDiscoveryCard(
            title = "跨城住哪最顺路？",
            badge = "携程+高德",
            badgeBg = AccentVioletSoft,
            badgeFg = AccentViolet,
            promptPreview = "“本周五入住泰州，找 200 内 2024+ 华住/如家酒店，吃早茶方便”",
            icon = Icons.Outlined.Hotel,
            onClick = {
                onPromptSelected(
                    "帮我找一家泰州酒店，我本周五过去，想体验早茶和特色小吃，中餐也吃一点，通勤方便性价比高，开业/装修时间2024以后，华住会/如家连锁优先，预算200以内，大床最好双床也行。"
                )
            }
        )

        ScenarioDiscoveryCard(
            title = "模糊时间与朋友汇合",
            badge = "防打烊算路",
            badgeBg = AccentBlueSoft,
            badgeFg = AccentBlue,
            promptPreview = "“半小时后到酒店休整，朋友从高铁站过来一起吃，避免跑空打烊”",
            icon = Icons.Outlined.Schedule,
            onClick = {
                onPromptSelected("我半小时后到酒店休整40分钟，朋友11:30从泰州站过来汇合，请结合早茶和淮扬菜营业时间帮我们规划顺路方案，避免跑空打烊。")
            }
        )

        // Resume Last Session Card
        if (latestSession != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceGray100)
                    .clickable { onResumeSession(latestSession.sessionId) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "继续上次调研会话",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkMuted
                    )
                    Text(
                        text = "${latestSession.title} · ${latestSession.messages.size} 条记录",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(PureWhite)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text("恢复", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = InkPrimary)
                }
            }
        }
    }
}

@Composable
private fun ScenarioDiscoveryCard(
    title: String,
    badge: String,
    badgeBg: Color,
    badgeFg: Color,
    promptPreview: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = PureWhite,
        shadowElevation = 2.dp,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, BorderGray)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(21.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(badgeBg)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = badgeFg
                        )
                    }
                }
                Text(
                    text = promptPreview,
                    fontSize = 12.sp,
                    color = InkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp
                )
            }

            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = InkMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun UserMessageBubble(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                .background(BrandCharcoal)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                text = text,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = PureWhite,
                lineHeight = 20.sp
            )
        }
    }
}

@Composable
private fun AssistantTurnBlock(
    message: ChatMessage,
    pinnedShops: List<com.foodagent.app.core.model.PinnedShop>,
    userLocationGcj02: Pair<Double, Double>?,
    onRequestUserLocation: () -> Unit,
    onTogglePin: (com.foodagent.app.core.model.RestaurantCard) -> Unit,
    onTogglePinMarker: (com.foodagent.app.core.model.SpatialMarker) -> Unit,
    onInspectShop: (com.foodagent.app.core.model.RestaurantCard) -> Unit,
    onAskFollowUp: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TurnActivitySection(
            tools = message.tools,
            isStreaming = message.isStreaming
        )

        if (message.error != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentRedSoft)
                    .padding(12.dp)
            ) {
                Text(
                    text = message.error,
                    fontSize = 12.5.sp,
                    color = AccentRed
                )
            }
        }

        if (message.content.isNotBlank()) {
            MarkdownText(markdown = message.content)
        }

        val plan = message.spatialPlan
        if (plan != null) {
            SpatialItinerarySection(
                plan = plan,
                restaurants = message.restaurants,
                userLocationGcj02 = userLocationGcj02,
                pinnedShops = pinnedShops,
                onRequestUserLocation = onRequestUserLocation,
                onTogglePinMarker = onTogglePinMarker,
                onAskFollowUp = onAskFollowUp
            )
        } else if (SpatialMarkerHelper.buildOrderedMarkers(null, message.restaurants).isNotEmpty()) {
            WebViewSpatialMapRenderer.Render(
                plan = null,
                restaurants = message.restaurants,
                selectedMarkerId = null,
                userLocationGcj02 = userLocationGcj02,
                pinnedShops = pinnedShops,
                onRequestUserLocation = onRequestUserLocation,
                onTogglePinMarker = onTogglePinMarker,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (message.restaurants.isNotEmpty()) {
            RestaurantCardsSection(
                restaurants = message.restaurants,
                pinnedShops = pinnedShops,
                onTogglePin = onTogglePin,
                onInspectShop = onInspectShop
            )
        }

        val usage = message.tokenUsage
        if (!message.isStreaming && usage != null && usage.totalTokens > 0) {
            TokenUsageFooter(usage = usage)
        }
    }
}

@Composable
private fun TokenUsageFooter(usage: TurnTokenUsage) {
    val totalText = formatTokensCompact(usage.totalTokens)
    val inText = formatTokensCompact(usage.promptTokens)
    val outText = formatTokensCompact(usage.completionTokens)
    val cachePart = if (usage.cachedPromptTokens > 0) {
        " · 缓存命中 ${formatTokensCompact(usage.cachedPromptTokens)}"
    } else ""
    val roundsPart = if (usage.rounds > 0) " · ${usage.rounds} 轮" else ""
    val costPart = usage.estimatedCostYuan?.let { c ->
        " · 约 ¥${String.format(Locale.US, "%.4f", c).trimEnd('0').trimEnd('.')}"
    }.orEmpty()

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(PureWhite)
            .border(1.dp, BorderGray, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "本次约 $totalText tokens（输入 $inText · 输出 $outText$cachePart$roundsPart）$costPart",
            fontSize = 10.5.sp,
            color = InkMuted
        )
    }
}

private fun formatTokensCompact(count: Int): String {
    return if (count >= 1000) {
        String.format(Locale.US, "%.1fk", count / 1000.0)
    } else {
        count.toString()
    }
}

@Composable
private fun ComposerBar(
    text: String,
    onTextChange: (String) -> Unit,
    isStreaming: Boolean,
    pinCount: Int,
    attachPinboard: Boolean,
    onOpenPinboard: () -> Unit,
    onAppendChip: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .navigationBarsPadding()
            .imePadding()
            .background(PureWhite)
    ) {
        HorizontalDivider(color = BorderGray)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (pinCount > 0 && attachPinboard) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(AccentGreenSoft)
                        .clickable(onClick = onOpenPinboard)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "● 已挂载 $pinCount 家预选店参与算路",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = AccentGreen
                    )
                }
            }
            QuickAppendChip("本周五") { onAppendChip("本周五") }
            QuickAppendChip("预算 ≤¥200") { onAppendChip("预算200以内") }
            QuickAppendChip("华住/如家优先") { onAppendChip("华住会或如家连锁优先") }
            QuickAppendChip("避开打烊") { onAppendChip("按营业时间排防跑空") }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(CanvasGray)
                    .border(1.dp, BorderGray, RoundedCornerShape(999.dp))
                    .padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (text.isEmpty()) {
                        Text(
                            text = "问我想吃的品类、预算或出发时间…",
                            fontSize = 13.sp,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = onTextChange,
                        textStyle = TextStyle(
                            fontSize = 13.5.sp,
                            color = InkPrimary,
                            lineHeight = 19.sp
                        ),
                        cursorBrush = SolidColor(BrandCharcoal),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { if (!isStreaming) onSend() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                val canSend = text.isNotBlank() && !isStreaming
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isStreaming || canSend -> BrandCharcoal
                                else -> SurfaceGray100
                            }
                        )
                        .clickable(enabled = isStreaming || canSend) {
                            if (isStreaming) onStop() else onSend()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isStreaming) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = if (isStreaming) "停止" else "发送",
                        tint = if (isStreaming || canSend) PureWhite else InkMuted,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickAppendChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(CanvasGray)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = InkSecondary
        )
    }
}

@Composable
private fun SessionHistoryDrawerContent(
    sessions: List<SessionThread>,
    activeSessionId: String,
    modelReady: Boolean,
    statusText: String,
    onNewChat: () -> Unit,
    onSelectSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit
) {
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "食途 · Where-In",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary
                )
                Text(
                    text = statusText,
                    fontSize = 10.5.sp,
                    color = if (modelReady) AccentGreen else AccentAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(BrandCharcoal)
                    .clickable(onClick = onNewChat)
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = PureWhite,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(3.dp))
                Text("新对话", fontSize = 11.5.sp, color = PureWhite, fontWeight = FontWeight.Medium)
            }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = BorderGray)
        Spacer(Modifier.height(10.dp))

        Text(
            text = "历史会话",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = InkMuted,
            modifier = Modifier.padding(bottom = 6.dp)
        )

        if (sessions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("暂无历史探店记录", fontSize = 12.5.sp, color = InkMuted)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(sessions, key = { it.sessionId }) { session ->
                    val isSelected = session.sessionId == activeSessionId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (isSelected) CanvasGray else PureWhite)
                            .clickable { onSelectSession(session.sessionId) }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.title,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${fmt.format(Date(session.updatedAt))} · ${session.messages.size} 条消息",
                                fontSize = 10.5.sp,
                                color = InkMuted
                            )
                        }
                        IconButton(
                            onClick = { onDeleteSession(session.sessionId) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "删除",
                                tint = InkMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
