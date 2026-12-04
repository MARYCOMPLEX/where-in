package com.foodagent.app.feature.chat

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Hotel
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.foodagent.app.core.external.ExternalAppLauncher
import com.foodagent.app.core.model.ChatMessage
import com.foodagent.app.core.model.HotelCandidate
import com.foodagent.app.core.model.MessageRole
import com.foodagent.app.core.model.RestaurantCard
import com.foodagent.app.core.model.SessionThread
import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.core.model.SpatialMarker
import com.foodagent.app.core.model.TurnTokenUsage
import com.foodagent.app.feature.chat.components.EvidenceAndControversySection
import com.foodagent.app.feature.chat.components.MarkdownText
import com.foodagent.app.feature.chat.components.PinboardBottomSheet
import com.foodagent.app.feature.chat.components.PlatformChallengeSheet
import com.foodagent.app.feature.chat.components.PlatformQrLoginModal
import com.foodagent.app.feature.chat.components.RestaurantCardsSection
import com.foodagent.app.feature.chat.components.SettingsBottomSheet
import com.foodagent.app.feature.chat.components.ShopDetailBottomSheet
import com.foodagent.app.feature.chat.components.TurnActivitySection
import com.foodagent.app.feature.spatial.ConversationMapBundle
import com.foodagent.app.feature.spatial.DualModeMapExplorerDialog
import com.foodagent.app.feature.spatial.HotelsTabSection
import com.foodagent.app.feature.spatial.ItineraryTabSection
import com.foodagent.app.feature.spatial.MapScope
import com.foodagent.app.feature.spatial.MultiSourceChainStrip
import com.foodagent.app.feature.spatial.SpatialMarkerHelper
import com.foodagent.app.ui.theme.AccentAmber
import com.foodagent.app.ui.theme.AccentAmberSoft
import com.foodagent.app.ui.theme.AccentBlue
import com.foodagent.app.ui.theme.AccentBlueSoft
import com.foodagent.app.ui.theme.AccentOrange
import com.foodagent.app.ui.theme.AccentOrangeSoft
import com.foodagent.app.ui.theme.AccentRed
import com.foodagent.app.ui.theme.AccentRedSoft
import com.foodagent.app.ui.theme.CeladonCanvas
import com.foodagent.app.ui.theme.CeladonCanvasBottom
import com.foodagent.app.ui.theme.CeladonCanvasTop
import com.foodagent.app.ui.theme.CeladonDeepInk
import com.foodagent.app.ui.theme.CeladonPrimary
import com.foodagent.app.ui.theme.CeladonSoft
import com.foodagent.app.ui.theme.CeladonSoftBorder
import com.foodagent.app.ui.theme.ExternalJumpActionSheet
import com.foodagent.app.ui.theme.ExternalJumpRequest
import com.foodagent.app.ui.theme.GlassBorder
import com.foodagent.app.ui.theme.GlassBorderSubtle
import com.foodagent.app.ui.theme.GlassMuted
import com.foodagent.app.ui.theme.GlassSurface
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.LiquidGlassConfirmDialog
import com.foodagent.app.ui.theme.LiquidGlassUndoBar
import com.foodagent.app.ui.theme.LocalAdaptiveScreenSpec
import com.foodagent.app.ui.theme.NavigationActionSheet
import com.foodagent.app.ui.theme.NavigationTarget
import com.foodagent.app.ui.theme.PhoneDialActionSheet
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.ScreenSizeTier
import com.foodagent.app.ui.theme.safeBottomDockPadding
import com.foodagent.app.ui.theme.safeHorizontalEdges
import com.foodagent.app.ui.theme.safeTopBarPadding
import com.foodagent.app.ui.theme.turnColorForIndex
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class MapLaunchSpec(
    val scope: MapScope,
    val backLabel: String,
    val returnToPinboardOnBack: Boolean = false,
    val selectedMarkerId: String? = null
)

