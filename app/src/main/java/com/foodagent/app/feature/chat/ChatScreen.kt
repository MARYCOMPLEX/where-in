package com.foodagent.app.feature.chat

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import kotlinx.coroutines.delay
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
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.foodagent.app.ui.theme.AmberInk
import com.foodagent.app.ui.theme.AmberSoftGlass
import com.foodagent.app.ui.theme.CeladonCanvas
import com.foodagent.app.ui.theme.CeladonCanvasBottom
import com.foodagent.app.ui.theme.CeladonCanvasTop
import com.foodagent.app.ui.theme.CeladonDark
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
import com.foodagent.app.ui.theme.LiquidGlassBox
import com.foodagent.app.ui.theme.LiquidGlassCard
import com.foodagent.app.ui.theme.LiquidGlassConfirmDialog
import com.foodagent.app.ui.theme.LiquidGlassOrb
import com.foodagent.app.ui.theme.LiquidGlassPill
import com.foodagent.app.ui.theme.LiquidGlassProgressiveEdgeScrim
import com.foodagent.app.ui.theme.LiquidGlassSlidingSegmentBar
import com.foodagent.app.ui.theme.LiquidGlassStageHost
import com.foodagent.app.ui.theme.LiquidGlassTier
import com.foodagent.app.ui.theme.LiquidGlassUndoBar
import com.foodagent.app.ui.theme.LocalAdaptiveScreenSpec
import com.foodagent.app.ui.theme.LocalAuroraHazeState
import com.foodagent.app.ui.theme.LocalChromeHazeState
import com.foodagent.app.ui.theme.MintSoft
import com.foodagent.app.ui.theme.NavigationActionSheet
import com.foodagent.app.ui.theme.NavigationTarget
import com.foodagent.app.ui.theme.PhoneDialActionSheet
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.ScreenSizeTier
import com.foodagent.app.ui.theme.safeBottomDockPadding
import com.foodagent.app.ui.theme.safeHorizontalEdges
import com.foodagent.app.ui.theme.safeTopBarPadding
import com.foodagent.app.ui.theme.turnColorForIndex
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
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
    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty() && workspacePagerState.currentPage == 0) {
            val headerOffset = if (!conversationMapBundle.isEmpty) 1 else 0
            listState.animateScrollToItem((uiState.messages.lastIndex + headerOffset).coerceAtLeast(0))
        }
    }
    LaunchedEffect(lastMsgContentLen, lastMsgToolCount) {
        if (uiState.messages.isNotEmpty() && workspacePagerState.currentPage == 0 && uiState.isStreaming) {
            delay(90L)
            if (!listState.isScrollInProgress) {
                val layout = listState.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
                val isNearBottom = layout.totalItemsCount <= 2 || lastVisible >= layout.totalItemsCount - 2
                if (isNearBottom) {
                    val headerOffset = if (!conversationMapBundle.isEmpty) 1 else 0
                    listState.animateScrollToItem((uiState.messages.lastIndex + headerOffset).coerceAtLeast(0))
                }
            }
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
    val density = LocalDensity.current

    val mainContent: @Composable (Boolean) -> Unit = { isWideLayout ->
        val isCenteredWide = isWideLayout || screenSpec.tier == ScreenSizeTier.MEDIUM
        val warmAurora = uiState.messages.isNotEmpty() &&
            (workspacePagerState.currentPage == 2 || workspacePagerState.currentPage == 4)

        var topChromeHeightPx by remember { mutableIntStateOf(0) }
        var bottomChromeHeightPx by remember { mutableIntStateOf(0) }
        val topChromeDp = with(density) { topChromeHeightPx.toDp() }.coerceAtLeast(96.dp)
        val bottomChromeDp = with(density) { bottomChromeHeightPx.toDp() }.coerceAtLeast(108.dp)

        LiquidGlassStageHost(
            warmAurora = warmAurora,
            modifier = Modifier.fillMaxSize(),
            scrollableContent = {
                val contentColumnMod = if (isCenteredWide) {
                    Modifier.widthIn(max = 720.dp).fillMaxHeight()
                } else {
                    Modifier.fillMaxSize()
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(modifier = contentColumnMod) {
                        AnimatedContent(
                            targetState = uiState.messages.isEmpty(),
                            transitionSpec = {
                                (fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 28 }) togetherWith
                                    fadeOut(tween(150))
                            },
                            label = "welcome_to_workspace_transition"
                        ) { isEmpty ->
                            if (isEmpty) {
                                EmptyWelcomeState(
                                    modelReady = uiState.hasLlmApiKey,
                                    statusText = modelStatusSubtext,
                                    latestSession = uiState.activeSessions.firstOrNull(),
                                    topContentPadding = topChromeDp + 8.dp,
                                    bottomContentPadding = bottomChromeDp + 16.dp,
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
                                HorizontalPager(
                                    state = workspacePagerState,
                                    modifier = Modifier.fillMaxSize()
                                ) { page ->
                                    when (page) {
                                        // Tab 0: 综述 (Multi-turn conversation + Panoramic Map Entry Banner + Non-card Token Footer)
                                        0 -> LazyColumn(
                                            state = listState,
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(
                                                start = screenSpec.safeStartPadding,
                                                end = screenSpec.safeEndPadding,
                                                top = topChromeDp + 10.dp,
                                                bottom = bottomChromeDp + if (uiState.undoEvent != null) 82.dp else 20.dp
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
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
                                                .padding(
                                                    start = screenSpec.safeStartPadding,
                                                    end = screenSpec.safeEndPadding,
                                                    top = topChromeDp + 10.dp,
                                                    bottom = bottomChromeDp + 24.dp
                                                )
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
                                                .padding(
                                                    start = screenSpec.safeStartPadding,
                                                    end = screenSpec.safeEndPadding,
                                                    top = topChromeDp + 10.dp,
                                                    bottom = bottomChromeDp + 24.dp
                                                )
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
                                                .padding(
                                                    start = screenSpec.safeStartPadding,
                                                    end = screenSpec.safeEndPadding,
                                                    top = topChromeDp + 10.dp,
                                                    bottom = bottomChromeDp + 24.dp
                                                )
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
                                                .padding(
                                                    start = screenSpec.safeStartPadding,
                                                    end = screenSpec.safeEndPadding,
                                                    top = topChromeDp + 10.dp,
                                                    bottom = bottomChromeDp + 24.dp
                                                )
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
                    }
                }
            },
            floatingOverlay = {
                // =================================================================
                // TOP FLOATING LIQUID GLASS CHROME (Progressive Blur + TopBar + 5-Tab Lens)
                // =================================================================
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LiquidGlassProgressiveEdgeScrim(
                        isTop = true,
                        height = topChromeDp + 16.dp
                    )

                    Column(
                        modifier = Modifier
                            .then(if (isCenteredWide) Modifier.widthIn(max = 720.dp) else Modifier.fillMaxWidth())
                            .animateContentSize(
                                animationSpec = spring(
                                    dampingRatio = 0.88f,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                            .onGloballyPositioned { topChromeHeightPx = it.size.height },
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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

                        // Calm Read-Only Archived Preview Glass Strip
                        if (uiState.isViewingArchivedSession) {
                            LiquidGlassBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .safeHorizontalEdges(spec = screenSpec),
                                tier = LiquidGlassTier.AmberTint,
                                cornerRadius = 18.dp,
                                hazeState = LocalChromeHazeState.current
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Outlined.Archive, contentDescription = null, tint = AmberInk, modifier = Modifier.size(17.dp))
                                        Text(
                                            text = "已归档会话 · 只读预览",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AmberInk
                                        )
                                    }
                                    LiquidGlassPill(
                                        text = "立即恢复",
                                        leadingIcon = Icons.Outlined.Restore,
                                        tier = LiquidGlassTier.TintedCeladon,
                                        hazeState = null,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        minHeight = 32.dp,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                                        onClick = { viewModel.restoreSession(uiState.activeSessionId, selectAfterRestore = true) }
                                    )
                                }
                            }
                        }

                        // Slim Floating Liquid Glass DEBUG Strip (matching Figma Screen 01!)
                        if (uiState.config.debugModeEnabled) {
                            LiquidGlassBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .safeHorizontalEdges(spec = screenSpec),
                                tier = LiquidGlassTier.MintTint,
                                cornerRadius = 18.dp,
                                hazeState = LocalChromeHazeState.current
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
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
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(CeladonPrimary)
                                        )
                                        Text(
                                            text = "DEBUG 详细日志录制中 · 自动脱敏",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = CeladonPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        LiquidGlassPill(
                                            text = "管理",
                                            tier = LiquidGlassTier.ClearCapsule,
                                            hazeState = null,
                                            textColor = CeladonPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            minHeight = 30.dp,
                                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
                                            onClick = { openSettingsAt(5) }
                                        )
                                        LiquidGlassPill(
                                            text = "一键导出",
                                            tier = LiquidGlassTier.TintedCeladon,
                                            hazeState = null,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            minHeight = 30.dp,
                                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
                                            onClick = {
                                                viewModel.shareFullDebugLogs(hostContextForDebug) { msg ->
                                                    android.widget.Toast.makeText(hostContextForDebug, msg, android.widget.Toast.LENGTH_LONG).show()
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Floating 5-Tab Sliding Liquid Glass Workspace Bar (when conversation active)
                        AnimatedVisibility(
                            visible = uiState.messages.isNotEmpty(),
                            enter = fadeIn(tween(220)) + expandVertically(),
                            exit = fadeOut(tween(150)) + shrinkVertically()
                        ) {
                            WorkspaceTabBar(
                                currentPage = workspacePagerState.currentPage,
                                continuousPagePosition = workspacePagerState.currentPage + workspacePagerState.currentPageOffsetFraction,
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
                        }

                        // Contextual Notices (Missing Key / GPS / Status)
                        val showMissingKeyGuide = uiState.isInitialized && !uiState.hasLlmApiKey
                        if (showMissingKeyGuide || !uiState.gpsNotice.isNullOrBlank() || !uiState.statusNotice.isNullOrBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .safeHorizontalEdges(spec = screenSpec),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                if (showMissingKeyGuide) {
                                    LiquidGlassBox(
                                        modifier = Modifier.fillMaxWidth(),
                                        tier = LiquidGlassTier.RegularControl,
                                        cornerRadius = 18.dp,
                                        hazeState = LocalChromeHazeState.current,
                                        customBorderColor = AccentAmber.copy(alpha = 0.48f),
                                        onClick = { openSettingsAt(1) }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 11.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text("尚未配置 LLM API Key", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                                                Text("默认支持 DeepSeek 标准 OpenAI 接口，填入 Key 即可纯端侧开跑", fontSize = 12.sp, color = InkSecondary, lineHeight = 17.sp)
                                            }
                                            LiquidGlassPill(
                                                text = "去配置 →",
                                                tier = LiquidGlassTier.TintedCeladon,
                                                hazeState = null,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                minHeight = 34.dp,
                                                onClick = { openSettingsAt(1) }
                                            )
                                        }
                                    }
                                }
                                uiState.gpsNotice?.let { notice ->
                                    LiquidGlassBox(
                                        modifier = Modifier.fillMaxWidth(),
                                        tier = LiquidGlassTier.ClearCapsule,
                                        cornerRadius = 16.dp,
                                        hazeState = LocalChromeHazeState.current,
                                        customBorderColor = AccentBlue.copy(alpha = 0.35f),
                                        onClick = { viewModel.dismissStatusNotice() }
                                    ) {
                                        Text(
                                            text = notice,
                                            fontSize = 13.sp,
                                            color = AccentBlue,
                                            lineHeight = 19.sp,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                        )
                                    }
                                }
                                uiState.statusNotice?.let { notice ->
                                    LiquidGlassBox(
                                        modifier = Modifier.fillMaxWidth(),
                                        tier = LiquidGlassTier.AmberTint,
                                        cornerRadius = 16.dp,
                                        hazeState = LocalChromeHazeState.current,
                                        onClick = { viewModel.dismissStatusNotice() }
                                    ) {
                                        Text(
                                            text = notice,
                                            fontSize = 13.sp,
                                            color = AmberInk,
                                            lineHeight = 19.sp,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // =================================================================
                // BOTTOM FLOATING LIQUID GLASS COMPOSER + UNDO SNACKBAR
                // =================================================================
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    LiquidGlassProgressiveEdgeScrim(
                        isTop = false,
                        height = bottomChromeDp + 28.dp
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val undoEv = uiState.undoEvent
                        AnimatedVisibility(
                            visible = undoEv != null,
                            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 })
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
                                    onDismiss = { viewModel.dismissUndoEvent() },
                                    modifier = if (isCenteredWide) Modifier.widthIn(max = 680.dp) else Modifier.fillMaxWidth()
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { bottomChromeHeightPx = it.size.height },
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
                }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideTablet = maxWidth >= 720.dp
        if (isWideTablet) {
            Row(modifier = Modifier.fillMaxSize().background(CeladonCanvas)) {
                Surface(
                    color = Color(0xF0F7FBFA),
                    modifier = Modifier.width(296.dp).fillMaxHeight()
                ) {
                    SessionHistoryDrawerContent(
                        sessions = uiState.activeSessions,
                        archivedCount = uiState.archivedSessions.size,
                        activeSessionId = uiState.activeSessionId,
                        modelReady = uiState.hasLlmApiKey,
                        statusText = modelStatusSubtext,
                        versionName = uiState.appUpdate.currentVersionName,
                        hasUpdateBadge = uiState.appUpdate.hasUpdateBadge,
                        onCloseDrawer = null,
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
            val drawerBackdropHaze = remember { HazeState() }
            BackHandler(enabled = drawerState.isOpen) {
                scope.launch { drawerState.close() }
            }
            ModalNavigationDrawer(
                drawerState = drawerState,
                scrimColor = Color(0x52081719),
                drawerContent = {
                    val drawerShape = RoundedCornerShape(topEnd = 36.dp, bottomEnd = 36.dp)
                    ModalDrawerSheet(
                        drawerShape = drawerShape,
                        drawerContainerColor = Color.Transparent,
                        modifier = Modifier
                            .width(312.dp)
                            .clip(drawerShape)
                            .hazeEffect(
                                state = drawerBackdropHaze,
                                style = HazeStyle(
                                    backgroundColor = CeladonCanvas,
                                    tint = HazeTint(Color(0xDDF7FBFA)),
                                    blurRadius = 26.dp,
                                    noiseFactor = 0.015f
                                )
                            )
                    ) {
                        SessionHistoryDrawerContent(
                            sessions = uiState.activeSessions,
                            archivedCount = uiState.archivedSessions.size,
                            activeSessionId = uiState.activeSessionId,
                            modelReady = uiState.hasLlmApiKey,
                            statusText = modelStatusSubtext,
                            versionName = uiState.appUpdate.currentVersionName,
                            hasUpdateBadge = uiState.appUpdate.hasUpdateBadge,
                            onCloseDrawer = { scope.launch { drawerState.close() } },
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = drawerBackdropHaze)
                ) {
                    mainContent(false)
                }
            }
        }
    }

    // =========================================================================
    // Full-Screen Dual-Mode Map Explorer (Mode A: 对话全部 / Mode B: 我的预选子集)
    // =========================================================================
    var retainedMapLaunch by remember { mutableStateOf<MapLaunchSpec?>(null) }
    if (mapLaunchSpec != null) {
        retainedMapLaunch = mapLaunchSpec
    }
    AnimatedVisibility(
        visible = mapLaunchSpec != null,
        enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 18 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 18 }
    ) {
        val activeMapLaunch = mapLaunchSpec ?: retainedMapLaunch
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
                        val matchedPin = uiState.pinnedShops.firstOrNull {
                            it.id == marker.id || (norm.isNotEmpty() && ShopHashUtils.normalizeDedupKey(it.name) == norm)
                        }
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
                            lng = marker.lng,
                            coverUrl = matchedPin?.coverUrl,
                            photoUrls = listOfNotNull(matchedPin?.coverUrl)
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
    }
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
    val compactTopBar = spec.tier == ScreenSizeTier.COMPACT
    val orbSize = if (compactTopBar) 40.dp else 42.dp
    val chromeHaze = LocalChromeHazeState.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .safeTopBarPadding()
            .heightIn(min = spec.topBarHeight)
            .safeHorizontalEdges(spec = spec)
            .padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showMenuButton) {
                LiquidGlassOrb(
                    icon = Icons.Outlined.Menu,
                    contentDescription = "历史会话",
                    onClick = onOpenDrawer,
                    size = orbSize,
                    iconSize = 20.dp,
                    tier = LiquidGlassTier.ClearCapsule,
                    hazeState = chromeHaze
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = !modelReady, onClick = onOpenSettings),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = activeTitle,
                    fontSize = 17.sp,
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
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (modelReady) InkSecondary else AccentAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compactTopBar) 5.dp else 7.dp)
        ) {
            if (mapMarkerCount > 0) {
                LiquidGlassPill(
                    text = "地图 $mapMarkerCount",
                    leadingDotColor = MintSoft,
                    tier = LiquidGlassTier.TintedCeladon,
                    hazeState = chromeHaze,
                    fontSize = if (compactTopBar) 12.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = if (compactTopBar) 36.dp else 38.dp,
                    contentPadding = PaddingValues(horizontal = if (compactTopBar) 10.dp else 12.dp, vertical = 6.dp),
                    onClick = onOpenConversationMap
                )
            }

            LiquidGlassPill(
                text = if (pinCount > 0) "预选 $pinCount" else "预选",
                tier = if (pinCount > 0) LiquidGlassTier.MintTint else LiquidGlassTier.ClearCapsule,
                hazeState = chromeHaze,
                textColor = if (pinCount > 0) CeladonDark else InkPrimary,
                fontSize = if (compactTopBar) 12.sp else 13.sp,
                fontWeight = FontWeight.Bold,
                minHeight = if (compactTopBar) 36.dp else 38.dp,
                contentPadding = PaddingValues(horizontal = if (compactTopBar) 10.dp else 12.dp, vertical = 6.dp),
                onClick = onOpenPinboard
            )

            Box {
                LiquidGlassOrb(
                    icon = Icons.Outlined.Tune,
                    contentDescription = "配置",
                    onClick = onOpenSettings,
                    size = orbSize,
                    iconSize = 19.dp,
                    tier = if (modelReady) LiquidGlassTier.ClearCapsule else LiquidGlassTier.AmberTint,
                    iconTint = if (modelReady) InkPrimary else AmberInk,
                    hazeState = chromeHaze
                )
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
}

@Composable
private fun WorkspaceTabBar(
    currentPage: Int,
    continuousPagePosition: Float,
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
        "口碑"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .safeHorizontalEdges(spec = spec)
            .padding(bottom = 2.dp)
    ) {
        LiquidGlassSlidingSegmentBar(
            labels = tabs,
            selectedIndex = currentPage,
            continuousPosition = continuousPagePosition,
            onSelect = onSelectTab,
            activeTier = LiquidGlassTier.TintedCeladon,
            trackTier = LiquidGlassTier.ClearCapsule,
            hazeState = LocalChromeHazeState.current,
            height = 44.dp,
            fontSize = if (spec.tier == ScreenSizeTier.COMPACT) 12.5.sp else 13.5.sp
        )
    }
}

/**
 * Multi-Turn Panoramic Conversation Map Entry Banner inside `综述` tab (Liquid Glass optical card).
 */
@Composable
private fun ConversationPanoramicMapBanner(
    bundle: ConversationMapBundle,
    onOpenMap: () -> Unit
) {
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tier = LiquidGlassTier.RegularControl,
        borderColor = CeladonSoftBorder,
        onClick = onOpenMap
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
                        LiquidGlassPill(
                            text = "${bundle.turns.size} 轮分色",
                            tier = LiquidGlassTier.MintTint,
                            hazeState = null,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 24.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            shadowElevation = 0.dp
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "进地图 →",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = CeladonPrimary
                )
            }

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
    topContentPadding: androidx.compose.ui.unit.Dp,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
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
            .padding(top = topContentPadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Pure On-Device Runtime Glass Pill (matching Figma Screen 01!)
        LiquidGlassBox(
            modifier = Modifier.fillMaxWidth(),
            tier = LiquidGlassTier.ClearCapsule,
            cornerRadius = 999.dp,
            onClick = onOpenSettings
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 15.dp, vertical = 10.dp),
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
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary
                )
                Text(
                    text = "· $statusText",
                    fontSize = 12.sp,
                    color = if (modelReady) InkSecondary else AccentAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Fresh Editorial Hero Title
        Column(
            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "去哪吃，怎么排行程？",
                fontSize = if (spec.tier == ScreenSizeTier.COMPACT) 25.sp else 27.sp,
                fontWeight = FontWeight.Bold,
                color = InkPrimary,
                lineHeight = 35.sp,
                letterSpacing = (-0.4).sp
            )
            Text(
                text = "本机直连小红书食客真评、大众点评红黑榜、携程酒店口碑与高德实测路网，零部署自主推理吃住行方案。",
                fontSize = 14.5.sp,
                color = InkSecondary,
                lineHeight = 22.sp
            )
        }

        // 3 Celadon Liquid Glass Scenario Starter Cards
        ScenarioDiscoveryCard(
            title = "本地早茶与地道小吃",
            badge = "多源核验",
            badgeTier = LiquidGlassTier.MintTint,
            iconBg = MintSoft,
            iconTint = CeladonPrimary,
            promptPreview = "“泰州本地人常去的早茶和特色小吃有哪些？”",
            icon = Icons.Outlined.LocalCafe,
            onClick = { onPromptSelected("泰州本地人常去的早茶和特色小吃有哪些？") }
        )

        ScenarioDiscoveryCard(
            title = "跨城住哪最顺路？",
            badge = "携程+高德",
            badgeTier = LiquidGlassTier.ClearCapsule,
            iconBg = AccentBlueSoft,
            iconTint = AccentBlue,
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
            badgeTier = LiquidGlassTier.AmberTint,
            iconBg = AmberSoftGlass,
            iconTint = AmberInk,
            promptPreview = "“半小时后到酒店休整 40 分钟，朋友 11:30 从泰州站过来汇合，避开打烊”",
            icon = Icons.Outlined.Schedule,
            onClick = {
                onPromptSelected("我半小时后到酒店休整40分钟，朋友11:30从泰州站过来汇合，请结合早茶和淮扬菜营业时间帮我们规划顺路方案，避免跑空打烊。")
            }
        )

        // Resume Latest Active Session Liquid Glass Card
        if (latestSession != null) {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                tier = LiquidGlassTier.ClearCapsule,
                onClick = { onResumeSession(latestSession.sessionId) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("继续上次调研会话", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = InkMuted)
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
                    LiquidGlassPill(
                        text = "恢复",
                        tier = LiquidGlassTier.MintTint,
                        hazeState = null,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        minHeight = 38.dp,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
                        onClick = { onResumeSession(latestSession.sessionId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ScenarioDiscoveryCard(
    title: String,
    badge: String,
    badgeTier: LiquidGlassTier,
    iconBg: Color,
    iconTint: Color,
    promptPreview: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tier = LiquidGlassTier.RegularControl,
        onClick = onClick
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
                    .clip(RoundedCornerShape(15.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(23.dp))
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                    LiquidGlassPill(
                        text = badge,
                        tier = badgeTier,
                        hazeState = null,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        minHeight = 24.dp,
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
                        shadowElevation = 0.dp
                    )
                }
                Text(
                    text = promptPreview,
                    fontSize = 13.5.sp,
                    color = InkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 20.sp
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
        LiquidGlassBox(
            modifier = Modifier.widthIn(max = 324.dp),
            tier = LiquidGlassTier.DarkOverlay,
            cornerRadius = 22.dp
        ) {
            Text(
                text = text,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = PureWhite,
                lineHeight = 22.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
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
            LiquidGlassBox(
                modifier = Modifier.fillMaxWidth(),
                tier = LiquidGlassTier.RoseTint,
                cornerRadius = 18.dp
            ) {
                Text(
                    text = message.error,
                    fontSize = 14.sp,
                    color = AccentRed,
                    lineHeight = 20.5.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        if (message.content.isNotBlank()) {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = 0.90f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ),
                cornerRadius = 24.dp,
                tier = LiquidGlassTier.RegularControl
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 17.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MarkdownText(markdown = message.content)

                    val hasShops = message.restaurants.isNotEmpty()
                    val hasHotels = message.spatialPlan?.hotelCandidates?.isNotEmpty() == true
                    val hasPlan = message.spatialPlan?.let {
                        it.timeline.isNotEmpty() || it.routes.isNotEmpty() || it.matrixCells.isNotEmpty()
                    } == true
                    AnimatedVisibility(
                        visible = !message.isStreaming && (hasShops || hasHotels || hasPlan),
                        enter = fadeIn(tween(240)) + expandVertically(),
                        exit = fadeOut(tween(140)) + shrinkVertically()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (hasShops) {
                                TabJumpPill("查看 ${message.restaurants.size} 家门店 →", LiquidGlassTier.MintTint, onJumpToShops)
                            }
                            if (hasHotels) {
                                TabJumpPill("查看 ${message.spatialPlan!!.hotelCandidates.size} 家酒店 →", LiquidGlassTier.ClearCapsule, onJumpToHotels)
                            }
                            if (hasPlan) {
                                TabJumpPill("查看行程与高德算路 →", LiquidGlassTier.TintedCeladon, onJumpToItinerary)
                            }
                        }
                    }

                    val usage = message.tokenUsage
                    AnimatedVisibility(
                        visible = !message.isStreaming && usage != null && usage.totalTokens > 0,
                        enter = fadeIn(tween(220)) + expandVertically(),
                        exit = fadeOut(tween(120))
                    ) {
                        if (usage != null) {
                            TokenUsageFootnote(usage = usage)
                        }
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
private fun TabJumpPill(
    label: String,
    tier: LiquidGlassTier = LiquidGlassTier.MintTint,
    onClick: () -> Unit
) {
    LiquidGlassPill(
        text = label,
        tier = tier,
        hazeState = null,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        minHeight = 36.dp,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
        onClick = onClick
    )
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
    Box(
        modifier = modifier
            .safeBottomDockPadding()
            .safeHorizontalEdges(spec = spec)
            .padding(top = 6.dp, bottom = 10.dp)
    ) {
        LiquidGlassBox(
            modifier = Modifier.fillMaxWidth(),
            tier = LiquidGlassTier.ClearCapsule,
            cornerRadius = 999.dp,
            hazeState = LocalChromeHazeState.current
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "该会话已归档（只读模式）",
                    fontSize = 14.sp,
                    color = InkSecondary
                )
                LiquidGlassPill(
                    text = "恢复以继续提问",
                    tier = LiquidGlassTier.TintedCeladon,
                    hazeState = null,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 38.dp,
                    onClick = onRestoreNow
                )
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
    val chromeHaze = LocalChromeHazeState.current
    val totalPins = pinnedHotelCount + pinnedRestaurantCount

    Column(
        modifier = modifier
            .safeBottomDockPadding(includeIme = true)
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Floating Individual Liquid Glass Quick-Constraint Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .safeHorizontalEdges(spec = spec),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (totalPins > 0 && attachPinboard) {
                val pinSummary = buildList {
                    if (pinnedHotelCount > 0) add("$pinnedHotelCount 酒店")
                    if (pinnedRestaurantCount > 0) add("$pinnedRestaurantCount 门店")
                }.joinToString(" + ")
                LiquidGlassPill(
                    text = "已挂载 $pinSummary 算路",
                    leadingDotColor = CeladonPrimary,
                    tier = LiquidGlassTier.MintTint,
                    hazeState = chromeHaze,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 32.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    onClick = onOpenPinboard
                )
            }
            QuickAppendChip("本周五", chromeHaze) { onAppendChip("本周五") }
            QuickAppendChip("预算 ≤¥200", chromeHaze) { onAppendChip("预算200以内") }
            QuickAppendChip("华住/如家", chromeHaze) { onAppendChip("华住会或如家连锁优先") }
            QuickAppendChip("避开打烊", chromeHaze) { onAppendChip("按营业时间排防跑空") }
        }

        // Main Floating iOS 26 Liquid Glass Capsule Input Bar (refracts scrolled cards live!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .safeHorizontalEdges(spec = spec)
                .padding(bottom = 10.dp)
        ) {
            LiquidGlassBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = spec.composerHeight),
                tier = LiquidGlassTier.ClearCapsule,
                cornerRadius = 999.dp,
                hazeState = chromeHaze
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (text.isEmpty()) {
                            Text(
                                text = "问想吃的品类、预算或出发时间…",
                                fontSize = 14.5.sp,
                                color = InkSecondary.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = text,
                            onValueChange = onTextChange,
                            textStyle = TextStyle(
                                fontSize = 15.sp,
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
                    LiquidGlassOrb(
                        icon = if (isStreaming) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = if (isStreaming) "停止" else "发送",
                        onClick = { if (isStreaming) onStop() else onSend() },
                        size = 42.dp,
                        iconSize = 20.dp,
                        tier = when {
                            isStreaming -> LiquidGlassTier.RoseTint
                            canSend -> LiquidGlassTier.TintedCeladon
                            else -> LiquidGlassTier.TintedCeladon
                        },
                        iconTint = when {
                            isStreaming -> AccentRed
                            canSend -> PureWhite
                            else -> PureWhite.copy(alpha = 0.85f)
                        },
                        hazeState = null,
                        enabled = isStreaming || canSend
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickAppendChip(
    label: String,
    hazeState: dev.chrisbanes.haze.HazeState?,
    onClick: () -> Unit
) {
    LiquidGlassPill(
        text = label,
        tier = LiquidGlassTier.ClearCapsule,
        hazeState = hazeState,
        textColor = InkPrimary,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium,
        minHeight = 32.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        onClick = onClick
    )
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
    onCloseDrawer: (() -> Unit)?,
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
            .padding(start = maxOf(18.dp, spec.safeStartPadding), end = 18.dp, top = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Screen 11 Header: 历史会话 + Close Orb
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("历史会话", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                Text(
                    text = statusText,
                    fontSize = 12.sp,
                    color = if (modelReady) CeladonPrimary else AccentAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onCloseDrawer != null) {
                LiquidGlassOrb(
                    icon = Icons.Outlined.Close,
                    contentDescription = "关闭抽屉",
                    onClick = onCloseDrawer,
                    size = 38.dp,
                    iconSize = 18.dp,
                    tier = LiquidGlassTier.ClearCapsule,
                    hazeState = null
                )
            }
        }

        // Full-width Celadon Liquid Glass `+ 开启新对话` CTA (matching Figma Screen 11!)
        LiquidGlassPill(
            text = "开启新对话",
            leadingIcon = Icons.Outlined.Add,
            tier = LiquidGlassTier.TintedCeladon,
            hazeState = null,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            minHeight = 46.dp,
            modifier = Modifier.fillMaxWidth(),
            onClick = onNewChat
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("进行中的调研会话 (${sessions.size})", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = InkMuted)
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
                verticalArrangement = Arrangement.spacedBy(9.dp),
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
                                    .clip(RoundedCornerShape(18.dp))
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
                        // Opaque-backed Liquid Glass session card so swipe amber never bleeds through
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (isSelected) Color(0xFFE6F6F4) else PureWhite)
                                .border(
                                    1.1.dp,
                                    if (isSelected) CeladonPrimary.copy(alpha = 0.45f) else GlassBorder,
                                    RoundedCornerShape(18.dp)
                                )
                                .clickable { onSelectSession(session.sessionId) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = session.title,
                                        fontSize = 14.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${fmt.format(Date(session.updatedAt))} · ${session.messages.size} 条消息",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isSelected) CeladonPrimary else InkMuted
                                    )
                                }
                                IconButton(
                                    onClick = { onArchiveSession(session.sessionId) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Archive,
                                        contentDescription = "归档会话",
                                        tint = InkMuted,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = GlassBorderSubtle)

        // Direct Shortcut to Settings -> 归档 Vault Tab
        LiquidGlassBox(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            tier = LiquidGlassTier.ClearCapsule,
            cornerRadius = 16.dp,
            hazeState = null,
            onClick = onOpenArchiveVault
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Icon(Icons.Outlined.Archive, contentDescription = null, tint = CeladonPrimary, modifier = Modifier.size(18.dp))
                    Text("已归档会话箱", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (archivedCount > 0) {
                        LiquidGlassPill(
                            text = "$archivedCount",
                            tier = LiquidGlassTier.MintTint,
                            hazeState = null,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 24.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            shadowElevation = 0.dp
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = InkMuted, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Direct Shortcut to Settings -> 关于与更新 Tab
        LiquidGlassBox(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            tier = LiquidGlassTier.ClearCapsule,
            cornerRadius = 16.dp,
            hazeState = null,
            customBorderColor = if (hasUpdateBadge) CeladonPrimary.copy(alpha = 0.5f) else null,
            onClick = onOpenAboutPage
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = null, tint = CeladonPrimary, modifier = Modifier.size(18.dp))
                    Text("关于食途 · v$versionName", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (hasUpdateBadge) {
                        LiquidGlassPill(
                            text = "新版本",
                            tier = LiquidGlassTier.TintedCeladon,
                            hazeState = null,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 24.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            shadowElevation = 0.dp
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = InkMuted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
