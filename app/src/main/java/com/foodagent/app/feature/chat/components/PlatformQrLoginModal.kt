package com.foodagent.app.feature.chat.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.foodagent.app.core.edge.IsolatedWebViewEngine
import com.foodagent.app.core.edge.PlatformQrLoginSession
import com.foodagent.app.core.edge.QrLoginStep
import com.foodagent.app.ui.theme.AccentAmber
import com.foodagent.app.ui.theme.AccentAmberSoft
import com.foodagent.app.ui.theme.AccentBlue
import com.foodagent.app.ui.theme.AccentBlueSoft
import com.foodagent.app.ui.theme.AccentRed
import com.foodagent.app.ui.theme.AccentRedSoft
import com.foodagent.app.ui.theme.CeladonCanvas
import com.foodagent.app.ui.theme.CeladonDeepInk
import com.foodagent.app.ui.theme.CeladonPrimary
import com.foodagent.app.ui.theme.CeladonSoft
import com.foodagent.app.ui.theme.CeladonSoftBorder
import com.foodagent.app.ui.theme.GlassBorder
import com.foodagent.app.ui.theme.GlassBorderSubtle
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.LocalAdaptiveScreenSpec
import com.foodagent.app.ui.theme.safeBottomDockPadding
import com.foodagent.app.ui.theme.safeHorizontalEdges
import com.foodagent.app.ui.theme.safeTopBarPadding

/**
 * Celadon Liquid Glass QR Code Login Modal for Xiaohongshu & Dianping.
 *
 * Keeps a `1280x960` desktop Chrome WebView maintained invisibly in the background so neither
 * platform treats the login page as a cramped mobile H5 page. Surfaces the real extracted QR code
 * directly in a clean modal with single-phone convenience (Save QR to Gallery + Launch App), and
 * only pops up the interactive WebView dialog on demand when manual verification is required.
 */
