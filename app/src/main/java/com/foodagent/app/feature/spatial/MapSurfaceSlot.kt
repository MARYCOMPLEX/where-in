package com.foodagent.app.feature.spatial

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.foodagent.app.core.external.ExternalAppLauncher
import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.RestaurantCard
import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.core.model.SpatialMarker
import com.foodagent.app.core.model.SpatialPlan
import com.foodagent.app.ui.theme.AccentBlue
import com.foodagent.app.ui.theme.AccentBlueSoft
import com.foodagent.app.ui.theme.AccentOrange
import com.foodagent.app.ui.theme.AccentOrangeSoft
import com.foodagent.app.ui.theme.AccentViolet
import com.foodagent.app.ui.theme.AccentVioletSoft
import com.foodagent.app.ui.theme.BorderGray
import com.foodagent.app.ui.theme.BorderSubtle
import com.foodagent.app.ui.theme.BrandCharcoal
import com.foodagent.app.ui.theme.CanvasGray
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.PureWhite
import org.json.JSONObject
import java.util.Locale

private const val MAP_ASSET_ORIGIN = "https://appassets.androidplatform.net"
private const val MAP_ENTRY_URL = "$MAP_ASSET_ORIGIN/assets/map/index.html"
private const val MAP_BRIDGE_NAME = "WhereInMapBridge"