@Composable
fun ChatScreen(viewModel: ChatViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val activeChallenge by viewModel.activeChallenge.collectAsState()
    val qrLoginSession by viewModel.qrLoginSession.collectAsState()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val workspacePagerState = rememberPagerState(initialPage = 0, pageCount = { 5 })

    var inputText by remember { mutableStateOf("") }
    var showPinboardSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var settingsInitialTab by remember { mutableIntStateOf(0) }
    var mapLaunchSpec by remember { mutableStateOf<MapLaunchSpec?>(null) }

    // Global Liquid Glass Modals & Action Sheets state
    var pendingHotelSwap by remember { mutableStateOf<HotelCandidate?>(null) }
    var pendingMarkerHotelSwap by remember { mutableStateOf<SpatialMarker?>(null) }
    var showMissingKeyDialog by remember { mutableStateOf(false) }
    var activeNavigationTarget by remember { mutableStateOf<NavigationTarget?>(null) }
    var activePhoneDial by remember { mutableStateOf<Pair<String, String>?>(null) }
    var activeExternalJump by remember { mutableStateOf<ExternalJumpRequest?>(null) }

    val openSettingsAt: (Int) -> Unit = { tabIdx ->
        viewModel.refreshSettingsPanelState()
        settingsInitialTab = tabIdx
        showSettingsSheet = true
    }

    val hostContextForDebug = LocalContext.current
    val saveDebugLogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            viewModel.saveFullDebugLogsToUri(uri) { msg ->
                android.widget.Toast.makeText(hostContextForDebug, msg, android.widget.Toast.LENGTH_LONG).show()
            }
        }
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

    // Reset workspace tab to Overview when switching sessions
    LaunchedEffect(uiState.activeSessionId) {
        workspacePagerState.scrollToPage(0)
    }

    // Aggregate multi-turn conversation entities for the 5-Tab Workspace & Dual-Mode Map
    val conversationMapBundle = remember(uiState.messages) {
        SpatialMarkerHelper.buildConversationMarkers(uiState.messages)
    }
    val pinnedSubsetCount = remember(conversationMapBundle.markers, uiState.pinnedShops) {
        SpatialMarkerHelper.buildPinnedSubsetMarkers(conversationMapBundle.markers, uiState.pinnedShops).size
    }

    val allRestaurants = remember(uiState.messages) {
        val dedup = LinkedHashMap<String, RestaurantCard>()
        uiState.messages.forEach { msg ->
            msg.restaurants.forEach { r ->
                val key = ShopHashUtils.normalizeDedupKey(r.name).ifEmpty { r.id }
                dedup[key] = r
            }
        }
        dedup.values.mapIndexed { idx, r -> r.copy(rank = idx + 1) }
    }

    val allHotels = remember(uiState.messages) {
        val dedup = LinkedHashMap<String, HotelCandidate>()
        uiState.messages.forEach { msg ->
            msg.spatialPlan?.hotelCandidates.orEmpty().forEach { h ->
                val key = ShopHashUtils.normalizeDedupKey(h.name).ifEmpty { h.hotelId }
                dedup[key] = h
            }
        }
        dedup.values.toList()
    }

    val allMatrixCells = remember(uiState.messages) {
        uiState.messages.flatMap { it.spatialPlan?.matrixCells.orEmpty() }
            .distinctBy { "${it.originName}->${it.destinationName}" }
    }

    val latestItineraryPlan = remember(uiState.messages) {
        uiState.messages.lastOrNull { m ->
            val p = m.spatialPlan
            p != null && (p.timeline.isNotEmpty() || p.routes.isNotEmpty() || p.matrixCells.isNotEmpty())
        }?.spatialPlan ?: uiState.messages.lastOrNull { it.spatialPlan != null }?.spatialPlan
    }

    val latestWeather = remember(uiState.messages) {
        uiState.messages.lastOrNull { it.spatialPlan?.weather != null }?.spatialPlan?.weather
    }

    val allControversies = remember(uiState.messages) {
        uiState.messages.flatMap { it.controversies }.distinctBy { it.topic }
    }

    val allEvidence = remember(uiState.messages) {
        uiState.messages.flatMap { it.evidence }.distinctBy { "${it.title}|${it.excerpt.take(20)}" }
    }

    val turnCount = remember(uiState.messages) {
        uiState.messages.count { it.role == MessageRole.USER }.coerceAtLeast(if (uiState.messages.isNotEmpty()) 1 else 0)
    }

    val lastMsgContentLen = uiState.messages.lastOrNull()?.content?.length ?: 0
    val lastMsgToolCount = uiState.messages.lastOrNull()?.tools?.size ?: 0
    LaunchedEffect(uiState.messages.size, lastMsgContentLen, lastMsgToolCount) {
        if (uiState.messages.isNotEmpty() && workspacePagerState.currentPage == 0) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    val handleRequestPinHotel: (HotelCandidate) -> Unit = { hotel ->
        val existing = uiState.pinnedHotel
        val isSame = viewModel.isHotelPinned(hotel)
        if (existing != null && !isSame) {
            pendingHotelSwap = hotel
        } else {
            viewModel.pinOrToggleHotel(hotel)
        }
    }

    val handleRequestPinMarker: (SpatialMarker) -> Unit = { marker ->
        val isHotelMarker = SpatialMarkerHelper.normalizeKind(marker.kind) == "hotel"
        val existingHotel = uiState.pinnedHotel
        val normMk = ShopHashUtils.normalizeDedupKey(marker.name)
        val isSameHotel = existingHotel != null && (
            existingHotel.id == marker.id ||
                (normMk.isNotEmpty() && ShopHashUtils.normalizeDedupKey(existingHotel.name) == normMk)
            )
        if (isHotelMarker && existingHotel != null && !isSameHotel) {
            pendingMarkerHotelSwap = marker
        } else {
            viewModel.togglePinMarker(marker)
        }
    }

    val activeSessionObj = uiState.sessions.firstOrNull { it.sessionId == uiState.activeSessionId }
    val activeTitle = if (uiState.messages.isEmpty()) {
        "食途 · 新对话"
    } else {
        activeSessionObj?.title ?: "探店调研"
    }
    val modelStatusSubtext = if (uiState.hasLlmApiKey) {
        "${uiState.config.llmModel} · 端侧直连"
    } else {
        "待配置 LLM Key · 点击设置"
    }
    val activeSubtext = if (uiState.messages.isNotEmpty() && (allRestaurants.isNotEmpty() || allHotels.isNotEmpty())) {
        buildList {
            if (turnCount > 0) add("$turnCount 轮对话")
            if (allRestaurants.isNotEmpty()) add("${allRestaurants.size} 门店")
            if (allHotels.isNotEmpty()) add("${allHotels.size} 酒店")
        }.joinToString(" · ")
    } else {
        modelStatusSubtext
    }

    val screenSpec = LocalAdaptiveScreenSpec.current
    val canvasGradient = remember {
        Brush.verticalGradient(listOf(CeladonCanvasTop, CeladonCanvas, CeladonCanvasBottom))
    }

    val mainContent: @Composable (Boolean) -> Unit = { isWideLayout ->
        val isCenteredWide = isWideLayout || screenSpec.tier == ScreenSizeTier.MEDIUM
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                ChatTopBar(
                    activeTitle = activeTitle,
                    modelReady = uiState.hasLlmApiKey,
                    statusSubtext = activeSubtext,
                    mapMarkerCount = conversationMapBundle.markers.size,
                    pinCount = uiState.pinnedShops.size,
                    hasUpdateBadge = uiState.appUpdate.hasUpdateBadge,
                    showMenuButton = !isWideLayout,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onOpenConversationMap = {
                        mapLaunchSpec = MapLaunchSpec(
                            scope = MapScope.CONVERSATION,
                            backLabel = "返回对话",
                            returnToPinboardOnBack = false
                        )
                    },
                    onOpenPinboard = { showPinboardSheet = true },
                    onOpenSettings = { openSettingsAt(0) }
                )
            },
            bottomBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PureWhite.copy(alpha = 0.96f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.isViewingArchivedSession) {
                        ArchivedReadOnlyFooter(
                            onRestoreNow = { viewModel.restoreSession(uiState.activeSessionId, selectAfterRestore = true) },
                            modifier = if (isCenteredWide) Modifier.widthIn(max = 680.dp) else Modifier.fillMaxWidth()
                        )
                    } else {
                        ComposerBar(
                            text = inputText,
                            onTextChange = { inputText = it },
                            isStreaming = uiState.isStreaming,
                            pinnedHotelCount = if (uiState.pinnedHotel != null) 1 else 0,
                            pinnedRestaurantCount = uiState.pinnedRestaurants.size,
                            attachPinboard = uiState.attachPinboardOnSend,
                            onOpenPinboard = { showPinboardSheet = true },
                            onAppendChip = { chip ->
                                inputText = if (inputText.isBlank()) chip else "$inputText $chip"
                            },
                            onSend = {
                                val q = inputText.trim()
                                if (q.isNotEmpty()) {
                                    if (!uiState.hasLlmApiKey) {
                                        showMissingKeyDialog = true
                                    } else {
                                        inputText = ""
                                        scope.launch { workspacePagerState.animateScrollToPage(0) }
                                        viewModel.sendMessage(q)
                                    }
                                }
                            },
                            onStop = { viewModel.stopStreaming() },
                            modifier = if (isCenteredWide) Modifier.widthIn(max = 680.dp) else Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(canvasGradient)
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                val columnMod = if (isCenteredWide) {
                    Modifier.widthIn(max = 720.dp).fillMaxHeight()
                } else {
                    Modifier.fillMaxSize()
                }

                Column(modifier = columnMod) {
                    // Calm Read-Only Archived Preview Top Banner
                    if (uiState.isViewingArchivedSession) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(AccentAmberSoft)
                                .border(1.dp, AccentAmber.copy(alpha = 0.22f))
                                .safeHorizontalEdges(spec = screenSpec)
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Archive, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "已归档会话 · 只读预览",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentAmber
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(CeladonPrimary)
                                    .clickable { viewModel.restoreSession(uiState.activeSessionId, selectAfterRestore = true) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Outlined.Restore, contentDescription = null, tint = PureWhite, modifier = Modifier.size(15.dp))
                                Text("立即恢复", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                            }
                        }
                    }

                    // Slim Quick-Export Banner shown ONLY when Debug Mode is enabled
                    if (uiState.config.debugModeEnabled) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CeladonSoft.copy(alpha = 0.85f))
                                .border(0.8.dp, CeladonPrimary.copy(alpha = 0.25f))
                                .safeHorizontalEdges(spec = screenSpec)
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { openSettingsAt(5) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(CeladonPrimary)
                                )
                                Text(
                                    text = "DEBUG 详细日志录制中 · 自动脱敏",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CeladonPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 34.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(PureWhite)
                                        .border(1.dp, CeladonPrimary.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                                        .clickable { openSettingsAt(5) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("管理", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = CeladonPrimary)
                                }
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 34.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(CeladonPrimary)
                                        .clickable {
                                            viewModel.shareFullDebugLogs(hostContextForDebug) { msg ->
                                                android.widget.Toast.makeText(hostContextForDebug, msg, android.widget.Toast.LENGTH_LONG).show()
                                            }
                                        }
                                        .padding(horizontal = 13.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("一键导出", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                                }
                            }
                        }
                    }

                    // Contextual Notices (Missing Key / GPS / Status)
                    val showMissingKeyGuide = uiState.isInitialized && !uiState.hasLlmApiKey
                    if (showMissingKeyGuide || !uiState.gpsNotice.isNullOrBlank() || !uiState.statusNotice.isNullOrBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .safeHorizontalEdges(spec = screenSpec)
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (showMissingKeyGuide) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(GlassSurface)
                                        .border(1.dp, AccentAmber.copy(alpha = 0.42f), RoundedCornerShape(16.dp))
                                        .clickable { openSettingsAt(1) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("尚未配置 LLM API Key", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                                        Text("默认支持 DeepSeek 标准 OpenAI 接口，填入 Key 即可纯端侧开跑", fontSize = 12.5.sp, color = InkSecondary, lineHeight = 18.sp)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 38.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(CeladonPrimary)
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("去配置 →", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                                    }
                                }
                            }
                            uiState.gpsNotice?.let { notice ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(AccentBlueSoft)
                                        .clickable { viewModel.dismissStatusNotice() }
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(notice, fontSize = 13.5.sp, color = AccentBlue, lineHeight = 19.sp)
                                }
                            }
                            uiState.statusNotice?.let { notice ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(AccentAmberSoft)
                                        .clickable { viewModel.dismissStatusNotice() }
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(notice, fontSize = 13.5.sp, color = AccentAmber, lineHeight = 19.sp)
                                }
                            }
                        }
                    }

                    // Main Content: Empty Welcome State (Zero Map) OR 5-Tab Active Workspace
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (uiState.messages.isEmpty()) {
                            EmptyWelcomeState(
                                modelReady = uiState.hasLlmApiKey,
                                statusText = modelStatusSubtext,
                                latestSession = uiState.activeSessions.firstOrNull(),
                                onOpenSettings = { openSettingsAt(1) },
                                onResumeSession = { sid -> viewModel.selectSession(sid) },
                                onPromptSelected = { prompt ->
                                    if (!uiState.hasLlmApiKey) {
                                        showMissingKeyDialog = true
                                    } else {
                                        viewModel.sendMessage(prompt)
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // 5-Tab Liquid Glass Workspace Strip (`综述` | `门店 N` | `酒店 N` | `行程` | `口碑`)
                                WorkspaceTabBar(
                                    currentPage = workspacePagerState.currentPage,
                                    restaurantCount = allRestaurants.size,
                                    hotelCount = allHotels.size,
                                    hasItinerary = latestItineraryPlan != null && (
                                        latestItineraryPlan.timeline.isNotEmpty() ||
                                            latestItineraryPlan.routes.isNotEmpty() ||
                                            latestItineraryPlan.matrixCells.isNotEmpty()
                                        ),
                                    evidenceCount = allControversies.size + allEvidence.size,
                                    onSelectTab = { idx ->
                                        scope.launch { workspacePagerState.animateScrollToPage(idx) }
                                    }
                                )

                                HorizontalPager(
                                    state = workspacePagerState,
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                ) { page ->
                                    when (page) {
                                        // Tab 0: 综述 (Multi-turn conversation + Panoramic Map Entry Banner + Non-card Token Footer)
                                        0 -> LazyColumn(
                                            state = listState,
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(
                                                start = screenSpec.safeStartPadding,
                                                end = screenSpec.safeEndPadding,
                                                top = 14.dp,
                                                bottom = if (uiState.undoEvent != null) 80.dp else 20.dp
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            // Multi-Turn Panoramic Map Banner Card (ONLY when candidates exist!)
                                            if (!conversationMapBundle.isEmpty) {
                                                item(key = "conv_map_banner") {
                                                    ConversationPanoramicMapBanner(
                                                        bundle = conversationMapBundle,
                                                        onOpenMap = {
                                                            mapLaunchSpec = MapLaunchSpec(
                                                                scope = MapScope.CONVERSATION,
                                                                backLabel = "返回对话",
                                                                returnToPinboardOnBack = false
                                                            )
                                                        }
                                                    )
                                                }
                                            }

                                            items(uiState.messages, key = { it.id }) { message ->
                                                if (message.role == MessageRole.USER) {
                                                    UserMessageBubble(message.content)
                                                } else {
                                                    AssistantOverviewTurnBlock(
                                                        message = message,
                                                        onJumpToShops = {
                                                            scope.launch { workspacePagerState.animateScrollToPage(1) }
                                                        },
                                                        onJumpToHotels = {
                                                            scope.launch { workspacePagerState.animateScrollToPage(2) }
                                                        },
                                                        onJumpToItinerary = {
                                                            scope.launch { workspacePagerState.animateScrollToPage(3) }
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        // Tab 1: 门店 (Category-filtered restaurant cards)
                                        1 -> Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(start = screenSpec.safeStartPadding, end = screenSpec.safeEndPadding, top = 14.dp, bottom = 28.dp)
                                        ) {
                                            RestaurantCardsSection(
                                                restaurants = allRestaurants,
                                                pinnedShops = uiState.pinnedShops,
                                                onTogglePin = { viewModel.togglePinShop(it) },
                                                onInspectShop = { viewModel.openShopDetail(it) }
                                            )
                                        }

                                        // Tab 2: 酒店 (Ctrip hotel cards -> Pin as Origin Hotel, NEVER auto-send LLM!)
                                        2 -> Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(start = screenSpec.safeStartPadding, end = screenSpec.safeEndPadding, top = 14.dp, bottom = 28.dp)
                                        ) {
                                            HotelsTabSection(
                                                hotels = allHotels,
                                                matrixCells = allMatrixCells,
                                                pinnedHotel = uiState.pinnedHotel,
                                                onRequestPinHotel = handleRequestPinHotel,
                                                onRequestExternalJump = { activeExternalJump = it }
                                            )
                                        }

                                        // Tab 3: 行程 (3 sub-segments: 时间轴 / 高德路段 / 通勤矩阵)
                                        3 -> Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(start = screenSpec.safeStartPadding, end = screenSpec.safeEndPadding, top = 14.dp, bottom = 28.dp)
                                        ) {
                                            ItineraryTabSection(
                                                plan = latestItineraryPlan,
                                                allMarkers = conversationMapBundle.markers,
                                                onRequestNavigate = { activeNavigationTarget = it }
                                            )
                                        }

                                        // Tab 4: 口碑 (2 sub-segments: 双面争议 / 小红书点评原帖)
                                        else -> Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(start = screenSpec.safeStartPadding, end = screenSpec.safeEndPadding, top = 14.dp, bottom = 28.dp)
                                        ) {
                                            EvidenceAndControversySection(
                                                controversies = allControversies,
                                                evidence = allEvidence
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Floating Dark-Glass Undo Snackbar (docked safely at bottom above Composer)
                        val undoEv = uiState.undoEvent
                        androidx.compose.animation.AnimatedVisibility(
                            visible = undoEv != null,
                            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp)
                        ) {
                            if (undoEv != null) {
                                val msg = when (undoEv) {
                                    is UndoBannerEvent.ArchivedSession -> "已归档「${undoEv.title.take(14)}」（可在设置 → 归档恢复）"
                                    is UndoBannerEvent.RemovedPin -> "已从预选车移除「${undoEv.shop.name.take(14)}」"
                                }
                                LiquidGlassUndoBar(
                                    message = msg,
                                    actionLabel = "撤销",
                                    onAction = { viewModel.undoLastAction() },
                                    onDismiss = { viewModel.dismissUndoEvent() }
                                )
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
            Row(modifier = Modifier.fillMaxSize().background(CeladonCanvas)) {
                Surface(
                    color = PureWhite,
                    modifier = Modifier.width(284.dp).fillMaxHeight()
                ) {
                    SessionHistoryDrawerContent(
                        sessions = uiState.activeSessions,
                        archivedCount = uiState.archivedSessions.size,
                        activeSessionId = uiState.activeSessionId,
                        modelReady = uiState.hasLlmApiKey,
                        statusText = modelStatusSubtext,
                        versionName = uiState.appUpdate.currentVersionName,
                        hasUpdateBadge = uiState.appUpdate.hasUpdateBadge,
                        onNewChat = { viewModel.startNewSession() },
                        onSelectSession = { sid -> viewModel.selectSession(sid) },
                        onArchiveSession = { sid -> viewModel.archiveSession(sid) },
                        onOpenArchiveVault = { openSettingsAt(4) },
                        onOpenAboutPage = { openSettingsAt(6) }
                    )
                }
                VerticalDivider(color = GlassBorder)
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    mainContent(true)
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = PureWhite.copy(alpha = 0.98f),
                        modifier = Modifier.width(304.dp)
                    ) {
                        SessionHistoryDrawerContent(
                            sessions = uiState.activeSessions,
                            archivedCount = uiState.archivedSessions.size,
                            activeSessionId = uiState.activeSessionId,
                            modelReady = uiState.hasLlmApiKey,
                            statusText = modelStatusSubtext,
                            versionName = uiState.appUpdate.currentVersionName,
                            hasUpdateBadge = uiState.appUpdate.hasUpdateBadge,
                            onNewChat = {
                                viewModel.startNewSession()
                                scope.launch { drawerState.close() }
                            },
                            onSelectSession = { sid ->
                                viewModel.selectSession(sid)
                                scope.launch { drawerState.close() }
                            },
                            onArchiveSession = { sid -> viewModel.archiveSession(sid) },
                            onOpenArchiveVault = {
                                scope.launch { drawerState.close() }
                                openSettingsAt(4)
                            },
                            onOpenAboutPage = {
                                scope.launch { drawerState.close() }
                                openSettingsAt(6)
                            }
                        )
                    }
                }
            ) {
                mainContent(false)
            }
        }
    }

    // =========================================================================
    // Full-Screen Dual-Mode Map Explorer (Mode A: 对话全部 / Mode B: 我的预选子集)
    // =========================================================================
    val activeMapLaunch = mapLaunchSpec
    if (activeMapLaunch != null) {
        DualModeMapExplorerDialog(
            conversationBundle = conversationMapBundle,
            pinnedShops = uiState.pinnedShops,
            initialScope = activeMapLaunch.scope,
            backLabel = activeMapLaunch.backLabel,
            initialSelectedMarkerId = activeMapLaunch.selectedMarkerId,
            weather = latestWeather,
            userLocationGcj02 = uiState.mapUserLocationGcj02,
            onRequestUserLocation = requestMapUserLocation,
            onTogglePinMarker = handleRequestPinMarker,
            onInspectMarkerShop = { marker ->
                val norm = ShopHashUtils.normalizeDedupKey(marker.name)
                if (SpatialMarkerHelper.normalizeKind(marker.kind) == "hotel") {
                    mapLaunchSpec = null
                    scope.launch { workspacePagerState.animateScrollToPage(2) }
                } else {
                    val matchedShop = allRestaurants.firstOrNull {
                        it.id == marker.id || (norm.isNotEmpty() && ShopHashUtils.normalizeDedupKey(it.name) == norm)
                    } ?: RestaurantCard(
                        id = marker.id,
                        rank = marker.order ?: 1,
                        name = marker.name,
                        category = marker.badge,
                        rating = marker.rating,
                        averagePrice = marker.price.takeIf { it.isNotBlank() },
                        address = marker.address,
                        openingHours = marker.openingHours,
                        tel = marker.tel,
                        lat = marker.lat,
                        lng = marker.lng
                    )
                    mapLaunchSpec = null
                    viewModel.openShopDetail(matchedShop)
                }
            },
            onRequestNavigate = { activeNavigationTarget = it },
            onOpenPinboardFromMap = {
                mapLaunchSpec = null
                showPinboardSheet = true
            },
            onJumpToMessageInChat = { msgId ->
                scope.launch {
                    workspacePagerState.animateScrollToPage(0)
                    val targetIdx = uiState.messages.indexOfFirst { it.id == msgId }
                    if (targetIdx >= 0) {
                        val headerOffset = if (!conversationMapBundle.isEmpty) 1 else 0
                        listState.animateScrollToItem(targetIdx + headerOffset)
                    }
                }
            },
            onDismiss = {
                val returnToPin = activeMapLaunch.returnToPinboardOnBack
                mapLaunchSpec = null
                if (returnToPin) {
                    showPinboardSheet = true
                }
            }
        )
    }

    // Shop Dossier ModalBottomSheet
    val inspecting = uiState.inspectingShop
    if (inspecting != null) {
        val isPinned = uiState.pinnedShops.any {
            !it.isHotel && (
                it.id == inspecting.id ||
                    ShopHashUtils.normalizeDedupKey(it.name) == ShopHashUtils.normalizeDedupKey(inspecting.name)
                )
        }
        ShopDetailBottomSheet(
            shop = inspecting,
            controversies = allControversies,
            isPinned = isPinned,
            onTogglePin = { viewModel.togglePinShop(inspecting) },
            onPinAndOpenPinboard = {
                viewModel.ensureShopPinned(inspecting)
                showPinboardSheet = true
            },
            onRequestNavigate = { activeNavigationTarget = it },
            onRequestDial = { name, tel -> activePhoneDial = name to tel },
            onRequestExternalJump = { activeExternalJump = it },
            onDismiss = { viewModel.openShopDetail(null) }
        )
    }

    // 2-Tab Pinboard Sheet with built-in Subset Map Entry
    if (showPinboardSheet) {
        PinboardBottomSheet(
            pinnedShops = uiState.pinnedShops,
            pinnedSubsetMapCount = pinnedSubsetCount,
            attachPinboardOnSend = uiState.attachPinboardOnSend,
            onToggleAttach = { viewModel.toggleAttachPinboard(it) },
            onRemoveShop = { viewModel.removePinnedShop(it) },
            onClearAll = { viewModel.clearPinboard() },
            onOpenPinnedSubsetMap = {
                mapLaunchSpec = MapLaunchSpec(
                    scope = MapScope.PINNED,
                    backLabel = "返回预选车",
                    returnToPinboardOnBack = true
                )
            },
            onDispatchScenario = { prompt, pins ->
                if (!uiState.hasLlmApiKey) {
                    showMissingKeyDialog = true
                } else {
                    scope.launch { workspacePagerState.animateScrollToPage(0) }
                    viewModel.sendMessage(prompt, forcePins = pins)
                }
            },
            onDismiss = { showPinboardSheet = false }
        )
    }

    // 7-Tab Settings, Archive Vault & About/Update Sheet
    if (showSettingsSheet) {
        val hostContext = LocalContext.current
        SettingsBottomSheet(
            initialTabIndex = settingsInitialTab,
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
            debugLogStats = uiState.debugLogStats,
            archivedSessions = uiState.archivedSessions,
            appUpdate = uiState.appUpdate,
            repoUrl = viewModel.repositoryUrl(),
            changelogUrl = viewModel.changelogUrl(),
            releasesUrl = viewModel.releasesPageUrl(),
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
            onToggleDebugMode = { enabled -> viewModel.setDebugModeEnabled(enabled) },
            onGetFilteredDebugLog = { filter -> viewModel.getDebugLogTextForViewer(filter) },
            onShareDebugLogs = { onFeedback -> viewModel.shareFullDebugLogs(hostContext, onFeedback) },
            onSaveDebugLogsToFile = { saveDebugLogLauncher.launch(viewModel.suggestedDebugLogFilename()) },
            onClearDebugLogs = { viewModel.clearDebugLogs() },
            onPreviewArchivedSession = { sid -> viewModel.previewArchivedSession(sid) },
            onRestoreArchivedSession = { sid -> viewModel.restoreSession(sid, selectAfterRestore = false) },
            onPurgeArchivedSession = { sid -> viewModel.purgeSessionPermanently(sid) },
            onPurgeAllArchivedSessions = { viewModel.purgeAllArchivedSessions() },
            onCheckAppUpdate = { viewModel.checkForAppUpdate(silent = false) },
            onDownloadLatestApk = { viewModel.startDownloadLatestApk() },
            onCancelApkDownload = { viewModel.cancelApkDownload() },
            onInstallDownloadedApk = { viewModel.installDownloadedApk(hostContext) },
            onOpenUnknownSourcesSettings = { viewModel.openUnknownSourcesSettings(hostContext) },
            onDismiss = { showSettingsSheet = false }
        )
    }

    // Foreground Platform Security Challenge Gate (Card-first + On-Demand Interactive WebView)
    val challenge = activeChallenge
    if (challenge != null) {
        PlatformChallengeSheet(
            challenge = challenge,
            onContinue = { viewModel.onChallengeContinue() },
            onRetry = { viewModel.onChallengeRetry() },
            onCancel = { viewModel.onChallengeCancel() },
            onSwitchToQrLogin = { platform -> viewModel.openPlatformQrLogin(platform) }
        )
    }

    // Desktop-Channel QR Code Login Modal (with on-demand verification WebView popup)
    val activeQr = qrLoginSession
    if (activeQr != null) {
        val qrHostContext = LocalContext.current
        PlatformQrLoginModal(
            session = activeQr,
            onRefreshQr = { viewModel.refreshPlatformQrLogin() },
            onSaveQrToGallery = { viewModel.saveActiveQrToGallery() },
            onOpenPlatformApp = { ExternalAppLauncher.openPlatformAppForScan(qrHostContext, activeQr.platform) },
            onOpenVerificationWebView = { viewModel.openQrVerificationWebView() },
            onReloadVerificationWebView = { viewModel.reloadQrVerificationWebView() },
            onFinishVerificationWebView = { viewModel.finishQrVerificationWebViewAndResume() },
            onDismiss = { viewModel.dismissPlatformQrLogin() }
        )
    }

    // =========================================================================
    // Liquid Glass Action Sheets & Confirmation Modals
    // =========================================================================
    activeNavigationTarget?.let { target ->
        NavigationActionSheet(
            target = target,
            onDismiss = { activeNavigationTarget = null }
        )
    }

    activePhoneDial?.let { (name, rawTel) ->
        PhoneDialActionSheet(
            shopName = name,
            rawTel = rawTel,
            onDismiss = { activePhoneDial = null }
        )
    }

    activeExternalJump?.let { req ->
        ExternalJumpActionSheet(
            request = req,
            onDismiss = { activeExternalJump = null }
        )
    }

    pendingHotelSwap?.let { nextHotel ->
        val curName = uiState.pinnedHotel?.name.orEmpty()
        LiquidGlassConfirmDialog(
            title = "切换已选入住酒店？",
            message = "当前预选起点酒店为「$curName」，是否替换为「${nextHotel.name}」？（仅更新预选起点，不会立刻发送请求）",
            confirmText = "确认替换",
            icon = Icons.Outlined.SwapHoriz,
            onConfirm = { viewModel.pinOrToggleHotel(nextHotel) },
            onDismiss = { pendingHotelSwap = null }
        )
    }

    pendingMarkerHotelSwap?.let { nextMarker ->
        val curName = uiState.pinnedHotel?.name.orEmpty()
        LiquidGlassConfirmDialog(
            title = "切换已选入住酒店？",
            message = "当前预选起点酒店为「$curName」，是否替换为「${nextMarker.name}」？",
            confirmText = "确认替换",
            icon = Icons.Outlined.SwapHoriz,
            onConfirm = { viewModel.togglePinMarker(nextMarker) },
            onDismiss = { pendingMarkerHotelSwap = null }
        )
    }

    if (showMissingKeyDialog) {
        LiquidGlassConfirmDialog(
            title = "请先配置 LLM API Key",
            message = "食途采用纯手机端零部署架构，填入 DeepSeek 或兼容 OpenAI 接口的 API Key 即可开始多源探店与顺路规划（密钥仅加密存于本机）。",
            confirmText = "前往配置 →",
            icon = Icons.Outlined.Key,
            onConfirm = { openSettingsAt(1) },
            onDismiss = { showMissingKeyDialog = false }
        )
    }
}

@Composable
private fun ChatTopBar(
    activeTitle: String,
    modelReady: Boolean,
    statusSubtext: String,
    mapMarkerCount: Int,
    pinCount: Int,
    hasUpdateBadge: Boolean,
    showMenuButton: Boolean,
    onOpenDrawer: () -> Unit,
    onOpenConversationMap: () -> Unit,
    onOpenPinboard: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val spec = LocalAdaptiveScreenSpec.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PureWhite.copy(alpha = 0.94f))
            .safeTopBarPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = spec.topBarHeight)
                .safeHorizontalEdges(spec = spec)
                .padding(vertical = 6.dp),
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
                            .size(spec.iconTouchSize)
                            .clip(CircleShape)
                            .background(GlassMuted)
                            .clickable(onClick = onOpenDrawer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Menu,
                            contentDescription = "历史会话",
                            tint = InkPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = !modelReady, onClick = onOpenSettings),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = activeTitle,
                        fontSize = 17.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (modelReady) CeladonPrimary else AccentAmber)
                        )
                        Text(
                            text = statusSubtext,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (modelReady) InkSecondary else AccentAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val compactTopBar = spec.tier == ScreenSizeTier.COMPACT
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactTopBar) 5.dp else 8.dp)
            ) {
                // On-Demand Map Pill: ONLY visible when the conversation has retrieved candidates!
                if (mapMarkerCount > 0) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = if (compactTopBar) 36.dp else spec.chipHeight)
                            .clip(RoundedCornerShape(999.dp))
                            .background(CeladonPrimary)
                            .clickable(onClick = onOpenConversationMap)
                            .padding(horizontal = if (compactTopBar) 9.dp else 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocationOn,
                            contentDescription = "打开对话地图",
                            tint = PureWhite,
                            modifier = Modifier.size(if (compactTopBar) 14.dp else 16.dp)
                        )
                        Text(
                            text = "地图 $mapMarkerCount",
                            fontSize = if (compactTopBar) 12.5.sp else 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = PureWhite,
                            maxLines = 1
                        )
                    }
                }

                // Celadon Soft Pinboard Pill
                Row(
                    modifier = Modifier
                        .heightIn(min = if (compactTopBar) 36.dp else spec.chipHeight)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (pinCount > 0) CeladonSoft else GlassMuted)
                        .border(
                            1.dp,
                            if (pinCount > 0) CeladonSoftBorder else GlassBorderSubtle,
                            RoundedCornerShape(999.dp)
                        )
                        .clickable(onClick = onOpenPinboard)
                        .padding(horizontal = if (compactTopBar) 9.dp else 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = if (pinCount > 0) "预选 $pinCount" else "预选",
                        fontSize = if (compactTopBar) 12.5.sp else 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (pinCount > 0) CeladonPrimary else InkPrimary,
                        maxLines = 1
                    )
                }

                // Settings Button (with subtle Celadon dot when a new GitHub Release is available)
                Box {
                    Box(
                        modifier = Modifier
                            .size(spec.iconTouchSize)
                            .clip(CircleShape)
                            .background(if (modelReady) GlassMuted else AccentAmberSoft)
                            .clickable(onClick = onOpenSettings),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "配置",
                            tint = if (modelReady) InkSecondary else AccentAmber,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (hasUpdateBadge) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(CeladonPrimary)
                                .border(1.5.dp, PureWhite, CircleShape)
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = GlassBorderSubtle)
    }
}

