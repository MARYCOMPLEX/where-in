package com.foodagent.app.feature.spatial

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foodagent.app.R
import com.foodagent.app.core.external.ExternalAppLauncher
import com.foodagent.app.core.model.CommuteCell
import com.foodagent.app.core.model.HotelCandidate
import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.core.model.SpatialMarker
import com.foodagent.app.core.model.SpatialPlan
import com.foodagent.app.core.model.SpatialRouteLeg
import com.foodagent.app.core.model.SpatialTimelineItem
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
import com.foodagent.app.ui.theme.CeladonDeepInk
import com.foodagent.app.ui.theme.CeladonPrimary
import com.foodagent.app.ui.theme.CeladonSoft
import com.foodagent.app.ui.theme.CeladonSoftBorder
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
import com.foodagent.app.ui.theme.LiquidGlassPill
import com.foodagent.app.ui.theme.LiquidGlassSlidingSegmentBar
import com.foodagent.app.ui.theme.LiquidGlassTier
import com.foodagent.app.ui.theme.MintSoft
import com.foodagent.app.ui.theme.NavigationTarget
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.RoseSoft
import java.util.Locale

/**
 * Compact Celadon Liquid Glass multi-source provenance strip shown inside the Overview tab.
 */
@Composable
fun MultiSourceChainStrip(
    plan: SpatialPlan,
    modifier: Modifier = Modifier
) {
    val hasHotels = plan.hotelCandidates.isNotEmpty()
    val commuteCount = plan.matrixCells.size + plan.routes.size
    if (!hasHotels && commuteCount == 0 && plan.weather == null) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val zoneLabel = plan.hotelCandidates.firstOrNull()?.zone?.takeIf { it.isNotBlank() }
            ?: plan.weather?.city?.takeIf { it.isNotBlank() }
            ?: "核心美食圈"
        SpatialMicroPill(zoneLabel.take(8), CeladonSoft, CeladonPrimary)
        if (hasHotels) {
            Text("›", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = InkMuted)
            SpatialMicroPill("携程 ${plan.hotelCandidates.size} 家", AccentBlueSoft, AccentBlue)
        }
        if (commuteCount > 0) {
            Text("›", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = InkMuted)
            SpatialMicroPill("高德算路 $commuteCount 组", AccentBlueSoft, AccentBlue)
        }
        plan.weather?.let { w ->
            val temp = w.temperatureC?.let { "${it}°C" }.orEmpty()
            val wStr = listOf(w.weather, temp).filter { it.isNotBlank() }.joinToString(" ")
            if (wStr.isNotBlank()) {
                SpatialMicroPill(wStr, GlassSurface, InkSecondary)
            }
        }
    }
}

/**
 * Dedicated Hotel Tab Section (vertical Celadon Liquid Glass cards).
 * Selecting a hotel pins it into Pinboard's origin slot (NEVER fires an unwanted LLM request!).
 */
