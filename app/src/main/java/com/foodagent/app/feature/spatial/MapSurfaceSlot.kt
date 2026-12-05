package com.foodagent.app.feature.spatial

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.RestaurantCard
import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.core.model.SpatialMarker
import com.foodagent.app.core.model.SpatialPlan
import com.foodagent.app.core.model.WeatherBadge
import com.foodagent.app.ui.theme.AppleGpsBlue
import com.foodagent.app.ui.theme.CeladonCanvas
import com.foodagent.app.ui.theme.CeladonDeepInk
import com.foodagent.app.ui.theme.CeladonPrimary
import com.foodagent.app.ui.theme.CeladonSoft
import com.foodagent.app.ui.theme.CeladonSoftBorder
import com.foodagent.app.ui.theme.GlassBorder
import com.foodagent.app.ui.theme.GlassBorderSubtle
import com.foodagent.app.ui.theme.GlassMuted
import com.foodagent.app.ui.theme.GlassSurface
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.LiquidGlassBox
import com.foodagent.app.ui.theme.LiquidGlassCard
import com.foodagent.app.ui.theme.LiquidGlassOrb
import com.foodagent.app.ui.theme.LiquidGlassPill
import com.foodagent.app.ui.theme.LiquidGlassTier
import com.foodagent.app.ui.theme.NavigationTarget
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.LocalAdaptiveScreenSpec
import com.foodagent.app.ui.theme.safeBottomDockPadding
import com.foodagent.app.ui.theme.safeHorizontalEdges
import com.foodagent.app.ui.theme.safeTopBarPadding
import com.foodagent.app.ui.theme.turnColorForIndex
import com.foodagent.app.ui.theme.turnSoftColorForIndex
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAP_ASSET_ORIGIN = "https://appassets.androidplatform.net"
private const val MAP_ENTRY_URL = "$MAP_ASSET_ORIGIN/assets/map/index.html"
private const val MAP_BRIDGE_NAME = "WhereInMapBridge"

private val CeladonMapBg = Color(0xFFEDF5F4)

/**
 * Retained interface for compatibility with existing callers; in the Chat-First Celadon Liquid Glass
 * architecture, full-screen dual-mode map exploration is launched via [DualModeMapExplorerDialog].
 */
interface SpatialMapRenderer {
    @Composable
    fun Render(
        plan: SpatialPlan?,
        restaurants: List<RestaurantCard>,
        selectedMarkerId: String?,
        userLocationGcj02: Pair<Double, Double>?,
        pinnedShops: List<PinnedShop>,
        onRequestUserLocation: () -> Unit,
        onTogglePinMarker: ((SpatialMarker) -> Unit)?,
        modifier: Modifier
    )
}

object WebViewSpatialMapRenderer : SpatialMapRenderer {
    @Composable
    override fun Render(
        plan: SpatialPlan?,
        restaurants: List<RestaurantCard>,
        selectedMarkerId: String?,
        userLocationGcj02: Pair<Double, Double>?,
        pinnedShops: List<PinnedShop>,
        onRequestUserLocation: () -> Unit,
        onTogglePinMarker: ((SpatialMarker) -> Unit)?,
        modifier: Modifier
    ) {
        // Inline map card intentionally replaced by Chat-First panoramic banner + DualModeMapExplorerDialog.
    }
}

/**
 * Full-Screen Celadon Liquid Glass Dual-Mode Map Explorer:
 * - Mode A ([MapScope.CONVERSATION]): All retrieved places across ALL conversation turns, color-coded by turn,
 *   with expandable「图例详情」popover & circular「!」TipPop showing verbatim user prompt + jump back to turn.
 * - Mode B ([MapScope.PINNED]): User's pinned subset (hotel + shops) opened directly from Pinboard,
 *   preserving original turn colors & ★ badges, with 1-tap toggle back to full conversation scope.
 */
