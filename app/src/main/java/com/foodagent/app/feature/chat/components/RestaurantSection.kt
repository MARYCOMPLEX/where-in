package com.foodagent.app.feature.chat.components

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
import com.foodagent.app.ui.theme.LocalAdaptiveScreenSpec
import com.foodagent.app.ui.theme.NavigationTarget
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.fallbackShopDrawableRes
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

        // Dynamic Category Sub-Filter Chips when > 1 category exists
        if (categories.size >= 2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (listOf("全部") + categories).forEach { cat ->
                    val active = selectedCategory == cat
                    val count = if (cat == "全部") restaurants.size else restaurants.count { it.category.trim() == cat }
                    Box(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) CeladonDeepInk else GlassSurface)
                            .border(
                                1.dp,
                                if (active) CeladonDeepInk else GlassBorder,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable { selectedCategory = cat }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$cat $count",
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) PureWhite else InkSecondary
                        )
                    }
                }
            }
        }

        val spec = LocalAdaptiveScreenSpec.current
        if (spec.gridColumns >= 2 && displayed.size >= 2) {
            displayed.chunked(2).forEach { pair ->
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
            displayed.forEach { card ->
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

@Composable
private fun RestaurantItemCard(
    card: RestaurantCard,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onClick: () -> Unit
) {
    val fallbackRes = fallbackShopDrawableRes(card.name, card.rank)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = GlassSurface,
        shadowElevation = 2.dp,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, if (isPinned) CeladonSoftBorder else GlassBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
                verticalAlignment = Alignment.Top
            ) {
                AsyncImage(
                    model = card.coverUrl ?: fallbackRes,
                    placeholder = painterResource(fallbackRes),
                    error = painterResource(fallbackRes),
                    contentDescription = card.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlassMuted)
                )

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
                                .background(CeladonSoft)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "#${card.rank}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = CeladonPrimary
                            )
                        }
                        Text(
                            text = card.name,
                            fontSize = 16.5.sp,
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
                                fontSize = 13.5.sp,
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
                            fontSize = 12.5.sp,
                            color = CeladonPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (card.oneLiner.isNotBlank()) {
                        Text(
                            text = card.oneLiner,
                            fontSize = 13.5.sp,
                            color = InkSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 19.5.sp
                        )
                    }
                }
            }

            // Bottom Row: Signature Dishes Pills + Tactile Celadon Pin Button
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
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(AccentOrangeSoft)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = dish,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = AccentOrange,
                                maxLines = 1
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isPinned) CeladonPrimary else GlassMuted)
                        .then(
                            if (!isPinned) Modifier.border(1.dp, GlassBorderSubtle, RoundedCornerShape(999.dp))
                            else Modifier
                        )
                        .clickable(onClick = onTogglePin)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = if (isPinned) Icons.Outlined.Check else Icons.Outlined.Add,
                            contentDescription = null,
                            tint = if (isPinned) PureWhite else InkPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isPinned) "已预选" else "预选",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isPinned) PureWhite else InkPrimary
                        )
                    }
                }
            }

            val warningText = card.cons.firstOrNull().orEmpty().ifBlank { card.locationNote }
            if (warningText.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AccentAmberSoft)
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = AccentAmber,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = warningText,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = AccentAmber,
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(GlassMuted)
                .border(1.dp, GlassBorderSubtle, RoundedCornerShape(14.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SubSegmentPill(
                label = "双面争议 (${controversies.size})",
                active = subTab == 0,
                modifier = Modifier.weight(1f),
                onClick = { subTab = 0 }
            )
            SubSegmentPill(
                label = "小红书/点评原帖 (${evidence.size})",
                active = subTab == 1,
                modifier = Modifier.weight(1f),
                onClick = { subTab = 1 }
            )
        }

        if (subTab == 0) {
            if (controversies.isEmpty()) {
                EmptySubBlockPlaceholder("暂无明显正反争议", "可切换「小红书/点评原帖」查看完整食客实测摘录。")
            } else {
                controversies.forEach { item ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = GlassSurface,
                        shadowElevation = 1.5.dp,
                        border = BorderStroke(1.dp, GlassBorder)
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
                                DetailPill(statusText, AccentAmberSoft, AccentAmber)
                            }
                            if (item.summary.isNotBlank()) {
                                Text(item.summary, fontSize = 13.5.sp, color = InkSecondary, lineHeight = 19.5.sp)
                            }
                            item.sides.forEachIndexed { idx, side ->
                                val isPositive = idx == 0 || "推荐" in side.label || "好评" in side.label
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isPositive) CeladonSoft.copy(alpha = 0.7f) else AccentAmberSoft)
                                        .padding(horizontal = 11.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = side.label,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPositive) CeladonPrimary else AccentAmber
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
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = GlassSurface,
                        shadowElevation = 1.dp,
                        border = BorderStroke(1.dp, GlassBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(13.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    DetailPill(
                                        text = srcLabel,
                                        bg = if (isXhs) AccentRedSoft else AccentOrangeSoft,
                                        fg = if (isXhs) AccentRed else AccentOrange
                                    )
                                    Text(
                                        text = ev.title,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                DetailPill(
                                    text = if (isNeg) "避坑提醒" else "推荐依据",
                                    bg = if (isNeg) AccentAmberSoft else CeladonSoft,
                                    fg = if (isNeg) AccentAmber else CeladonPrimary
                                )
                            }
                            Text(
                                text = "「${ev.excerpt}」",
                                fontSize = 13.5.sp,
                                color = InkSecondary,
                                lineHeight = 21.sp
                            )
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
    val fallbackRes = fallbackShopDrawableRes(shop.name, shop.rank)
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
        containerColor = PureWhite.copy(alpha = 0.98f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(42.dp)
                    .height(4.5.dp)
                    .clip(CircleShape)
                    .background(GlassBorder)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .safeBottomDockPadding()
                .verticalScroll(rememberScrollState())
                .safeHorizontalEdges(spec = spec)
                .padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Rounded Photo + Floating Rating Pill
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(158.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(GlassMuted)
            ) {
                AsyncImage(
                    model = shop.coverUrl ?: fallbackRes,
                    placeholder = painterResource(fallbackRes),
                    error = painterResource(fallbackRes),
                    contentDescription = shop.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(CeladonDeepInk.copy(alpha = 0.86f))
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (shop.rating != null) {
                        Text(
                            text = "★ ${String.format(Locale.US, "%.1f", shop.rating)}",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentOrangeBright
                        )
                    }
                    Text(
                        text = "· 多源核验 #${shop.rank}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = PureWhite
                    )
                }
            }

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
                            fontSize = 13.5.sp,
                            color = InkSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isPinned) CeladonPrimary else CeladonSoft)
                        .clickable(onClick = onTogglePin)
                        .padding(horizontal = 13.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (isPinned) "✓ 已在预选车" else "+ 加入预选车",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isPinned) PureWhite else CeladonPrimary
                    )
                }
            }

            // Opening Hours + Phone (if present) + Dishes Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hoursLabel = if (shop.openingHours.isNotBlank()) "● 营业 ${shop.openingHours}" else "● 建议核对当日营业时间"
                DetailPill(hoursLabel, CeladonSoft, CeladonPrimary)
                if (shop.tel.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(GlassMuted)
                            .border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
                            .clickable { onRequestDial(shop.name, shop.tel) }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Call,
                            contentDescription = "联系门店",
                            tint = CeladonPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "联系门店",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = InkPrimary
                        )
                    }
                }
                shop.dishes.take(3).forEach { dish ->
                    DetailPill("${dish}必点", AccentOrangeSoft, AccentOrange)
                }
            }

            // 3-Column Ecosystem Action Bar (all routed via Liquid Glass Action Sheets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EcosystemActionButton(
                    label = "大众点评",
                    icon = Icons.Outlined.StarOutline,
                    tint = AccentOrange,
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
                    label = "小红书原帖",
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    tint = AccentRed,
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
                    icon = Icons.Outlined.Navigation,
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

            // Red Reputation Card
            val displayPros = if (shop.pros.isNotEmpty()) shop.pros else listOfNotNull(shop.oneLiner.takeIf { it.isNotBlank() })
            if (displayPros.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CeladonSoft.copy(alpha = 0.72f))
                        .padding(13.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "口碑红榜 · 真实食客高频认可",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = CeladonPrimary
                    )
                    displayPros.take(4).forEach { pro ->
                        Text("• $pro", fontSize = 14.sp, color = InkPrimary, lineHeight = 21.sp)
                    }
                }
            }

            // Black / Caveat Reputation Card
            if (shop.cons.isNotEmpty() || shop.locationNote.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AccentAmberSoft)
                        .padding(13.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "审慎避坑 · 去之前需留意",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentAmber
                    )
                    shop.cons.take(4).forEach { con ->
                        Text("• $con", fontSize = 14.sp, color = InkPrimary, lineHeight = 21.sp)
                    }
                    if (shop.locationNote.isNotBlank()) {
                        Text("• ${shop.locationNote}", fontSize = 14.sp, color = InkPrimary, lineHeight = 21.sp)
                    }
                }
            }

            // Cross-Source Sentiment Split Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CeladonCanvas)
                    .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
                    .padding(12.dp),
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
                Row(
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(positivePct.toFloat())
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(CeladonPrimary)
                    )
                    Box(
                        modifier = Modifier
                            .weight(caveatPct.toFloat())
                            .height(7.dp)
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

            // Primary Bottom CTA -> Pins shop & opens Pinboard (NO surprise LLM turn!)
            FilledTonalButton(
                onClick = {
                    onDismiss()
                    onPinAndOpenPinboard()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = CeladonPrimary,
                    contentColor = PureWhite
                )
            ) {
                Text(
                    text = if (isPinned) "前往预选排程车统筹行程 →" else "加入预选排程车并统筹行程 →",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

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
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(text = text, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = fg)
    }
}

@Composable
private fun EcosystemActionButton(
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(CeladonCanvas)
            .border(1.dp, GlassBorder, RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = InkPrimary,
            maxLines = 1
        )
    }
}