@Composable
fun HotelsTabSection(
    hotels: List<HotelCandidate>,
    matrixCells: List<CommuteCell>,
    pinnedHotel: PinnedShop?,
    onRequestPinHotel: (HotelCandidate) -> Unit,
    onRequestExternalJump: (ExternalJumpRequest) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    if (hotels.isEmpty()) {
        EmptySubBlockPlaceholder(
            title = "暂未检索到携程酒店候选",
            subtitle = "提问包含住宿预算、品牌或区域要求时，Agent 会自动拉取携程房价、开业年份与住客点评。"
        )
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "携程核验酒店候选 (${hotels.size})",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = InkPrimary
            )
            Text(
                text = "选定后存入预选起点，不重复发请求",
                fontSize = 12.5.sp,
                color = InkMuted
            )
        }

        hotels.forEachIndexed { index, hotel ->
            val normHotel = ShopHashUtils.normalizeDedupKey(hotel.name)
            val isPinned = pinnedHotel != null && (
                (hotel.hotelId.isNotBlank() && pinnedHotel.id == hotel.hotelId) ||
                    (normHotel.isNotEmpty() && ShopHashUtils.normalizeDedupKey(pinnedHotel.name) == normHotel)
                )
            val matchedCells = matrixCells.filter { cell ->
                cell.originName.contains(hotel.name.take(4)) ||
                    hotel.name.contains(cell.originName.take(4))
            }.ifEmpty { matrixCells }.take(3)

            HotelGlassCard(
                hotel = hotel,
                rankIndex = index,
                isPinned = isPinned,
                commuteCells = matchedCells,
                onPinToggle = { onRequestPinHotel(hotel) },
                onOpenCtrip = {
                    onRequestExternalJump(
                        ExternalJumpRequest(
                            platformLabel = "携程酒店",
                            targetName = hotel.name,
                            description = "查看最新实时房态、房型实拍与住客完整评价",
                            accent = AccentBlue,
                            onProceed = { ExternalAppLauncher.openCtripHotel(context, hotel.hotelId, hotel.name) }
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun HotelGlassCard(
    hotel: HotelCandidate,
    rankIndex: Int,
    isPinned: Boolean,
    commuteCells: List<CommuteCell>,
    onPinToggle: () -> Unit,
    onOpenCtrip: () -> Unit
) {
    val borderColor = when {
        isPinned -> CeladonPrimary.copy(alpha = 0.65f)
        rankIndex == 0 -> CeladonSoftBorder
        else -> null
    }

    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tier = LiquidGlassTier.RegularControl,
        borderColor = borderColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header badges + Price
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Image(
                        painter = painterResource(R.drawable.img_hotel_modern),
                        contentDescription = hotel.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(86.dp)
                            .height(80.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (rankIndex == 0) {
                                SpatialMicroPill("综合首选", CeladonPrimary, PureWhite)
                            }
                            if (hotel.withinBudget == true) {
                                SpatialMicroPill("预算内", MintSoft, CeladonPrimary)
                            }
                            if (hotel.yearLabel.isNotBlank()) {
                                SpatialMicroPill(hotel.yearLabel.replace("年", ""), GlassMuted, InkSecondary)
                            }
                        }

                        Text(
                            text = hotel.name,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 21.5.sp
                        )

                        val bedLabel = when {
                            hotel.hasKingBed && hotel.hasTwinBed -> "大床/双床"
                            hotel.hasKingBed -> "大床"
                            hotel.hasTwinBed -> "双床"
                            else -> ""
                        }
                        val meta = listOfNotNull(
                            hotel.rating?.takeIf { it > 0 }?.let { "★ ${String.format(Locale.US, "%.1f", it)}" },
                            hotel.reviewCount?.takeIf { it > 0 }?.let { "${it} 条点评" },
                            hotel.brand.takeIf { it.isNotBlank() },
                            bedLabel.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                fontSize = 12.sp,
                                color = InkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (hotel.price != null && hotel.price > 0) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Text(
                            text = "¥${hotel.price}",
                            fontSize = 18.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hotel.withinBudget == true) CeladonPrimary else InkPrimary
                        )
                        Text("/ 晚", fontSize = 11.5.sp, color = InkMuted)
                    }
                }
            }

            // Zone + Address line
            val locLine = listOf(hotel.zone, hotel.address).filter { it.isNotBlank() }.distinct().joinToString(" · ")
            if (locLine.isNotBlank()) {
                Text(
                    text = locLine,
                    fontSize = 12.5.sp,
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Guest Pros + Caveats Frosted Box
            if (hotel.reviewPros.isNotEmpty() || hotel.reviewCaveats.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CeladonCanvas.copy(alpha = 0.72f))
                        .border(1.dp, GlassBorderSubtle, RoundedCornerShape(14.dp))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (hotel.reviewPros.isNotEmpty()) {
                        Text(
                            text = "✓ 住客好评：${hotel.reviewPros.take(2).joinToString("；")}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = CeladonPrimary,
                            lineHeight = 19.sp
                        )
                    }
                    if (hotel.reviewCaveats.isNotEmpty()) {
                        Text(
                            text = "! 留意提醒：${hotel.reviewCaveats.take(2).joinToString("；")}",
                            fontSize = 12.5.sp,
                            color = AmberInk,
                            lineHeight = 19.sp
                        )
                    }
                }
            }

            // AMap Commute Pills
            if (commuteCells.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    commuteCells.forEach { cell ->
                        SpatialMicroPill(
                            text = "→ ${cell.destinationName.take(7)} ${String.format(Locale.US, "%.1f", cell.distanceKm)}km · ${cell.durationMin}分",
                            bg = AccentBlueSoft,
                            fg = AccentBlue
                        )
                    }
                }
            }

            // Dual Liquid Glass Capsule Buttons (携程看房 + 加入预选起点)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                LiquidGlassPill(
                    text = "携程看房",
                    tier = LiquidGlassTier.ClearCapsule,
                    hazeState = null,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 40.dp,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenCtrip
                )

                LiquidGlassPill(
                    text = if (isPinned) "已加入预选起点" else "加入预选起点",
                    leadingIcon = if (isPinned) Icons.Outlined.Check else Icons.Outlined.Add,
                    tier = if (isPinned) LiquidGlassTier.TintedCeladon else LiquidGlassTier.MintTint,
                    hazeState = null,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 40.dp,
                    modifier = Modifier.weight(1.35f),
                    onClick = onPinToggle
                )
            }
        }
    }
}

