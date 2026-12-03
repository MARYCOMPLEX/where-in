package com.foodagent.app.feature.chat.components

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.CacheStats
import com.foodagent.app.core.model.DiagnosticItem
import com.foodagent.app.core.model.DiagnosticStatus
import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.PlatformLoginState
import com.foodagent.app.core.storage.AgentCacheStore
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
import com.foodagent.app.ui.theme.fallbackShopDrawableRes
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
 * Figma Screen 05: Pinboard Shopping Cart & Composable Fuzzy Itinerary Sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PinboardBottomSheet(
    pinnedShops: List<PinnedShop>,
    attachPinboardOnSend: Boolean,
    onToggleAttach: (Boolean) -> Unit,
    onRemoveShop: (String) -> Unit,
    onClearAll: () -> Unit,
    onDispatchScenario: (String, List<PinnedShop>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val chips = remember {
        listOf(
            FuzzyChipSpec(
                id = "rest",
                label = "半小时后到酒店休整40分",
                fragment = "我半小时后到酒店休整 40 分钟再出门",
                activeBg = BrandCharcoal,
                activeFg = PureWhite,
                idleBg = CanvasGray,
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
                activeBg = AccentViolet,
                activeFg = PureWhite,
                idleBg = AccentVioletSoft,
                idleFg = AccentViolet
            )
        )
    }

    var selectedIds by remember { mutableStateOf(setOf("rest", "closing")) }
    var customScenario by remember(pinnedShops.size, selectedIds) {
        val parts = chips.filter { it.id in selectedIds }.map { it.fragment }
        val base = if (parts.isEmpty()) {
            "请结合预选 ${pinnedShops.size} 家店的营业时间、排队与路程，帮我安排最顺路的打卡顺序与出发时间。"
        } else {
            "${parts.joinToString("，")}。请结合预选 ${pinnedShops.size} 家店的位置与营业时间统筹排程。"
        }
        mutableStateOf(base)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "店铺预选车 · 已选 ${pinnedShops.size} 家",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary
                    )
                    Text(
                        text = "跨轮次收藏心仪餐厅，结合时间/地点让 Agent 统筹安排",
                        fontSize = 11.5.sp,
                        color = InkMuted
                    )
                }
                if (pinnedShops.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(CanvasGray)
                            .clickable(onClick = onClearAll)
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text("清空", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = InkSecondary)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentGreenSoft)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "提问时自动携带预选店坐标与营业时间",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = AccentGreen,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = attachPinboardOnSend,
                    onCheckedChange = onToggleAttach,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = PureWhite,
                        checkedTrackColor = AccentGreen
                    )
                )
            }

            if (pinnedShops.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CanvasGray)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "暂无预选店铺。在推荐卡片上点「+ 预选」即可攒入此处。",
                        fontSize = 12.5.sp,
                        color = InkMuted
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pinnedShops.forEachIndexed { idx, shop ->
                        val fallbackRes = fallbackShopDrawableRes(shop.name, idx + 1)
                        val hoursBadge = shop.openingHours.takeIf { it.isNotBlank() } ?: "核对营业时间"
                        val (hBg, hFg) = when {
                            idx % 3 == 0 -> AccentAmberSoft to AccentAmber
                            idx % 3 == 1 -> AccentOrangeSoft to AccentOrange
                            else -> AccentGreenSoft to AccentGreen
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CanvasGray)
                                .border(1.dp, BorderGray, RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(fallbackRes),
                                contentDescription = shop.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )

                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = shop.name,
                                        fontSize = 13.5.sp,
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
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = hFg
                                        )
                                    }
                                }
                                val sub = listOfNotNull(
                                    shop.rating?.let { "★ ${String.format(Locale.US, "%.1f", it)}" },
                                    shop.averagePrice?.let { "人均 $it" },
                                    shop.district.takeIf { it.isNotBlank() }
                                ).joinToString(" · ")
                                if (sub.isNotEmpty()) {
                                    Text(
                                        text = sub,
                                        fontSize = 11.sp,
                                        color = InkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            IconButton(
                                onClick = { onRemoveShop(shop.id) },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "移除",
                                    tint = InkMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "一键叠加模糊时间 / 起点 / 朋友汇合约束",
                    fontSize = 12.5.sp,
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
                        .clip(RoundedCornerShape(14.dp))
                        .background(CanvasGray)
                        .border(1.2.dp, BrandCharcoal, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "已组合给 Agent 的真实意图（可直接编辑）",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkMuted
                    )
                    BasicTextField(
                        value = customScenario,
                        onValueChange = { customScenario = it },
                        textStyle = TextStyle(
                            fontSize = 12.5.sp,
                            color = InkPrimary,
                            lineHeight = 18.sp
                        ),
                        cursorBrush = SolidColor(BrandCharcoal),
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                FilledTonalButton(
                    onClick = {
                        val q = customScenario.trim().ifEmpty {
                            "请根据预选车里的 ${pinnedShops.size} 家店，按营业时间与路程帮我安排顺路方案。"
                        }
                        onDismiss()
                        onDispatchScenario(q, pinnedShops)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = BrandCharcoal,
                        contentColor = PureWhite
                    )
                ) {
                    Text(
                        text = "交给 Agent 自主计算出发时间与顺路方案 →",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun FuzzyTogglePill(
    label: String,
    bg: Color,
    fg: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = fg
        )
    }
}

/**
 * Pure on-device zero-deployment settings & diagnostics sheet.
 * Pure white floating sheet (#FFFFFF) with cool-slate (#F5F6F8) grouped cards.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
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
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboardManager = LocalClipboardManager.current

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
            inputPricePer1MTokensYuan = inputPriceInput.trim().toDoubleOrNull()?.takeIf { it >= 0.0 },
            outputPricePer1MTokensYuan = outputPriceInput.trim().toDoubleOrNull()?.takeIf { it >= 0.0 }
        )
    }

    val isHttpsValid = llmBaseUrl.trim().lowercase().startsWith("https://")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "端侧模型与数据源配置",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary
                )
                Text(
                    text = "纯手机端零部署运行 · 密钥仅存本机加密存储，绝不上传第三方",
                    fontSize = 11.5.sp,
                    color = InkMuted
                )
            }

            if (!isKeyStorePersistentEncrypted) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentAmberSoft)
                        .border(1.dp, AccentAmber.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "当前设备 Android KeyStore 不可用：API Key 仅存本次会话内存，退出后需重填，绝不以明文落盘。",
                        fontSize = 11.5.sp,
                        color = AccentAmber,
                        lineHeight = 16.sp
                    )
                }
            }

            feedbackBanner?.let { msg ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentGreenSoft)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(msg, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = AccentGreen)
                }
            }

            // =================================================================
            // Section 1: Core Data Sources (First-Class Citizens: XHS & Dianping)
            // =================================================================
            SectionHeader(
                title = "核心数据源（一等公民 · 支持后台持续采集）",
                subtitle = "小红书与大众点评默认开启，切后台、切微信或锁屏均自动持续采集不挂起；仅在平台触发滑块/登录验证时通知提醒，Cookie 仅存本机沙箱。"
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
                onRequestExemption = onRequestIgnoreBatteryOptimizations
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = dailyQuotaInput,
                    onValueChange = { dailyQuotaInput = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    label = { Text("每日抓取上限 (0=不限)", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = cooldownMsInput,
                    onValueChange = { cooldownMsInput = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    label = { Text("页面温和冷却 (ms)", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            HorizontalDivider(color = BorderGray)

            // =================================================================
            // Section 2: LLM Configuration (DeepSeek / Standard OpenAI Compatible)
            // =================================================================
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "大语言模型配置（DeepSeek / OpenAI 兼容）",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary
                    )
                    Text(
                        text = "支持任意标准 /v1/chat/completions + Function Calling HTTPS 接口",
                        fontSize = 11.sp,
                        color = InkMuted
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(CanvasGray)
                        .border(1.dp, BorderGray, RoundedCornerShape(999.dp))
                        .clickable {
                            llmBaseUrl = AppConfig.DEFAULT_LLM_BASE_URL
                            llmModel = AppConfig.DEFAULT_LLM_MODEL
                        }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text("默认 DeepSeek", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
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
                        Text("全局强制 HTTPS-only，请填写 https:// 开头的接口地址", color = AccentRed, fontSize = 11.sp)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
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
                onClearSaved = {
                    llmApiKeyInput = ""
                    onClearLlmKey()
                    feedbackBanner = "已清除本机保存的 LLM API Key"
                }
            )

            OutlinedTextField(
                value = llmModel,
                onValueChange = { llmModel = it },
                singleLine = true,
                label = { Text("模型名称 (Model)") },
                placeholder = { Text(AppConfig.DEFAULT_LLM_MODEL) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                listOf("deepseek-chat", "deepseek-reasoner").forEach { presetModel ->
                    val selected = llmModel.trim() == presetModel
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) BrandCharcoal else CanvasGray)
                            .clickable { llmModel = presetModel }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = presetModel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) PureWhite else InkSecondary
                        )
                    }
                }
            }

            // Reasoning & Guardrail Parameters
            Text(
                text = "模型推理与预算护栏参数",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = InkPrimary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = temperatureInput,
                    onValueChange = { temperatureInput = it },
                    singleLine = true,
                    label = { Text("Temperature (0~2)", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = maxRoundsInput,
                    onValueChange = { maxRoundsInput = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    label = { Text("最大轮次 (默认 6)", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = maxInputTokensInput,
                    onValueChange = { maxInputTokensInput = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    label = { Text("输入 Token 上限", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = runTimeoutSecInput,
                    onValueChange = { runTimeoutSecInput = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    label = { Text("调研超时 (秒)", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputPriceInput,
                    onValueChange = { inputPriceInput = it },
                    singleLine = true,
                    label = { Text("输入单价 ¥/1M (可选)", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = outputPriceInput,
                    onValueChange = { outputPriceInput = it },
                    singleLine = true,
                    label = { Text("输出单价 ¥/1M (可选)", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            HorizontalDivider(color = BorderGray)

            // =================================================================
            // Section 3: Amap, Ctrip & On-Demand GPS
            // =================================================================
            SectionHeader(
                title = "高德地图、携程酒店与手机定位",
                subtitle = "高德仅在向 restapi.amap.com 请求时附加 Web 服务 Key；携程免 Key 直连。"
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
                onClearSaved = {
                    amapApiKeyInput = ""
                    onClearAmapKey()
                    feedbackBanner = "已清除本机保存的高德 Web 服务 Key"
                }
            )

            ToggleSettingRow(
                title = "携程酒店搜索与详情（免 Key）",
                subtitle = "列表走 m.ctrip.com（价格/开业装修年份/品牌展开）；房型与点评走 hk.trip.com 不可达时自动降级",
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

            HorizontalDivider(color = BorderGray)

            // =================================================================
            // Section 4: Personal Long-Term Preferences
            // =================================================================
            SectionHeader(
                title = "我的长期偏好（直接注入系统提示词）",
                subtitle = "写下忌口、口味、预算或偏爱的连锁酒店集团，无需每次重复说明。"
            )

            OutlinedTextField(
                value = userPreferences,
                onValueChange = { userPreferences = it },
                minLines = 3,
                maxLines = 5,
                label = { Text("个人偏好文本") },
                placeholder = { Text("例如：不吃香菜，偏爱本地老字号与重口味；住酒店优先 2024 年后装修的华住/如家，预算 200 以内。") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            // Primary Save + 4-Item Diagnostic Action Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        if (!isHttpsValid) {
                            feedbackBanner = "保存失败：LLM Base URL 必须以 https:// 开头"
                            return@FilledTonalButton
                        }
                        onSaveSettings(
                            buildEditedConfig(),
                            llmApiKeyInput.takeIf { it.isNotBlank() },
                            amapApiKeyInput.takeIf { it.isNotBlank() }
                        )
                        llmApiKeyInput = ""
                        amapApiKeyInput = ""
                        feedbackBanner = "全部配置已保存（密钥已写入本机加密存储）"
                    },
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = BrandCharcoal,
                        contentColor = PureWhite
                    )
                ) {
                    Text("保存全部配置", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        if (!isHttpsValid) {
                            feedbackBanner = "检测失败：LLM Base URL 必须以 https:// 开头"
                            return@OutlinedButton
                        }
                        onSaveSettings(
                            buildEditedConfig(),
                            llmApiKeyInput.takeIf { it.isNotBlank() },
                            amapApiKeyInput.takeIf { it.isNotBlank() }
                        )
                        llmApiKeyInput = ""
                        amapApiKeyInput = ""
                        onRunDiagnostics()
                    },
                    enabled = !isRunningDiagnostics,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (isRunningDiagnostics) "检测中…" else "一键检测 4 项配置",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkPrimary
                    )
                }
            }

            // =================================================================
            // Section 5: 4-Item Configuration Diagnostics
            // =================================================================
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                diagnostics.forEach { item ->
                    val (bg, dot, textColor) = when (item.status) {
                        DiagnosticStatus.OK -> Triple(AccentGreenSoft, AccentGreen, AccentGreen)
                        DiagnosticStatus.WARN -> Triple(AccentAmberSoft, AccentAmber, AccentAmber)
                        DiagnosticStatus.ERROR -> Triple(AccentRedSoft, AccentRed, AccentRed)
                        DiagnosticStatus.CHECKING -> Triple(AccentBlueSoft, AccentBlue, AccentBlue)
                        DiagnosticStatus.IDLE -> Triple(CanvasGray, InkMuted, InkSecondary)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(bg)
                            .border(1.dp, BorderGray, RoundedCornerShape(11.dp))
                            .padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dot)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                            Text(item.message, fontSize = 11.sp, color = textColor, lineHeight = 15.sp)
                        }
                    }
                }
            }

            HorizontalDivider(color = BorderGray)

            // =================================================================
            // Section 6: Local Cache & Sanitized Diagnostic Log Export
            // =================================================================
            SectionHeader(
                title = "本地缓存与脱敏诊断日志",
                subtitle = "工具结果缓存与历史店铺档案存于本机 SQLite（上限 ${AgentCacheStore.MAX_SHOP_PROFILES} 条 LRU），卸载即清空。"
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CanvasGray)
                    .border(1.dp, BorderGray, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "工具缓存 ${cacheStats.toolCacheCount} 条 · 历史档案 ${cacheStats.shopProfileCount} / ${AgentCacheStore.MAX_SHOP_PROFILES} 条",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkPrimary
                )
                val sizeKb = (cacheStats.dbSizeBytes / 1024.0)
                Text(
                    text = "今日加载：小红书 ${cacheStats.xhsDailyCount} 次 · 点评 ${cacheStats.dianpingDailyCount} 次 · 数据库约 ${String.format(Locale.US, "%.1f", sizeKb)} KB",
                    fontSize = 11.sp,
                    color = InkMuted
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onClearToolCache()
                        feedbackBanner = "已清空工具缓存"
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text("清空工具缓存", fontSize = 11.5.sp, color = InkPrimary)
                }
                OutlinedButton(
                    onClick = {
                        onClearAllCaches()
                        feedbackBanner = "已清空工具缓存与历史店铺档案"
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text("清空全部缓存", fontSize = 11.5.sp, color = AccentRed)
                }
            }

            OutlinedButton(
                onClick = {
                    val reportText = onGetDiagnosticLogText()
                    clipboardManager.setText(AnnotatedString(reportText))
                    feedbackBanner = if (hasDiagnosticReport) {
                        "已复制最近一轮脱敏诊断日志（Key 与 Cookie 已自动打码）"
                    } else {
                        "已复制当前诊断摘要（暂无调研记录）"
                    }
                },
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    tint = InkPrimary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "一键复制脱敏诊断日志",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkPrimary
                )
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = InkPrimary
        )
        Text(
            text = subtitle,
            fontSize = 11.sp,
            color = InkMuted,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun BackgroundKeepAliveCard(
    isIgnoringBatteryOptimizations: Boolean,
    onRequestExemption: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CanvasGray)
            .border(1.dp, BorderGray, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "后台持续采集保活",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = InkPrimary
            )
            val badgeBg = if (isIgnoringBatteryOptimizations) AccentGreenSoft else AccentAmberSoft
            val badgeFg = if (isIgnoringBatteryOptimizations) AccentGreen else AccentAmber
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(badgeBg)
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (isIgnoringBatteryOptimizations) "已开启电池白名单" else "建议开启白名单",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeFg
                )
            }
        }
        Text(
            text = "已内置前台服务 + CPU 唤醒锁 + 高优 WebView 渲染策略，切微信或锁屏不中断小红书/点评采集。国产系统（小米/华为/OPPO/vivo）建议加入电池白名单防系统误杀。",
            fontSize = 11.sp,
            color = InkMuted,
            lineHeight = 16.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isIgnoringBatteryOptimizations) PureWhite else BrandCharcoal)
                    .border(
                        1.dp,
                        if (isIgnoringBatteryOptimizations) BorderGray else BrandCharcoal,
                        RoundedCornerShape(999.dp)
                    )
                    .clickable(onClick = onRequestExemption)
                    .padding(horizontal = 11.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (isIgnoringBatteryOptimizations) "查看系统电池策略" else "一键加入电池白名单",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isIgnoringBatteryOptimizations) InkPrimary else PureWhite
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CanvasGray)
            .border(1.dp, BorderGray, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                val quotaText = if (dailyQuota > 0) "今日已采集 $todayCount / $dailyQuota 次" else "今日已采集 $todayCount 次（默认不限）"
                Text(quotaText, fontSize = 11.sp, color = InkMuted)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = PureWhite,
                    checkedTrackColor = BrandCharcoal
                )
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val badgeBg = if (loginState.hasSessionCookies) AccentGreenSoft else AccentAmberSoft
            val badgeFg = if (loginState.hasSessionCookies) AccentGreen else AccentAmber
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(badgeBg)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = loginState.statusLabel,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeFg
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(PureWhite)
                    .border(1.dp, BorderGray, RoundedCornerShape(999.dp))
                    .clickable(onClick = onOpenAuth)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (loginState.hasSessionCookies) "打开预登录 / 续期" else "一键打开预登录抽屉",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkPrimary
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
            label = { Text(label, fontSize = 12.sp) },
            placeholder = { Text(placeholder, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
            shape = RoundedCornerShape(12.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (hasSavedKey) "已加密存储：$savedMasked" else "仅存本机加密区，绝不进配置文件或日志",
                fontSize = 10.5.sp,
                fontFamily = if (hasSavedKey) FontFamily.Monospace else FontFamily.Default,
                color = if (hasSavedKey) AccentGreen else InkMuted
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
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "清除密钥",
                        tint = AccentRed,
                        modifier = Modifier.size(13.dp)
                    )
                    Text("清除", fontSize = 10.5.sp, color = AccentRed)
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
            .clip(RoundedCornerShape(12.dp))
            .background(CanvasGray)
            .border(1.dp, BorderGray, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
            Text(subtitle, fontSize = 11.sp, color = InkMuted, lineHeight = 15.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PureWhite,
                checkedTrackColor = BrandCharcoal
            )
        )
    }
}
