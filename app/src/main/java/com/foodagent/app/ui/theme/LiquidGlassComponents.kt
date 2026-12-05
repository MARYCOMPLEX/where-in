package com.foodagent.app.ui.theme

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.foodagent.app.core.external.ExternalAppLauncher
import dev.chrisbanes.haze.HazeState

/**
 * Optical Celadon Liquid Glass Card powered by real-time GPU Haze backdrop blur,
 * 120° directional specular rim, prismatic edge dispersion, and optional spring press feel.
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    cornerRadius: Dp = 22.dp,
    tier: LiquidGlassTier = LiquidGlassTier.RegularControl,
    hazeState: HazeState? = LocalAuroraHazeState.current,
    containerColor: Color = GlassSurface,
    borderColor: Color? = null,
    shadowElevation: Dp? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    LiquidGlassBox(
        modifier = modifier,
        tier = tier,
        cornerRadius = cornerRadius,
        hazeState = hazeState,
        customBorderColor = borderColor,
        shadowElevation = shadowElevation,
        onClick = onClick
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/**
 * Centered iOS 26 Liquid Glass confirmation dialog with native API 31+ behind-window blur
 * and elastic capsule buttons.
 */
@Composable
fun LiquidGlassConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    cancelText: String = "取消",
    isDestructive: Boolean = false,
    icon: ImageVector? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val accentBg = if (isDestructive) RoseSoft else MintSoft
    val accentFg = if (isDestructive) AccentRed else CeladonPrimary

    val spec = LocalAdaptiveScreenSpec.current
    LiquidGlassDialogHost(
        onDismissRequest = onDismiss,
        blurRadiusPx = 56,
        dimAmount = 0.36f
    ) {
        LiquidGlassBox(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .safeHorizontalEdges(spec = spec, extraHorizontal = 6.dp),
            tier = LiquidGlassTier.SheetFrost,
            cornerRadius = 30.dp,
            hazeState = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(accentBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentFg,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }

                Text(
                    text = title,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary,
                    lineHeight = 26.sp,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = message,
                    fontSize = 14.5.sp,
                    color = InkSecondary,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassPill(
                        text = cancelText,
                        tier = LiquidGlassTier.ClearCapsule,
                        hazeState = null,
                        textColor = InkSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        minHeight = 46.dp,
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss
                    )
                    if (isDestructive) {
                        LiquidGlassPill(
                            text = confirmText,
                            tier = LiquidGlassTier.RoseTint,
                            hazeState = null,
                            textColor = AccentRed,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 46.dp,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onDismiss()
                                onConfirm()
                            }
                        )
                    } else {
                        LiquidGlassPill(
                            text = confirmText,
                            tier = LiquidGlassTier.TintedCeladon,
                            hazeState = null,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 46.dp,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onDismiss()
                                onConfirm()
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Single action row inside [LiquidGlassActionSheet].
 */
data class GlassSheetAction(
    val title: String,
    val subtitle: String = "",
    val icon: ImageVector,
    val tint: Color = CeladonPrimary,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Bottom iOS 26 Liquid Glass Action Sheet (`36.dp` top corners, `SheetFrost` optical glass,
 * OS-level behind-window blur on Android 12+).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiquidGlassActionSheet(
    title: String,
    subtitle: String = "",
    actions: List<GlassSheetAction>,
    onDismiss: () -> Unit
) {
    val spec = LocalAdaptiveScreenSpec.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF0F7FBFA),
        scrimColor = Color(0x52081719),
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        dragHandle = { LiquidGlassSheetDragHandle() },
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        ApplyWindowBehindBlur(blurRadiusPx = 54, dimAmount = 0.34f)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .safeBottomDockPadding()
                .safeHorizontalEdges(spec = spec)
                .padding(top = 6.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 13.5.sp,
                        color = InkMuted,
                        lineHeight = 19.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                tier = LiquidGlassTier.RegularControl,
                hazeState = null
            ) {
                actions.forEachIndexed { idx, action ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .clickable {
                                onDismiss()
                                action.onClick()
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (action.isDestructive) RoseSoft else action.tint.copy(alpha = 0.14f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = action.icon,
                                contentDescription = null,
                                tint = if (action.isDestructive) AccentRed else action.tint,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = action.title,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (action.isDestructive) AccentRed else InkPrimary
                            )
                            if (action.subtitle.isNotBlank()) {
                                Text(
                                    text = action.subtitle,
                                    fontSize = 13.sp,
                                    color = InkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (idx < actions.lastIndex) {
                        HorizontalDivider(color = GlassBorderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }

            LiquidGlassPill(
                text = "取消",
                tier = LiquidGlassTier.ClearCapsule,
                hazeState = null,
                textColor = InkSecondary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                minHeight = 48.dp,
                modifier = Modifier.fillMaxWidth(),
                onClick = onDismiss
            )

            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * Navigation target passed to [NavigationActionSheet].
 */
data class NavigationTarget(
    val name: String,
    val address: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val originName: String = ""
)

@Composable
fun NavigationActionSheet(
    target: NavigationTarget,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val actions = listOf(
        GlassSheetAction(
            title = "高德驾车 / 打车导航",
            subtitle = "唤起高德地图规划最快车行路线",
            icon = Icons.Outlined.DirectionsCar,
            tint = CeladonPrimary,
            onClick = {
                ExternalAppLauncher.openAmapRoute(
                    context = context,
                    originName = target.originName,
                    destinationName = target.name,
                    destLat = target.lat,
                    destLng = target.lng,
                    mode = "car"
                )
            }
        ),
        GlassSheetAction(
            title = "高德步行导航",
            subtitle = "老街/商圈短距离步行为先",
            icon = Icons.AutoMirrored.Outlined.DirectionsWalk,
            tint = AccentBlue,
            onClick = {
                ExternalAppLauncher.openAmapRoute(
                    context = context,
                    originName = target.originName,
                    destinationName = target.name,
                    destLat = target.lat,
                    destLng = target.lng,
                    mode = "walk"
                )
            }
        ),
        GlassSheetAction(
            title = "在高德地图查看点位",
            subtitle = "仅落点定位，查看周边实景与街区",
            icon = Icons.Outlined.LocationOn,
            tint = AccentOrange,
            onClick = {
                ExternalAppLauncher.openAmapMarker(
                    context = context,
                    name = target.name,
                    lat = target.lat,
                    lng = target.lng,
                    address = target.address
                )
            }
        ),
        GlassSheetAction(
            title = "复制地址与名称",
            subtitle = target.address.ifBlank { target.name },
            icon = Icons.Outlined.ContentCopy,
            tint = InkSecondary,
            onClick = {
                val copyText = listOf(target.name, target.address)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(" · ")
                clipboard.setText(AnnotatedString(copyText))
                Toast.makeText(context, "已复制地址", Toast.LENGTH_SHORT).show()
            }
        )
    )

    LiquidGlassActionSheet(
        title = "前往「${target.name}」",
        subtitle = target.address.ifBlank { "选择高德导航方式或复制地址" },
        actions = actions,
        onDismiss = onDismiss
    )
}

/**
 * Multi-number phone action sheet (splits `;`, `,`, `、` separated shop phones).
 */
@Composable
fun PhoneDialActionSheet(
    shopName: String,
    rawTel: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val numbers = rawTel.split(";", "；", ",", "，", "、", "/")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

    val actions = buildList {
        numbers.forEach { phone ->
            add(
                GlassSheetAction(
                    title = "拨打 $phone",
                    subtitle = "调用系统拨号盘确认后拨出",
                    icon = Icons.Outlined.Call,
                    tint = CeladonPrimary,
                    onClick = { dialPhone(context, phone) }
                )
            )
        }
        if (numbers.isNotEmpty()) {
            add(
                GlassSheetAction(
                    title = if (numbers.size == 1) "复制电话号码" else "复制全部号码",
                    subtitle = numbers.joinToString(" / "),
                    icon = Icons.Outlined.ContentCopy,
                    tint = InkSecondary,
                    onClick = {
                        clipboard.setText(AnnotatedString(numbers.joinToString(" / ")))
                        Toast.makeText(context, "已复制号码", Toast.LENGTH_SHORT).show()
                    }
                )
            )
        }
    }

    if (actions.isEmpty()) {
        onDismiss()
        return
    }

    LiquidGlassActionSheet(
        title = "联系「$shopName」",
        subtitle = "核对当日排号或营业状态",
        actions = actions,
        onDismiss = onDismiss
    )
}

private fun dialPhone(context: Context, phone: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "无法打开拨号盘", Toast.LENGTH_SHORT).show()
    }
}

/**
 * External platform jump confirmation sheet (Dianping / XHS / Ctrip).
 */
data class ExternalJumpRequest(
    val platformLabel: String,
    val targetName: String,
    val description: String,
    val accent: Color,
    val onProceed: () -> Unit
)

@Composable
fun ExternalJumpActionSheet(
    request: ExternalJumpRequest,
    onDismiss: () -> Unit
) {
    LiquidGlassActionSheet(
        title = "即将前往${request.platformLabel}",
        subtitle = request.description,
        actions = listOf(
            GlassSheetAction(
                title = "打开${request.platformLabel}查看「${request.targetName.take(14)}」",
                subtitle = "优先拉起本机 App，未安装时自动打开移动网页",
                icon = Icons.AutoMirrored.Outlined.OpenInNew,
                tint = request.accent,
                onClick = request.onProceed
            )
        ),
        onDismiss = onDismiss
    )
}

/**
 * Screen 12 · 脱敏调试与诊断日志 (`DiagnosticLogViewerDialog`)
 * 1:1 Figma iOS 26 Liquid Glass `SheetFrost` modal with circular glass Close orb,
 * 6 dark/clear glass filter pills, frosted monospace log viewport, and dual capsule CTAs.
 */
@Composable
fun DiagnosticLogViewerDialog(
    logText: String,
    onDismiss: () -> Unit,
    onLoadFilteredLog: ((filterKey: String) -> String)? = null,
    onShareFullBundle: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var activeFilter by remember { mutableStateOf(if (onLoadFilteredLog != null) "ALL" else "REPORT") }
    var displayedText by remember(logText) { mutableStateOf(logText) }

    val filterChips = listOf(
        "ALL" to "全部事件",
        "WEBVIEW" to "WebView",
        "TOOL" to "工具",
        "LLM" to "LLM/组装",
        "ERROR" to "仅告警/错误",
        "REPORT" to "轮次摘要"
    )

    val spec = LocalAdaptiveScreenSpec.current
    LiquidGlassDialogHost(
        onDismissRequest = onDismiss,
        blurRadiusPx = 56,
        dimAmount = 0.38f
    ) {
        LiquidGlassBox(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .safeHorizontalEdges(spec = spec),
            tier = LiquidGlassTier.SheetFrost,
            cornerRadius = 30.dp,
            hazeState = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "脱敏调试与诊断日志",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary
                        )
                        Text(
                            text = "所有 API Key、Cookie 与令牌均已自动脱敏",
                            fontSize = 12.5.sp,
                            color = InkMuted
                        )
                    }
                    LiquidGlassOrb(
                        icon = Icons.Outlined.Close,
                        contentDescription = "关闭",
                        onClick = onDismiss,
                        size = 38.dp,
                        iconSize = 18.dp,
                        tier = LiquidGlassTier.ClearCapsule,
                        hazeState = null
                    )
                }

                if (onLoadFilteredLog != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        filterChips.forEach { (key, label) ->
                            val selected = activeFilter == key
                            LiquidGlassPill(
                                text = label,
                                tier = if (selected) LiquidGlassTier.DarkOverlay else LiquidGlassTier.ClearCapsule,
                                hazeState = null,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                minHeight = 34.dp,
                                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
                                onClick = {
                                    activeFilter = key
                                    displayedText = onLoadFilteredLog(key)
                                }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 160.dp, max = 400.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xEBF2F8F7))
                        .border(1.dp, CeladonPrimary.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp)
                ) {
                    Text(
                        text = displayedText.ifBlank { "暂无可展示的诊断或调试日志。" },
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF1D3739),
                        lineHeight = 19.sp
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassPill(
                        text = "复制当前",
                        leadingIcon = Icons.Outlined.ContentCopy,
                        tier = LiquidGlassTier.ClearCapsule,
                        hazeState = null,
                        textColor = InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        minHeight = 46.dp,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            clipboard.setText(AnnotatedString(displayedText))
                            Toast.makeText(context, "已复制当前脱敏日志", Toast.LENGTH_SHORT).show()
                        }
                    )
                    if (onShareFullBundle != null) {
                        LiquidGlassPill(
                            text = "导出分享全量包",
                            leadingIcon = Icons.Outlined.Share,
                            tier = LiquidGlassTier.TintedCeladon,
                            hazeState = null,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 46.dp,
                            modifier = Modifier.weight(1.35f),
                            onClick = {
                                onShareFullBundle()
                                onDismiss()
                            }
                        )
                    } else {
                        LiquidGlassPill(
                            text = "完成",
                            tier = LiquidGlassTier.TintedCeladon,
                            hazeState = null,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 46.dp,
                            modifier = Modifier.weight(1f),
                            onClick = onDismiss
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating dark-glass Undo snackbar with real GPU backdrop blur (`LocalChromeHazeState`)
 * and Celadon capsule undo action.
 */
@Composable
fun LiquidGlassUndoBar(
    message: String,
    actionLabel: String?,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalAdaptiveScreenSpec.current
    LiquidGlassBox(
        modifier = modifier
            .fillMaxWidth()
            .safeHorizontalEdges(spec = spec),
        tier = LiquidGlassTier.DarkOverlay,
        cornerRadius = 22.dp,
        hazeState = LocalChromeHazeState.current,
        customBorderColor = CeladonPrimary.copy(alpha = 0.45f),
        onClick = onDismiss
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = message,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = PureWhite,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!actionLabel.isNullOrBlank()) {
                Spacer(Modifier.width(12.dp))
                LiquidGlassPill(
                    text = actionLabel,
                    tier = LiquidGlassTier.TintedCeladon,
                    hazeState = null,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 34.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    onClick = onAction
                )
            }
        }
    }
}
