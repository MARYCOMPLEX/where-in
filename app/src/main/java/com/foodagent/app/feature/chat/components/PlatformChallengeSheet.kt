package com.foodagent.app.feature.chat.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foodagent.app.core.edge.ActiveWebViewChallenge
import com.foodagent.app.core.edge.PlatformQrLoginController
import com.foodagent.app.ui.theme.AccentAmber
import com.foodagent.app.ui.theme.AccentAmberSoft
import com.foodagent.app.ui.theme.AccentBlue
import com.foodagent.app.ui.theme.AccentBlueSoft
import com.foodagent.app.ui.theme.AccentRed
import com.foodagent.app.ui.theme.CeladonCanvas
import com.foodagent.app.ui.theme.CeladonDeepInk
import com.foodagent.app.ui.theme.CeladonPrimary
import com.foodagent.app.ui.theme.CeladonSoft
import com.foodagent.app.ui.theme.GlassBorder
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.LiquidGlassConfirmDialog
import com.foodagent.app.ui.theme.LocalAdaptiveScreenSpec
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.safeBottomDockPadding
import com.foodagent.app.ui.theme.safeHorizontalEdges

/**
 * Celadon Liquid Glass On-Demand Verification Gate for mid-research platform challenges.
 *
 * Instead of forcing a cramped raw WebView directly onto screen, presents a clean verification
 * card with the exact Challenge URL and a prominent 「打开验证窗口去验证」 CTA. Clicking it
 * pops up `InteractiveVerificationWebViewDialog` hosting the EXACT SAME live maintained `WebView`
 * instance so cookies, fingerprint, and verification tokens persist cleanly into background crawling.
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

    // Stage 1: Clean Card-First Verification Gate with Challenge URL + On-Demand WebView Trigger
    val spec = LocalAdaptiveScreenSpec.current
    ModalBottomSheet(
        onDismissRequest = handleRequestCancel,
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
                .safeHorizontalEdges(spec = spec)
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(CeladonDeepInk)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${challenge.platformLabel} · 需要手动验证",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = PureWhite
                    )
                }

                val (badgeBg, badgeFg, badgeLabel) = if (challenge.bridgeIsolated) {
                    Triple(AccentAmberSoft, AccentAmber, "验证域隔离 · 后台维护中")
                } else {
                    Triple(CeladonSoft, CeladonPrimary, "后台 WebView 已挂起等待")
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(badgeBg)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = badgeLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeFg
                    )
                }
            }

            Text(
                text = challenge.reason,
                fontSize = 15.5.sp,
                color = InkPrimary,
                fontWeight = FontWeight.Bold,
                lineHeight = 22.5.sp
            )

            Text(
                text = "当前采集任务已在后台暂停并保持原会话现场。点击下方按钮将弹出大尺寸验证窗口完成滑块/登录，验证成功后自动保存新 Cookie 状态并继续检索。",
                fontSize = 13.5.sp,
                color = InkSecondary,
                lineHeight = 21.sp
            )

            // Challenge URL Card + Copy
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(15.dp))
                    .background(CeladonCanvas)
                    .border(1.dp, GlassBorder, RoundedCornerShape(15.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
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
                            .clip(RoundedCornerShape(6.dp))
                            .background(AccentBlueSoft)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("零 Cookie 上传", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AccentBlue)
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
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(PureWhite)
                                .border(1.dp, GlassBorder, RoundedCornerShape(9.dp))
                                .clickable {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("验证链接", challenge.currentUrl))
                                    Toast.makeText(context, "已复制验证链接", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, null, tint = CeladonPrimary, modifier = Modifier.size(13.dp))
                                Text("复制", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = CeladonPrimary)
                            }
                        }
                    }
                }
            }

            // Primary On-Demand WebView Trigger
            FilledTonalButton(
                onClick = { showVerificationWebView = true },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = CeladonPrimary,
                    contentColor = PureWhite
                )
            ) {
                Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "打开验证窗口去验证",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // If this is a login challenge, also offer direct QR code login popup!
            if (isLoginPrompt && onSwitchToQrLogin != null) {
                OutlinedButton(
                    onClick = { onSwitchToQrLogin(challenge.platform) },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Outlined.QrCode2, contentDescription = null, tint = CeladonPrimary, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "弹窗二维码扫码登录（推荐）",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CeladonPrimary
                    )
                }
            }

            // Secondary Action Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = handleRequestCancel,
                    shape = RoundedCornerShape(13.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (challenge.isPreviewDemo) "关闭" else "跳过该平台",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AccentRed
                    )
                }
                OutlinedButton(
                    onClick = onContinue,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(13.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "我已完成验证，原地续跑",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkPrimary
                    )
                }
            }

            Text(
                text = "提示：点击「跳过该平台」将立即中止当前平台采集，并基于其他已核验数据源继续生成建议（绝不绕过安全验证）。",
                fontSize = 12.5.sp,
                color = InkMuted,
                lineHeight = 18.sp
            )

            Spacer(Modifier.height(6.dp))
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