/**
 * Pluggable Map Renderer contract.
 * Implemented by [WebViewSpatialMapRenderer] using offline-bundled Leaflet + AMap GCJ-02 tiles
 * inside a zero-SDK WebView (ordered markers + user location, NO route polylines).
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

/**
 * Zero-SDK WebView spatial marker map renderer:
 * - Screen 06A: Embedded compact card (218dp WebView, gesture-safe inside LazyColumn, sequence pill strip + footer)
 * - Screen 06B: Full-screen interactive modal (free pan/zoom, category filters, bottom card synced with pins)
 */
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
        val context = LocalContext.current
        val orderedMarkers = remember(plan, restaurants) {
            SpatialMarkerHelper.buildOrderedMarkers(plan, restaurants)
        }
        if (orderedMarkers.isEmpty()) return

        var currentSelectedId by remember(orderedMarkers, selectedMarkerId) {
            mutableStateOf(
                selectedMarkerId?.takeIf { id -> orderedMarkers.any { it.id == id } }
                    ?: orderedMarkers.first().id
            )
        }
        var showFullScreen by remember { mutableStateOf(false) }
        var fitAllNonce by remember { mutableIntStateOf(0) }
        var focusUserNonce by remember { mutableIntStateOf(0) }
        var panSelectedNonce by remember { mutableIntStateOf(0) }
        var pendingFocusUserAfterFix by remember { mutableStateOf(false) }

        LaunchedEffect(userLocationGcj02) {
            if (pendingFocusUserAfterFix && userLocationGcj02 != null) {
                pendingFocusUserAfterFix = false
                focusUserNonce += 1
            }
        }

        val selectedMarker = orderedMarkers.firstOrNull { it.id == currentSelectedId }
            ?: orderedMarkers.first()
        val hasFood = orderedMarkers.any { SpatialMarkerHelper.normalizeKind(it.kind) != "hotel" }
        val hasHotel = orderedMarkers.any { SpatialMarkerHelper.normalizeKind(it.kind) == "hotel" }

        // Screen 06A: Embedded Inline Map Card
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = PureWhite,
            shadowElevation = 2.dp,
            tonalElevation = 0.dp,
            border = BorderStroke(1.dp, BorderGray)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(AccentBlue)
                        )
                        Text(
                            text = "空间点位分布",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary
                        )
                        val countSub = buildString {
                            append("${orderedMarkers.size} 处候选")
                            if (userLocationGcj02 != null) append(" · 含我的位置")
                        }
                        Text(
                            text = countSub,
                            fontSize = 11.sp,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(AccentBlueSoft)
                            .clickable { showFullScreen = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "全屏",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentBlue
                        )
                        Icon(
                            imageVector = Icons.Outlined.OpenInFull,
                            contentDescription = "全屏查看地图",
                            tint = AccentBlue,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(BorderSubtle)
                )

                // Embedded WebView Map Surface (218dp height, drag disabled so chat scroll stays silky)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(218.dp)
                        .background(Color(0xFFEEF2F6))
                ) {
                    SpatialWebViewSurface(
                        markers = orderedMarkers,
                        selectedId = currentSelectedId,
                        userLocationGcj02 = userLocationGcj02,
                        interactive = false,
                        topPaddingPx = 42,
                        bottomPaddingPx = 28,
                        fitAllNonce = fitAllNonce,
                        focusUserNonce = focusUserNonce,
                        panSelectedNonce = panSelectedNonce,
                        onMarkerClicked = { id ->
                            currentSelectedId = id
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Top-left floating legend pill
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(PureWhite.copy(alpha = 0.93f))
                            .border(1.dp, BorderSubtle, RoundedCornerShape(999.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (hasFood) LegendDot(color = AccentOrange, label = "美食")
                        if (hasHotel) LegendDot(color = AccentViolet, label = "酒店")
                        LegendDot(color = AccentBlue, label = "我")
                    }

                    // Bottom-right compact FitAll + LocateMe circular buttons
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        MapCircleAction(
                            icon = Icons.Outlined.CenterFocusStrong,
                            contentDescription = "全览所有点位",
                            tint = InkPrimary,
                            sizeDp = 32,
                            onClick = { fitAllNonce += 1 }
                        )
                        MapCircleAction(
                            icon = Icons.Outlined.MyLocation,
                            contentDescription = "定位到我的位置",
                            tint = AccentBlue,
                            sizeDp = 32,
                            onClick = {
                                if (userLocationGcj02 != null) {
                                    focusUserNonce += 1
                                } else {
                                    pendingFocusUserAfterFix = true
                                    onRequestUserLocation()
                                }
                            }
                        )
                    }
                }

                // Horizontal Ordered Sequence Pill Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFFAFAFB))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    orderedMarkers.forEach { marker ->
                        val isSelected = marker.id == currentSelectedId
                        val dotColor = markerColor(marker.kind)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isSelected) BrandCharcoal else PureWhite)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) BrandCharcoal else BorderGray,
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .clickable {
                                    currentSelectedId = marker.id
                                    panSelectedNonce += 1
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = (marker.order ?: 1).toString(),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PureWhite
                                )
                            }
                            Text(
                                text = marker.name.take(7),
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) PureWhite else InkPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(BorderSubtle)
                )

                // Selected Marker Compact Footer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(markerColor(selectedMarker.kind))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "#${selectedMarker.order ?: 1}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PureWhite
                                )
                            }
                            Text(
                                text = selectedMarker.name,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val meta = buildList {
                            SpatialMarkerHelper.formatDistanceFromUser(selectedMarker, userLocationGcj02)?.let { add(it) }
                            selectedMarker.rating?.let { add("★${String.format(Locale.US, "%.1f", it)}") }
                            if (selectedMarker.price.isNotBlank()) add(selectedMarker.price)
                            if (selectedMarker.openingHours.isNotBlank()) add(selectedMarker.openingHours)
                            if (isEmpty() && selectedMarker.address.isNotBlank()) add(selectedMarker.address)
                        }.joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                fontSize = 11.sp,
                                color = InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.width(8.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(AccentBlueSoft)
                            .clickable {
                                ExternalAppLauncher.openAmapMarker(
                                    context = context,
                                    name = selectedMarker.name,
                                    lat = selectedMarker.lat,
                                    lng = selectedMarker.lng,
                                    address = selectedMarker.address
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Navigation,
                            contentDescription = null,
                            tint = AccentBlue,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "高德导航",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentBlue
                        )
                    }
                }
            }
        }

        // Screen 06B: Full-Screen Spatial Marker Explorer Dialog
        if (showFullScreen) {
            FullScreenSpatialMapDialog(
                allMarkers = orderedMarkers,
                initialSelectedId = currentSelectedId,
                userLocationGcj02 = userLocationGcj02,
                pinnedShops = pinnedShops,
                onRequestUserLocation = onRequestUserLocation,
                onTogglePinMarker = onTogglePinMarker,
                onSelectedChanged = { currentSelectedId = it },
                onDismiss = { showFullScreen = false }
            )
        }
    }
}

