package com.foodagent.app.feature.chat.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Hotel
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foodagent.app.R
import com.foodagent.app.core.agent.DebugLogStats
import com.foodagent.app.core.external.ExternalAppLauncher
import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.CacheStats
import com.foodagent.app.core.model.DiagnosticItem
import com.foodagent.app.core.model.DiagnosticStatus
import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.PlatformLoginState
import com.foodagent.app.core.model.SessionThread
import com.foodagent.app.core.storage.AgentCacheStore
import com.foodagent.app.core.update.ApkInstallLaunchOutcome
import com.foodagent.app.feature.chat.AppUpdateStatus
import com.foodagent.app.feature.chat.AppUpdateUiState
import com.foodagent.app.feature.spatial.SubSegmentPill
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
import com.foodagent.app.ui.theme.ApplyWindowBehindBlur
import com.foodagent.app.ui.theme.CeladonCanvas
import com.foodagent.app.ui.theme.CeladonDeepInk
import com.foodagent.app.ui.theme.CeladonPrimary
import com.foodagent.app.ui.theme.CeladonSoft
import com.foodagent.app.ui.theme.CeladonSoftBorder
import com.foodagent.app.ui.theme.DiagnosticLogViewerDialog
import com.foodagent.app.ui.theme.GlassBorder
import com.foodagent.app.ui.theme.GlassBorderSubtle
import com.foodagent.app.ui.theme.GlassMuted
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.LiquidGlassBox
import com.foodagent.app.ui.theme.LiquidGlassCard
import com.foodagent.app.ui.theme.LiquidGlassConfirmDialog
import com.foodagent.app.ui.theme.LiquidGlassOrb
import com.foodagent.app.ui.theme.LiquidGlassPill
import com.foodagent.app.ui.theme.LiquidGlassSheetDragHandle
import com.foodagent.app.ui.theme.LiquidGlassSlidingSegmentBar
import com.foodagent.app.ui.theme.LiquidGlassTier
import com.foodagent.app.ui.theme.LocalAdaptiveScreenSpec
import com.foodagent.app.ui.theme.MintSoft
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.RosePrimary
import com.foodagent.app.ui.theme.RoseSoft
import com.foodagent.app.ui.theme.computeResponsiveSheetPagerBounds
import com.foodagent.app.ui.theme.safeBottomDockPadding
import com.foodagent.app.ui.theme.safeHorizontalEdges
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class FuzzyChipSpec(
    val id: String,
    val label: String,
    val fragment: String,
    val activeBg: Color,
    val activeFg: Color,
    val idleBg: Color,
    val idleFg: Color
)