@Composable
fun DualModeMapExplorerDialog(
    conversationBundle: ConversationMapBundle,
    pinnedShops: List<PinnedShop>,
    initialScope: MapScope,
    backLabel: String,
    initialSelectedMarkerId: String? = null,
    weather: WeatherBadge? = null,
    userLocationGcj02: Pair<Double, Double>?,
    onRequestUserLocation: () -> Unit,
    onTogglePinMarker: (SpatialMarker) -> Unit,
    onInspectMarkerShop: (SpatialMarker) -> Unit,
    onRequestNavigate: (NavigationTarget) -> Unit,
    onOpenPinboardFromMap: () -> Unit,
    onJumpToMessageInChat: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val pinnedSubsetMarkers = remember(conversationBundle.markers, pinnedShops) {
        SpatialMarkerHelper.buildPinnedSubsetMarkers(conversationBundle.markers, pinnedShops)
    }

    var activeScope by remember(initialScope) {
        mutableStateOf(
            if (initialScope == MapScope.PINNED && pinnedSubsetMarkers.isNotEmpty()) {
                MapScope.PINNED
            } else if (conversationBundle.markers.isNotEmpty()) {
                MapScope.CONVERSATION
            } else {
                MapScope.PINNED
            }
        )
    }
    var categoryFilter by remember { mutableStateOf(MapCategoryFilter.ALL) }
    var activeTurnFilter by remember { mutableStateOf<Int?>(null) }
    var legendExpanded by remember { mutableStateOf(false) }
    var activeTipTurnIndex by remember { mutableStateOf<Int?>(null) }

    val scopeBaseMarkers = remember(activeScope, conversationBundle.markers, pinnedSubsetMarkers) {
        when (activeScope) {
            MapScope.CONVERSATION -> conversationBundle.markers
            MapScope.PINNED -> pinnedSubsetMarkers
        }
    }

    // Active turns represented in the current scope
    val scopeTurns = remember(scopeBaseMarkers, conversationBundle.turns) {
        val presentIndices = scopeBaseMarkers.map { it.turnIndex }.toSet()
        val fromConv = conversationBundle.turns.filter { it.turnIndex in presentIndices }.map { t ->
            t.copy(markerCount = scopeBaseMarkers.count { it.turnIndex == t.turnIndex })
        }
        val extraCrossSession = if (0 in presentIndices) {
            listOf(
                MapTurnLegendItem(
                    turnIndex = 0,
                    colorHex = SpatialMarkerHelper.turnHexForIndex(0),
                    shortLabel = "跨会话预选",
                    promptText = "来自其他会话加入预选排程车的收藏点位",
                    timestampMs = 0L,
                    markerCount = scopeBaseMarkers.count { it.turnIndex == 0 },
                    assistantMessageId = ""
                )
            )
        } else emptyList()
        fromConv + extraCrossSession
    }

    val visibleMarkers = remember(scopeBaseMarkers, categoryFilter, activeTurnFilter) {
        SpatialMarkerHelper.filterMarkers(scopeBaseMarkers, categoryFilter, activeTurnFilter)
    }

    var selectedId by remember(initialSelectedMarkerId, activeScope) {
        mutableStateOf(
            initialSelectedMarkerId?.takeIf { id -> visibleMarkers.any { it.id == id } }
                ?: visibleMarkers.firstOrNull()?.id
                ?: scopeBaseMarkers.firstOrNull()?.id
                ?: ""
        )
    }

    var fitAllNonce by remember { mutableIntStateOf(0) }
    var focusUserNonce by remember { mutableIntStateOf(0) }
    var panSelectedNonce by remember { mutableIntStateOf(0) }
    var zoomInNonce by remember { mutableIntStateOf(0) }
    var zoomOutNonce by remember { mutableIntStateOf(0) }
    var pendingFocusUserAfterFix by remember { mutableStateOf(false) }

    var selectedIndex by remember {
        val initIdx = initialSelectedMarkerId?.let { id ->
            visibleMarkers.indexOfFirst { it.id == id }
        }?.takeIf { it >= 0 } ?: 0
        mutableIntStateOf(initIdx)
    }
    val spotStripState = rememberLazyListState()
    val mapScope = rememberCoroutineScope()
    val density = LocalDensity.current

    val markersIdentityKey = remember(visibleMarkers) {
        visibleMarkers.joinToString("|") { "${it.id}#${it.order ?: 0}" }
    }

    LaunchedEffect(markersIdentityKey) {
        if (visibleMarkers.isEmpty()) {
            selectedIndex = 0
            selectedId = ""
        } else {
            val matchedIdx = visibleMarkers.indexOfFirst { it.id == selectedId }
            val targetIdx = if (matchedIdx >= 0) matchedIdx else 0
            selectedIndex = targetIdx
            selectedId = visibleMarkers[targetIdx].id
        }
    }

    // Keep the top shop-name pill strip smoothly centered on the active card whenever it changes
    LaunchedEffect(selectedIndex, markersIdentityKey) {
        if (selectedIndex in visibleMarkers.indices) {
            val layoutInfo = spotStripState.layoutInfo
            val viewportWidth = layoutInfo.viewportSize.width
            if (viewportWidth > 0) {
                val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
                val estimatedWidth = visibleItem?.size
                    ?: layoutInfo.visibleItemsInfo.firstOrNull()?.size
                    ?: with(density) { 128.dp.roundToPx() }
                val centerOffset = -((viewportWidth - estimatedWidth) / 2).coerceAtLeast(0)
                spotStripState.animateScrollToItem(index = selectedIndex, scrollOffset = centerOffset)
            } else {
                spotStripState.animateScrollToItem(index = selectedIndex)
            }
        }
    }

    LaunchedEffect(activeScope) {
        categoryFilter = MapCategoryFilter.ALL
        activeTurnFilter = null
        activeTipTurnIndex = null
        legendExpanded = false
        fitAllNonce += 1
    }

    LaunchedEffect(userLocationGcj02) {
        if (pendingFocusUserAfterFix && userLocationGcj02 != null) {
            pendingFocusUserAfterFix = false
            focusUserNonce += 1
        }
    }

    val pinnedIds = remember(pinnedShops) { pinnedShops.map { it.id }.toSet() }
    val pinnedNormNames = remember(pinnedShops) {
        pinnedShops.map { ShopHashUtils.normalizeDedupKey(it.name) }.filter { it.isNotEmpty() }.toSet()
    }

    val safeSelectedIndex = if (visibleMarkers.isEmpty()) 0 else selectedIndex.coerceIn(0, visibleMarkers.lastIndex)
    val selectedMarker = visibleMarkers.getOrNull(safeSelectedIndex)

    val foodCount = remember(scopeBaseMarkers, activeTurnFilter) {
        SpatialMarkerHelper.filterMarkers(scopeBaseMarkers, MapCategoryFilter.FOOD, activeTurnFilter).size
    }
    val hotelCount = remember(scopeBaseMarkers, activeTurnFilter) {
        SpatialMarkerHelper.filterMarkers(scopeBaseMarkers, MapCategoryFilter.HOTEL, activeTurnFilter).size
    }

    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    // Render directly inside MainActivity's edge-to-edge Window (instead of a secondary Dialog
    // Window whose default cutout/system-bar insets shift the dialog downward on punch-hole/notch
    // phones and clip the bottom floating card off-screen).
    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(50f)
            .background(CeladonMapBg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        // 1. Full-Screen Offline Leaflet + AMap GCJ-02 Tile Map
        SpatialWebViewSurface(
            markers = visibleMarkers,
            selectedId = selectedMarker?.id,
            userLocationGcj02 = userLocationGcj02,
            pinnedIds = pinnedIds,
            pinnedNormNames = pinnedNormNames,
            interactive = true,
            topPaddingPx = 152,
            bottomPaddingPx = 290,
                fitAllNonce = fitAllNonce,
                focusUserNonce = focusUserNonce,
                panSelectedNonce = panSelectedNonce,
                zoomInNonce = zoomInNonce,
                zoomOutNonce = zoomOutNonce,
                onMarkerClicked = { id ->
                    val idx = visibleMarkers.indexOfFirst { it.id == id }
                    if (idx >= 0) {
                        selectedIndex = idx
                        selectedId = visibleMarkers[idx].id
                    } else {
                        selectedId = id
                    }
                    legendExpanded = false
                },
                onMapBackgroundClicked = {
                    if (legendExpanded) legendExpanded = false
                },
                modifier = Modifier.fillMaxSize()
            )

            val mapSpec = LocalAdaptiveScreenSpec.current
            // 2. Top Liquid Glass Navigation + Scope Switcher + Legend & Category Filter
            // Higher zIndex guarantees expanded「图例详情」popover always floats cleanly ABOVE right-side +/- buttons!
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(4f)
                    .fillMaxWidth()
                    .safeTopBarPadding()
                    .safeHorizontalEdges(spec = mapSpec)
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Row 1: Back Pill | Scope Switch (对话全部 N / 我的预选 M) | Weather Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Back Liquid Glass Pill
                    LiquidGlassPill(
                        text = backLabel,
                        leadingIcon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                        tier = LiquidGlassTier.SheetFrost,
                        hazeState = null,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        minHeight = 40.dp,
                        contentPadding = PaddingValues(start = 8.dp, end = 13.dp, top = 7.dp, bottom = 7.dp),
                        onClick = onDismiss
                    )

                    // Dual Scope Segmented Liquid Glass Switch
                    LiquidGlassBox(
                        tier = LiquidGlassTier.SheetFrost,
                        cornerRadius = 999.dp,
                        hazeState = null
                    ) {
                        Row(
                            modifier = Modifier.padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (conversationBundle.markers.isNotEmpty()) {
                                ScopeTabPill(
                                    label = "对话全部 ${conversationBundle.markers.size}",
                                    active = activeScope == MapScope.CONVERSATION,
                                    activeBg = CeladonPrimary,
                                    onClick = { activeScope = MapScope.CONVERSATION }
                                )
                            }
                            ScopeTabPill(
                                label = "我的预选 ${pinnedSubsetMarkers.size}",
                                active = activeScope == MapScope.PINNED,
                                activeBg = CeladonDeepInk,
                                enabled = pinnedSubsetMarkers.isNotEmpty(),
                                onClick = {
                                    if (pinnedSubsetMarkers.isNotEmpty()) {
                                        activeScope = MapScope.PINNED
                                    }
                                }
                            )
                        }
                    }

                    // Weather Pill (if available)
                    if (weather != null && (weather.temperatureC != null || weather.weather.isNotBlank())) {
                        val tempStr = weather.temperatureC?.let { "${it}°C" } ?: weather.weather
                        LiquidGlassPill(
                            text = tempStr,
                            leadingIcon = Icons.Outlined.Cloud,
                            tier = LiquidGlassTier.SheetFrost,
                            hazeState = null,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 38.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // Row 2: 「图例详情 (K轮) ▾」 Pill + Category Filter (`全部` | `美食` | `酒店`)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Legend Detail Liquid Glass Trigger Pill
                    LiquidGlassBox(
                        tier = LiquidGlassTier.SheetFrost,
                        cornerRadius = 999.dp,
                        hazeState = null,
                        customBorderColor = if (activeTurnFilter != null) turnColorForIndex(activeTurnFilter!!) else null,
                        onClick = { legendExpanded = !legendExpanded }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                val dotTurns = if (activeTurnFilter != null) {
                                    listOf(activeTurnFilter!!)
                                } else {
                                    scopeTurns.take(4).map { it.turnIndex }.ifEmpty { listOf(1) }
                                }
                                dotTurns.forEach { tIdx ->
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(turnColorForIndex(tIdx))
                                    )
                                }
                            }
                            val legendLabel = if (activeTurnFilter != null) {
                                "仅第${activeTurnFilter}轮"
                            } else {
                                "图例详情 (${scopeTurns.size.coerceAtLeast(1)}轮)"
                            }
                            Text(
                                text = legendLabel,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = InkPrimary
                            )
                            Icon(
                                imageVector = if (legendExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                tint = InkSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    // Category Filter Liquid Glass Pill
                    LiquidGlassBox(
                        tier = LiquidGlassTier.SheetFrost,
                        cornerRadius = 999.dp,
                        hazeState = null
                    ) {
                        Row(
                            modifier = Modifier.padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CategoryChipPill(
                                label = "全部",
                                active = categoryFilter == MapCategoryFilter.ALL,
                                onClick = { categoryFilter = MapCategoryFilter.ALL }
                            )
                            if (foodCount > 0) {
                                CategoryChipPill(
                                    label = "美食 $foodCount",
                                    active = categoryFilter == MapCategoryFilter.FOOD,
                                    onClick = { categoryFilter = MapCategoryFilter.FOOD }
                                )
                            }
                            if (hotelCount > 0) {
                                CategoryChipPill(
                                    label = "酒店 $hotelCount",
                                    active = categoryFilter == MapCategoryFilter.HOTEL,
                                    onClick = { categoryFilter = MapCategoryFilter.HOTEL }
                                )
                            }
                        }
                    }
                }

                // Expandable Liquid Glass「对话轮次分色图例」Popover +「!」原话 TipPop
                AnimatedVisibility(
                    visible = legendExpanded,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = PureWhite.copy(alpha = 0.96f),
                        shadowElevation = 12.dp,
                        border = BorderStroke(1.dp, GlassBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 440.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "对话轮次分色图例",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = InkPrimary
                                    )
                                    Text(
                                        text = "点轮次行筛选点位，点「!」看对应用户原话",
                                        fontSize = 12.5.sp,
                                        color = InkMuted
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (activeTurnFilter != null) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(CeladonSoft)
                                                .clickable {
                                                    activeTurnFilter = null
                                                    fitAllNonce += 1
                                                }
                                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                        ) {
                                            Text("看全部", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = CeladonPrimary)
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(GlassMuted)
                                            .clickable { legendExpanded = false }
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                    ) {
                                        Text("收起", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = InkSecondary)
                                    }
                                }
                            }

                            HorizontalDivider(color = GlassBorderSubtle)

                            scopeTurns.forEach { turn ->
                                val tColor = turnColorForIndex(turn.turnIndex)
                                val tSoft = turnSoftColorForIndex(turn.turnIndex)
                                val isFiltered = activeTurnFilter == turn.turnIndex
                                val isTipOpen = activeTipTurnIndex == turn.turnIndex
                                val rowTitle = if (turn.turnIndex == 0) {
                                    turn.shortLabel
                                } else {
                                    "第 ${turn.turnIndex} 轮 · ${turn.shortLabel}"
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (isFiltered) tSoft.copy(alpha = 0.65f) else CeladonCanvas)
                                        .border(
                                            1.dp,
                                            if (isFiltered || isTipOpen) tColor.copy(alpha = 0.45f) else GlassBorderSubtle,
                                            RoundedCornerShape(14.dp)
                                        )
                                        .padding(horizontal = 11.dp, vertical = 9.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                activeTurnFilter = if (isFiltered) null else turn.turnIndex
                                                fitAllNonce += 1
                                            },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(tColor)
                                            )
                                            Text(
                                                text = rowTitle,
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = InkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(tSoft)
                                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "${turn.markerCount} 处",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = tColor
                                                )
                                            }
                                        }

                                        Spacer(Modifier.width(8.dp))

                                        // Circular "!" TipPop Trigger Button
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(if (isTipOpen) tColor else PureWhite)
                                                .border(
                                                    1.dp,
                                                    if (isTipOpen) tColor else GlassBorder,
                                                    CircleShape
                                                )
                                                .clickable {
                                                    activeTipTurnIndex = if (isTipOpen) null else turn.turnIndex
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "!",
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isTipOpen) PureWhite else InkSecondary
                                            )
                                        }
                                    }

                                    // Inline Verbatim User Query TipPop Card
                                    AnimatedVisibility(visible = isTipOpen) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(tSoft)
                                                .border(1.dp, tColor.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                val tsText = if (turn.timestampMs > 0L) {
                                                    " · ${timeFmt.format(Date(turn.timestampMs))}"
                                                } else ""
                                                val tipTitle = if (turn.turnIndex == 0) {
                                                    "跨会话预选来源"
                                                } else {
                                                    "第 ${turn.turnIndex} 轮原始提问$tsText"
                                                }
                                                Text(
                                                    text = tipTitle,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = tColor
                                                )
                                                Text(
                                                    text = "关闭",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = InkMuted,
                                                    modifier = Modifier.clickable { activeTipTurnIndex = null }
                                                )
                                            }

                                            Text(
                                                text = "「${turn.promptText}」",
                                                fontSize = 13.5.sp,
                                                color = InkPrimary,
                                                lineHeight = 21.sp
                                            )

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "只看本轮 ${turn.markerCount} 处点位 →",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = tColor,
                                                    modifier = Modifier.clickable {
                                                        activeTurnFilter = turn.turnIndex
                                                        legendExpanded = false
                                                        fitAllNonce += 1
                                                    }
                                                )
                                                if (turn.assistantMessageId.isNotBlank()) {
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(PureWhite)
                                                            .border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
                                                            .clickable {
                                                                onDismiss()
                                                                onJumpToMessageInChat(turn.assistantMessageId)
                                                            }
                                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                                    ) {
                                                        Text(
                                                            text = "回对话查看",
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = InkPrimary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = GlassBorderSubtle)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(AppleGpsBlue)
                                    )
                                    Text("我的位置 (实时 GPS)", fontSize = 12.5.sp, color = InkSecondary)
                                }
                                Text("★ 已加入预选车", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = InkSecondary)
                            }
                        }
                    }
                }
            }

            // 3. Right Floating Controls + Bottom Sequence Strip + Swipeable Peek Card
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .safeBottomDockPadding()
                    .safeHorizontalEdges(spec = mapSpec)
                    .padding(top = 8.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Floating Right-Side Map Controls (+, -, FitAll, GPS, Pinboard)
                Column(
                    modifier = Modifier.align(Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Floating Right-Side Liquid Glass Map Controls (+, -, FitAll, GPS, Pinboard)
                    LiquidGlassBox(
                        tier = LiquidGlassTier.SheetFrost,
                        cornerRadius = 22.dp,
                        hazeState = null
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clickable { zoomInNonce += 1 },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = "放大", tint = InkPrimary, modifier = Modifier.size(20.dp))
                            }
                            HorizontalDivider(color = GlassBorderSubtle, modifier = Modifier.width(26.dp))
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clickable { zoomOutNonce += 1 },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Remove, contentDescription = "缩小", tint = InkPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    LiquidGlassOrb(
                        icon = Icons.Outlined.CenterFocusStrong,
                        contentDescription = "全览当前点位",
                        onClick = { fitAllNonce += 1 },
                        size = 44.dp,
                        iconSize = 19.dp,
                        tier = LiquidGlassTier.SheetFrost,
                        iconTint = InkPrimary,
                        hazeState = null
                    )

                    LiquidGlassOrb(
                        icon = Icons.Outlined.MyLocation,
                        contentDescription = "定位到我的位置",
                        onClick = {
                            if (userLocationGcj02 != null) {
                                focusUserNonce += 1
                            } else {
                                pendingFocusUserAfterFix = true
                                onRequestUserLocation()
                            }
                        },
                        size = 44.dp,
                        iconSize = 19.dp,
                        tier = LiquidGlassTier.SheetFrost,
                        iconTint = AppleGpsBlue,
                        hazeState = null
                    )

                    // Floating Pinboard Celadon Glass Orb with Count Badge
                    Box {
                        LiquidGlassOrb(
                            icon = Icons.Outlined.ShoppingBag,
                            contentDescription = "打开预选排程车",
                            onClick = onOpenPinboardFromMap,
                            size = 44.dp,
                            iconSize = 19.dp,
                            tier = LiquidGlassTier.TintedCeladon,
                            hazeState = null
                        )
                        if (pinnedShops.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(CeladonPrimary)
                                    .border(1.5.dp, PureWhite, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = pinnedShops.size.toString(),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PureWhite,
                                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                                )
                            }
                        }
                    }
                }

                // Bottom Sequence Strip (Turn-Colored Order Badges — auto-centers active pill cleanly!)
                AnimatedVisibility(
                    visible = visibleMarkers.isNotEmpty(),
                    enter = fadeIn(tween(180)) + expandVertically(),
                    exit = fadeOut(tween(140)) + shrinkVertically()
                ) {
                    LazyRow(
                        state = spotStripState,
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        itemsIndexed(
                            items = visibleMarkers,
                            key = { idx, marker -> "${marker.id}_$idx" }
                        ) { idx, marker ->
                            SequenceSpotChip(
                                marker = marker,
                                isSelected = idx == safeSelectedIndex,
                                onClick = {
                                    selectedIndex = idx
                                    selectedId = marker.id
                                    panSelectedNonce += 1
                                }
                            )
                        }
                    }
                }

                // Bottom Swipeable Liquid Glass Peek Card (1:1 Interactive HorizontalPager + Depth Scale)
                AnimatedContent(
                    targetState = markersIdentityKey,
                    transitionSpec = {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(140))
                    },
                    label = "map_card_filter_transition"
                ) { currentKey ->
                    val currentMarkers = visibleMarkers
                    if (currentMarkers.isNotEmpty() && currentKey.isNotEmpty()) {
                        key(currentKey) {
                            val cardPagerState = rememberPagerState(
                                initialPage = safeSelectedIndex.coerceIn(0, currentMarkers.lastIndex),
                                pageCount = { currentMarkers.size }
                            )

                            // Pager swipe -> sync active index & top shop-name pill strip immediately
                            LaunchedEffect(cardPagerState, currentMarkers) {
                                snapshotFlow { cardPagerState.currentPage }
                                    .distinctUntilChanged()
                                    .collect { page ->
                                        if (page in currentMarkers.indices && page != selectedIndex) {
                                            selectedIndex = page
                                            selectedId = currentMarkers[page].id
                                        }
                                    }
                            }

                            // Debounced settledPage -> glide map camera only after card settles (no mid-flick thrash!)
                            var lastPannedPage by remember(currentKey) { mutableIntStateOf(cardPagerState.currentPage) }
                            LaunchedEffect(cardPagerState, currentMarkers) {
                                snapshotFlow { cardPagerState.settledPage }
                                    .distinctUntilChanged()
                                    .collect { settled ->
                                        if (settled in currentMarkers.indices && settled != lastPannedPage) {
                                            delay(85L)
                                            lastPannedPage = settled
                                            selectedIndex = settled
                                            selectedId = currentMarkers[settled].id
                                            panSelectedNonce += 1
                                        }
                                    }
                            }

                            // External selection (pill tap / map pin tap / arrows) -> smooth spring pager glide
                            LaunchedEffect(safeSelectedIndex) {
                                if (safeSelectedIndex in currentMarkers.indices &&
                                    cardPagerState.currentPage != safeSelectedIndex &&
                                    !cardPagerState.isScrollInProgress
                                ) {
                                    lastPannedPage = safeSelectedIndex
                                    cardPagerState.animateScrollToPage(
                                        page = safeSelectedIndex,
                                        animationSpec = spring(
                                            dampingRatio = 0.88f,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                }
                            }

                            val scopeTag = if (activeScope == MapScope.PINNED) "我的预选子集" else "对话全部候选"
                            HorizontalPager(
                                state = cardPagerState,
                                beyondViewportPageCount = 1,
                                pageSpacing = 12.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) { page ->
                                val marker = currentMarkers[page]
                                val pageOffset = ((cardPagerState.currentPage - page) + cardPagerState.currentPageOffsetFraction)
                                    .absoluteValue
                                    .coerceIn(0f, 1f)
                                val cardScale = lerp(1f, 0.94f, pageOffset)
                                val cardAlpha = lerp(1f, 0.72f, pageOffset)

                                val isPinned = remember(marker, pinnedIds, pinnedNormNames) {
                                    val norm = ShopHashUtils.normalizeDedupKey(marker.name)
                                    marker.id in pinnedIds || (norm.isNotEmpty() && norm in pinnedNormNames)
                                }
                                val turnColor = turnColorForIndex(marker.turnIndex)
                                val turnSoft = turnSoftColorForIndex(marker.turnIndex)
                                val distLabel = SpatialMarkerHelper.formatDistanceFromUser(marker, userLocationGcj02)

                                LiquidGlassCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            scaleX = cardScale
                                            scaleY = cardScale
                                            alpha = cardAlpha
                                        },
                                    cornerRadius = 28.dp,
                                    tier = LiquidGlassTier.SheetFrost,
                                    hazeState = null
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        // Swipe Indicator Header (< 1 / 14 · 对话全部候选 · 左右滑切点 >)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                                contentDescription = "上一个点位",
                                                tint = if (currentMarkers.size > 1) InkSecondary else GlassBorder,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clickable(enabled = currentMarkers.size > 1) {
                                                        val prevIdx = (page - 1 + currentMarkers.size) % currentMarkers.size
                                                        selectedIndex = prevIdx
                                                        selectedId = currentMarkers[prevIdx].id
                                                        panSelectedNonce += 1
                                                        mapScope.launch {
                                                            cardPagerState.animateScrollToPage(
                                                                page = prevIdx,
                                                                animationSpec = spring(
                                                                    dampingRatio = 0.88f,
                                                                    stiffness = Spring.StiffnessMediumLow
                                                                )
                                                            )
                                                        }
                                                    }
                                            )
                                            Text(
                                                text = "${page + 1} / ${currentMarkers.size} · $scopeTag · 左右滑切点",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = InkMuted
                                            )
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                                contentDescription = "下一个点位",
                                                tint = if (currentMarkers.size > 1) InkSecondary else GlassBorder,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clickable(enabled = currentMarkers.size > 1) {
                                                        val nextIdx = (page + 1) % currentMarkers.size
                                                        selectedIndex = nextIdx
                                                        selectedId = currentMarkers[nextIdx].id
                                                        panSelectedNonce += 1
                                                        mapScope.launch {
                                                            cardPagerState.animateScrollToPage(
                                                                page = nextIdx,
                                                                animationSpec = spring(
                                                                    dampingRatio = 0.88f,
                                                                    stiffness = Spring.StiffnessMediumLow
                                                                )
                                                            )
                                                        }
                                                    }
                                            )
                                        }

                                        // Spot Info Header: Turn Order Badge + Turn Origin Chip(!) + Name + Rating/Price
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    CenteredOrderBadge(
                                                        order = marker.order ?: (page + 1),
                                                        containerColor = turnColor,
                                                        contentColor = PureWhite,
                                                        size = 22.dp,
                                                        fontSizeSp = 11f
                                                    )
                                                    val originText = if (marker.turnIndex == 0) {
                                                        "跨会话预选"
                                                    } else {
                                                        val topic = marker.turnLabel.ifBlank { "对话检索" }
                                                        "第${marker.turnIndex}轮 · $topic"
                                                    }
                                                    Row(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(turnSoft)
                                                            .clickable {
                                                                legendExpanded = true
                                                                activeTipTurnIndex = marker.turnIndex
                                                            }
                                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Text(
                                                            text = originText,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = turnColor,
                                                            maxLines = 1
                                                        )
                                                        Box(
                                                            modifier = Modifier
                                                                .size(14.dp)
                                                                .clip(CircleShape)
                                                                .background(PureWhite),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text(
                                                                text = "!",
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = turnColor,
                                                                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                                                            )
                                                        }
                                                    }
                                                    if (distLabel != null) {
                                                        Text(
                                                            text = distLabel,
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = InkMuted,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }

                                                Text(
                                                    text = marker.name,
                                                    fontSize = 17.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = InkPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )

                                                val metaSub = listOf(marker.address, marker.openingHours)
                                                    .filter { it.isNotBlank() }
                                                    .joinToString(" · ")
                                                    .ifBlank { "高德核验坐标" }
                                                Text(
                                                    text = metaSub,
                                                    fontSize = 13.sp,
                                                    color = InkMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            Spacer(Modifier.width(10.dp))

                                            Column(
                                                horizontalAlignment = Alignment.End,
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                marker.rating?.let { r ->
                                                    Text(
                                                        text = String.format(Locale.US, "%.1f 分", r),
                                                        fontSize = 16.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = InkPrimary
                                                    )
                                                }
                                                if (marker.price.isNotBlank()) {
                                                    Text(
                                                        text = marker.price,
                                                        fontSize = 13.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = CeladonPrimary
                                                    )
                                                }
                                            }
                                        }

                                        // 3 Liquid Glass Action Pills: Pin Toggle | Details | Navigate (Figma Screen 09!)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            LiquidGlassPill(
                                                text = if (isPinned) "已预选" else "加入预选",
                                                leadingIcon = if (isPinned) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                                tier = if (isPinned) LiquidGlassTier.MintTint else LiquidGlassTier.ClearCapsule,
                                                hazeState = null,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                minHeight = 40.dp,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
                                                modifier = Modifier.weight(1f),
                                                onClick = { onTogglePinMarker(marker) }
                                            )

                                            LiquidGlassPill(
                                                text = if (SpatialMarkerHelper.normalizeKind(marker.kind) == "hotel") "酒店档案" else "门店详情",
                                                tier = LiquidGlassTier.ClearCapsule,
                                                hazeState = null,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                minHeight = 40.dp,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
                                                modifier = Modifier.weight(1f),
                                                onClick = { onInspectMarkerShop(marker) }
                                            )

                                            LiquidGlassPill(
                                                text = "导航",
                                                leadingIcon = Icons.Outlined.Navigation,
                                                tier = LiquidGlassTier.TintedCeladon,
                                                hazeState = null,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                minHeight = 40.dp,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
                                                modifier = Modifier.weight(1f),
                                                onClick = {
                                                    onRequestNavigate(
                                                        NavigationTarget(
                                                            name = marker.name,
                                                            address = marker.address,
                                                            lat = marker.lat,
                                                            lng = marker.lng
                                                        )
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Empty Filter State Card
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = PureWhite.copy(alpha = 0.96f),
                            shadowElevation = 8.dp,
                            border = BorderStroke(1.dp, GlassBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "当前筛选条件下暂无带坐标的点位",
                                    fontSize = 14.sp,
                                    color = InkSecondary
                                )
                                Text(
                                    text = "重置筛选",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CeladonPrimary,
                                    modifier = Modifier.clickable {
                                        categoryFilter = MapCategoryFilter.ALL
                                        activeTurnFilter = null
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
}

@Composable
private fun ScopeTabPill(
    label: String,
    active: Boolean,
    activeBg: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (active) activeBg else Color.Transparent,
        animationSpec = tween(durationMillis = 200),
        label = "scope_tab_bg"
    )
    val textColor by animateColorAsState(
        targetValue = when {
            active -> PureWhite
            enabled -> InkSecondary
            else -> InkMuted.copy(alpha = 0.55f)
        },
        animationSpec = tween(durationMillis = 200),
        label = "scope_tab_fg"
    )
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
private fun CategoryChipPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (active) CeladonPrimary else Color.Transparent,
        animationSpec = tween(durationMillis = 200),
        label = "category_chip_bg"
    )
    val textColor by animateColorAsState(
        targetValue = if (active) PureWhite else InkSecondary,
        animationSpec = tween(durationMillis = 200),
        label = "category_chip_fg"
    )
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
private fun CenteredOrderBadge(
    order: Int,
    containerColor: Color,
    contentColor: Color,
    size: Dp = 22.dp,
    fontSizeSp: Float = 11f
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = order.toString(),
            style = TextStyle(
                color = contentColor,
                fontSize = fontSizeSp.sp,
                lineHeight = fontSizeSp.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both
                )
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun SequenceSpotChip(
    marker: SpatialMarker,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val label = remember(marker.name) {
        SpatialMarkerHelper.shortDisplayName(marker.name, maxChars = 9)
    }
    val turnColor = turnColorForIndex(marker.turnIndex)
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) CeladonDeepInk else PureWhite.copy(alpha = 0.95f),
        animationSpec = tween(durationMillis = 210),
        label = "spot_chip_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) CeladonDeepInk else PureWhite,
        animationSpec = tween(durationMillis = 210),
        label = "spot_chip_border"
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) PureWhite else InkPrimary,
        animationSpec = tween(durationMillis = 210),
        label = "spot_chip_fg"
    )
    val chipScale by animateFloatAsState(
        targetValue = if (isSelected) 1.03f else 0.98f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "spot_chip_scale"
    )

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        shadowElevation = if (isSelected) 6.dp else 3.dp,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .height(34.dp)
            .graphicsLayer {
                scaleX = chipScale
                scaleY = chipScale
            }
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CenteredOrderBadge(
                order = marker.order ?: 1,
                containerColor = turnColor,
                contentColor = PureWhite,
                size = 21.dp,
                fontSizeSp = 10.5f
            )
            Text(
                text = label,
                style = TextStyle(
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = textColor,
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                ),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun SpatialWebViewSurface(
    markers: List<SpatialMarker>,
    selectedId: String?,
    userLocationGcj02: Pair<Double, Double>?,
    pinnedIds: Set<String>,
    pinnedNormNames: Set<String>,
    interactive: Boolean,
    topPaddingPx: Int,
    bottomPaddingPx: Int,
    fitAllNonce: Int,
    focusUserNonce: Int,
    panSelectedNonce: Int,
    zoomInNonce: Int,
    zoomOutNonce: Int,
    onMarkerClicked: (String) -> Unit,
    onMapBackgroundClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val latestOnMarkerClicked by rememberUpdatedState(onMarkerClicked)
    val latestOnMapBgClicked by rememberUpdatedState(onMapBackgroundClicked)
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isMapReady by remember { mutableStateOf(false) }

    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context.applicationContext))
            .build()
    }

    val latestSelectedId by rememberUpdatedState(selectedId)
    val sceneJsonString = remember(
        markers,
        userLocationGcj02,
        pinnedIds,
        pinnedNormNames,
        interactive,
        topPaddingPx,
        bottomPaddingPx
    ) {
        SpatialMarkerHelper.buildMapStateJson(
            markers = markers,
            selectedId = latestSelectedId,
            userLocationGcj02 = userLocationGcj02,
            interactive = interactive,
            topPadding = topPaddingPx,
            bottomPadding = bottomPaddingPx,
            autoFit = true,
            pinnedIds = pinnedIds,
            pinnedNormNames = pinnedNormNames
        ).toString()
    }

    LaunchedEffect(isMapReady, sceneJsonString) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isMapReady) return@LaunchedEffect
        wv.evaluateJavascript("window.WhereInMap && window.WhereInMap.setState($sceneJsonString);", null)
    }

    var lastHandledPanNonce by remember { mutableIntStateOf(0) }
    LaunchedEffect(isMapReady, selectedId, panSelectedNonce) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isMapReady || selectedId.isNullOrBlank()) return@LaunchedEffect
        val shouldPan = panSelectedNonce > lastHandledPanNonce
        if (shouldPan) {
            lastHandledPanNonce = panSelectedNonce
        }
        val quotedId = JSONObject.quote(selectedId)
        wv.evaluateJavascript("window.WhereInMap && window.WhereInMap.selectMarker($quotedId, $shouldPan);", null)
    }

    LaunchedEffect(fitAllNonce) {
        if (fitAllNonce <= 0) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isMapReady) return@LaunchedEffect
        wv.evaluateJavascript("window.WhereInMap && window.WhereInMap.fitAll(false, true);", null)
    }

    LaunchedEffect(focusUserNonce) {
        if (focusUserNonce <= 0) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isMapReady) return@LaunchedEffect
        wv.evaluateJavascript("window.WhereInMap && window.WhereInMap.focusUser();", null)
    }

    LaunchedEffect(zoomInNonce) {
        if (zoomInNonce <= 0) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isMapReady) return@LaunchedEffect
        wv.evaluateJavascript("window.WhereInMap && window.WhereInMap.zoomIn();", null)
    }

    LaunchedEffect(zoomOutNonce) {
        if (zoomOutNonce <= 0) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isMapReady) return@LaunchedEffect
        wv.evaluateJavascript("window.WhereInMap && window.WhereInMap.zoomOut();", null)
    }

    DisposableEffect(Unit) {
        onDispose {
            val wv = webViewRef
            webViewRef = null
            if (wv != null) {
                runCatching {
                    wv.stopLoading()
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                        WebViewCompat.removeWebMessageListener(wv, MAP_BRIDGE_NAME)
                    }
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv.destroy()
                }
            }
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.parseColor("#EDF5F4"))
                isNestedScrollingEnabled = false

                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                @Suppress("DEPRECATION")
                settings.allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                settings.allowUniversalAccessFromFileURLs = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.setSupportZoom(interactive)
                settings.builtInZoomControls = false
                settings.displayZoomControls = false

                if (interactive) {
                    setOnTouchListener { v, event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                v.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                        }
                        false
                    }
                }

                if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    WebViewCompat.addWebMessageListener(
                        this,
                        MAP_BRIDGE_NAME,
                        setOf(MAP_ASSET_ORIGIN)
                    ) { _, message, sourceOrigin, isMainFrame, _ ->
                        if (!isMainFrame) return@addWebMessageListener
                        if (sourceOrigin.toString() != MAP_ASSET_ORIGIN) return@addWebMessageListener
                        val raw = message.data ?: return@addWebMessageListener
                        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@addWebMessageListener
                        when (obj.optString("type")) {
                            "ready" -> isMapReady = true
                            "marker_click" -> {
                                val id = obj.optString("id")
                                if (id.isNotBlank()) latestOnMarkerClicked(id)
                            }
                            "map_click" -> latestOnMapBgClicked()
                        }
                    }
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        return assetLoader.shouldInterceptRequest(request.url)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest
                    ): Boolean {
                        val url = request.url.toString()
                        return !url.startsWith(MAP_ASSET_ORIGIN)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        isMapReady = true
                    }
                }

                webViewRef = this
                loadUrl(MAP_ENTRY_URL)
            }
        }
        )

        AnimatedVisibility(
            visible = !isMapReady,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(300)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CeladonMapBg),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.6.dp,
                    color = CeladonPrimary
                )
            }
        }
    }
}

@Composable
private fun MapCircleAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    sizeDp: Int,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(sizeDp.dp)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = GlassSurface,
        shadowElevation = 5.dp,
        border = BorderStroke(1.dp, PureWhite)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size((sizeDp * 0.46f).dp)
            )
        }
    }
}