@Composable
private fun FullScreenSpatialMapDialog(
    allMarkers: List<SpatialMarker>,
    initialSelectedId: String,
    userLocationGcj02: Pair<Double, Double>?,
    pinnedShops: List<PinnedShop>,
    onRequestUserLocation: () -> Unit,
    onTogglePinMarker: ((SpatialMarker) -> Unit)?,
    onSelectedChanged: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf(MapCategoryFilter.ALL) }
    val visibleMarkers = remember(allMarkers, filter) {
        SpatialMarkerHelper.filterMarkers(allMarkers, filter)
    }
    var selectedId by remember(initialSelectedId) { mutableStateOf(initialSelectedId) }
    var fitAllNonce by remember { mutableIntStateOf(0) }
    var focusUserNonce by remember { mutableIntStateOf(0) }
    var panSelectedNonce by remember { mutableIntStateOf(0) }
    var pendingFocusUserAfterFix by remember { mutableStateOf(false) }

    LaunchedEffect(visibleMarkers) {
        if (visibleMarkers.isNotEmpty() && visibleMarkers.none { it.id == selectedId }) {
            selectedId = visibleMarkers.first().id
            onSelectedChanged(selectedId)
        }
    }

    LaunchedEffect(userLocationGcj02) {
        if (pendingFocusUserAfterFix && userLocationGcj02 != null) {
            pendingFocusUserAfterFix = false
            focusUserNonce += 1
        }
    }

    val selectedMarker = visibleMarkers.firstOrNull { it.id == selectedId }
        ?: visibleMarkers.firstOrNull()
        ?: allMarkers.first()

    val foodCount = remember(allMarkers) {
        allMarkers.count { SpatialMarkerHelper.normalizeKind(it.kind) != "hotel" }
    }
    val hotelCount = remember(allMarkers) {
        allMarkers.count { SpatialMarkerHelper.normalizeKind(it.kind) == "hotel" }
    }

    val isPinned = remember(selectedMarker, pinnedShops) {
        val norm = ShopHashUtils.normalizeDedupKey(selectedMarker.name)
        pinnedShops.any {
            it.id == selectedMarker.id ||
                (norm.isNotEmpty() && ShopHashUtils.normalizeDedupKey(it.name) == norm)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFEEF2F6))
        ) {
            // Interactive Full-Screen WebView Map
            SpatialWebViewSurface(
                markers = visibleMarkers,
                selectedId = selectedMarker.id,
                userLocationGcj02 = userLocationGcj02,
                interactive = true,
                topPaddingPx = 124,
                bottomPaddingPx = 236,
                fitAllNonce = fitAllNonce,
                focusUserNonce = focusUserNonce,
                panSelectedNonce = panSelectedNonce,
                onMarkerClicked = { id ->
                    selectedId = id
                    onSelectedChanged(id)
                },
                modifier = Modifier.fillMaxSize()
            )

            // Floating Top Back Button + Category Filter Capsule
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MapCircleAction(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "关闭全屏地图",
                    tint = InkPrimary,
                    sizeDp = 40,
                    onClick = onDismiss
                )

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PureWhite.copy(alpha = 0.95f),
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, BorderGray)
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChipPill(
                            label = "全部 ${allMarkers.size}",
                            active = filter == MapCategoryFilter.ALL,
                            onClick = { filter = MapCategoryFilter.ALL }
                        )
                        if (foodCount > 0) {
                            FilterChipPill(
                                label = "美食 $foodCount",
                                active = filter == MapCategoryFilter.FOOD,
                                onClick = { filter = MapCategoryFilter.FOOD }
                            )
                        }
                        if (hotelCount > 0) {
                            FilterChipPill(
                                label = "酒店 $hotelCount",
                                active = filter == MapCategoryFilter.HOTEL,
                                onClick = { filter = MapCategoryFilter.HOTEL }
                            )
                        }
                    }
                }
            }

            // Floating Right-Side Map Controls + Bottom Sequence Strip & Selected Card
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Map Action Controls aligned to right above bottom card
                Column(
                    modifier = Modifier.align(Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MapCircleAction(
                        icon = Icons.Outlined.CenterFocusStrong,
                        contentDescription = "全览全部点位",
                        tint = InkPrimary,
                        sizeDp = 42,
                        onClick = { fitAllNonce += 1 }
                    )
                    MapCircleAction(
                        icon = Icons.Outlined.MyLocation,
                        contentDescription = "定位到我的位置",
                        tint = AccentBlue,
                        sizeDp = 42,
                        onClick = {
                            if (userLocationGcj02 != null) {
                                focusUserNonce += 1
                            } else {
                                pendingFocusUserAfterFix = true
                                onRequestUserLocation()
                            }
                        }
                    )
                }

                // Numbered Sequence Switcher Pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    visibleMarkers.forEach { marker ->
                        val isSelected = marker.id == selectedMarker.id
                        val dotColor = markerColor(marker.kind)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isSelected) BrandCharcoal else PureWhite.copy(alpha = 0.96f),
                            shadowElevation = 3.dp,
                            border = BorderStroke(1.dp, if (isSelected) BrandCharcoal else BorderGray),
                            modifier = Modifier.clickable {
                                selectedId = marker.id
                                onSelectedChanged(marker.id)
                                panSelectedNonce += 1
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(17.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = (marker.order ?: 1).toString(),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PureWhite
                                    )
                                }
                                Text(
                                    text = marker.name.take(8),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) PureWhite else InkPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Selected Spot Elevated Pure-White Detail Card
                val kindColor = markerColor(selectedMarker.kind)
                val kindSoftBg = markerSoftBg(selectedMarker.kind)
                val cleanBadge = selectedMarker.badge.trim().takeUnless {
                    it.isEmpty() || Regex("^#?\\d+$").matches(it)
                }.orEmpty()
                val kindLabel = when (SpatialMarkerHelper.normalizeKind(selectedMarker.kind)) {
                    "hotel" -> cleanBadge.ifBlank { "酒店候选" }
                    "landmark" -> cleanBadge.ifBlank { "关键坐标" }
                    else -> cleanBadge.ifBlank { "餐饮推荐" }
                }
                val distLabel = SpatialMarkerHelper.formatDistanceFromUser(selectedMarker, userLocationGcj02)

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = PureWhite,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, BorderGray)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(kindColor)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "顺位 #${selectedMarker.order ?: 1}",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PureWhite
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(kindSoftBg)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = kindLabel.take(14),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = kindColor,
                                            maxLines = 1
                                        )
                                    }
                                    if (distLabel != null) {
                                        Text(
                                            text = distLabel,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AccentBlue
                                        )
                                    }
                                }
                                Text(
                                    text = selectedMarker.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subAddr = selectedMarker.address.ifBlank { selectedMarker.openingHours }
                                if (subAddr.isNotBlank()) {
                                    Text(
                                        text = subAddr,
                                        fontSize = 12.sp,
                                        color = InkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                selectedMarker.rating?.let { r ->
                                    Text(
                                        text = "★ ${String.format(Locale.US, "%.1f", r)}",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = InkPrimary
                                    )
                                }
                                if (selectedMarker.price.isNotBlank()) {
                                    Text(
                                        text = selectedMarker.price,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kindColor
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(BorderSubtle)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = selectedMarker.openingHours.ifBlank { "点位坐标来自实测核验" },
                                fontSize = 11.5.sp,
                                color = InkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            Spacer(Modifier.width(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (onTogglePinMarker != null) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isPinned) AccentOrangeSoft else CanvasGray)
                                            .border(
                                                1.dp,
                                                if (isPinned) AccentOrange else BorderGray,
                                                RoundedCornerShape(10.dp)
                                            )
                                            .clickable { onTogglePinMarker(selectedMarker) }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isPinned) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                                            contentDescription = null,
                                            tint = if (isPinned) AccentOrange else InkPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (isPinned) "已收藏" else "预选车",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isPinned) AccentOrange else InkPrimary
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(BrandCharcoal)
                                        .clickable {
                                            ExternalAppLauncher.openAmapMarker(
                                                context = context,
                                                name = selectedMarker.name,
                                                lat = selectedMarker.lat,
                                                lng = selectedMarker.lng,
                                                address = selectedMarker.address
                                            )
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Navigation,
                                        contentDescription = null,
                                        tint = PureWhite,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "高德导航",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PureWhite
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

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun SpatialWebViewSurface(
    markers: List<SpatialMarker>,
    selectedId: String?,
    userLocationGcj02: Pair<Double, Double>?,
    interactive: Boolean,
    topPaddingPx: Int,
    bottomPaddingPx: Int,
    fitAllNonce: Int,
    focusUserNonce: Int,
    panSelectedNonce: Int,
    onMarkerClicked: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val latestOnMarkerClicked by rememberUpdatedState(onMarkerClicked)
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isMapReady by remember { mutableStateOf(false) }

    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context.applicationContext))
            .build()
    }

    val latestSelectedId by rememberUpdatedState(selectedId)
    val sceneJsonString = remember(markers, userLocationGcj02, interactive, topPaddingPx, bottomPaddingPx) {
        SpatialMarkerHelper.buildMapStateJson(
            markers = markers,
            selectedId = latestSelectedId,
            userLocationGcj02 = userLocationGcj02,
            interactive = interactive,
            topPadding = topPaddingPx,
            bottomPadding = bottomPaddingPx,
            autoFit = true
        ).toString()
    }

    // Push complete scene when markers/filter/userLocation change or when WebView finishes loading
    LaunchedEffect(isMapReady, sceneJsonString) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isMapReady) return@LaunchedEffect
        wv.evaluateJavascript("window.WhereInMap && window.WhereInMap.setState($sceneJsonString);", null)
    }

    // Update marker highlight when selectedId changes without resetting user's zoom/pan
    LaunchedEffect(isMapReady, selectedId) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isMapReady || selectedId == null) return@LaunchedEffect
        val quotedId = JSONObject.quote(selectedId)
        wv.evaluateJavascript("window.WhereInMap && window.WhereInMap.selectMarker($quotedId, false);", null)
    }

    // Pan smoothly to selected marker when user taps a bottom pill
    LaunchedEffect(panSelectedNonce) {
        if (panSelectedNonce <= 0) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isMapReady || selectedId == null) return@LaunchedEffect
        val quotedId = JSONObject.quote(selectedId)
        wv.evaluateJavascript("window.WhereInMap && window.WhereInMap.selectMarker($quotedId, true);", null)
    }

    // Re-fit all markers when user taps FitAll button
    LaunchedEffect(fitAllNonce) {
        if (fitAllNonce <= 0) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isMapReady) return@LaunchedEffect
        wv.evaluateJavascript("window.WhereInMap && window.WhereInMap.fitAll(false);", null)
    }

    // Center camera on user GPS blue dot when user taps LocateMe button
    LaunchedEffect(focusUserNonce) {
        if (focusUserNonce <= 0) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (!isMapReady) return@LaunchedEffect
        wv.evaluateJavascript("window.WhereInMap && window.WhereInMap.focusUser();", null)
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

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.parseColor("#EEF2F6"))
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
                            "ready" -> {
                                isMapReady = true
                            }
                            "marker_click" -> {
                                val id = obj.optString("id")
                                if (id.isNotBlank()) {
                                    latestOnMarkerClicked(id)
                                }
                            }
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
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = InkSecondary
        )
    }
}

@Composable
private fun MapCircleAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
        color = PureWhite,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, BorderGray)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size((sizeDp * 0.48f).dp)
            )
        }
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) BrandCharcoal else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) PureWhite else InkSecondary
        )
    }
}

private fun markerColor(kind: String): Color = when (SpatialMarkerHelper.normalizeKind(kind)) {
    "hotel" -> AccentViolet
    "landmark" -> AccentBlue
    else -> AccentOrange
}

private fun markerSoftBg(kind: String): Color = when (SpatialMarkerHelper.normalizeKind(kind)) {
    "hotel" -> AccentVioletSoft
    "landmark" -> AccentBlueSoft
    else -> AccentOrangeSoft
}
