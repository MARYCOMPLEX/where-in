package com.foodagent.app.feature.chat.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foodagent.app.core.edge.ActiveWebViewChallenge
import com.foodagent.app.core.edge.PlatformQrLoginController
import com.foodagent.app.ui.theme.AccentBlue
import com.foodagent.app.ui.theme.AccentBlueSoft
import com.foodagent.app.ui.theme.ApplyWindowBehindBlur
import com.foodagent.app.ui.theme.CeladonPrimary
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.LiquidGlassBox
import com.foodagent.app.ui.theme.LiquidGlassConfirmDialog
import com.foodagent.app.ui.theme.LiquidGlassPill
import com.foodagent.app.ui.theme.LiquidGlassSheetDragHandle
import com.foodagent.app.ui.theme.LiquidGlassTier
import com.foodagent.app.ui.theme.LocalAdaptiveScreenSpec
import com.foodagent.app.ui.theme.RosePrimary
import com.foodagent.app.ui.theme.safeBottomDockPadding
import com.foodagent.app.ui.theme.safeHorizontalEdges

/**
 * iOS 26 Celadon Liquid Glass On-Demand Verification Gate for mid-research platform challenges.
 *
 * Instead of forcing a cramped raw WebView directly onto screen, presents a clean SheetFrost
 * verification sheet with API 31+ behind-window blur, the exact Challenge URL, and a prominent
 * 「打开验证窗口去验证」 CTA. Clicking it pops up `InteractiveVerificationWebViewDialog` hosting the
 * EXACT SAME live maintained `WebView` instance so cookies and verification tokens persist cleanly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlatformChallengeSheet(
    challenge: ActiveWebViewChallenge,
    onContinue: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onSwitchToQrLogin: ((platform: String) -> Unit)? = null
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showVerificationWebView by remember(challenge.callId) { mutableStateOf(false) }
    var showCancelConfirm by remember { mutableStateOf(false) }

    val isLoginPrompt = remember(challenge.reason, challenge.currentUrl) {
        PlatformQrLoginController.isLoginChallenge(challenge.reason, challenge.currentUrl)
    }

    val handleRequestCancel = {
        if (challenge.isPreviewDemo) {
            onCancel()
        } else {
            showCancelConfirm = true
        }
    }

    // Stage 2: Spacious on-demand interactive WebView modal (opened ONLY when user clicks 「去验证」)
    if (showVerificationWebView) {
        InteractiveVerificationWebViewDialog(
            platformLabel = challenge.platformLabel,
            subtitle = "同实例保活验证窗口，完成后自动持久化新状态并续跑",
            reason = challenge.reason,
            currentUrl = challenge.currentUrl,
            bridgeIsolated = challenge.bridgeIsolated,
            webView = challenge.webView,
            primaryActionText = if (challenge.isPreviewDemo) "完成并保存状态" else "已完成验证，保存并续跑",
            cancelActionText = "收起窗口",
            onPrimaryAction = {
                showVerificationWebView = false
                onContinue()
            },
            onReload = onRetry,
            onDismiss = { showVerificationWebView = false }
        )
        return
    }

    // Stage 1: iOS 26 SheetFrost Card-First Verification Gate
    val spec = LocalAdaptiveScreenSpec.current
    ModalBottomSheet(
        onDismissRequest = handleRequestCancel,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        scrimColor = Color(0x5209181A),
        dragHandle = null
    ) {
        ApplyWindowBehindBlur(blurRadiusPx = 56, dimAmount = 0.34f)

        LiquidGlassBox(
            modifier = Modifier.fillMaxWidth(),
            tier = LiquidGlassTier.SheetFrost,
            cornerRadius = 36.dp,
            hazeState = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .safeBottomDockPadding()
                    .safeHorizontalEdges(spec = spec)
                    .padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    LiquidGlassSheetDragHandle()
                }

                // Header badges (DarkOverlay + Amber/Mint)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassPill(
                        text = "${challenge.platformLabel} · 需要手动验证",
                        tier = LiquidGlassTier.DarkOverlay,
                        hazeState = null,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        minHeight = 32.dp,
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
                        shadowElevation = 2.dp
                    )
                    LiquidGlassPill(
                        text = if (challenge.bridgeIsolated) "验证域隔离 · 后台维护中" else "后台 WebView 已挂起等待",
                        tier = if (challenge.bridgeIsolated) LiquidGlassTier.AmberTint else LiquidGlassTier.MintTint,
                        hazeState = null,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        minHeight = 30.dp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shadowElevation = 1.dp
                    )
                }

                Text(
                    text = challenge.reason,
                    fontSize = 16.sp,
                    color = InkPrimary,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 23.sp
                )

                Text(
                    text = "当前采集任务已在后台暂停并保持原会话现场。点击下方按钮将弹出大尺寸验证窗口完成滑块/登录，验证成功后自动保存新 Cookie 状态并继续检索。",
                    fontSize = 13.5.sp,
                    color = InkSecondary,
                    lineHeight = 21.sp
                )

                // Frosted Challenge URL Card + Mint Copy Pill
                LiquidGlassBox(
                    modifier = Modifier.fillMaxWidth(),
                    tier = LiquidGlassTier.ClearCapsule,
                    cornerRadius = 18.dp,
                    hazeState = null,
                    shadowElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "平台验证链接（Challenge URL）",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = InkPrimary
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(AccentBlueSoft)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text("零 Cookie 上传", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = AccentBlue)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = challenge.currentUrl.ifBlank { "等待加载验证链接…" },
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = InkSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (challenge.currentUrl.startsWith("https://")) {
                                LiquidGlassPill(
                                    text = "复制",
                                    leadingIcon = Icons.Outlined.ContentCopy,
                                    tier = LiquidGlassTier.MintTint,
                                    hazeState = null,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    minHeight = 30.dp,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                    shadowElevation = 1.dp,
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("验证链接", challenge.currentUrl))
                                        Toast.makeText(context, "已复制验证链接", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        }
                    }
                }

                // Primary Tinted Celadon On-Demand WebView Trigger
                LiquidGlassPill(
                    text = "打开验证窗口去验证",
                    leadingIcon = Icons.Outlined.Language,
                    tier = LiquidGlassTier.TintedCeladon,
                    hazeState = null,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    minHeight = 48.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showVerificationWebView = true }
                )

                // If this is a login challenge, also offer direct QR code login popup!
                if (isLoginPrompt && onSwitchToQrLogin != null) {
                    LiquidGlassPill(
                        text = "弹窗二维码扫码登录（推荐）",
                        leadingIcon = Icons.Outlined.QrCode2,
                        tier = LiquidGlassTier.MintTint,
                        hazeState = null,
                        textColor = CeladonPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        minHeight = 44.dp,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSwitchToQrLogin(challenge.platform) }
                    )
                }

                // Secondary Liquid Glass Action Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassPill(
                        text = if (challenge.isPreviewDemo) "关闭" else "跳过该平台",
                        tier = LiquidGlassTier.RoseTint,
                        hazeState = null,
                        textColor = RosePrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        minHeight = 44.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        onClick = handleRequestCancel
                    )
                    LiquidGlassPill(
                        text = "我已完成验证，原地续跑",
                        tier = LiquidGlassTier.ClearCapsule,
                        hazeState = null,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        minHeight = 44.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                        onClick = onContinue
                    )
                }

                Text(
                    text = "提示：点击「跳过该平台」将立即中止当前平台采集，并基于其他已核验数据源继续生成建议（绝不绕过安全验证）。",
                    fontSize = 12.5.sp,
                    color = InkMuted,
                    lineHeight = 18.sp
                )

                Spacer(Modifier.height(4.dp))
            }
        }
    }

    if (showCancelConfirm) {
        LiquidGlassConfirmDialog(
            title = "中止${challenge.platformLabel}安全验证？",
            message = "取消后将立即跳过该平台本轮采集，Agent 会基于其他已核验数据源继续完成建议，绝不绕过验证。",
            confirmText = "确认跳过",
            cancelText = "继续验证",
            isDestructive = true,
            icon = Icons.Outlined.WarningAmber,
            onConfirm = onCancel,
            onDismiss = { showCancelConfirm = false }
        )
    }
}