/**
 * Dedicated Itinerary Tab with 3 focused sub-segments (时间轴 | 高德路段 | 通勤矩阵)
 * so timeline, turn-by-turn routes, and distance matrix never pile vertically.
 */
@Composable
fun ItineraryTabSection(
    plan: SpatialPlan?,
    allMarkers: List<SpatialMarker>,
    onRequestNavigate: (NavigationTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    if (plan == null || (plan.timeline.isEmpty() && plan.routes.isEmpty() && plan.matrixCells.isEmpty())) {
        EmptySubBlockPlaceholder(
            title = "暂未生成行程与高德算路方案",
            subtitle = "可在「预选排程车」选好酒店起点与目标门店，一键让 Agent 计算顺路时间轴、高德路段与防打烊提醒。"
        )
        return
    }

    var subTab by remember(plan) {
        val initial = when {
            plan.timeline.isNotEmpty() -> 0
            plan.routes.isNotEmpty() -> 1
            else -> 2
        }
        mutableIntStateOf(initial)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 3-Segment Sliding Liquid Glass Sub-Tab Switcher (matching Figma Screen 05!)
        LiquidGlassSlidingSegmentBar(
            labels = listOf(
                "时间轴 (${plan.timeline.size})",
                "高德路段 (${plan.routes.size})",
                "通勤矩阵 (${plan.matrixCells.size})"
            ),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            activeTier = LiquidGlassTier.DarkOverlay,
            trackTier = LiquidGlassTier.ClearCapsule,
            height = 42.dp,
            fontSize = 12.5.sp
        )

        AnimatedContent(
            targetState = subTab,
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = 0.88f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
            transitionSpec = {
                val forward = targetState > initialState
                (fadeIn(tween(210)) + slideInHorizontally(tween(240)) { if (forward) it / 8 else -it / 8 }) togetherWith
                    (fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { if (forward) -it / 8 else it / 8 })
            },
            label = "itinerary_subtab_transition"
        ) { activeTab ->
            when (activeTab) {
                0 -> {
                    if (plan.timeline.isEmpty()) {
                        EmptySubBlockPlaceholder("本轮暂无时间轴节点", "可切换上方「高德路段」或「通勤矩阵」查看实测路程。")
                    } else {
                        LiquidGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                            tier = LiquidGlassTier.RegularControl
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = plan.clockDisplay?.let { "动态行程时间轴 · $it" } ?: "动态行程时间轴",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = InkPrimary
                                    )
                                    SpatialMicroPill("含营业时间校验", MintSoft, CeladonPrimary)
                                }
                                plan.timeline.forEach { item ->
                                    TimelineNodeCard(item)
                                }
                            }
                        }
                    }
                }

                1 -> {
                    if (plan.routes.isEmpty()) {
                        EmptySubBlockPlaceholder("本轮暂无高德逐段路线", "可切换「通勤矩阵」查看点对点耗时，或在预选车发起顺路排程。")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            plan.routes.forEach { leg ->
                                RouteLegGlassCard(
                                    leg = leg,
                                    onNavigate = {
                                        val destMarker = allMarkers.firstOrNull {
                                            it.name == leg.destinationName || leg.destinationName.contains(it.name)
                                        }
                                        onRequestNavigate(
                                            NavigationTarget(
                                                name = leg.destinationName.ifEmpty { leg.label },
                                                address = destMarker?.address.orEmpty(),
                                                lat = destMarker?.lat,
                                                lng = destMarker?.lng,
                                                originName = leg.originName
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                else -> {
                    if (plan.matrixCells.isEmpty()) {
                        EmptySubBlockPlaceholder("本轮暂无多点通勤矩阵", "当同时对比多家酒店与门店距离时，这里会展示完整矩阵。")
                    } else {
                        LiquidGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                            tier = LiquidGlassTier.RegularControl
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "高德多点实测通勤矩阵 (${plan.matrixCells.size} 组)",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = InkPrimary
                                )
                                plan.matrixCells.forEach { cell ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(CeladonCanvas.copy(alpha = 0.72f))
                                            .border(1.dp, GlassBorderSubtle, RoundedCornerShape(14.dp))
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${cell.originName} ↔ ${cell.destinationName}",
                                            fontSize = 13.5.sp,
                                            color = InkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "${String.format(Locale.US, "%.1f", cell.distanceKm)} km · ${cell.durationMin} 分",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = CeladonPrimary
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
}

@Composable
private fun TimelineNodeCard(item: SpatialTimelineItem) {
    val (dotColor, glassTier, badgeLabel) = when (item.riskLevel.lowercase()) {
        "danger", "high", "error" -> Triple(AccentRed, LiquidGlassTier.RoseTint, "防打烊预警")
        "warn", "warning" -> Triple(AmberInk, LiquidGlassTier.AmberTint, "排队提醒")
        "ok", "safe" -> Triple(CeladonPrimary, LiquidGlassTier.MintTint, "顺畅")
        else -> Triple(AccentBlue, LiquidGlassTier.ClearCapsule, "节点")
    }

    LiquidGlassBox(
        modifier = Modifier.fillMaxWidth(),
        tier = glassTier,
        cornerRadius = 16.dp,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.time,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = dotColor
                    )
                    Text(
                        text = item.title,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    SpatialMicroPill(badgeLabel, PureWhite.copy(alpha = 0.86f), dotColor)
                }
                if (item.detail.isNotBlank()) {
                    Text(
                        text = item.detail,
                        fontSize = 13.5.sp,
                        color = InkSecondary,
                        lineHeight = 21.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun RouteLegGlassCard(
    leg: SpatialRouteLeg,
    onNavigate: () -> Unit
) {
    var stepsExpanded by remember { mutableStateOf(false) }
    val modeLabel = when (leg.mode.lowercase()) {
        "walk", "walking", "foot" -> "步行"
        "transit", "bus", "subway" -> "公交地铁"
        "bike", "bicycling", "ride" -> "骑行"
        else -> "驾车/打车"
    }

    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        tier = LiquidGlassTier.RegularControl
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val title = if (leg.originName.isNotBlank() && leg.destinationName.isNotBlank()) {
                        "${leg.originName} → ${leg.destinationName}"
                    } else {
                        leg.label
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SpatialMicroPill(modeLabel, MintSoft, CeladonPrimary)
                        Text(
                            text = title,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }

                    val metaParts = buildList {
                        if (leg.distanceKm > 0) add(String.format(Locale.US, "%.1f km", leg.distanceKm))
                        if (leg.durationMin > 0) add("约 ${leg.durationMin} 分钟")
                        leg.taxiCostYuan?.takeIf { it > 0 }?.let { add("打车约 ¥${it.toInt()}") }
                        leg.walkingDistanceM?.takeIf { it > 0 }?.let { add("步行 ${it}m") }
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            fontSize = 13.sp,
                            color = InkSecondary
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))
                LiquidGlassPill(
                    text = "导航",
                    leadingIcon = Icons.Outlined.Navigation,
                    tier = LiquidGlassTier.TintedCeladon,
                    hazeState = null,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 32.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                    onClick = onNavigate
                )
            }

            if (leg.steps.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CeladonCanvas)
                        .clickable { stepsExpanded = !stepsExpanded }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (stepsExpanded) "收起分段指引" else "查看 ${leg.steps.size} 步分段路线指引",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkSecondary
                    )
                    Icon(
                        imageVector = if (stepsExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = InkMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(visible = stepsExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        leg.steps.forEachIndexed { idx, s ->
                            Text(
                                text = "${idx + 1}. $s",
                                fontSize = 13.sp,
                                color = InkSecondary,
                                lineHeight = 19.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SubSegmentPill(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) PureWhite else Color.Transparent)
            .then(
                if (active) Modifier.border(1.dp, GlassBorder, RoundedCornerShape(12.dp))
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) CeladonDeepInk else InkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EmptySubBlockPlaceholder(
    title: String,
    subtitle: String
) {
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tier = LiquidGlassTier.RegularControl
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = InkPrimary
            )
            Text(
                text = subtitle,
                fontSize = 13.5.sp,
                color = InkMuted,
                lineHeight = 21.sp
            )
        }
    }
}

@Composable
fun SpatialMicroPill(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1
        )
    }
}
