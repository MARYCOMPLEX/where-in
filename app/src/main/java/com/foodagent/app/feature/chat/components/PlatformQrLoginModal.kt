package com.foodagent.app.feature.chat.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import com.foodagent.app.ui.theme.AccentBlue
import com.foodagent.app.ui.theme.AccentRed
import com.foodagent.app.ui.theme.AmberInk
import com.foodagent.app.ui.theme.ApplyWindowBehindBlur
import com.foodagent.app.ui.theme.CeladonPrimary
import com.foodagent.app.ui.theme.CeladonSoft
import com.foodagent.app.ui.theme.CeladonSoftBorder
import com.foodagent.app.ui.theme.GlassBorder
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.LiquidGlassBox
import com.foodagent.app.ui.theme.LiquidGlassOrb
import com.foodagent.app.ui.theme.LiquidGlassPill
import com.foodagent.app.ui.theme.LiquidGlassTier
import com.foodagent.app.ui.theme.LocalAdaptiveScreenSpec
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.RosePrimary
import com.foodagent.app.ui.theme.safeBottomDockPadding
import com.foodagent.app.ui.theme.safeHorizontalEdges
import com.foodagent.app.ui.theme.safeTopBarPadding

/**
 * iOS 26 Celadon Liquid Glass QR Code Login Modal (Figma Screen 13) for Xiaohongshu & Dianping.
 *
 * Keeps a `1280x960` desktop Chrome WebView maintained invisibly in the background so neither
 * platform treats the login page as a cramped mobile H5 page. Surfaces the real extracted QR code
 * directly inside an elevated optical SheetFrost modal with API 31+ behind-window blur, 3-step
 * Liquid Glass capsules, single-phone convenience actions, and on-demand verification WebView.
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
            primaryActionText = "已完成验证，保存并续跑",
            cancelActionText = "收起窗口",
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
        ApplyWindowBehindBlur(blurRadiusPx = 56, dimAmount = 0.36f)

        LiquidGlassBox(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .safeHorizontalEdges(spec = qrSpec),
            tier = LiquidGlassTier.SheetFrost,
            cornerRadius = 30.dp,
            hazeState = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Figma Screen 13 Header: Dark platform badge + Mint persistence badge + Close orb
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        LiquidGlassPill(
                            text = "${session.platformLabel} · 桌面登录与验证",
                            tier = LiquidGlassTier.DarkOverlay,
                            hazeState = null,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 32.dp,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                            shadowElevation = 3.dp
                        )
                        LiquidGlassPill(
                            text = "同实例保活 · 零上传",
                            tier = LiquidGlassTier.MintTint,
                            hazeState = null,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            minHeight = 30.dp,
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                            shadowElevation = 1.dp
                        )
                    }
                    LiquidGlassOrb(
                        icon = Icons.Outlined.Close,
                        contentDescription = "关闭",
                        onClick = onDismiss,
                        size = 36.dp,
                        iconSize = 18.dp,
                        tier = LiquidGlassTier.ClearCapsule,
                        hazeState = null
                    )
                }

                // 2. 3-Step Liquid Glass Capsule Row (Figma Screen 13 exact pills)
                val activeStepIndex = when (session.step) {
                    QrLoginStep.LOADING_QR, QrLoginStep.READY, QrLoginStep.EXPIRED -> 0
                    QrLoginStep.SCANNED, QrLoginStep.VERIFICATION_REQUIRED, QrLoginStep.FAILED -> 1
                    QrLoginStep.SUCCESS -> 2
                }
                QrStepIndicatorRow(activeIndex = activeStepIndex)

                // 3. Frosted URL / Channel Strip (matching Screen 13 URL pill + Mint copy button)
                val activeUrlDisplay = session.challengeUrl.orEmpty()
                    .ifBlank { session.currentPageUrl }
                if (activeUrlDisplay.isNotBlank()) {
                    LiquidGlassBox(
                        modifier = Modifier.fillMaxWidth(),
                        tier = LiquidGlassTier.ClearCapsule,
                        cornerRadius = 14.dp,
                        hazeState = null,
                        shadowElevation = 2.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = activeUrlDisplay,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = InkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            LiquidGlassPill(
                                text = "复制",
                                tier = LiquidGlassTier.MintTint,
                                hazeState = null,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                minHeight = 26.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 3.dp),
                                shadowElevation = 1.dp,
                                onClick = {
                                    copyTextToClipboard(context, "验证链接", activeUrlDisplay)
                                    Toast.makeText(context, "已复制验证链接", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }

                // 4. Elevated Central Liquid Glass QR Display Stage
                val isWarningStage = session.step == QrLoginStep.VERIFICATION_REQUIRED
                val isErrorStage = session.step == QrLoginStep.FAILED
                val stageTier = when {
                    isWarningStage -> LiquidGlassTier.AmberTint
                    isErrorStage -> LiquidGlassTier.RoseTint
                    else -> LiquidGlassTier.RegularControl
                }

                LiquidGlassBox(
                    modifier = Modifier.fillMaxWidth(),
                    tier = stageTier,
                    cornerRadius = 24.dp,
                    hazeState = null,
                    shadowElevation = 4.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "PC 桌面通道扫码登录（防手机 UA 拦截）",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary,
                            textAlign = TextAlign.Center
                        )

                        // Pure-white high-contrast QR container for guaranteed camera readability
                        val frameBorder = when {
                            isWarningStage -> AccentAmber.copy(alpha = 0.45f)
                            isErrorStage -> AccentRed.copy(alpha = 0.4f)
                            else -> CeladonSoftBorder
                        }
                        Box(
                            modifier = Modifier
                                .size(220.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(PureWhite)
                                .border(1.5.dp, frameBorder, RoundedCornerShape(22.dp))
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
                                            tint = AmberInk,
                                            modifier = Modifier.size(36.dp)
                                        )
                                        Text(
                                            text = "需要手动安全验证",
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = InkPrimary
                                        )
                                        Text(
                                            text = "请点击下方「弹出验证窗」完成滑块或安全验证，完成后自动保存状态",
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
                                            tint = RosePrimary,
                                            modifier = Modifier.size(34.dp)
                                        )
                                        Text(
                                            text = "二维码获取失败",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = RosePrimary
                                        )
                                        LiquidGlassPill(
                                            text = "重新获取",
                                            leadingIcon = Icons.Outlined.Refresh,
                                            tier = LiquidGlassTier.TintedCeladon,
                                            hazeState = null,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            minHeight = 34.dp,
                                            onClick = onRefreshQr
                                        )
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
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(PureWhite.copy(alpha = 0.92f)),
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
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(PureWhite.copy(alpha = 0.93f)),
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
                                                LiquidGlassPill(
                                                    text = "点击刷新",
                                                    leadingIcon = Icons.Outlined.Refresh,
                                                    tier = LiquidGlassTier.TintedCeladon,
                                                    hazeState = null,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    minHeight = 34.dp,
                                                    onClick = onRefreshQr
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Status subtitle & live countdown capsule
                        Text(
                            text = session.statusMessage,
                            fontSize = 13.sp,
                            color = if (session.step == QrLoginStep.SUCCESS) CeladonPrimary else InkSecondary,
                            fontWeight = if (session.step == QrLoginStep.SUCCESS) FontWeight.SemiBold else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                            lineHeight = 19.sp
                        )
                        if (session.step == QrLoginStep.READY || session.step == QrLoginStep.SCANNED) {
                            LiquidGlassPill(
                                text = "有效倒计时 ${session.remainingSeconds} 秒 · 扫码后自动同步",
                                tier = LiquidGlassTier.ClearCapsule,
                                hazeState = null,
                                textColor = InkMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                minHeight = 28.dp,
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
                                shadowElevation = 1.dp
                            )
                        }
                    }
                }

                // Gallery save confirmation toast banner
                session.savedToGalleryMessage?.let { savedMsg ->
                    LiquidGlassBox(
                        modifier = Modifier.fillMaxWidth(),
                        tier = LiquidGlassTier.MintTint,
                        cornerRadius = 14.dp,
                        hazeState = null,
                        shadowElevation = 2.dp
                    ) {
                        Text(
                            text = savedMsg,
                            fontSize = 13.sp,
                            color = CeladonPrimary,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 19.5.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }

                // 5. Challenge / Verification Link CTA Card (when platform asks for slider / captcha / risk check)
                if (session.step == QrLoginStep.VERIFICATION_REQUIRED || !session.challengeUrl.isNullOrBlank()) {
                    val verifyUrl = session.challengeUrl.orEmpty().ifBlank { session.currentPageUrl }
                    LiquidGlassBox(
                        modifier = Modifier.fillMaxWidth(),
                        tier = LiquidGlassTier.AmberTint,
                        cornerRadius = 18.dp,
                        hazeState = null,
                        shadowElevation = 3.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "安全验证链接（Challenge URL）",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = AmberInk
                            )
                            if (verifyUrl.isNotBlank()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(PureWhite.copy(alpha = 0.88f))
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
                                    LiquidGlassPill(
                                        text = "复制",
                                        leadingIcon = Icons.Outlined.ContentCopy,
                                        tier = LiquidGlassTier.MintTint,
                                        hazeState = null,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        minHeight = 28.dp,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        shadowElevation = 1.dp,
                                        onClick = {
                                            copyTextToClipboard(context, "验证链接", verifyUrl)
                                            Toast.makeText(context, "已复制验证链接", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            }
                            LiquidGlassPill(
                                text = "打开验证窗口去验证",
                                leadingIcon = Icons.Outlined.Language,
                                tier = LiquidGlassTier.TintedCeladon,
                                hazeState = null,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                minHeight = 46.dp,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onOpenVerificationWebView
                            )
                        }
                    }
                }

                // 6. Figma Screen 13 Action Pill Rows (Save QR / Refresh QR / Open Verification Window / Open App)
                if (session.step != QrLoginStep.SUCCESS) {
                    val showQrSave = session.step == QrLoginStep.READY || session.step == QrLoginStep.SCANNED
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (showQrSave) {
                            LiquidGlassPill(
                                text = "保存二维码",
                                leadingIcon = Icons.Outlined.Download,
                                tier = LiquidGlassTier.ClearCapsule,
                                hazeState = null,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                minHeight = 42.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f),
                                onClick = onSaveQrToGallery
                            )
                        }
                        LiquidGlassPill(
                            text = "刷新二维码",
                            leadingIcon = Icons.Outlined.Refresh,
                            tier = LiquidGlassTier.ClearCapsule,
                            hazeState = null,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            minHeight = 42.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f),
                            onClick = onRefreshQr
                        )
                        if (session.activeWebView != null) {
                            LiquidGlassPill(
                                text = "弹出验证窗",
                                tier = LiquidGlassTier.AmberTint,
                                hazeState = null,
                                textColor = AmberInk,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                minHeight = 42.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f),
                                onClick = onOpenVerificationWebView
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiquidGlassPill(
                            text = "收起窗口",
                            tier = LiquidGlassTier.ClearCapsule,
                            hazeState = null,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            minHeight = 46.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            onClick = onDismiss
                        )
                        LiquidGlassPill(
                            text = if (showQrSave) "打开${session.platformLabel}去扫码" else "打开验证窗口",
                            leadingIcon = if (showQrSave) Icons.AutoMirrored.Outlined.OpenInNew else Icons.Outlined.Language,
                            tier = LiquidGlassTier.TintedCeladon,
                            hazeState = null,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 46.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f),
                            onClick = if (showQrSave) onOpenPlatformApp else onOpenVerificationWebView
                        )
                    }
                } else {
                    LiquidGlassPill(
                        text = "已完成授权，返回使用",
                        tier = LiquidGlassTier.TintedCeladon,
                        hazeState = null,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        minHeight = 46.dp,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onDismiss
                    )
                }

                // 7. Privacy Assurance Bar
                LiquidGlassBox(
                    modifier = Modifier.fillMaxWidth(),
                    tier = LiquidGlassTier.ClearCapsule,
                    cornerRadius = 14.dp,
                    hazeState = null,
                    shadowElevation = 1.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 11.dp, vertical = 8.dp),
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
                            lineHeight = 17.5.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Reusable spacious on-demand iOS 26 Liquid Glass Interactive Verification WebView Dialog.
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
        ApplyWindowBehindBlur(blurRadiusPx = 56, dimAmount = 0.36f)

        LiquidGlassBox(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .safeTopBarPadding()
                .safeBottomDockPadding()
                .safeHorizontalEdges(spec = dlgSpec),
            tier = LiquidGlassTier.SheetFrost,
            cornerRadius = 30.dp,
            hazeState = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        LiquidGlassPill(
                            text = "$platformLabel · 验证窗口",
                            tier = LiquidGlassTier.DarkOverlay,
                            hazeState = null,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            minHeight = 32.dp,
                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
                            shadowElevation = 2.dp
                        )
                        LiquidGlassPill(
                            text = if (bridgeIsolated) "验证域隔离" else "同实例保活",
                            tier = if (bridgeIsolated) LiquidGlassTier.AmberTint else LiquidGlassTier.MintTint,
                            hazeState = null,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            minHeight = 30.dp,
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                            shadowElevation = 1.dp
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LiquidGlassOrb(
                            icon = Icons.Outlined.Refresh,
                            contentDescription = "刷新",
                            onClick = onReload,
                            size = 34.dp,
                            iconSize = 17.dp,
                            tier = LiquidGlassTier.ClearCapsule,
                            hazeState = null
                        )
                        LiquidGlassOrb(
                            icon = Icons.Outlined.Close,
                            contentDescription = "关闭",
                            onClick = onDismiss,
                            size = 34.dp,
                            iconSize = 17.dp,
                            tier = LiquidGlassTier.ClearCapsule,
                            hazeState = null
                        )
                    }
                }

                Text(
                    text = reason.ifBlank { subtitle },
                    fontSize = 13.5.sp,
                    color = InkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Frosted URL Strip + Mint Copy + Pinch-Zoom Badge
                LiquidGlassBox(
                    modifier = Modifier.fillMaxWidth(),
                    tier = LiquidGlassTier.ClearCapsule,
                    cornerRadius = 13.dp,
                    hazeState = null,
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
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
                            LiquidGlassPill(
                                text = "复制",
                                tier = LiquidGlassTier.MintTint,
                                hazeState = null,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                minHeight = 26.dp,
                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
                                shadowElevation = 1.dp,
                                onClick = {
                                    copyTextToClipboard(context, "验证链接", currentUrl)
                                    Toast.makeText(context, "已复制验证链接", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(AccentBlue.copy(alpha = 0.12f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text("支持双指缩放", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AccentBlue)
                        }
                    }
                }

                // Spacious Re-parented Same-Instance WebView (fills remaining vertical space!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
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

                // Liquid Glass Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassPill(
                        text = cancelActionText,
                        tier = LiquidGlassTier.ClearCapsule,
                        hazeState = null,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        minHeight = 46.dp,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        onClick = onDismiss
                    )
                    LiquidGlassPill(
                        text = primaryActionText,
                        tier = LiquidGlassTier.TintedCeladon,
                        hazeState = null,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        minHeight = 46.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                        onClick = onPrimaryAction
                    )
                }
            }
        }
    }
}

@Composable
private fun QrStepIndicatorRow(activeIndex: Int) {
    val steps = listOf("1. 手机扫码", "2. 确认授权", "3. 持久化生效")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEachIndexed { idx, label ->
            val isCurrent = idx == activeIndex
            val reached = idx < activeIndex
            val tier = when {
                isCurrent -> LiquidGlassTier.TintedCeladon
                reached -> LiquidGlassTier.MintTint
                else -> LiquidGlassTier.ClearCapsule
            }
            LiquidGlassPill(
                text = label,
                tier = tier,
                hazeState = null,
                textColor = when {
                    isCurrent -> PureWhite
                    reached -> CeladonPrimary
                    else -> InkPrimary
                },
                fontSize = 12.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                minHeight = 32.dp,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
                shadowElevation = if (isCurrent) 4.dp else 1.dp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