@Composable
private fun WorkspaceTabBar(
    currentPage: Int,
    restaurantCount: Int,
    hotelCount: Int,
    hasItinerary: Boolean,
    evidenceCount: Int,
    onSelectTab: (Int) -> Unit
) {
    val spec = LocalAdaptiveScreenSpec.current
    val tabs = listOf(
        "综述",
        if (restaurantCount > 0) "门店 $restaurantCount" else "门店",
        if (hotelCount > 0) "酒店 $hotelCount" else "酒店",
        if (hasItinerary) "行程 ●" else "行程",
        if (evidenceCount > 0) "口碑" else "口碑"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PureWhite.copy(alpha = 0.92f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .safeHorizontalEdges(spec = spec)
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { idx, label ->
                val active = currentPage == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = spec.chipHeight)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) CeladonSoft else Color.Transparent)
                        .clickable { onSelectTab(idx) }
                        .padding(horizontal = 2.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = if (spec.tier == ScreenSizeTier.COMPACT) 12.5.sp else 14.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) CeladonPrimary else InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        HorizontalDivider(color = GlassBorderSubtle)
    }
}

/**
 * Multi-Turn Panoramic Conversation Map Entry Banner inside `综述` tab (matches prototype Screen 2).
 */
@Composable
private fun ConversationPanoramicMapBanner(
    bundle: ConversationMapBundle,
    onOpenMap: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenMap),
        shape = RoundedCornerShape(18.dp),
        color = GlassSurface,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, CeladonSoftBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "对话全景地图 · 共 ${bundle.markers.size} 处候选",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (bundle.turns.size > 1) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(CeladonSoft)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${bundle.turns.size} 轮分色",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = CeladonPrimary
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "进地图 →",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = CeladonPrimary
                )
            }

            // Full-width multi-turn color dot legend preview strip (never clipped!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                bundle.turns.forEach { turn ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(turnColorForIndex(turn.turnIndex))
                        )
                        Text(
                            text = "第${turn.turnIndex}轮 ${turn.shortLabel}(${turn.markerCount})",
                            fontSize = 12.5.sp,
                            color = InkSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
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
    val spec = LocalAdaptiveScreenSpec.current
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .safeHorizontalEdges(spec = spec)
            .padding(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)
    ) {
        // Pure On-Device Runtime Glass Pill
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenSettings),
            shape = RoundedCornerShape(16.dp),
            color = GlassSurface,
            shadowElevation = 1.dp,
            border = BorderStroke(1.dp, GlassBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (modelReady) CeladonPrimary else AccentAmber)
                )
                Text(
                    text = "纯端侧探店与出行工作台",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary
                )
                Text(
                    text = "· $statusText",
                    fontSize = 12.5.sp,
                    color = if (modelReady) InkMuted else AccentAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Fresh Porcelain Editorial Hero Title
        Column(
            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "去哪吃，怎么排行程？",
                fontSize = if (spec.tier == ScreenSizeTier.COMPACT) 24.sp else 26.sp,
                fontWeight = FontWeight.Bold,
                color = InkPrimary,
                lineHeight = 35.sp,
                letterSpacing = (-0.4).sp
            )
            Text(
                text = "本机直连小红书食客真评、大众点评红黑榜、携程酒店口碑与高德实测路网，零部署自主推理吃住行方案。",
                fontSize = 15.sp,
                color = InkSecondary,
                lineHeight = 23.sp
            )
        }

        // 3 Celadon Liquid Glass Scenario Starter Cards
        ScenarioDiscoveryCard(
            title = "本地早茶与地道小吃",
            badge = "多源核验",
            badgeBg = CeladonSoft,
            badgeFg = CeladonPrimary,
            promptPreview = "“泰州本地人常去的早茶和特色小吃有哪些？”",
            icon = Icons.Outlined.LocalCafe,
            onClick = { onPromptSelected("泰州本地人常去的早茶和特色小吃有哪些？") }
        )

        ScenarioDiscoveryCard(
            title = "跨城住哪最顺路？",
            badge = "携程+高德",
            badgeBg = AccentBlueSoft,
            badgeFg = AccentBlue,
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
            badgeBg = AccentOrangeSoft,
            badgeFg = AccentOrange,
            promptPreview = "“半小时后到酒店休整 40 分钟，朋友 11:30 从泰州站过来汇合，避开打烊”",
            icon = Icons.Outlined.Schedule,
            onClick = {
                onPromptSelected("我半小时后到酒店休整40分钟，朋友11:30从泰州站过来汇合，请结合早茶和淮扬菜营业时间帮我们规划顺路方案，避免跑空打烊。")
            }
        )

        // Resume Latest Active Session Card
        if (latestSession != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(GlassSurface)
                    .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
                    .clickable { onResumeSession(latestSession.sessionId) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("继续上次调研会话", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = InkMuted)
                    Text(
                        text = "${latestSession.title} · ${latestSession.restaurantCount} 家候选",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(CeladonSoft)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("恢复", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = CeladonPrimary)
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
        shape = RoundedCornerShape(20.dp),
        color = GlassSurface,
        shadowElevation = 2.dp,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = badgeFg, modifier = Modifier.size(23.dp))
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(title, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(badgeBg)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(badge, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = badgeFg)
                    }
                }
                Text(
                    text = promptPreview,
                    fontSize = 14.sp,
                    color = InkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 20.5.sp
                )
            }

            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = InkMuted, modifier = Modifier.size(20.dp))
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
                .widthIn(max = 324.dp)
                .clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                .background(CeladonDeepInk)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = text,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = PureWhite,
                lineHeight = 22.5.sp
            )
        }
    }
}