@Composable
fun PlatformQrLoginModal(
    session: PlatformQrLoginSession,
    onRefreshQr: () -> Unit,
    onSaveQrToGallery: () -> Unit,
    onOpenPlatformApp: () -> Unit,
    onOpenVerificationWebView: () -> Unit,
    onReloadVerificationWebView: () -> Unit,
    onFinishVerificationWebView: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    // If user explicitly opened the interactive verification WebView, host the EXACT SAME live WebView
    if (session.isVerificationWebViewOpen && session.activeWebView != null) {
        InteractiveVerificationWebViewDialog(
            platformLabel = session.platformLabel,
            subtitle = "验证完成后状态自动持久化并回到扫码页",
            reason = session.verificationReason ?: "可在下方桌面视图中完成滑块/安全验证或登录操作",
            currentUrl = session.currentPageUrl.ifBlank { session.challengeUrl.orEmpty() },
            bridgeIsolated = true,
            webView = session.activeWebView,
            primaryActionText = "我已完成验证，保存状态并返回",
            cancelActionText = "返回扫码弹窗",
            onPrimaryAction = onFinishVerificationWebView,
            onReload = onReloadVerificationWebView,
            onDismiss = onFinishVerificationWebView
        )
        return
    }

    val qrSpec = LocalAdaptiveScreenSpec.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .safeHorizontalEdges(spec = qrSpec)
                .clip(RoundedCornerShape(26.dp)),
            shape = RoundedCornerShape(26.dp),
            color = PureWhite.copy(alpha = 0.98f),
            border = BorderStroke(1.dp, CeladonSoftBorder),
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CeladonSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.QrCode2,
                                contentDescription = null,
                                tint = CeladonPrimary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "${session.platformLabel} 扫码登录",
                                fontSize = 17.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = InkPrimary
                            )
                            Text(
                                text = "PC 桌面通道 · 后台持久保活 · 零上传",
                                fontSize = 12.5.sp,
                                color = InkMuted
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "关闭",
                            tint = InkSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                // 2. 3-Step Indicator (aligned with food-agent QrLoginModal)
                val activeStepIndex = when (session.step) {
                    QrLoginStep.LOADING_QR, QrLoginStep.READY, QrLoginStep.EXPIRED -> 0
                    QrLoginStep.SCANNED, QrLoginStep.VERIFICATION_REQUIRED, QrLoginStep.FAILED -> 1
                    QrLoginStep.SUCCESS -> 2
                }
                QrStepIndicatorRow(activeIndex = activeStepIndex)

                // 3. Central QR Display Stage
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val isWarningStage = session.step == QrLoginStep.VERIFICATION_REQUIRED
                    val isErrorStage = session.step == QrLoginStep.FAILED
                    val frameBg = when {
                        isWarningStage -> AccentAmberSoft.copy(alpha = 0.72f)
                        isErrorStage -> AccentRedSoft.copy(alpha = 0.72f)
                        else -> PureWhite
                    }
                    val frameBorder = when {
                        isWarningStage -> AccentAmber.copy(alpha = 0.45f)
                        isErrorStage -> AccentRed.copy(alpha = 0.4f)
                        else -> CeladonSoftBorder
                    }

                    Box(
                        modifier = Modifier
                            .size(224.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(frameBg)
                            .border(1.5.dp, frameBorder, RoundedCornerShape(20.dp))
                            .padding(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        when (session.step) {
                            QrLoginStep.LOADING_QR -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(32.dp),
                                        strokeWidth = 3.dp,
                                        color = CeladonPrimary
                                    )
                                    Text(
                                        text = "正在获取 PC 桌面二维码…\n约需 2~5 秒",
                                        fontSize = 13.5.sp,
                                        color = InkSecondary,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 19.5.sp
                                    )
                                }
                            }

                            QrLoginStep.SUCCESS -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(CeladonSoft),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = null,
                                            tint = CeladonPrimary,
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }
                                    Text(
                                        text = "授权登录成功",
                                        fontSize = 16.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CeladonPrimary
                                    )
                                    Text(
                                        text = "已同步并持久化本机登录态",
                                        fontSize = 13.sp,
                                        color = InkSecondary
                                    )
                                }
                            }

                            QrLoginStep.VERIFICATION_REQUIRED -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        tint = AccentAmber,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = "需要手动安全验证",
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = InkPrimary
                                    )
                                    Text(
                                        text = "请点击下方按钮弹出验证窗口完成验证，完成后将自动保存状态",
                                        fontSize = 12.5.sp,
                                        color = InkSecondary,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 18.sp
                                    )
                                }
                            }

                            QrLoginStep.FAILED -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        tint = AccentRed,
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = "二维码获取失败",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AccentRed
                                    )
                                    FilledTonalButton(
                                        onClick = onRefreshQr,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = CeladonPrimary,
                                            contentColor = PureWhite
                                        )
                                    ) {
                                        Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("重新获取", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }

                            QrLoginStep.READY, QrLoginStep.SCANNED, QrLoginStep.EXPIRED -> {
                                val bmp = session.qrBitmap
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "${session.platformLabel}登录二维码",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                if (session.step == QrLoginStep.SCANNED) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(PureWhite.copy(alpha = 0.90f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.CheckCircle,
                                                contentDescription = null,
                                                tint = CeladonPrimary,
                                                modifier = Modifier.size(34.dp)
                                            )
                                            Text(
                                                text = "已扫码\n请在手机确认登录",
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = CeladonPrimary,
                                                textAlign = TextAlign.Center,
                                                lineHeight = 21.sp
                                            )
                                        }
                                    }
                                } else if (session.step == QrLoginStep.EXPIRED) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(PureWhite.copy(alpha = 0.92f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = "二维码已失效",
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = InkSecondary
                                            )
                                            FilledTonalButton(
                                                onClick = onRefreshQr,
                                                shape = RoundedCornerShape(12.dp),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                colors = ButtonDefaults.filledTonalButtonColors(
                                                    containerColor = CeladonPrimary,
                                                    contentColor = PureWhite
                                                )
                                            ) {
                                                Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("点击刷新", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Live Status Subtitle + Countdown
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = session.statusMessage,
                        fontSize = 13.5.sp,
                        color = if (session.step == QrLoginStep.SUCCESS) CeladonPrimary else InkSecondary,
                        fontWeight = if (session.step == QrLoginStep.SUCCESS) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        lineHeight = 19.5.sp
                    )
                    if (session.step == QrLoginStep.READY || session.step == QrLoginStep.SCANNED) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(CeladonCanvas)
                                .border(1.dp, GlassBorderSubtle, RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "二维码有效倒计时 ${session.remainingSeconds} 秒 · 扫码后自动同步",
                                fontSize = 12.sp,
                                color = InkMuted
                            )
                        }
                    }
                }

                // Gallery save confirmation toast banner
                session.savedToGalleryMessage?.let { savedMsg ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CeladonSoft)
                            .padding(horizontal = 11.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = savedMsg,
                            fontSize = 13.sp,
                            color = CeladonPrimary,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 19.5.sp
                        )
                    }
                }

                // 5. Challenge / Verification Link Card (when platform asks for slider / captcha / risk check)
                if (session.step == QrLoginStep.VERIFICATION_REQUIRED || !session.challengeUrl.isNullOrBlank()) {
                    val verifyUrl = session.challengeUrl.orEmpty().ifBlank { session.currentPageUrl }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(AccentAmberSoft.copy(alpha = 0.65f))
                            .border(1.dp, AccentAmber.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "安全验证链接（Challenge URL）",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary
                        )
                        if (verifyUrl.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(PureWhite.copy(alpha = 0.86f))
                                    .padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = verifyUrl,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = InkSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(CeladonCanvas)
                                        .clickable {
                                            copyTextToClipboard(context, "验证链接", verifyUrl)
                                            Toast.makeText(context, "已复制验证链接", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, null, tint = CeladonPrimary, modifier = Modifier.size(12.dp))
                                        Text("复制", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = CeladonPrimary)
                                    }
                                }
                            }
                        }
                        FilledTonalButton(
                            onClick = onOpenVerificationWebView,
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = CeladonPrimary,
                                contentColor = PureWhite
                            )
                        ) {
                            Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("打开验证窗口去验证", fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // 6. Single-Phone Convenience Buttons (Save QR to Gallery + Open XHS/Dianping App)
                if (session.step == QrLoginStep.READY || session.step == QrLoginStep.SCANNED) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onSaveQrToGallery,
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(13.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = CeladonPrimary,
                                contentColor = PureWhite
                            )
                        ) {
                            Icon(Icons.Outlined.Download, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("保存二维码", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenPlatformApp,
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(13.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = CeladonPrimary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "打开${session.platformLabel}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = InkPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                // 7. Utility Row (Refresh QR + On-demand Maintained WebView Popup)
                if (session.step != QrLoginStep.SUCCESS) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onRefreshQr)
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, null, tint = InkSecondary, modifier = Modifier.size(14.dp))
                            Text("刷新二维码", fontSize = 13.sp, color = InkSecondary, fontWeight = FontWeight.Medium)
                        }

                        if (session.activeWebView != null) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(CeladonCanvas)
                                    .border(1.dp, GlassBorderSubtle, RoundedCornerShape(10.dp))
                                    .clickable(onClick = onOpenVerificationWebView)
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.Language, null, tint = CeladonPrimary, modifier = Modifier.size(14.dp))
                                Text(
                                    text = "弹出验证 / 网页窗",
                                    fontSize = 13.sp,
                                    color = CeladonPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // 8. Privacy Assurance Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CeladonCanvas)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = CeladonPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "登录凭证仅存于本机 WebView 沙箱并自动持久化，绝不离开手机或发送给模型。",
                        fontSize = 12.sp,
                        color = InkMuted,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

/**
 * Reusable spacious on-demand Interactive Verification WebView Dialog.
 * Mounted ONLY when the user clicks 「打开验证窗口去验证」, hosting the EXACT SAME live
 * maintained `WebView` instance so cookies, fingerprint, and challenge state persist cleanly.
 */
@Composable
fun InteractiveVerificationWebViewDialog(
    platformLabel: String,
    subtitle: String,
    reason: String,
    currentUrl: String,
    bridgeIsolated: Boolean,
    webView: WebView,
    primaryActionText: String,
    cancelActionText: String,
    onPrimaryAction: () -> Unit,
    onReload: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    DisposableEffect(webView) {
        onDispose {
            IsolatedWebViewEngine.detachFromParent(webView)
        }
    }

    val dlgSpec = LocalAdaptiveScreenSpec.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .safeTopBarPadding()
                .safeBottomDockPadding()
                .safeHorizontalEdges(spec = dlgSpec)
                .clip(RoundedCornerShape(24.dp)),
            shape = RoundedCornerShape(24.dp),
            color = PureWhite,
            border = BorderStroke(1.dp, CeladonSoftBorder),
            shadowElevation = 14.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                                .clip(RoundedCornerShape(999.dp))
                                .background(CeladonDeepInk)
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "$platformLabel · 验证窗口",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (bridgeIsolated) AccentAmberSoft else CeladonSoft)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (bridgeIsolated) "验证域隔离" else "同实例保活",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (bridgeIsolated) AccentAmber else CeladonPrimary
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(onClick = onReload, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "刷新", tint = InkSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = InkSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Text(
                    text = reason.ifBlank { subtitle },
                    fontSize = 13.5.sp,
                    color = InkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // URL Strip + Copy
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(CeladonCanvas)
                        .border(1.dp, GlassBorder, RoundedCornerShape(11.dp))
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = currentUrl.ifBlank { "正在加载验证链接…" },
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (currentUrl.startsWith("https://")) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(PureWhite)
                                .clickable {
                                    copyTextToClipboard(context, "验证链接", currentUrl)
                                    Toast.makeText(context, "已复制验证链接", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text("复制", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = CeladonPrimary)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(AccentBlueSoft)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("支持双指缩放", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AccentBlue)
                    }
                }

                // Spacious Re-parented Same-Instance WebView (fills remaining vertical space!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
                        .background(PureWhite)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                IsolatedWebViewEngine.detachFromParent(webView)
                                addView(
                                    webView,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        },
                        update = { container ->
                            if (webView.parent !== container) {
                                IsolatedWebViewEngine.detachFromParent(webView)
                                container.removeAllViews()
                                container.addView(
                                    webView,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        }
                    )
                }

                // Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(13.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(cancelActionText, fontSize = 13.5.sp, color = InkSecondary, fontWeight = FontWeight.SemiBold)
                    }
                    FilledTonalButton(
                        onClick = onPrimaryAction,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = CeladonPrimary,
                            contentColor = PureWhite
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(primaryActionText, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun QrStepIndicatorRow(activeIndex: Int) {
    val steps = listOf("1. 手机扫码", "2. 确认授权", "3. 持久化生效")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CeladonCanvas)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEachIndexed { idx, label ->
            val reached = idx <= activeIndex
            val isCurrent = idx == activeIndex
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else if (reached) FontWeight.SemiBold else FontWeight.Normal,
                color = if (reached) CeladonPrimary else InkMuted
            )
            if (idx < steps.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(16.dp)
                        .height(1.5.dp)
                        .background(if (idx < activeIndex) CeladonPrimary else Color(0xFFD5E2DE))
                )
            }
        }
    }
}

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
