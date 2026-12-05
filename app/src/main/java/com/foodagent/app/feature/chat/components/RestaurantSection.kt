package com.foodagent.app.feature.chat.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.foodagent.app.core.external.ExternalAppLauncher
import com.foodagent.app.core.model.ControversyItem
import com.foodagent.app.core.model.EvidenceSnippet
import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.RestaurantCard
import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.feature.spatial.EmptySubBlockPlaceholder
import com.foodagent.app.feature.spatial.SubSegmentPill
import com.foodagent.app.ui.theme.AccentAmber
import com.foodagent.app.ui.theme.AccentAmberBar
import com.foodagent.app.ui.theme.AccentAmberSoft
import com.foodagent.app.ui.theme.AccentBlue
import com.foodagent.app.ui.theme.AccentOrange
import com.foodagent.app.ui.theme.AccentOrangeBright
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
import com.foodagent.app.ui.theme.LiquidGlassOrb
import com.foodagent.app.ui.theme.LiquidGlassPill
import com.foodagent.app.ui.theme.LiquidGlassSheetDragHandle
import com.foodagent.app.ui.theme.LiquidGlassSlidingSegmentBar
import com.foodagent.app.ui.theme.LiquidGlassTier
import com.foodagent.app.ui.theme.LocalAdaptiveScreenSpec
import com.foodagent.app.ui.theme.MintSoft
import com.foodagent.app.ui.theme.NavigationTarget
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.RosePrimary
import com.foodagent.app.ui.theme.RoseSoft
import com.foodagent.app.ui.theme.safeBottomDockPadding
import com.foodagent.app.ui.theme.safeHorizontalEdges
import java.util.Locale

/**
 * Dedicated Restaurants Tab Section with dynamic category filter pills + Celadon Liquid Glass cards.
 */