/**
 * 2-Tab Swipeable Celadon Liquid Glass Pinboard (`已选清单` | `出发约束`):
 * - Built-in「在地图中查看已选点位」Subset Map launcher
 * - Dedicated Pinned Hotel Origin slot + Swipe-to-Remove restaurant list (opaque foreground, zero red bleed)
 * - Liquid Glass confirmation modal before clearing all pins
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PinboardBottomSheet(
    pinnedShops: List<PinnedShop>,
    pinnedSubsetMapCount: Int,
    attachPinboardOnSend: Boolean,
    onToggleAttach: (Boolean) -> Unit,
    onRemoveShop: (String) -> Unit,
    onClearAll: () -> Unit,
    onOpenPinnedSubsetMap: () -> Unit,
    onDispatchScenario: (String, List<PinnedShop>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()

    val pinnedHotel = remember(pinnedShops) { pinnedShops.firstOrNull { it.isHotel } }
    val pinnedRestaurants = remember(pinnedShops) { pinnedShops.filterNot { it.isHotel } }
    var showClearConfirm by remember { mutableStateOf(false) }

    val chips = remember {
        listOf(
            FuzzyChipSpec(
                id = "rest",
                label = "半小时后到酒店休整40分",
                fragment = "我半小时后到酒店休整 40 分钟再出门",
                activeBg = CeladonDeepInk,
                activeFg = PureWhite,
                idleBg = GlassMuted,
                idleFg = InkPrimary
            ),
            FuzzyChipSpec(
                id = "closing",
                label = "防跑空打烊",
                fragment = "严格核对各店营业时间与排队时长避免吃闭门羹",
                activeBg = AccentRed,
                activeFg = PureWhite,
                idleBg = AccentRedSoft,
                idleFg = AccentRed
            ),
            FuzzyChipSpec(
                id = "friend",
                label = "朋友11:30从高铁站汇合",
                fragment = "朋友 11:30 从高铁站过来汇合，算一下各自几点出发最合适",
                activeBg = AccentBlue,
                activeFg = PureWhite,
                idleBg = AccentBlueSoft,
                idleFg = AccentBlue
            ),
            FuzzyChipSpec(
                id = "hotel",
                label = "找周边200内酒店",
                fragment = "顺便在携程找一家 200 元以内、2024 年后开业/装修的华住或如家酒店",
                activeBg = CeladonPrimary,
                activeFg = PureWhite,
                idleBg = CeladonSoft,
                idleFg = CeladonPrimary
            )
        )
    }

    var selectedIds by remember { mutableStateOf(setOf("rest", "closing")) }
    var customScenario by remember(pinnedHotel?.id, pinnedRestaurants.size, selectedIds) {
        val parts = chips.filter { it.id in selectedIds }.map { it.fragment }
        val originPrefix = if (pinnedHotel != null) {
            "以预选入住酒店「${pinnedHotel.name}」为出发起点，"
        } else ""
        val shopClause = if (pinnedRestaurants.isNotEmpty()) {
            "结合预选 ${pinnedRestaurants.size} 家店的营业时间、排队与路程"
        } else {
            "结合周边口碑早茶、小吃与正餐营业时间"
        }
        val base = if (parts.isEmpty()) {
            "${originPrefix}请${shopClause}，帮我安排最顺路的打卡顺序与出发时间。"
        } else {
            "${originPrefix}${parts.joinToString("，")}。请${shopClause}统筹排程。"
        }
        mutableStateOf(base)
    }

    val headerSummary = buildList {
        if (pinnedHotel != null) add("1 酒店")
        if (pinnedRestaurants.isNotEmpty()) add("${pinnedRestaurants.size} 门店")
    }.joinToString(" · ").ifEmpty { "空车" }

    val spec = LocalAdaptiveScreenSpec.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val bottomSafeInsetDp = WindowInsets.navigationBars
        .union(WindowInsets.displayCutout)
        .asPaddingValues()
        .calculateBottomPadding()
        .value
        .toInt()
    val (pinPagerMinDp, pinPagerMaxDp) = computeResponsiveSheetPagerBounds(
        screenHeightDp = screenHeightDp,
        bottomInsetDp = bottomSafeInsetDp,
        sheetChromeReserveDp = 250,
        preferredMinDp = 200,
        preferredMaxDp = 420
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF0F7FBFA),
        scrimColor = Color(0x54081719),
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        dragHandle = { LiquidGlassSheetDragHandle() },
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        ApplyWindowBehindBlur(blurRadiusPx = 56, dimAmount = 0.36f)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .safeBottomDockPadding(includeIme = true)
                .safeHorizontalEdges(spec = spec)
                .padding(top = 6.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Sheet Title + Clear Confirmation Trigger + Close Orb
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "预选排程车 ($headerSummary)",
                        fontSize = 19.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary
                    )
                    Text(
                        text = "左滑移除条目 · 分页管理清单与出发约束",
                        fontSize = 12.5.sp,
                        color = InkMuted
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (pinnedShops.isNotEmpty()) {
                        LiquidGlassPill(
                            text = "清空",
                            tier = LiquidGlassTier.ClearCapsule,
                            hazeState = null,
                            textColor = InkSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            minHeight = 36.dp,
                            onClick = { showClearConfirm = true }
                        )
                    }
                    LiquidGlassOrb(
                        icon = Icons.Outlined.Close,
                        contentDescription = "关闭",
                        onClick = onDismiss,
                        size = 36.dp,
                        iconSize = 17.dp,
                        tier = LiquidGlassTier.ClearCapsule,
                        hazeState = null
                    )
                }
            }

            // 2-Tab Finger-Tracked Sliding Liquid Glass Switcher (`已选清单` | `出发约束`)
            LiquidGlassSlidingSegmentBar(
                labels = listOf("已选清单 (${pinnedShops.size})", "出发约束 (${selectedIds.size})"),
                selectedIndex = pagerState.currentPage,
                continuousPosition = pagerState.currentPage + pagerState.currentPageOffsetFraction,
                onSelect = { idx -> scope.launch { pagerState.animateScrollToPage(idx) } },
                activeTier = LiquidGlassTier.SheetFrost,
                trackTier = LiquidGlassTier.ClearCapsule,
                hazeState = null,
                height = 42.dp,
                fontSize = 13.sp
            )

            // Swipeable 2-Page Content Body
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = pinPagerMinDp, max = pinPagerMaxDp),
                verticalAlignment = Alignment.Top
            ) { page ->
                if (page == 0) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Auto-attach toggle
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CeladonSoft.copy(alpha = 0.65f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "提问时自动携带预选酒店起点、坐标与营业时间",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = CeladonPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = attachPinboardOnSend,
                                onCheckedChange = onToggleAttach,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = PureWhite,
                                    checkedTrackColor = CeladonPrimary
                                )
                            )
                        }

                        // Built-in Subset Map Entry Card (launches MapScope.PINNED directly!)
                        if (pinnedSubsetMapCount > 0) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(CeladonSoft)
                                    .border(1.dp, CeladonSoftBorder, RoundedCornerShape(16.dp))
                                    .clickable {
                                        onDismiss()
                                        onOpenPinnedSubsetMap()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(CeladonPrimary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.LocationOn,
                                        contentDescription = null,
                                        tint = PureWhite,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "在地图中查看已选点位（$pinnedSubsetMapCount 处）",
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = InkPrimary
                                    )
                                    Text(
                                        text = "仅渲染你挑选的起点酒店与候选门店子集",
                                        fontSize = 12.5.sp,
                                        color = InkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "打开地图 →",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CeladonPrimary
                                )
                            }
                        }

                        // Dedicated Pinned Origin Hotel Slot
                        Text(
                            text = "已选入住酒店（出发起点）",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkSecondary
                        )
                        if (pinnedHotel != null) {
                            SwipeablePinRow(
                                key = pinnedHotel.id,
                                onRemove = { onRemoveShop(pinnedHotel.id) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color(0xFFF0F6FB))
                                        .border(1.dp, Color(0xFFCBDFEE), RoundedCornerShape(16.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(AccentBlue),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Hotel,
                                            contentDescription = null,
                                            tint = PureWhite,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(AccentBlue)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text("起点酒店", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                                            }
                                            Text(
                                                text = com.foodagent.app.feature.spatial.SpatialMarkerHelper.shortDisplayName(pinnedHotel.name, 11),
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = InkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            pinnedHotel.averagePrice?.let { price ->
                                                Text(price, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = CeladonPrimary)
                                            }
                                        }
                                        val meta = listOfNotNull(
                                            pinnedHotel.rating?.let { "★ ${String.format(Locale.US, "%.1f", it)}" },
                                            pinnedHotel.yearLabel.takeIf { it.isNotBlank() },
                                            pinnedHotel.address.ifBlank { pinnedHotel.district }.takeIf { it.isNotBlank() }
                                        ).joinToString(" · ")
                                        if (meta.isNotBlank()) {
                                            Text(meta, fontSize = 12.5.sp, color = InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    IconButton(
                                        onClick = { onRemoveShop(pinnedHotel.id) },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(Icons.Outlined.Close, contentDescription = "移除酒店", tint = InkMuted, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(CeladonCanvas)
                                    .border(1.dp, GlassBorderSubtle, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 11.dp)
                            ) {
                                Text(
                                    text = "尚未选定起点酒店：在对话「酒店」页签点「+ 加入预选起点」即可固定于此，不会重复发请求。",
                                    fontSize = 13.sp,
                                    color = InkMuted,
                                    lineHeight = 19.5.sp
                                )
                            }
                        }

                        // Pinned Restaurants List
                        Text(
                            text = "已选探店清单 (${pinnedRestaurants.size} 家 · 左滑移除)",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkSecondary
                        )

                        if (pinnedRestaurants.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(CeladonCanvas)
                                    .padding(18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "暂无预选门店。在推荐卡片或地图上点「+ 预选」即可加入。",
                                    fontSize = 13.5.sp,
                                    color = InkMuted
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier.animateContentSize(
                                    animationSpec = spring(
                                        dampingRatio = 0.88f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pinnedRestaurants.forEachIndexed { idx, shop ->
                                    val hoursBadge = shop.openingHours.takeIf { it.isNotBlank() } ?: "核对营业时间"
                                    val (hBg, hFg) = when {
                                        idx % 3 == 0 -> AccentAmberSoft to AccentAmber
                                        idx % 3 == 1 -> AccentOrangeSoft to AccentOrange
                                        else -> CeladonSoft to CeladonPrimary
                                    }
                                    SwipeablePinRow(
                                        key = shop.id,
                                        onRemove = { onRemoveShop(shop.id) }
                                    ) {
                                        // Strictly opaque PureWhite foreground so red swipe background never bleeds through!
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(15.dp))
                                                .background(PureWhite)
                                                .border(1.dp, GlassBorder, RoundedCornerShape(15.dp))
                                                .padding(horizontal = 10.dp, vertical = 9.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ShopCoverThumbnail(
                                                photoUrl = shop.coverUrl,
                                                shopName = shop.name,
                                                category = shop.category,
                                                size = 44.dp,
                                                cornerRadius = 11.dp
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = shop.name,
                                                        fontSize = 14.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = InkPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(hBg)
                                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            text = hoursBadge.take(12),
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = hFg
                                                        )
                                                    }
                                                }
                                                val sub = listOfNotNull(
                                                    shop.rating?.let { "★ ${String.format(Locale.US, "%.1f", it)}" },
                                                    shop.averagePrice?.let { "人均 $it" },
                                                    shop.district.ifBlank { shop.address }.takeIf { it.isNotBlank() }
                                                ).joinToString(" · ")
                                                if (sub.isNotEmpty()) {
                                                    Text(sub, fontSize = 12.5.sp, color = InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                            IconButton(
                                                onClick = { onRemoveShop(shop.id) },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(Icons.Outlined.Close, contentDescription = "移除", tint = InkMuted, modifier = Modifier.size(15.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Next step shortcut into Tab 1 (`出发约束`)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(13.dp))
                                .background(CeladonCanvas)
                                .border(1.dp, GlassBorder, RoundedCornerShape(13.dp))
                                .clickable { scope.launch { pagerState.animateScrollToPage(1) } }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "下一步：叠加休整时间 / 朋友汇合约束与意图",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CeladonPrimary
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                tint = CeladonPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                } else {
                    // Tab 1: Departure Constraints & Editable Prompt Composer
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "一键叠加模糊时间 / 起点 / 朋友汇合约束",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            chips.take(2).forEach { chip ->
                                val active = chip.id in selectedIds
                                FuzzyTogglePill(
                                    label = if (active) "✓ ${chip.label}" else chip.label,
                                    bg = if (active) chip.activeBg else chip.idleBg,
                                    fg = if (active) chip.activeFg else chip.idleFg,
                                    onClick = {
                                        selectedIds = if (active) selectedIds - chip.id else selectedIds + chip.id
                                    }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            chips.drop(2).forEach { chip ->
                                val active = chip.id in selectedIds
                                FuzzyTogglePill(
                                    label = if (active) "✓ ${chip.label}" else chip.label,
                                    bg = if (active) chip.activeBg else chip.idleBg,
                                    fg = if (active) chip.activeFg else chip.idleFg,
                                    onClick = {
                                        selectedIds = if (active) selectedIds - chip.id else selectedIds + chip.id
                                    }
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(CeladonCanvas)
                                .border(1.2.dp, CeladonPrimary.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "已组合给 Agent 的真实意图（可直接编辑）",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = CeladonPrimary
                            )
                            BasicTextField(
                                value = customScenario,
                                onValueChange = { customScenario = it },
                                textStyle = TextStyle(
                                    fontSize = 14.5.sp,
                                    color = InkPrimary,
                                    lineHeight = 22.5.sp
                                ),
                                cursorBrush = SolidColor(CeladonPrimary),
                                minLines = 3,
                                maxLines = 6,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Primary Celadon Liquid Glass Dispatch CTA
            LiquidGlassPill(
                text = "交给 Agent 自主计算出发时间与顺路方案 →",
                tier = if (pinnedShops.isNotEmpty()) LiquidGlassTier.TintedCeladon else LiquidGlassTier.ClearCapsule,
                hazeState = null,
                textColor = if (pinnedShops.isNotEmpty()) PureWhite else InkMuted,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                minHeight = 50.dp,
                enabled = pinnedShops.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val q = customScenario.trim().ifEmpty {
                        "请根据预选车里的点位，按营业时间与路程帮我安排顺路方案。"
                    }
                    onDismiss()
                    onDispatchScenario(q, pinnedShops)
                }
            )

            Spacer(Modifier.height(6.dp))
        }
    }

    if (showClearConfirm) {
        LiquidGlassConfirmDialog(
            title = "清空预选排程车？",
            message = "将移除当前预选车内的全部 ${pinnedShops.size} 项酒店与门店收藏，不影响历史对话记录。",
            confirmText = "确认清空",
            isDestructive = true,
            icon = Icons.Outlined.DeleteOutline,
            onConfirm = onClearAll,
            onDismiss = { showClearConfirm = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeablePinRow(
    key: String,
    onRemove: () -> Unit,
    content: @Composable () -> Unit
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onRemove()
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
                    .clip(RoundedCornerShape(15.dp))
                    .background(AccentRed)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                    Text("移除", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                }
            }
        },
        content = { content() }
    )
}

@Composable
private fun FuzzyTogglePill(
    label: String,
    bg: Color,
    fg: Color,
    onClick: () -> Unit
) {
    val active = label.startsWith("✓")
    LiquidGlassPill(
        text = label,
        tier = if (active) LiquidGlassTier.TintedCeladon else LiquidGlassTier.ClearCapsule,
        hazeState = null,
        textColor = if (active) PureWhite else InkPrimary,
        fontSize = 12.5.sp,
        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        minHeight = 34.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        onClick = onClick
    )
}

/**
 * 7-Tab Focused Swipeable Celadon Liquid Glass Settings, Archive Vault & About/Update Sheet:
 * 0: 口碑源 | 1: 大模型 | 2: 高德定位 | 3: 偏好 | 4: 归档 N | 5: 诊断缓存 | 6: 关于
 * Every destructive action (clear keys, clear cache, purge archive) is guarded by [LiquidGlassConfirmDialog].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    initialTabIndex: Int = 0,
    config: AppConfig,
    hasLlmApiKey: Boolean,
    llmApiKeyMasked: String,
    hasAmapApiKey: Boolean,
    amapApiKeyMasked: String,
    isKeyStorePersistentEncrypted: Boolean,
    isIgnoringBatteryOptimizations: Boolean,
    xhsLoginState: PlatformLoginState,
    dianpingLoginState: PlatformLoginState,
    diagnostics: List<DiagnosticItem>,
    isRunningDiagnostics: Boolean,
    cacheStats: CacheStats,
    hasDiagnosticReport: Boolean,
    debugLogStats: DebugLogStats,
    archivedSessions: List<SessionThread>,
    appUpdate: AppUpdateUiState,
    repoUrl: String,
    changelogUrl: String,
    releasesUrl: String,
    onSaveSettings: (AppConfig, String?, String?) -> Unit,
    onClearLlmKey: () -> Unit,
    onClearAmapKey: () -> Unit,
    onToggleXhs: (Boolean) -> Unit,
    onToggleDianping: (Boolean) -> Unit,
    onToggleCtrip: (Boolean) -> Unit,
    onToggleAmap: (Boolean) -> Unit,
    onToggleAttachGps: (Boolean) -> Unit,
    onOpenPlatformAuthSheet: (String) -> Unit,
    onRequestIgnoreBatteryOptimizations: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onClearToolCache: () -> Unit,
    onClearAllCaches: () -> Unit,
    onGetDiagnosticLogText: () -> String,
    onToggleDebugMode: (Boolean) -> Unit,
    onGetFilteredDebugLog: (String) -> String,
    onShareDebugLogs: ((String) -> Unit) -> Unit,
    onSaveDebugLogsToFile: () -> Unit,
    onClearDebugLogs: () -> Unit,
    onPreviewArchivedSession: (String) -> Unit,
    onRestoreArchivedSession: (String) -> Unit,
    onPurgeArchivedSession: (String) -> Unit,
    onPurgeAllArchivedSessions: () -> Unit,
    onCheckAppUpdate: () -> Unit,
    onDownloadLatestApk: () -> Unit,
    onCancelApkDownload: () -> Unit,
    onInstallDownloadedApk: () -> ApkInstallLaunchOutcome,
    onOpenUnknownSourcesSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pagerState = rememberPagerState(initialPage = initialTabIndex.coerceIn(0, 6), pageCount = { 7 })
    val scope = rememberCoroutineScope()
    val tabListState = rememberLazyListState()
    val density = LocalDensity.current

    var enableXhs by remember(config.enableXhs) { mutableStateOf(config.enableXhs) }
    var enableDianping by remember(config.enableDianping) { mutableStateOf(config.enableDianping) }
    var enableCtrip by remember(config.enableCtrip) { mutableStateOf(config.enableCtrip) }
    var enableAmap by remember(config.enableAmap) { mutableStateOf(config.enableAmap) }

    var llmBaseUrl by remember(config.llmBaseUrl) { mutableStateOf(config.llmBaseUrl) }
    var llmModel by remember(config.llmModel) { mutableStateOf(config.llmModel) }
    var llmApiKeyInput by remember { mutableStateOf("") }
    var showLlmKey by remember { mutableStateOf(false) }

    var amapApiKeyInput by remember { mutableStateOf("") }
    var showAmapKey by remember { mutableStateOf(false) }

    var temperatureInput by remember(config.temperature) {
        mutableStateOf(String.format(Locale.US, "%.2f", config.temperature).trimEnd('0').trimEnd('.'))
    }
    var maxRoundsInput by remember(config.maxRounds) { mutableStateOf(config.maxRounds.toString()) }
    var maxInputTokensInput by remember(config.maxInputTokens) { mutableStateOf(config.maxInputTokens.toString()) }
    var runTimeoutSecInput by remember(config.runTimeoutSec) { mutableStateOf(config.runTimeoutSec.toString()) }
    var dailyQuotaInput by remember(config.dailyWebViewQuota) { mutableStateOf(config.dailyWebViewQuota.toString()) }
    var cooldownMsInput by remember(config.webViewCooldownMs) { mutableStateOf(config.webViewCooldownMs.toString()) }
    var inputPriceInput by remember(config.inputPricePer1MTokensYuan) {
        mutableStateOf(config.inputPricePer1MTokensYuan?.toString().orEmpty())
    }
    var outputPriceInput by remember(config.outputPricePer1MTokensYuan) {
        mutableStateOf(config.outputPricePer1MTokensYuan?.toString().orEmpty())
    }
    var userPreferences by remember(config.userPreferences) { mutableStateOf(config.userPreferences) }

    var feedbackBanner by remember { mutableStateOf<String?>(null) }

    // Liquid Glass Confirmation Modals state
    var showClearLlmKeyDialog by remember { mutableStateOf(false) }
    var showClearAmapKeyDialog by remember { mutableStateOf(false) }
    var showClearToolCacheDialog by remember { mutableStateOf(false) }
    var showClearAllCacheDialog by remember { mutableStateOf(false) }
    var showBatteryGuideDialog by remember { mutableStateOf(false) }
    var purgeTargetSession by remember { mutableStateOf<SessionThread?>(null) }
    var showPurgeAllArchiveDialog by remember { mutableStateOf(false) }
    var diagnosticViewerText by remember { mutableStateOf<String?>(null) }
    var showInstallPermissionDialog by remember { mutableStateOf(false) }

    val buildEditedConfig = {
        AppConfig(
            llmBaseUrl = llmBaseUrl.trim().removeSuffix("/").ifEmpty { AppConfig.DEFAULT_LLM_BASE_URL },
            llmModel = llmModel.trim().ifEmpty { AppConfig.DEFAULT_LLM_MODEL },
            temperature = temperatureInput.trim().toDoubleOrNull()?.coerceIn(0.0, 2.0) ?: config.temperature,
            maxRounds = maxRoundsInput.trim().toIntOrNull()?.coerceIn(1, 20) ?: config.maxRounds,
            maxInputTokens = maxInputTokensInput.trim().toIntOrNull()?.coerceIn(8_000, 1_000_000) ?: config.maxInputTokens,
            runTimeoutSec = runTimeoutSecInput.trim().toIntOrNull()?.coerceIn(30, 900) ?: config.runTimeoutSec,
            enableXhs = enableXhs,
            enableDianping = enableDianping,
            enableCtrip = enableCtrip,
            enableAmap = enableAmap,
            dailyWebViewQuota = dailyQuotaInput.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0,
            webViewCooldownMs = cooldownMsInput.trim().toLongOrNull()?.coerceIn(0L, 10_000L) ?: config.webViewCooldownMs,
            userPreferences = userPreferences.trim(),
            attachRequestGpsOnce = config.attachRequestGpsOnce,
            debugModeEnabled = config.debugModeEnabled,
            inputPricePer1MTokensYuan = inputPriceInput.trim().toDoubleOrNull()?.takeIf { it >= 0.0 },
            outputPricePer1MTokensYuan = outputPriceInput.trim().toDoubleOrNull()?.takeIf { it >= 0.0 }
        )
    }

    val isHttpsValid = llmBaseUrl.trim().lowercase().startsWith("https://")
    val saveAll = {
        if (!isHttpsValid) {
            feedbackBanner = "保存失败：LLM Base URL 必须以 https:// 开头"
        } else {
            onSaveSettings(
                buildEditedConfig(),
                llmApiKeyInput.takeIf { it.isNotBlank() },
                amapApiKeyInput.takeIf { it.isNotBlank() }
            )
            llmApiKeyInput = ""
            amapApiKeyInput = ""
            feedbackBanner = "全部配置已保存（密钥已写入本机加密存储）"
        }
    }

    val tabTitles = listOf(
        "口碑源",
        "大模型",
        "高德定位",
        "偏好",
        if (archivedSessions.isNotEmpty()) "归档 ${archivedSessions.size}" else "归档",
        if (config.debugModeEnabled) "诊断 ●" else "诊断缓存",
        if (appUpdate.hasUpdateBadge) "关于 ●" else "关于"
    )

    LaunchedEffect(pagerState.currentPage) {
        val layout = tabListState.layoutInfo
        val viewportW = layout.viewportSize.width
        if (viewportW > 0) {
            val activeItem = layout.visibleItemsInfo.firstOrNull { it.index == pagerState.currentPage }
            val itemW = activeItem?.size
                ?: layout.visibleItemsInfo.firstOrNull()?.size
                ?: with(density) { 84.dp.roundToPx() }
            val centerOffset = -((viewportW - itemW) / 2).coerceAtLeast(0)
            tabListState.animateScrollToItem(pagerState.currentPage, centerOffset)
        } else {
            tabListState.animateScrollToItem(pagerState.currentPage)
        }
    }

    LaunchedEffect(feedbackBanner) {
        if (feedbackBanner != null) {
            delay(3_600L)
            feedbackBanner = null
        }
    }

    val spec = LocalAdaptiveScreenSpec.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val bottomSafeInsetDp = WindowInsets.navigationBars
        .union(WindowInsets.displayCutout)
        .asPaddingValues()
        .calculateBottomPadding()
        .value
        .toInt()
    val (settingsPagerMinDp, settingsPagerMaxDp) = computeResponsiveSheetPagerBounds(
        screenHeightDp = screenHeightDp,
        bottomInsetDp = bottomSafeInsetDp,
        sheetChromeReserveDp = 196,
        preferredMinDp = 240,
        preferredMaxDp = 470
    )
    val dateFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF0F7FBFA),
        scrimColor = Color(0x54081719),
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        dragHandle = { LiquidGlassSheetDragHandle() },
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        ApplyWindowBehindBlur(blurRadiusPx = 56, dimAmount = 0.36f)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .safeBottomDockPadding(includeIme = true)
                .safeHorizontalEdges(spec = spec)
                .padding(top = 6.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "端侧工作台配置",
                        fontSize = 19.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary
                    )
                    Text(
                        text = "纯手机端零部署 · 7 个独立分页 · 左右滑动切换",
                        fontSize = 12.5.sp,
                        color = InkMuted
                    )
                }
                LiquidGlassPill(
                    text = "保存",
                    tier = LiquidGlassTier.TintedCeladon,
                    hazeState = null,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 38.dp,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 7.dp),
                    onClick = { saveAll() }
                )
            }

            // 7-Tab Horizontal Liquid Glass Pill Strip (auto-centered accurately across font scales!)
            LazyRow(
                state = tabListState,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                itemsIndexed(tabTitles) { idx, label ->
                    val active = pagerState.currentPage == idx
                    LiquidGlassPill(
                        text = label,
                        tier = if (active) LiquidGlassTier.DarkOverlay else LiquidGlassTier.ClearCapsule,
                        hazeState = null,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        minHeight = 36.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                        onClick = { scope.launch { pagerState.animateScrollToPage(idx) } }
                    )
                }
            }

            if (!isKeyStorePersistentEncrypted) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentAmberSoft)
                        .border(1.dp, AccentAmber.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 11.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "当前设备 Android KeyStore 不可用：API Key 仅存本次会话内存，退出后需重填。",
                        fontSize = 12.5.sp,
                        color = AccentAmber,
                        lineHeight = 18.sp
                    )
                }
            }

            AnimatedVisibility(
                visible = feedbackBanner != null,
                enter = fadeIn(tween(200)) + expandVertically(),
                exit = fadeOut(tween(180)) + shrinkVertically()
            ) {
                val msg = feedbackBanner.orEmpty()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CeladonSoft)
                        .clickable { feedbackBanner = null }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(msg, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = CeladonPrimary)
                }
            }

            // Focused Swipeable 7-Tab Content Body (responsive height safe across compact & cutout screens!)
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = settingsPagerMinDp, max = settingsPagerMaxDp),
                verticalAlignment = Alignment.Top
            ) { page ->
                when (page) {
                    // Tab 0: 口碑源 (XHS, Dianping, Keep-Alive, Quota)
                    0 -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SectionHeader(
                            title = "核心口碑数据源（支持后台持续采集）",
                            subtitle = "小红书与大众点评默认开启，切微信或锁屏不挂起；Cookie 仅存本机沙箱。"
                        )
                        FirstClassPlatformCard(
                            title = "小红书 · 食客真实笔记与评论",
                            loginState = xhsLoginState,
                            todayCount = cacheStats.xhsDailyCount,
                            dailyQuota = dailyQuotaInput.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            checked = enableXhs,
                            onCheckedChange = {
                                enableXhs = it
                                onToggleXhs(it)
                            },
                            onOpenAuth = { onOpenPlatformAuthSheet("xhs") }
                        )
                        FirstClassPlatformCard(
                            title = "大众点评 · 商户档案与红黑榜核验",
                            loginState = dianpingLoginState,
                            todayCount = cacheStats.dianpingDailyCount,
                            dailyQuota = dailyQuotaInput.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            checked = enableDianping,
                            onCheckedChange = {
                                enableDianping = it
                                onToggleDianping(it)
                            },
                            onOpenAuth = { onOpenPlatformAuthSheet("dianping") }
                        )
                        BackgroundKeepAliveCard(
                            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                            onRequestExemption = { showBatteryGuideDialog = true }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = dailyQuotaInput,
                                onValueChange = { dailyQuotaInput = it.filter { ch -> ch.isDigit() } },
                                singleLine = true,
                                label = { Text("每日抓取上限 (0=不限)", fontSize = 12.5.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(13.dp)
                            )
                            OutlinedTextField(
                                value = cooldownMsInput,
                                onValueChange = { cooldownMsInput = it.filter { ch -> ch.isDigit() } },
                                singleLine = true,
                                label = { Text("页面温和冷却 (ms)", fontSize = 12.5.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(13.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    }

                    // Tab 1: 大模型 (LLM Endpoint, Encrypted Key, Model, Guardrails)
                    1 -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("大语言模型（OpenAI 兼容）", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                                Text("支持任意标准 HTTPS /v1/chat/completions + Tools 接口", fontSize = 12.5.sp, color = InkMuted)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(CeladonSoft)
                                    .clickable {
                                        llmBaseUrl = AppConfig.DEFAULT_LLM_BASE_URL
                                        llmModel = AppConfig.DEFAULT_LLM_MODEL
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("默认 DeepSeek", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = CeladonPrimary)
                            }
                        }

                        OutlinedTextField(
                            value = llmBaseUrl,
                            onValueChange = { llmBaseUrl = it },
                            singleLine = true,
                            label = { Text("LLM Base URL (HTTPS)") },
                            placeholder = { Text(AppConfig.DEFAULT_LLM_BASE_URL) },
                            isError = llmBaseUrl.isNotBlank() && !isHttpsValid,
                            supportingText = {
                                if (llmBaseUrl.isNotBlank() && !isHttpsValid) {
                                    Text("强制 HTTPS-only，请填写 https:// 开头", color = AccentRed, fontSize = 12.5.sp)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(13.dp)
                        )

                        SecretKeyField(
                            label = "LLM API Key",
                            placeholder = if (hasLlmApiKey) "已加密保存 ($llmApiKeyMasked)，留空保持不变" else "输入 DeepSeek 或兼容平台 API Key",
                            value = llmApiKeyInput,
                            onValueChange = { llmApiKeyInput = it },
                            visible = showLlmKey,
                            onToggleVisible = { showLlmKey = !showLlmKey },
                            hasSavedKey = hasLlmApiKey,
                            savedMasked = llmApiKeyMasked,
                            onClearSaved = { showClearLlmKeyDialog = true }
                        )

                        OutlinedTextField(
                            value = llmModel,
                            onValueChange = { llmModel = it },
                            singleLine = true,
                            label = { Text("模型名称 (Model)") },
                            placeholder = { Text(AppConfig.DEFAULT_LLM_MODEL) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(13.dp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            listOf("deepseek-chat", "deepseek-reasoner").forEach { preset ->
                                val selected = llmModel.trim() == preset
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (selected) CeladonPrimary else GlassMuted)
                                        .clickable { llmModel = preset }
                                        .padding(horizontal = 11.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = preset,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) PureWhite else InkSecondary
                                    )
                                }
                            }
                        }

                        Text("推理与预算护栏参数", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = temperatureInput,
                                onValueChange = { temperatureInput = it },
                                singleLine = true,
                                label = { Text("Temperature", fontSize = 12.5.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(13.dp)
                            )
                            OutlinedTextField(
                                value = maxRoundsInput,
                                onValueChange = { maxRoundsInput = it.filter { ch -> ch.isDigit() } },
                                singleLine = true,
                                label = { Text("最大轮次 (默认6)", fontSize = 12.5.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(13.dp)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = maxInputTokensInput,
                                onValueChange = { maxInputTokensInput = it.filter { ch -> ch.isDigit() } },
                                singleLine = true,
                                label = { Text("输入 Token 上限", fontSize = 12.5.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(13.dp)
                            )
                            OutlinedTextField(
                                value = runTimeoutSecInput,
                                onValueChange = { runTimeoutSecInput = it.filter { ch -> ch.isDigit() } },
                                singleLine = true,
                                label = { Text("调研超时 (秒)", fontSize = 12.5.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(13.dp)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = inputPriceInput,
                                onValueChange = { inputPriceInput = it },
                                singleLine = true,
                                label = { Text("输入单价 ¥/1M", fontSize = 12.5.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(13.dp)
                            )
                            OutlinedTextField(
                                value = outputPriceInput,
                                onValueChange = { outputPriceInput = it },
                                singleLine = true,
                                label = { Text("输出单价 ¥/1M", fontSize = 12.5.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(13.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    }

                    // Tab 2: 高德定位 (Amap, Ctrip, On-Demand GPS)
                    2 -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SectionHeader(
                            title = "高德地理路网、携程与本机定位",
                            subtitle = "高德仅向 restapi.amap.com 附带 Web 服务 Key；携程免 Key 直连。"
                        )
                        ToggleSettingRow(
                            title = "高德地理与路网引擎（6 工具）",
                            subtitle = "POI 核验、周边检索、驾车/步行/骑行/公交算路、距离矩阵、天气与本地营业时间引擎",
                            checked = enableAmap,
                            onCheckedChange = {
                                enableAmap = it
                                onToggleAmap(it)
                            }
                        )
                        SecretKeyField(
                            label = "高德 Web 服务 Key（非 Android SDK Key）",
                            placeholder = if (hasAmapApiKey) "已加密保存 ($amapApiKeyMasked)，留空保持不变" else "填入高德开放平台「Web 服务」Key",
                            value = amapApiKeyInput,
                            onValueChange = { amapApiKeyInput = it },
                            visible = showAmapKey,
                            onToggleVisible = { showAmapKey = !showAmapKey },
                            hasSavedKey = hasAmapApiKey,
                            savedMasked = amapApiKeyMasked,
                            onClearSaved = { showClearAmapKeyDialog = true }
                        )
                        ToggleSettingRow(
                            title = "携程酒店搜索与详情（免 Key）",
                            subtitle = "列表走 m.ctrip.com（房价/开业装修年份/品牌）；房型与点评不可达时自动降级",
                            checked = enableCtrip,
                            onCheckedChange = {
                                enableCtrip = it
                                onToggleCtrip(it)
                            }
                        )
                        ToggleSettingRow(
                            title = "按需授权本机 GPS 作为起点",
                            subtitle = "仅在提问时读取 2 分钟内新鲜 WGS84 坐标并本机转 GCJ-02 供高德算路，绝不落盘、绝不发给 LLM",
                            checked = config.attachRequestGpsOnce,
                            onCheckedChange = onToggleAttachGps
                        )
                        Spacer(Modifier.height(6.dp))
                    }

                    // Tab 3: 偏好 (Long-term Preferences + Quick Append Tags)
                    3 -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SectionHeader(
                            title = "我的长期饮食与住宿偏好",
                            subtitle = "自动注入 Agent 系统提示词，写下忌口、口味、预算或偏爱的连锁酒店集团。"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "不吃香菜",
                                "偏爱本地老字号",
                                "预算 200 以内",
                                "2024 年后新装修",
                                "华住会/如家优先",
                                "拒绝网红排队店"
                            ).forEach { tag ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(CeladonSoft)
                                        .clickable {
                                            userPreferences = if (userPreferences.isBlank()) tag else "$userPreferences，$tag"
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text("+ $tag", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = CeladonPrimary)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = userPreferences,
                            onValueChange = { userPreferences = it },
                            minLines = 5,
                            maxLines = 8,
                            label = { Text("个人偏好文本") },
                            placeholder = { Text("例如：不吃香菜，偏爱本地老字号早茶；住酒店优先 2024 年后装修的华住/如家，预算 200 以内。") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        )
                        FilledTonalButton(
                            onClick = { saveAll() },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = CeladonPrimary,
                                contentColor = PureWhite
                            )
                        ) {
                            Text("保存长期偏好", fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Tab 4: 归档 (Archived Sessions Vault: Preview / Restore / Confirmed Purge)
                    4 -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "已归档会话箱 (${archivedSessions.size})",
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = InkPrimary
                                )
                                Text(
                                    text = "左滑删除的会话默认软归档于此，可只读预览、一键恢复或彻底清除。",
                                    fontSize = 12.5.sp,
                                    color = InkMuted
                                )
                            }
                            if (archivedSessions.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(AccentRedSoft)
                                        .clickable { showPurgeAllArchiveDialog = true }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text("全部清空", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = AccentRed)
                                }
                            }
                        }

                        if (archivedSessions.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(CeladonCanvas)
                                    .border(1.dp, GlassBorderSubtle, RoundedCornerShape(16.dp))
                                    .padding(vertical = 32.dp, horizontal = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Archive,
                                        contentDescription = null,
                                        tint = InkMuted,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text("暂无已归档会话", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary)
                                    Text("在历史抽屉左滑任意会话即可软归档，随时可恢复。", fontSize = 13.sp, color = InkMuted)
                                }
                            }
                        } else {
                            archivedSessions.forEach { archived ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = CeladonCanvas,
                                    border = BorderStroke(1.dp, GlassBorder)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = archived.title,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = InkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val archTime = dateFmt.format(Date(archived.archivedAt ?: archived.updatedAt))
                                            Text(
                                                text = "归档于 $archTime · ${archived.messages.size} 条消息 · ${archived.restaurantCount} 家候选",
                                                fontSize = 12.5.sp,
                                                color = InkMuted
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(PureWhite)
                                                    .border(1.dp, GlassBorder, RoundedCornerShape(10.dp))
                                                    .clickable {
                                                        onDismiss()
                                                        onPreviewArchivedSession(archived.sessionId)
                                                    }
                                                    .padding(vertical = 7.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("只读预览", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(CeladonPrimary)
                                                    .clickable {
                                                        onRestoreArchivedSession(archived.sessionId)
                                                        feedbackBanner = "已恢复会话「${archived.title.take(12)}」"
                                                    }
                                                    .padding(vertical = 7.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Outlined.Restore, contentDescription = null, tint = PureWhite, modifier = Modifier.size(13.dp))
                                                Spacer(Modifier.width(3.dp))
                                                Text("恢复", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(AccentRedSoft)
                                                    .clickable { purgeTargetSession = archived }
                                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("清除", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AccentRed)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Tab 5: 诊断缓存 (Debug Mode + Full Log Export + 4-Item Diagnostics + SQLite Cache)
                    5 -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Debug Mode & Full Detailed Log Export Liquid Glass Card (Figma Screen 10!)
                        LiquidGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                            tier = if (config.debugModeEnabled) LiquidGlassTier.MintTint else LiquidGlassTier.RegularControl,
                            hazeState = null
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
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(if (config.debugModeEnabled) CeladonPrimary else PureWhite),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.BugReport,
                                                contentDescription = null,
                                                tint = if (config.debugModeEnabled) PureWhite else CeladonPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = "详细调试模式（全链路日志）",
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = InkPrimary
                                            )
                                            Text(
                                                text = if (config.debugModeEnabled) {
                                                    "已开启 · 落盘 ${String.format(Locale.US, "%.1f", debugLogStats.fileSizeBytes / 1024.0)} KB · 内存 ${debugLogStats.memoryLineCount} 条"
                                                } else {
                                                    "关闭时仅记异常 · 开启后记录 LLM/工具/WebView 快照"
                                                },
                                                fontSize = 12.sp,
                                                color = if (config.debugModeEnabled) CeladonPrimary else InkMuted
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = config.debugModeEnabled,
                                        onCheckedChange = { enabled ->
                                            onToggleDebugMode(enabled)
                                            feedbackBanner = if (enabled) {
                                                "已开启详细调试模式：复现问题后点「分享导出」或「保存到手机」即可"
                                            } else {
                                                "已关闭详细调试模式（已录日志仍可导出）"
                                            }
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = PureWhite,
                                            checkedTrackColor = CeladonPrimary
                                        )
                                    )
                                }

                                Text(
                                    text = "导出包内置：① 设备与脱敏配置、② 近期调研报告、③ 会话与卡片摘要、④ 全链路详细事件与页面 DOM 快照、⑤ 本进程 Logcat 尾段；自动打码全部 API Key 与 Cookie。",
                                    fontSize = 12.sp,
                                    color = InkSecondary,
                                    lineHeight = 17.sp
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    LiquidGlassPill(
                                        text = "分享导出日志",
                                        leadingIcon = Icons.Outlined.Share,
                                        tier = LiquidGlassTier.TintedCeladon,
                                        hazeState = null,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        minHeight = 44.dp,
                                        modifier = Modifier.weight(1.1f),
                                        onClick = { onShareDebugLogs { msg -> feedbackBanner = msg } }
                                    )
                                    LiquidGlassPill(
                                        text = "保存到手机",
                                        leadingIcon = Icons.Outlined.Download,
                                        tier = LiquidGlassTier.ClearCapsule,
                                        hazeState = null,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        minHeight = 44.dp,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onSaveDebugLogsToFile() }
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    LiquidGlassPill(
                                        text = "在线筛选预览",
                                        leadingIcon = Icons.Outlined.Description,
                                        tier = LiquidGlassTier.ClearCapsule,
                                        hazeState = null,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        minHeight = 42.dp,
                                        modifier = Modifier.weight(1.25f),
                                        onClick = { diagnosticViewerText = onGetFilteredDebugLog("ALL") }
                                    )
                                    LiquidGlassPill(
                                        text = "清空日志",
                                        tier = LiquidGlassTier.ClearCapsule,
                                        hazeState = null,
                                        textColor = InkSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        minHeight = 42.dp,
                                        modifier = Modifier.weight(0.75f),
                                        onClick = {
                                            onClearDebugLogs()
                                            feedbackBanner = "已清空本地调试日志文件"
                                        }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = GlassBorderSubtle)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("4 项连通性与权限自检", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (isRunningDiagnostics) GlassMuted else CeladonPrimary)
                                    .clickable(enabled = !isRunningDiagnostics) {
                                        if (!isHttpsValid) {
                                            feedbackBanner = "检测失败：LLM Base URL 必须以 https:// 开头"
                                        } else {
                                            onSaveSettings(
                                                buildEditedConfig(),
                                                llmApiKeyInput.takeIf { it.isNotBlank() },
                                                amapApiKeyInput.takeIf { it.isNotBlank() }
                                            )
                                            llmApiKeyInput = ""
                                            amapApiKeyInput = ""
                                            onRunDiagnostics()
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (isRunningDiagnostics) "检测中…" else "一键检测",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isRunningDiagnostics) InkMuted else PureWhite
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            diagnostics.forEach { item ->
                                val (bg, dot, textColor) = when (item.status) {
                                    DiagnosticStatus.OK -> Triple(CeladonSoft, CeladonPrimary, CeladonPrimary)
                                    DiagnosticStatus.WARN -> Triple(AccentAmberSoft, AccentAmber, AccentAmber)
                                    DiagnosticStatus.ERROR -> Triple(AccentRedSoft, AccentRed, AccentRed)
                                    DiagnosticStatus.CHECKING -> Triple(AccentBlueSoft, AccentBlue, AccentBlue)
                                    DiagnosticStatus.IDLE -> Triple(CeladonCanvas, InkMuted, InkSecondary)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(bg)
                                        .border(1.dp, GlassBorderSubtle, RoundedCornerShape(13.dp))
                                        .padding(horizontal = 11.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dot))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                        Text(item.message, fontSize = 12.5.sp, color = textColor, lineHeight = 18.sp)
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = GlassBorderSubtle)

                        // Cache Stats Card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CeladonCanvas)
                                .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "本地工具缓存 ${cacheStats.toolCacheCount} 条 · 历史档案 ${cacheStats.shopProfileCount} / ${AgentCacheStore.MAX_SHOP_PROFILES} 条",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = InkPrimary
                            )
                            val sizeKb = cacheStats.dbSizeBytes / 1024.0
                            Text(
                                text = "今日采集：小红书 ${cacheStats.xhsDailyCount} 次 · 点评 ${cacheStats.dianpingDailyCount} 次 · 数据库约 ${String.format(Locale.US, "%.1f", sizeKb)} KB",
                                fontSize = 12.5.sp,
                                color = InkMuted
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { showClearToolCacheDialog = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp)
                            ) {
                                Text("清空工具缓存", fontSize = 13.5.sp, color = InkPrimary)
                            }
                            OutlinedButton(
                                onClick = { showClearAllCacheDialog = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp)
                            ) {
                                Text("清空全部缓存", fontSize = 13.5.sp, color = AccentRed)
                            }
                        }

                        OutlinedButton(
                            onClick = { diagnosticViewerText = onGetDiagnosticLogText() },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(13.dp)
                        ) {
                            Icon(Icons.Outlined.Description, contentDescription = null, tint = CeladonPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (hasDiagnosticReport) "查看并复制脱敏诊断日志" else "查看当前诊断摘要",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = InkPrimary
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    }

                    // Tab 6: 关于与更新 (Brand Hero + GitHub Releases Checker + In-App APK Updater)
                    else -> AboutAndUpdateTabContent(
                        appUpdate = appUpdate,
                        repoUrl = repoUrl,
                        changelogUrl = changelogUrl,
                        releasesUrl = releasesUrl,
                        onCheckUpdate = onCheckAppUpdate,
                        onDownloadApk = onDownloadLatestApk,
                        onCancelDownload = onCancelApkDownload,
                        onInstallApk = {
                            when (onInstallDownloadedApk()) {
                                ApkInstallLaunchOutcome.LAUNCHED -> {
                                    feedbackBanner = "已唤起系统安装器，请按系统提示完成更新"
                                }
                                ApkInstallLaunchOutcome.NEEDS_UNKNOWN_SOURCE_PERMISSION -> {
                                    showInstallPermissionDialog = true
                                }
                                ApkInstallLaunchOutcome.FILE_MISSING -> {
                                    feedbackBanner = "本地安装包已失效，请重新下载"
                                }
                                ApkInstallLaunchOutcome.FAILED -> {
                                    feedbackBanner = "无法拉起系统安装器，可点击在浏览器打开 Release 手动下载"
                                }
                            }
                        },
                        onOpenUrl = { url, label -> ExternalAppLauncher.openWebUrl(context, url, label) }
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }

    // All Destructive & Guide Liquid Glass Modals
    if (showClearLlmKeyDialog) {
        LiquidGlassConfirmDialog(
            title = "清除已加密的 LLM API Key？",
            message = "清除后需重新填入兼容 OpenAI 接口的 API Key 才能继续端侧调研。",
            confirmText = "确认清除",
            isDestructive = true,
            icon = Icons.Outlined.WarningAmber,
            onConfirm = {
                llmApiKeyInput = ""
                onClearLlmKey()
                feedbackBanner = "已清除本机保存的 LLM API Key"
            },
            onDismiss = { showClearLlmKeyDialog = false }
        )
    }

    if (showClearAmapKeyDialog) {
        LiquidGlassConfirmDialog(
            title = "清除已加密的高德 Web 服务 Key？",
            message = "清除后将无法调用高德 POI 定位、天气与真实路网算路工具。",
            confirmText = "确认清除",
            isDestructive = true,
            icon = Icons.Outlined.WarningAmber,
            onConfirm = {
                amapApiKeyInput = ""
                onClearAmapKey()
                feedbackBanner = "已清除本机保存的高德 Web 服务 Key"
            },
            onDismiss = { showClearAmapKeyDialog = false }
        )
    }

    if (showClearToolCacheDialog) {
        LiquidGlassConfirmDialog(
            title = "清空本地工具缓存？",
            message = "将清除过期及有效的临时工具查询缓存，保留你的历史店铺档案、预选车与全部会话。",
            confirmText = "清空缓存",
            isDestructive = false,
            icon = Icons.Outlined.DeleteOutline,
            onConfirm = {
                onClearToolCache()
                feedbackBanner = "已清空工具缓存"
            },
            onDismiss = { showClearToolCacheDialog = false }
        )
    }

    if (showClearAllCacheDialog) {
        LiquidGlassConfirmDialog(
            title = "清空全部缓存与店铺档案？",
            message = "将删除全部 SQLite 工具缓存及历史店铺档案（${cacheStats.shopProfileCount} 条），此操作不可恢复。",
            confirmText = "全部清空",
            isDestructive = true,
            icon = Icons.Outlined.DeleteForever,
            onConfirm = {
                onClearAllCaches()
                feedbackBanner = "已清空工具缓存与历史店铺档案"
            },
            onDismiss = { showClearAllCacheDialog = false }
        )
    }

    if (showBatteryGuideDialog) {
        LiquidGlassConfirmDialog(
            title = "开启后台持续采集保活",
            message = "在国产系统（小米 / 华为 / OPPO / vivo）中，将「食途」加入无限制电池白名单后，切去微信或锁屏时小红书与大众点评端侧采集也不会被系统误杀。",
            confirmText = "前往系统设置",
            isDestructive = false,
            icon = Icons.Outlined.BatteryChargingFull,
            onConfirm = onRequestIgnoreBatteryOptimizations,
            onDismiss = { showBatteryGuideDialog = false }
        )
    }

    purgeTargetSession?.let { target ->
        LiquidGlassConfirmDialog(
            title = "彻底删除已归档会话？",
            message = "将永久清除「${target.title}」及其全部 ${target.messages.size} 条记录，删除后无法再恢复。",
            confirmText = "彻底清除",
            isDestructive = true,
            icon = Icons.Outlined.DeleteForever,
            onConfirm = {
                onPurgeArchivedSession(target.sessionId)
                feedbackBanner = "已彻底清除「${target.title.take(12)}」"
            },
            onDismiss = { purgeTargetSession = null }
        )
    }

    if (showPurgeAllArchiveDialog) {
        LiquidGlassConfirmDialog(
            title = "清空全部归档会话箱？",
            message = "将永久删除全部 ${archivedSessions.size} 条已归档会话，操作不可撤销。",
            confirmText = "全部清除",
            isDestructive = true,
            icon = Icons.Outlined.DeleteForever,
            onConfirm = {
                onPurgeAllArchivedSessions()
                feedbackBanner = "已清空归档会话箱"
            },
            onDismiss = { showPurgeAllArchiveDialog = false }
        )
    }

    diagnosticViewerText?.let { log ->
        DiagnosticLogViewerDialog(
            logText = log,
            onDismiss = { diagnosticViewerText = null },
            onLoadFilteredLog = onGetFilteredDebugLog,
            onShareFullBundle = { onShareDebugLogs { msg -> feedbackBanner = msg } }
        )
    }

    if (showInstallPermissionDialog) {
        LiquidGlassConfirmDialog(
            title = "需要授权「安装未知应用」",
            message = "Android 系统要求先为「食途 · Where-In」开启「允许来自此来源的应用」权限，才可直接唤起系统安装包更新。",
            confirmText = "去系统授权",
            icon = Icons.Outlined.SystemUpdateAlt,
            onConfirm = onOpenUnknownSourcesSettings,
            onDismiss = { showInstallPermissionDialog = false }
        )
    }
}

@Composable
private fun AboutAndUpdateTabContent(
    appUpdate: AppUpdateUiState,
    repoUrl: String,
    changelogUrl: String,
    releasesUrl: String,
    onCheckUpdate: () -> Unit,
    onDownloadApk: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: () -> Unit,
    onOpenUrl: (url: String, label: String) -> Unit
) {
    val latest = appUpdate.latestRelease
    val checkFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        // 1. Celadon Brand Identity Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = CeladonCanvas,
            border = BorderStroke(1.dp, CeladonSoftBorder)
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
                        .size(52.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(CeladonPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = "食途图标",
                        modifier = Modifier.size(48.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "食途 · Where-In",
                            fontSize = 17.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(CeladonSoft)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "v${appUpdate.currentVersionName}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = CeladonPrimary
                            )
                        }
                    }
                    Text(
                        text = "纯手机端零部署「吃·住·行」多源调研 Agent",
                        fontSize = 13.sp,
                        color = InkSecondary
                    )
                    Text(
                        text = "Build ${appUpdate.currentVersionCode} · #${appUpdate.gitSha} · SemVer 2.0",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = InkMuted
                    )
                }
            }
        }

        // 2. GitHub Releases Update Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = PureWhite,
            border = BorderStroke(
                1.dp,
                if (appUpdate.hasUpdateBadge) CeladonPrimary else GlassBorder
            )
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = when (appUpdate.status) {
                                AppUpdateStatus.UP_TO_DATE -> Icons.Outlined.CheckCircle
                                AppUpdateStatus.UPDATE_AVAILABLE, AppUpdateStatus.READY_TO_INSTALL -> Icons.Outlined.SystemUpdateAlt
                                AppUpdateStatus.ERROR -> Icons.Outlined.WarningAmber
                                else -> Icons.Outlined.CloudDownload
                            },
                            contentDescription = null,
                            tint = when (appUpdate.status) {
                                AppUpdateStatus.ERROR -> AccentRed
                                AppUpdateStatus.UPDATE_AVAILABLE, AppUpdateStatus.READY_TO_INSTALL, AppUpdateStatus.UP_TO_DATE -> CeladonPrimary
                                else -> InkSecondary
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "版本检查与在线更新",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary
                        )
                    }

                    appUpdate.lastCheckedAtMs?.let { ts ->
                        Text(
                            text = "检测于 ${checkFmt.format(Date(ts))}",
                            fontSize = 12.sp,
                            color = InkMuted
                        )
                    }
                }

                // Live status summary box
                val (statusBg, statusFg) = when (appUpdate.status) {
                    AppUpdateStatus.UPDATE_AVAILABLE, AppUpdateStatus.READY_TO_INSTALL -> CeladonSoft to CeladonPrimary
                    AppUpdateStatus.ERROR -> AccentRedSoft to AccentRed
                    AppUpdateStatus.NO_RELEASES -> AccentAmberSoft to AccentAmber
                    else -> CeladonCanvas to InkSecondary
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusBg)
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (appUpdate.status == AppUpdateStatus.CHECKING || appUpdate.status == AppUpdateStatus.VERIFYING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = CeladonPrimary
                        )
                    }
                    Text(
                        text = appUpdate.statusMessage,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = statusFg,
                        lineHeight = 19.5.sp
                    )
                }

                // Live Streaming Download Progress Bar
                if (appUpdate.status == AppUpdateStatus.DOWNLOADING) {
                    val total = appUpdate.totalBytes.coerceAtLeast(1L)
                    val fraction = (appUpdate.downloadedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    val dlMb = appUpdate.downloadedBytes / (1024.0 * 1024.0)
                    val totMb = appUpdate.totalBytes / (1024.0 * 1024.0)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        LinearProgressIndicator(
                            progress = { if (appUpdate.totalBytes > 0L) fraction else 0f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = CeladonPrimary,
                            trackColor = GlassMuted
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (appUpdate.totalBytes > 0L) {
                                    String.format(Locale.US, "已下载 %.1f MB / %.1f MB", dlMb, totMb)
                                } else {
                                    String.format(Locale.US, "已下载 %.1f MB", dlMb)
                                },
                                fontSize = 12.5.sp,
                                color = InkSecondary
                            )
                            Text(
                                text = if (appUpdate.totalBytes > 0L) "${(fraction * 100).toInt()}%" else "下载中…",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = CeladonPrimary
                            )
                        }
                    }
                }

                // Latest Release Notes (Markdown) when fetched from GitHub
                if (latest != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(CeladonCanvas)
                            .border(1.dp, GlassBorderSubtle, RoundedCornerShape(13.dp))
                            .padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${latest.tagName} 更新内容",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = InkPrimary
                            )
                            if (latest.apkSizeBytes > 0L) {
                                val sizeMb = latest.apkSizeBytes / (1024.0 * 1024.0)
                                Text(
                                    text = String.format(Locale.US, "APK %.1f MB", sizeMb),
                                    fontSize = 12.sp,
                                    color = InkMuted
                                )
                            }
                        }
                        if (latest.bodyMarkdown.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 160.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                MarkdownText(markdown = latest.bodyMarkdown)
                            }
                        } else {
                            Text(
                                text = "本次发布未填写额外文字说明，可前往 GitHub 查看完整变更记录。",
                                fontSize = 13.sp,
                                color = InkMuted
                            )
                        }
                    }
                }

                // Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (appUpdate.status) {
                        AppUpdateStatus.DOWNLOADING -> {
                            OutlinedButton(
                                onClick = onCancelDownload,
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                shape = RoundedCornerShape(13.dp)
                            ) {
                                Text("取消下载", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AccentRed)
                            }
                        }

                        AppUpdateStatus.READY_TO_INSTALL -> {
                            FilledTonalButton(
                                onClick = onInstallApk,
                                modifier = Modifier.fillMaxWidth().height(44.dp),
                                shape = RoundedCornerShape(13.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = CeladonPrimary,
                                    contentColor = PureWhite
                                )
                            ) {
                                Icon(Icons.Outlined.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("立即安装 ${latest?.tagName.orEmpty()}", fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        AppUpdateStatus.UPDATE_AVAILABLE -> {
                            FilledTonalButton(
                                onClick = {
                                    if (!latest?.apkDownloadUrl.isNullOrBlank()) {
                                        onDownloadApk()
                                    } else {
                                        onOpenUrl(latest?.htmlUrl ?: releasesUrl, "GitHub Release")
                                    }
                                },
                                modifier = Modifier.weight(1.3f).height(44.dp),
                                shape = RoundedCornerShape(13.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = CeladonPrimary,
                                    contentColor = PureWhite
                                )
                            ) {
                                Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (!latest?.apkDownloadUrl.isNullOrBlank()) "下载并更新" else "前往下载",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            OutlinedButton(
                                onClick = { onOpenUrl(latest?.htmlUrl ?: releasesUrl, "GitHub Release") },
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape = RoundedCornerShape(13.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text("浏览器下载", fontSize = 13.5.sp, color = InkPrimary)
                            }
                        }

                        else -> {
                            FilledTonalButton(
                                onClick = onCheckUpdate,
                                enabled = appUpdate.status != AppUpdateStatus.CHECKING && appUpdate.status != AppUpdateStatus.VERIFYING,
                                modifier = Modifier.weight(1.25f).height(44.dp),
                                shape = RoundedCornerShape(13.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = CeladonPrimary,
                                    contentColor = PureWhite
                                )
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (appUpdate.status == AppUpdateStatus.CHECKING) "检查中…" else "检查 GitHub 更新",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            OutlinedButton(
                                onClick = { onOpenUrl(latest?.htmlUrl ?: releasesUrl, "GitHub Releases") },
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape = RoundedCornerShape(13.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text("历史版本", fontSize = 13.5.sp, color = InkPrimary)
                            }
                        }
                    }
                }
            }
        }

        // 3. Open-Source Links & Privacy Guarantee Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CeladonCanvas)
                .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
        ) {
            AboutLinkRow(
                icon = Icons.AutoMirrored.Outlined.OpenInNew,
                title = "GitHub 开源仓库",
                subtitle = "${appUpdate.repoOwner}/${appUpdate.repoName} · MIT License",
                onClick = { onOpenUrl(repoUrl, "GitHub 仓库") }
            )
            HorizontalDivider(color = GlassBorderSubtle, modifier = Modifier.padding(horizontal = 12.dp))
            AboutLinkRow(
                icon = Icons.Outlined.Description,
                title = "版本更新日志 (CHANGELOG.md)",
                subtitle = "遵循 Keep a Changelog 1.1.0 + SemVer 2.0.0 规范",
                onClick = { onOpenUrl(changelogUrl, "CHANGELOG") }
            )
            HorizontalDivider(color = GlassBorderSubtle, modifier = Modifier.padding(horizontal = 12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = CeladonPrimary, modifier = Modifier.size(17.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("隐私与更新安全声明", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                    Text(
                        text = "应用内更新仅直连 GitHub 官方 HTTPS 域名并自动校验 SHA-256；API Key 与 Cookie 永不离开本机。",
                        fontSize = 12.5.sp,
                        color = InkMuted,
                        lineHeight = 18.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun AboutLinkRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = CeladonPrimary, modifier = Modifier.size(17.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
            Text(subtitle, fontSize = 12.5.sp, color = InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(
            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = InkMuted.copy(alpha = 0.65f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = title, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
        Text(text = subtitle, fontSize = 12.5.sp, color = InkMuted, lineHeight = 19.5.sp)
    }
}

@Composable
private fun BackgroundKeepAliveCard(
    isIgnoringBatteryOptimizations: Boolean,
    onRequestExemption: () -> Unit
) {
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        tier = LiquidGlassTier.RegularControl,
        hazeState = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("后台持续采集保活", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                LiquidGlassPill(
                    text = if (isIgnoringBatteryOptimizations) "已开启电池白名单" else "建议开启白名单",
                    tier = if (isIgnoringBatteryOptimizations) LiquidGlassTier.MintTint else LiquidGlassTier.AmberTint,
                    hazeState = null,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    minHeight = 26.dp,
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
                    shadowElevation = 0.dp
                )
            }
            Text(
                text = "已内置前台服务 + CPU 唤醒锁，切微信或锁屏不中断端侧采集。建议加入系统电池白名单防误杀。",
                fontSize = 12.5.sp,
                color = InkMuted,
                lineHeight = 19.5.sp
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                LiquidGlassPill(
                    text = if (isIgnoringBatteryOptimizations) "查看系统电池策略" else "一键加入电池白名单",
                    tier = if (isIgnoringBatteryOptimizations) LiquidGlassTier.ClearCapsule else LiquidGlassTier.TintedCeladon,
                    hazeState = null,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 34.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    onClick = onRequestExemption
                )
            }
        }
    }
}

@Composable
private fun FirstClassPlatformCard(
    title: String,
    loginState: PlatformLoginState,
    todayCount: Int,
    dailyQuota: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpenAuth: () -> Unit
) {
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        tier = LiquidGlassTier.RegularControl,
        hazeState = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                    val quotaText = if (dailyQuota > 0) "今日已采集 $todayCount / $dailyQuota 次" else "今日已采集 $todayCount 次（默认不限）"
                    Text(quotaText, fontSize = 12.sp, color = InkMuted)
                }
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = PureWhite,
                        checkedTrackColor = CeladonPrimary
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassPill(
                    text = loginState.statusLabel,
                    tier = if (loginState.hasSessionCookies) LiquidGlassTier.MintTint else LiquidGlassTier.AmberTint,
                    hazeState = null,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    minHeight = 30.dp,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shadowElevation = 0.dp,
                    modifier = Modifier.weight(1f)
                )

                LiquidGlassPill(
                    text = if (loginState.hasSessionCookies) "重新扫码" else "扫码 / 验证",
                    tier = if (loginState.hasSessionCookies) LiquidGlassTier.ClearCapsule else LiquidGlassTier.RoseTint,
                    hazeState = null,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 32.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                    onClick = onOpenAuth
                )
            }
        }
    }
}

@Composable
private fun SecretKeyField(
    label: String,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    hasSavedKey: Boolean,
    savedMasked: String,
    onClearSaved: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            label = { Text(label, fontSize = 13.5.sp) },
            placeholder = { Text(placeholder, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = onToggleVisible) {
                    Icon(
                        imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (visible) "隐藏密钥" else "显示密钥",
                        tint = InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(13.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (hasSavedKey) "已加密存储：$savedMasked" else "仅存本机加密区，绝不进配置文件或日志",
                fontSize = 12.sp,
                fontFamily = if (hasSavedKey) FontFamily.Monospace else FontFamily.Default,
                color = if (hasSavedKey) CeladonPrimary else InkMuted
            )
            if (hasSavedKey) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onClearSaved)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "清除密钥", tint = AccentRed, modifier = Modifier.size(13.dp))
                    Text("清除", fontSize = 12.sp, color = AccentRed)
                }
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CeladonCanvas)
            .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
            Text(subtitle, fontSize = 12.5.sp, color = InkMuted, lineHeight = 18.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PureWhite,
                checkedTrackColor = CeladonPrimary
            )
        )
    }
}