@Composable
private fun AssistantOverviewTurnBlock(
    message: ChatMessage,
    onJumpToShops: () -> Unit,
    onJumpToHotels: () -> Unit,
    onJumpToItinerary: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TurnActivitySection(
            tools = message.tools,
            isStreaming = message.isStreaming
        )

        message.spatialPlan?.let { plan ->
            MultiSourceChainStrip(plan = plan)
        }

        if (message.error != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AccentRedSoft)
                    .border(1.dp, AccentRed.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Text(text = message.error, fontSize = 14.sp, color = AccentRed, lineHeight = 20.5.sp)
            }
        }

        if (message.content.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = GlassSurface,
                shadowElevation = 1.5.dp,
                border = BorderStroke(1.dp, GlassBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 17.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MarkdownText(markdown = message.content)

                    // Compact quick-jump chips to structured tabs when this turn yielded structured entities
                    val hasShops = message.restaurants.isNotEmpty()
                    val hasHotels = message.spatialPlan?.hotelCandidates?.isNotEmpty() == true
                    val hasPlan = message.spatialPlan?.let {
                        it.timeline.isNotEmpty() || it.routes.isNotEmpty() || it.matrixCells.isNotEmpty()
                    } == true
                    if (!message.isStreaming && (hasShops || hasHotels || hasPlan)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (hasShops) {
                                TabJumpPill("查看 ${message.restaurants.size} 家门店 →", onJumpToShops)
                            }
                            if (hasHotels) {
                                TabJumpPill("查看 ${message.spatialPlan!!.hotelCandidates.size} 家酒店 →", onJumpToHotels)
                            }
                            if (hasPlan) {
                                TabJumpPill("查看行程与高德算路 →", onJumpToItinerary)
                            }
                        }
                    }

                    // De-Cardified Hairline Typographic Token Usage Footnote (ZERO rounded card!)
                    val usage = message.tokenUsage
                    if (!message.isStreaming && usage != null && usage.totalTokens > 0) {
                        TokenUsageFootnote(usage = usage)
                    }
                }
            }
        } else {
            val usage = message.tokenUsage
            if (!message.isStreaming && usage != null && usage.totalTokens > 0) {
                TokenUsageFootnote(usage = usage)
            }
        }
    }
}