@Composable
fun RestaurantCardsSection(
    restaurants: List<RestaurantCard>,
    pinnedShops: List<PinnedShop>,
    onTogglePin: (RestaurantCard) -> Unit,
    onInspectShop: (RestaurantCard) -> Unit,
    modifier: Modifier = Modifier
) {
    if (restaurants.isEmpty()) {
        EmptySubBlockPlaceholder(
            title = "暂未检索到餐饮门店候选",
            subtitle = "提问想吃的品类或城市后，Agent 会交叉核验小红书真评与大众点评档案并在此汇总。"
        )
        return
    }

    val categories = remember(restaurants) {
        restaurants.map { it.category.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(5)
    }
    var selectedCategory by remember(restaurants) { mutableStateOf("全部") }
    val displayed = remember(restaurants, selectedCategory) {
        if (selectedCategory == "全部") restaurants
        else restaurants.filter { it.category.trim() == selectedCategory }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "多源核验候选门店 (${displayed.size})",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = InkPrimary
            )
            Text(
                text = "点击查看红黑榜与电话",
                fontSize = 12.5.sp,
                color = InkMuted
            )
        }

        // Dynamic Category Sub-Filter Liquid Glass Capsules
        if (categories.size >= 2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                (listOf("全部") + categories).forEach { cat ->
                    val active = selectedCategory == cat
                    val count = if (cat == "全部") restaurants.size else restaurants.count { it.category.trim() == cat }
                    LiquidGlassPill(
                        text = "$cat $count",
                        tier = if (active) LiquidGlassTier.DarkOverlay else LiquidGlassTier.ClearCapsule,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        minHeight = 34.dp,
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
                        onClick = { selectedCategory = cat }
                    )
                }
            }
        }

        val spec = LocalAdaptiveScreenSpec.current
        AnimatedContent(
            targetState = selectedCategory to displayed,
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = 0.88f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
            transitionSpec = {
                fadeIn(tween(200)) togetherWith fadeOut(tween(130))
            },
            label = "restaurant_category_filter_transition"
        ) { (_, itemsToShow) ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (spec.gridColumns >= 2 && itemsToShow.size >= 2) {
                    itemsToShow.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEach { card ->
                                val normName = ShopHashUtils.normalizeDedupKey(card.name)
                                val isPinned = pinnedShops.any {
                                    !it.isHotel && (it.id == card.id || ShopHashUtils.normalizeDedupKey(it.name) == normName)
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    RestaurantItemCard(
                                        card = card,
                                        isPinned = isPinned,
                                        onTogglePin = { onTogglePin(card) },
                                        onClick = { onInspectShop(card) }
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    itemsToShow.forEach { card ->
                        val normName = ShopHashUtils.normalizeDedupKey(card.name)
                        val isPinned = pinnedShops.any {
                            !it.isHotel && (it.id == card.id || ShopHashUtils.normalizeDedupKey(it.name) == normName)
                        }
                        RestaurantItemCard(
                            card = card,
                            isPinned = isPinned,
                            onTogglePin = { onTogglePin(card) },
                            onClick = { onInspectShop(card) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RestaurantItemCard(
    card: RestaurantCard,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onClick: () -> Unit
) {
    val primaryPhoto = card.effectivePhotos.firstOrNull()

    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        tier = LiquidGlassTier.RegularControl,
        borderColor = if (isPinned) CeladonPrimary.copy(alpha = 0.45f) else null,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                ShopCoverThumbnail(
                    photoUrl = primaryPhoto,
                    shopName = card.name,
                    category = card.category,
                    size = 74.dp,
                    cornerRadius = 16.dp
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LiquidGlassPill(
                            text = "#${card.rank}",
                            tier = LiquidGlassTier.MintTint,
                            hazeState = null,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 22.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            shadowElevation = 0.dp
                        )
                        Text(
                            text = card.name,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (card.rating != null) {
                            Text(
                                text = "★ ${String.format(Locale.US, "%.1f", card.rating)}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentOrange
                            )
                        }
                        if (!card.averagePrice.isNullOrBlank()) {
                            Text(
                                text = "人均 ${card.averagePrice}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = InkSecondary
                            )
                        }
                        val areaText = card.district.ifBlank { card.category }
                        if (areaText.isNotBlank()) {
                            Text(
                                text = "· $areaText",
                                fontSize = 12.5.sp,
                                color = InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (card.openingHours.isNotBlank()) {
                        Text(
                            text = "营业 ${card.openingHours}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = CeladonPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (card.oneLiner.isNotBlank()) {
                        Text(
                            text = card.oneLiner,
                            fontSize = 13.sp,
                            color = InkSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 19.sp
                        )
                    }
                }
            }

            // Bottom Row: Signature Dishes Pills + Elastic Liquid Glass Pin Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val chips = if (card.dishes.isNotEmpty()) {
                        card.dishes.take(3)
                    } else if (card.category.isNotBlank()) {
                        listOf(card.category)
                    } else emptyList()

                    chips.forEach { dish ->
                        LiquidGlassPill(
                            text = dish,
                            tier = LiquidGlassTier.AmberTint,
                            hazeState = null,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            minHeight = 25.dp,
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
                            shadowElevation = 0.dp
                        )
                    }
                }

                LiquidGlassPill(
                    text = if (isPinned) "已预选" else "预选",
                    leadingIcon = if (isPinned) Icons.Outlined.Check else Icons.Outlined.Add,
                    tier = if (isPinned) LiquidGlassTier.TintedCeladon else LiquidGlassTier.ClearCapsule,
                    hazeState = null,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 32.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                    onClick = onTogglePin
                )
            }

            val warningText = card.cons.firstOrNull().orEmpty().ifBlank { card.locationNote }
            if (warningText.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(AmberSoftGlass.copy(alpha = 0.82f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = AmberInk,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = warningText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AmberInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Dedicated Reputation & Evidence Tab (`口碑`) with 2 focused sub-segments:
 * `双面争议` (ControversyItem) and `小红书/点评原帖` (EvidenceSnippet).
 */
@Composable
fun EvidenceAndControversySection(
    controversies: List<ControversyItem>,
    evidence: List<EvidenceSnippet>,
    modifier: Modifier = Modifier
) {
    if (controversies.isEmpty() && evidence.isEmpty()) {
        EmptySubBlockPlaceholder(
            title = "暂未提取到口碑争议与原帖摘录",
            subtitle = "完成跨源探店调研后，这里会集中呈现正反争议对比与小红书/大众点评原始食客摘录。"
        )
        return
    }

    var subTab by remember(controversies, evidence) {
        mutableIntStateOf(if (controversies.isNotEmpty()) 0 else 1)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Screen 06 Sliding Liquid Glass 2-Segment Switcher
        LiquidGlassSlidingSegmentBar(
            labels = listOf("双面争议 (${controversies.size})", "小红书/点评原帖 (${evidence.size})"),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            activeTier = LiquidGlassTier.SheetFrost,
            trackTier = LiquidGlassTier.ClearCapsule,
            height = 42.dp,
            fontSize = 13.sp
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
            label = "evidence_subtab_transition"
        ) { activeTab ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (activeTab == 0) {
                    if (controversies.isEmpty()) {
                        EmptySubBlockPlaceholder("暂无明显正反争议", "可切换「小红书/点评原帖」查看完整食客实测摘录。")
                    } else {
                        controversies.forEach { item ->
                            LiquidGlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 20.dp,
                                tier = LiquidGlassTier.RegularControl
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.topic,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = InkPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        val statusText = when (item.status.lowercase()) {
                                            "resolved" -> "已核实"
                                            "partially_resolved" -> "两面权衡"
                                            else -> "口碑分歧"
                                        }
                                        DetailPill(statusText, AmberSoftGlass, AmberInk)
                                    }
                                    if (item.summary.isNotBlank()) {
                                        Text(item.summary, fontSize = 13.5.sp, color = InkSecondary, lineHeight = 19.5.sp)
                                    }
                                    item.sides.forEachIndexed { idx, side ->
                                        val isPositive = idx == 0 || "推荐" in side.label || "好评" in side.label
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(if (isPositive) MintSoft.copy(alpha = 0.65f) else AmberSoftGlass.copy(alpha = 0.78f))
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = side.label,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isPositive) CeladonPrimary else AmberInk
                                            )
                                            Text(
                                                text = side.summary,
                                                fontSize = 13.5.sp,
                                                color = InkPrimary,
                                                lineHeight = 19.5.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (evidence.isEmpty()) {
                        EmptySubBlockPlaceholder("暂无原帖摘录", "小红书与点评开启采集后，原始评价摘录会汇总于此。")
                    } else {
                        evidence.forEach { ev ->
                            val isXhs = ev.source.lowercase().contains("xhs") || ev.source.contains("小红书")
                            val srcLabel = if (isXhs) "小红书原帖" else if (ev.source.lowercase().contains("dianping")) "大众点评" else ev.source
                            val isNeg = ev.stance.lowercase() in setOf("negative", "con", "warn", "warning")
                            LiquidGlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 20.dp,
                                tier = LiquidGlassTier.RegularControl
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            DetailPill(
                                                text = srcLabel,
                                                bg = if (isXhs) RoseSoft else AmberSoftGlass,
                                                fg = if (isXhs) RosePrimary else AmberInk
                                            )
                                            Text(
                                                text = ev.title,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = InkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        DetailPill(
                                            text = if (isNeg) "避坑提醒" else "推荐依据",
                                            bg = if (isNeg) AmberSoftGlass else MintSoft,
                                            fg = if (isNeg) AmberInk else CeladonPrimary
                                        )
                                    }
                                    Text(
                                        text = "「${ev.excerpt}」",
                                        fontSize = 13.5.sp,
                                        color = InkSecondary,
                                        lineHeight = 20.5.sp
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

/**
 * Celadon Liquid Glass Shop Detail Modal Sheet:
 * Exposes all API fields (including multi-number `tel`), uses Action Sheets for navigation/dial/external jumps,
 * and routes bottom CTA cleanly to Pinboard instead of firing an accidental LLM turn.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopDetailBottomSheet(
    shop: RestaurantCard,
    controversies: List<ControversyItem>,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onPinAndOpenPinboard: () -> Unit,
    onRequestNavigate: (NavigationTarget) -> Unit,
    onRequestDial: (shopName: String, rawTel: String) -> Unit,
    onRequestExternalJump: (ExternalJumpRequest) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val shopPhotos = remember(shop.coverUrl, shop.photoUrls) { shop.effectivePhotos }
    val shopControversies = controversies.filter { it.topic.contains(shop.name.take(3)) }

    val proCount = shop.pros.size.coerceAtLeast(1)
    val conCount = shop.cons.size
    val totalWeight = (proCount * 3 + conCount * 2).coerceAtLeast(1)
    val positivePct = ((proCount * 3 * 100) / totalWeight).coerceIn(55, 94)
    val caveatPct = 100 - positivePct

    val spec = LocalAdaptiveScreenSpec.current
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
                .verticalScroll(rememberScrollState())
                .safeBottomDockPadding()
                .safeHorizontalEdges(spec = spec)
                .padding(top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Multi-Photo Swipeable Hero Gallery (Real Dianping Cover + Album, or Honest Empty Header)
            ShopDetailHeroPhotoCarousel(
                photos = shopPhotos,
                shopName = shop.name,
                category = shop.category,
                rating = shop.rating,
                rank = shop.rank,
                onOpenDianpingAlbum = {
                    onRequestExternalJump(
                        ExternalJumpRequest(
                            platformLabel = "大众点评",
                            targetName = shop.name,
                            description = "查看大众点评门店真实封面图、实拍相册与推荐菜",
                            accent = AccentOrange,
                            onProceed = { ExternalAppLauncher.openDianpingShop(context, shop.id, shop.name) }
                        )
                    )
                },
                onClose = onDismiss
            )

            // Title + Pinned CTA
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = shop.name,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    val subMeta = listOfNotNull(
                        shop.averagePrice?.let { "人均 $it" },
                        shop.category.takeIf { it.isNotBlank() },
                        shop.address.ifBlank { shop.district }.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    if (subMeta.isNotEmpty()) {
                        Text(
                            text = subMeta,
                            fontSize = 13.sp,
                            color = InkSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                LiquidGlassPill(
                    text = if (isPinned) "✓ 已在预选车" else "+ 加入预选车",
                    tier = if (isPinned) LiquidGlassTier.TintedCeladon else LiquidGlassTier.MintTint,
                    hazeState = null,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 36.dp,
                    onClick = onTogglePin
                )
            }

            // Opening Hours + Dishes Pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hoursLabel = if (shop.openingHours.isNotBlank()) "● 营业 ${shop.openingHours}" else "● 建议核对当日营业时间"
                DetailPill(hoursLabel, MintSoft, CeladonPrimary)
                shop.dishes.take(3).forEach { dish ->
                    DetailPill("${dish}必点", AmberSoftGlass, AmberInk)
                }
            }

            // 4-Column (or 3-Column) Tinted Liquid Glass Ecosystem Tile Row (Figma Screen 07!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (shop.tel.isNotBlank()) {
                    EcosystemActionButton(
                        label = "联系门店",
                        subLabel = "拨打核对",
                        icon = Icons.Outlined.Call,
                        tier = LiquidGlassTier.ClearCapsule,
                        tint = InkPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = { onRequestDial(shop.name, shop.tel) }
                    )
                }
                EcosystemActionButton(
                    label = "大众点评",
                    subLabel = "排队团购",
                    icon = Icons.Outlined.StarOutline,
                    tier = LiquidGlassTier.AmberTint,
                    tint = AmberInk,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onRequestExternalJump(
                            ExternalJumpRequest(
                                platformLabel = "大众点评",
                                targetName = shop.name,
                                description = "查看商户最新排队、团购与实拍环境",
                                accent = AccentOrange,
                                onProceed = { ExternalAppLauncher.openDianpingShop(context, shop.name, shop.district) }
                            )
                        )
                    }
                )
                EcosystemActionButton(
                    label = "小红书",
                    subLabel = "实拍笔记",
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    tier = LiquidGlassTier.RoseTint,
                    tint = RosePrimary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onRequestExternalJump(
                            ExternalJumpRequest(
                                platformLabel = "小红书",
                                targetName = shop.name,
                                description = "检索该门店的最新食客笔记与避坑评论",
                                accent = AccentRed,
                                onProceed = { ExternalAppLauncher.openXiaohongshuSearch(context, shop.name) }
                            )
                        )
                    }
                )
                EcosystemActionButton(
                    label = "高德导航",
                    subLabel = "一键算路",
                    icon = Icons.Outlined.Navigation,
                    tier = LiquidGlassTier.MintTint,
                    tint = CeladonPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onRequestNavigate(
                            NavigationTarget(
                                name = shop.name,
                                address = shop.address.ifBlank { shop.district },
                                lat = shop.lat,
                                lng = shop.lng
                            )
                        )
                    }
                )
            }

            // Cross-Source Sentiment Split Glass Card
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp,
                tier = LiquidGlassTier.RegularControl,
                hazeState = null
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("跨源评论情绪分布", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                        Text("$positivePct% 推荐 · $caveatPct% 提醒", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = CeladonPrimary)
                    }
                    val animatedPositiveWeight by animateFloatAsState(
                        targetValue = positivePct.toFloat().coerceAtLeast(1f),
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
                        label = "sentiment_positive_bar"
                    )
                    val animatedCaveatWeight by animateFloatAsState(
                        targetValue = caveatPct.toFloat().coerceAtLeast(1f),
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
                        label = "sentiment_caveat_bar"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().height(9.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(animatedPositiveWeight)
                                .height(9.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(CeladonPrimary)
                        )
                        Box(
                            modifier = Modifier
                                .weight(animatedCaveatWeight)
                                .height(9.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(AccentAmberBar)
                        )
                    }
                    if (shopControversies.isNotEmpty()) {
                        shopControversies.take(2).forEach { ctr ->
                            Text(
                                text = ctr.sides.joinToString(" ｜ ") { "${it.label}：${it.summary}" },
                                fontSize = 12.5.sp,
                                color = InkSecondary,
                                lineHeight = 19.5.sp
                            )
                        }
                    }
                }
            }

            // Red Reputation Frosted Mint Glass Card
            val displayPros = if (shop.pros.isNotEmpty()) shop.pros else listOfNotNull(shop.oneLiner.takeIf { it.isNotBlank() })
            if (displayPros.isNotEmpty()) {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp,
                    tier = LiquidGlassTier.MintTint,
                    hazeState = null
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "口碑红榜 · 真实食客高频认可",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = CeladonPrimary
                        )
                        displayPros.take(4).forEach { pro ->
                            Text("✓ $pro", fontSize = 13.5.sp, color = InkPrimary, lineHeight = 20.5.sp)
                        }
                    }
                }
            }

            // Black / Caveat Reputation Frosted Amber Glass Card
            if (shop.cons.isNotEmpty() || shop.locationNote.isNotBlank()) {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp,
                    tier = LiquidGlassTier.AmberTint,
                    hazeState = null
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "审慎避坑 · 去之前需留意",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = AmberInk
                        )
                        shop.cons.take(4).forEach { con ->
                            Text("⚠ $con", fontSize = 13.5.sp, color = InkPrimary, lineHeight = 20.5.sp)
                        }
                        if (shop.locationNote.isNotBlank()) {
                            Text("⚠ ${shop.locationNote}", fontSize = 13.5.sp, color = InkPrimary, lineHeight = 20.5.sp)
                        }
                    }
                }
            }

            // Primary Bottom Celadon Liquid Glass CTA
            LiquidGlassPill(
                text = if (isPinned) "前往预选排程车统筹行程 →" else "加入预选排程车并统筹行程 →",
                tier = LiquidGlassTier.TintedCeladon,
                hazeState = null,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                minHeight = 50.dp,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    onDismiss()
                    onPinAndOpenPinboard()
                }
            )

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun DetailPill(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text = text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}

@Composable
private fun EcosystemActionButton(
    label: String,
    subLabel: String,
    icon: ImageVector,
    tier: LiquidGlassTier,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    LiquidGlassBox(
        modifier = modifier.heightIn(min = 58.dp),
        tier = tier,
        cornerRadius = 18.dp,
        hazeState = null,
        onClick = onClick,
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary,
                    maxLines = 1
                )
            }
            Text(
                text = subLabel,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = InkSecondary,
                maxLines = 1
            )
        }
    }
}