@Composable
private fun TabJumpPill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(CeladonSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = CeladonPrimary)
    }
}

/**
 * Clean De-Cardified Hairline Typographic Token & Cost Footnote with inline `明细 ▾` toggle
 * (replaces the old bulky rounded card per user feedback).
 */
@Composable
private fun TokenUsageFootnote(usage: TurnTokenUsage) {
    var expanded by remember { mutableStateOf(false) }
    val totalText = formatTokensCompact(usage.totalTokens)
    val inText = formatTokensCompact(usage.promptTokens)
    val outText = formatTokensCompact(usage.completionTokens)
    val cachePart = if (usage.cachedPromptTokens > 0) {
        " · 缓存 ${formatTokensCompact(usage.cachedPromptTokens)}"
    } else ""
    val roundsPart = if (usage.rounds > 0) " · ${usage.rounds} 轮" else ""
    val costPart = usage.estimatedCostYuan?.let { c ->
        " · 约 ¥${String.format(Locale.US, "%.4f", c).trimEnd('0').trimEnd('.')}"
    }.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        HorizontalDivider(color = GlassBorderSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "约 $totalText tokens$cachePart$roundsPart$costPart",
                fontSize = 12.5.sp,
                color = InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (expanded) "收起 ▴" else "明细 ▾",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = CeladonPrimary
            )
        }
        AnimatedVisibility(visible = expanded) {
            Text(
                text = "输入 $inText · 输出 $outText · 缓存命中 ${formatTokensCompact(usage.cachedPromptTokens)} · 共 ${usage.rounds.coerceAtLeast(1)} 轮调用",
                fontSize = 12.sp,
                color = InkMuted,
                lineHeight = 18.sp
            )
        }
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
private fun ArchivedReadOnlyFooter(
    onRestoreNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalAdaptiveScreenSpec.current
    Column(
        modifier = modifier
            .safeBottomDockPadding()
            .background(PureWhite.copy(alpha = 0.96f))
    ) {
        HorizontalDivider(color = GlassBorderSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .safeHorizontalEdges(spec = spec)
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "该会话已归档（只读模式）",
                fontSize = 14.sp,
                color = InkMuted
            )
            Box(
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(CeladonPrimary)
                    .clickable(onClick = onRestoreNow)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("恢复以继续提问", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = PureWhite)
            }
        }
    }
}

@Composable
private fun ComposerBar(
    text: String,
    onTextChange: (String) -> Unit,
    isStreaming: Boolean,
    pinnedHotelCount: Int,
    pinnedRestaurantCount: Int,
    attachPinboard: Boolean,
    onOpenPinboard: () -> Unit,
    onAppendChip: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalAdaptiveScreenSpec.current
    val totalPins = pinnedHotelCount + pinnedRestaurantCount
    Column(
        modifier = modifier
            .safeBottomDockPadding(includeIme = true)
            .background(PureWhite.copy(alpha = 0.96f))
    ) {
        HorizontalDivider(color = GlassBorderSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .safeHorizontalEdges(spec = spec)
                .padding(vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (totalPins > 0 && attachPinboard) {
                val pinSummary = buildList {
                    if (pinnedHotelCount > 0) add("$pinnedHotelCount 酒店")
                    if (pinnedRestaurantCount > 0) add("$pinnedRestaurantCount 门店")
                }.joinToString(" + ")
                Box(
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(CeladonSoft)
                        .clickable(onClick = onOpenPinboard)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "● 已挂载 $pinSummary 算路",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CeladonPrimary
                    )
                }
            }
            QuickAppendChip("本周五") { onAppendChip("本周五") }
            QuickAppendChip("预算 ≤¥200") { onAppendChip("预算200以内") }
            QuickAppendChip("华住/如家") { onAppendChip("华住会或如家连锁优先") }
            QuickAppendChip("避开打烊") { onAppendChip("按营业时间排防跑空") }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .safeHorizontalEdges(spec = spec)
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = spec.composerHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(CeladonCanvas)
                    .border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
                    .padding(start = 18.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (text.isEmpty()) {
                        Text(
                            text = "问想吃的品类、预算或出发时间…",
                            fontSize = 15.sp,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = onTextChange,
                        textStyle = TextStyle(
                            fontSize = 15.5.sp,
                            color = InkPrimary,
                            lineHeight = 22.sp
                        ),
                        cursorBrush = SolidColor(CeladonPrimary),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { if (!isStreaming) onSend() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                val canSend = text.isNotBlank() && !isStreaming
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isStreaming -> AccentRed
                                canSend -> CeladonPrimary
                                else -> GlassMuted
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
                        modifier = Modifier.size(20.dp)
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
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(GlassMuted)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = InkSecondary
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionHistoryDrawerContent(
    sessions: List<SessionThread>,
    archivedCount: Int,
    activeSessionId: String,
    modelReady: Boolean,
    statusText: String,
    versionName: String,
    hasUpdateBadge: Boolean,
    onNewChat: () -> Unit,
    onSelectSession: (String) -> Unit,
    onArchiveSession: (String) -> Unit,
    onOpenArchiveVault: () -> Unit,
    onOpenAboutPage: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    val spec = LocalAdaptiveScreenSpec.current

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .safeTopBarPadding()
            .safeBottomDockPadding()
            .padding(start = maxOf(18.dp, spec.safeStartPadding), end = 18.dp, top = 16.dp, bottom = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("食途 · Where-In", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                Text(
                    text = statusText,
                    fontSize = 12.5.sp,
                    color = if (modelReady) CeladonPrimary else AccentAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(CeladonPrimary)
                    .clickable(onClick = onNewChat)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("新对话", fontSize = 13.5.sp, color = PureWhite, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = GlassBorderSubtle)
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("历史会话", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkMuted)
            Text("左滑可归档", fontSize = 12.sp, color = InkMuted)
        }

        if (sessions.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text("暂无活跃历史探店记录", fontSize = 14.sp, color = InkMuted)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(sessions, key = { it.sessionId }) { session ->
                    val isSelected = session.sessionId == activeSessionId
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (value == SwipeToDismissBoxValue.EndToStart) {
                                onArchiveSession(session.sessionId)
                                true
                            } else {
                                false
                            }
                        }
                    )
                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = false,
                        enableDismissFromEndToStart = true,
                        backgroundContent = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(AccentAmber)
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Outlined.Archive, contentDescription = null, tint = PureWhite, modifier = Modifier.size(17.dp))
                                    Text("归档", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                                }
                            }
                        }
                    ) {
                        // Opaque foreground row so amber archive layer never bleeds through
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) CeladonSoft else PureWhite)
                                .border(
                                    1.dp,
                                    if (isSelected) CeladonSoftBorder else GlassBorderSubtle,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { onSelectSession(session.sessionId) }
                                .padding(horizontal = 13.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = session.title,
                                    fontSize = 15.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) CeladonPrimary else InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${fmt.format(Date(session.updatedAt))} · ${session.messages.size} 条消息",
                                    fontSize = 12.5.sp,
                                    color = InkMuted
                                )
                            }
                            IconButton(
                                onClick = { onArchiveSession(session.sessionId) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Archive,
                                    contentDescription = "归档会话",
                                    tint = InkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = GlassBorderSubtle)
        Spacer(Modifier.height(12.dp))

        // Direct Shortcut to Settings -> 归档 Vault Tab
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(CeladonCanvas)
                .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenArchiveVault)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Icon(Icons.Outlined.Archive, contentDescription = null, tint = CeladonPrimary, modifier = Modifier.size(18.dp))
                Text("已归档会话箱", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (archivedCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(CeladonSoft)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text("$archivedCount", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CeladonPrimary)
                    }
                }
                Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = InkMuted, modifier = Modifier.size(18.dp))
            }
        }

        Spacer(Modifier.height(9.dp))

        // Direct Shortcut to Settings -> 关于与更新 Tab
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(CeladonCanvas)
                .border(1.dp, if (hasUpdateBadge) CeladonSoftBorder else GlassBorder, RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenAboutPage)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Icon(Icons.Outlined.Info, contentDescription = null, tint = CeladonPrimary, modifier = Modifier.size(18.dp))
                Text("关于食途 · v$versionName", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (hasUpdateBadge) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(CeladonPrimary)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text("新版本", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                    }
                }
                Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = InkMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}
