package com.foodagent.app.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.foodagent.app.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// =============================================================================
// V04 · 江南水墨晕染 (Jiangnan Ink Bloom) Launch Experience
// Warm Xuan-paper (#F7F4EC) seamlessly matches Android 12+ windowSplashScreenBackground,
// blooming layered Celadon watercolor ink, Jiangnan mountain mist, vertical Songti
// calligraphy "食途", and a crisp vermilion cinnabar seal "味" before dissolving cleanly
// into the live Celadon Liquid Glass workspace underneath.
// =============================================================================

internal val XuanPaperBase = Color(0xFFF7F4EC)
internal val XuanPaperWarmTop = Color(0xFFFAF7F0)
internal val XuanPaperMistBottom = Color(0xFFEDF3EE)

private val JiangnanInkDeep = Color(0xFF0B1F22)
private val JiangnanInkWashDark = Color(0xFF147066)
private val JiangnanInkWashCore = Color(0xFF0F8B7D)
private val JiangnanInkWashAqua = Color(0xFF289689)
private val JiangnanPaperMist = Color(0xFFC7DBD1)

private val CinnabarSealTop = Color(0xFFD25136)
private val CinnabarSealBottom = Color(0xFFB93F27)
private val CinnabarSealIvory = Color(0xFFFAF5EB)

private val JiangnanSubtitleInk = Color(0xFF244245)
private val JiangnanBrandMuted = Color(0xFF6B7570)

private val InkFluidEasing = CubicBezierEasing(0.16f, 1f, 0.30f, 1f)
private val SoftDecelEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val VeilExitEasing = CubicBezierEasing(0.40f, 0f, 0.20f, 1f)

private val JiangnanSerifFamily: FontFamily by lazy {
    FontFamily(
        Font(resId = R.font.noto_serif_sc_splash_medium, weight = FontWeight.Medium),
        Font(resId = R.font.noto_serif_sc_splash_bold, weight = FontWeight.Bold)
    )
}

private val JiangnanItalicSerifFamily: FontFamily by lazy {
    FontFamily(
        Font(
            resId = R.font.noto_serif_splash_italic,
            weight = FontWeight.Normal,
            style = FontStyle.Italic
        )
    )
}

private data class PaperFiberSpec(
    val xFrac: Float,
    val yFrac: Float,
    val dxFrac: Float,
    val dyFrac: Float,
    val alpha: Float,
    val isDark: Boolean
)

/**
 * Full-bleed edge-to-edge launch animation overlay (V04 · 江南水墨晕染).
 * Renders purely inside the main Activity (no raw Dialog window) while the real workspace
 * initializes underneath, then dissolves smoothly once the choreography finishes or on tap.
 */
@Composable
fun JiangnanInkSplashOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    // Choreography animatables (all GPU-friendly Canvas/graphicsLayer transforms, zero layout thrash)
    val inkBloomPrimary = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val inkBloomSecondary = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val inkRipple = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val mountainRise = remember { Animatable(if (reducedMotion) 1f else 0f) }

    val charShiProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val charTuProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    val sealAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val sealScale = remember { Animatable(if (reducedMotion) 1f else 1.68f) }
    val sealRotation = remember { Animatable(if (reducedMotion) 0f else -9.5f) }
    val sealShockwave = remember { Animatable(if (reducedMotion) 1f else 0f) }

    val dividerProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val taglineProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val brandProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    val exitProgress = remember { Animatable(0f) }
    var canSkip by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }

    // Deterministic, zero-allocation Xuan-paper fiber specks
    val paperFibers = remember {
        List(38) { idx ->
            val seed1 = ((idx * 73 + 19) % 100) / 100f
            val seed2 = ((idx * 41 + 53) % 100) / 100f
            val angle = ((idx * 137) % 180) * (Math.PI / 180.0)
            val len = 0.008f + ((idx * 17) % 14) * 0.0011f
            PaperFiberSpec(
                xFrac = seed1,
                yFrac = seed2,
                dxFrac = (kotlin.math.cos(angle) * len).toFloat(),
                dyFrac = (kotlin.math.sin(angle) * len).toFloat(),
                alpha = 0.022f + ((idx * 11) % 7) * 0.0045f,
                isDark = idx % 3 != 0
            )
        }
    }

    fun triggerExit(durationMs: Int) {
        if (exiting) return
        exiting = true
        scope.launch {
            exitProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durationMs, easing = VeilExitEasing)
            )
            onFinished()
        }
    }

    LaunchedEffect(Unit) {
        // Wait two compositor frames so the Android 12+ starting-window handoff and
        // initial Compose/font warmup complete before starting the ink bloom clock.
        withFrameNanos { }
        withFrameNanos { }

        if (reducedMotion) {
            delay(260)
            triggerExit(180)
            return@LaunchedEffect
        }

        // Allow quick tap-to-skip after the opening bloom settles
        launch {
            delay(260)
            canSkip = true
        }

        // 1. Primary Celadon watercolor bloom + ink-water edge ripple
        launch {
            inkBloomPrimary.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 820, easing = InkFluidEasing)
            )
        }
        launch {
            delay(70)
            inkBloomSecondary.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 840, easing = InkFluidEasing)
            )
        }
        launch {
            delay(40)
            inkRipple.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 900, easing = SoftDecelEasing)
            )
        }

        // 2. Jiangnan distant mountain mist silhouettes rising softly at the foot
        launch {
            delay(90)
            mountainRise.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 760, easing = SoftDecelEasing)
            )
        }

        // 3. Staggered vertical Songti calligraphy: "食" then "途"
        launch {
            delay(130)
            charShiProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 460, easing = SoftDecelEasing)
            )
        }
        launch {
            delay(245)
            charTuProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 460, easing = SoftDecelEasing)
            )
        }

        // 4. Vertical Celadon hairline drawing downward
        launch {
            delay(380)
            dividerProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = SoftDecelEasing)
            )
        }

        // 5. Signature Vermilion Cinnabar Seal "味" stamp drop with crisp tactile settle
        launch {
            delay(465)
            launch {
                sealAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 150, easing = SoftDecelEasing)
                )
            }
            launch {
                sealScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.56f,
                        stiffness = Spring.StiffnessMedium
                    )
                )
            }
            launch {
                sealRotation.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.62f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            delay(115)
            sealShockwave.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = SoftDecelEasing)
            )
        }

        // 6. Poetic subtitle "寻 味 · 识 城 · 顺 路" and italic "WHERE-IN"
        launch {
            delay(495)
            taglineProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 390, easing = SoftDecelEasing)
            )
        }
        launch {
            delay(590)
            brandProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = SoftDecelEasing)
            )
        }

        // Brief poetic hold (~320ms after climax) then smooth paper-veil dissolve into workspace
        delay(1240)
        triggerExit(durationMs = 360)
    }

    val exitT = exitProgress.value
    val overlayAlpha = (1f - exitT).coerceIn(0f, 1f)
    val overlayScale = 1f + exitT * 0.028f

    // Clamp splash typography scale so poster-grade vertical balance stays intact at 1.25x+ accessibility fonts
    val posterDensity = remember(density) {
        Density(
            density = density.density,
            fontScale = density.fontScale.coerceIn(0.9f, 1.12f)
        )
    }

    CompositionLocalProvider(LocalDensity provides posterDensity) {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .zIndex(100f)
                .semantics {
                    contentDescription = "食途江南水墨开屏动画"
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            if (canSkip) {
                                triggerExit(durationMs = 210)
                            }
                        }
                    )
                }
                .graphicsLayer {
                    alpha = overlayAlpha
                    scaleX = overlayScale
                    scaleY = overlayScale
                }
        ) {
            val minScreenDim = minOf(maxWidth, maxHeight)
            val verticalFocalShift = -(maxHeight * 0.036f).coerceIn(8.dp, 36.dp)

            // Layer 1: Warm Xuan-paper backdrop + subtle paper fibers + Jiangnan distant mountain mist
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val minDim = minOf(w, h)

                // Seamless Xuan-paper vertical atmospheric gradient
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to XuanPaperWarmTop,
                        0.48f to XuanPaperBase,
                        1.0f to XuanPaperMistBottom
                    )
                )

                // Whisper-subtle Xuan paper fibers
                paperFibers.forEach { f ->
                    val start = Offset(f.xFrac * w, f.yFrac * h)
                    val end = Offset(start.x + f.dxFrac * minDim, start.y + f.dyFrac * minDim)
                    drawLine(
                        color = if (f.isDark) {
                            JiangnanInkDeep.copy(alpha = f.alpha)
                        } else {
                            JiangnanInkWashCore.copy(alpha = f.alpha * 1.15f)
                        },
                        start = start,
                        end = end,
                        strokeWidth = 0.85.dp.toPx()
                    )
                }

                // Layered Jiangnan Distant Mountain Mist Silhouette at bottom
                val m = mountainRise.value
                val riseOffsetPx = (1f - m) * 28.dp.toPx()

                // Soft mist halo hugging the valley base
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to JiangnanPaperMist.copy(alpha = 0.34f * m),
                        0.65f to JiangnanPaperMist.copy(alpha = 0.12f * m),
                        1.0f to Color.Transparent,
                        center = Offset(w * 0.52f, h * 0.90f + riseOffsetPx * 0.5f),
                        radius = w * 0.72f
                    ),
                    radius = w * 0.72f,
                    center = Offset(w * 0.52f, h * 0.90f + riseOffsetPx * 0.5f)
                )

                // Back Celadon mountain ridge
                val backHill = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, h * 0.855f + riseOffsetPx)
                    cubicTo(
                        w * 0.22f, h * 0.795f + riseOffsetPx,
                        w * 0.44f, h * 0.895f + riseOffsetPx,
                        w * 0.68f, h * 0.822f + riseOffsetPx
                    )
                    cubicTo(
                        w * 0.82f, h * 0.780f + riseOffsetPx,
                        w * 0.92f, h * 0.825f + riseOffsetPx,
                        w, h * 0.848f + riseOffsetPx
                    )
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = backHill,
                    brush = Brush.verticalGradient(
                        0.0f to JiangnanInkWashCore.copy(alpha = 0.115f * m),
                        0.75f to JiangnanInkWashCore.copy(alpha = 0.055f * m),
                        1.0f to JiangnanInkWashCore.copy(alpha = 0.025f * m),
                        startY = h * 0.78f,
                        endY = h
                    )
                )

                // Front Ink-Jade rolling hill
                val frontHill = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, h * 0.902f + riseOffsetPx * 1.25f)
                    cubicTo(
                        w * 0.18f, h * 0.842f + riseOffsetPx * 1.25f,
                        w * 0.38f, h * 0.865f + riseOffsetPx * 1.25f,
                        w * 0.56f, h * 0.916f + riseOffsetPx * 1.25f
                    )
                    cubicTo(
                        w * 0.76f, h * 0.960f + riseOffsetPx * 1.25f,
                        w * 0.88f, h * 0.882f + riseOffsetPx * 1.25f,
                        w, h * 0.896f + riseOffsetPx * 1.25f
                    )
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = frontHill,
                    brush = Brush.verticalGradient(
                        0.0f to JiangnanInkDeep.copy(alpha = 0.075f * m),
                        0.75f to JiangnanInkDeep.copy(alpha = 0.040f * m),
                        1.0f to JiangnanInkDeep.copy(alpha = 0.020f * m),
                        startY = h * 0.84f,
                        endY = h
                    )
                )
            }

            // Layer 2: Centered Vertical Calligraphy (with optically locked watercolor bloom) + Seal + Tagline
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .offset(y = verticalFocalShift),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Calligraphy focal cluster: watercolor bloom is drawn directly behind this Box so
                // it always hugs "食途" dead-center regardless of screen aspect ratio or orientation.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(220.dp)
                        .drawBehind {
                            val minDim = minScreenDim.toPx()
                            val inkCenter = Offset(size.width * 0.50f, size.height * 0.50f)
                            val p1 = inkBloomPrimary.value
                            val p2 = inkBloomSecondary.value
                            val rip = inkRipple.value

                            // Outer luminous paper-wet halo
                            val haloRadius = minDim * (0.18f + 0.34f * p1)
                            if (haloRadius > 1f) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0.0f to JiangnanPaperMist.copy(alpha = 0.44f * p1),
                                        0.55f to JiangnanPaperMist.copy(alpha = 0.22f * p1),
                                        1.0f to Color.Transparent,
                                        center = inkCenter,
                                        radius = haloRadius
                                    ),
                                    radius = haloRadius,
                                    center = inkCenter
                                )
                            }

                            // Primary rich Celadon watercolor wash (offset slightly upper-left)
                            val wash1Center = Offset(
                                x = inkCenter.x - minDim * 0.022f * p1,
                                y = inkCenter.y - minDim * 0.016f * p1
                            )
                            val wash1Radius = minDim * (0.11f + 0.275f * p1)
                            if (wash1Radius > 1f) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0.0f to JiangnanInkWashDark.copy(alpha = 0.32f * p1),
                                        0.42f to JiangnanInkWashCore.copy(alpha = 0.23f * p1),
                                        0.76f to JiangnanInkWashCore.copy(alpha = 0.08f * p1),
                                        1.0f to Color.Transparent,
                                        center = wash1Center,
                                        radius = wash1Radius
                                    ),
                                    radius = wash1Radius,
                                    center = wash1Center
                                )
                            }

                            // Secondary translucent jade-aqua wash lobe (offset slightly lower-right)
                            val wash2Center = Offset(
                                x = inkCenter.x + minDim * 0.030f * p2,
                                y = inkCenter.y + minDim * 0.024f * p2
                            )
                            val wash2Radius = minDim * (0.09f + 0.255f * p2)
                            if (wash2Radius > 1f) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0.0f to JiangnanInkWashCore.copy(alpha = 0.28f * p2),
                                        0.46f to JiangnanInkWashAqua.copy(alpha = 0.17f * p2),
                                        0.80f to JiangnanPaperMist.copy(alpha = 0.06f * p2),
                                        1.0f to Color.Transparent,
                                        center = wash2Center,
                                        radius = wash2Radius
                                    ),
                                    radius = wash2Radius,
                                    center = wash2Center
                                )
                            }

                            // Subtle bright center paper lift so deep-ink Songti strokes stay razor sharp
                            val innerLiftRadius = minDim * (0.07f + 0.135f * p2)
                            if (innerLiftRadius > 1f) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0.0f to XuanPaperBase.copy(alpha = 0.24f * p2),
                                        0.65f to XuanPaperBase.copy(alpha = 0.08f * p2),
                                        1.0f to Color.Transparent,
                                        center = inkCenter,
                                        radius = innerLiftRadius
                                    ),
                                    radius = innerLiftRadius,
                                    center = inkCenter
                                )
                            }

                            // Delicate ink-water edge meniscus ring ("墨韵水线")
                            if (rip in 0.01f..0.99f) {
                                val rippleAlpha = ((1f - rip) * 0.19f * (rip * 3.5f).coerceAtMost(1f)).coerceIn(0f, 0.20f)
                                val rippleRadius = minDim * (0.16f + 0.24f * rip)
                                drawCircle(
                                    color = JiangnanInkWashCore.copy(alpha = rippleAlpha),
                                    radius = rippleRadius,
                                    center = inkCenter,
                                    style = Stroke(width = 1.dp.toPx())
                                )
                            }
                        }
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val shiT = charShiProgress.value
                        Text(
                            text = "食",
                            fontFamily = JiangnanSerifFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 54.sp,
                            lineHeight = 58.sp,
                            color = JiangnanInkDeep,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.graphicsLayer {
                                alpha = shiT
                                translationY = (1f - shiT) * 16.dp.toPx()
                                val s = 0.94f + 0.06f * shiT
                                scaleX = s
                                scaleY = s
                            }
                        )

                        val tuT = charTuProgress.value
                        Text(
                            text = "途",
                            fontFamily = JiangnanSerifFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 54.sp,
                            lineHeight = 58.sp,
                            color = JiangnanInkDeep,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.graphicsLayer {
                                alpha = tuT
                                translationY = (1f - tuT) * 18.dp.toPx()
                                val s = 0.94f + 0.06f * tuT
                                scaleX = s
                                scaleY = s
                            }
                        )
                    }

                    // Vermilion Cinnabar Seal Stamp ("味") — optically placed right of "途"
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset(x = 52.dp, y = 31.dp)
                    ) {
                        // Subtle vermilion ink-impact ripple radiating upon seal landing
                        val shock = sealShockwave.value
                        if (shock in 0.01f..0.99f) {
                            Canvas(modifier = Modifier.size(54.dp)) {
                                val ringAlpha = ((1f - shock) * 0.28f).coerceIn(0f, 0.28f)
                                val ringRadius = size.minDimension * (0.28f + 0.28f * shock)
                                drawCircle(
                                    color = CinnabarSealTop.copy(alpha = ringAlpha),
                                    radius = ringRadius,
                                    style = Stroke(width = 1.2.dp.toPx())
                                )
                            }
                        }

                        // Hand-carved Vermilion Seal Square
                        val sealShape = RoundedCornerShape(7.dp)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .graphicsLayer {
                                    alpha = sealAlpha.value
                                    scaleX = sealScale.value
                                    scaleY = sealScale.value
                                    rotationZ = sealRotation.value
                                }
                                .size(31.dp)
                                .shadow(
                                    elevation = 6.dp,
                                    shape = sealShape,
                                    ambientColor = CinnabarSealBottom.copy(alpha = 0.38f),
                                    spotColor = CinnabarSealBottom.copy(alpha = 0.34f)
                                )
                                .background(
                                    brush = Brush.verticalGradient(
                                        listOf(CinnabarSealTop, CinnabarSealBottom)
                                    ),
                                    shape = sealShape
                                )
                                .border(
                                    width = 0.8.dp,
                                    color = CinnabarSealIvory.copy(alpha = 0.30f),
                                    shape = sealShape
                                )
                        ) {
                            Text(
                                text = "味",
                                fontFamily = JiangnanSerifFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                lineHeight = 18.sp,
                                color = CinnabarSealIvory,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(34.dp))

                // Fine vertical Celadon hairline brush stroke
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(44.dp)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            scaleY = dividerProgress.value
                            alpha = dividerProgress.value
                        }
                        .background(
                            brush = Brush.verticalGradient(
                                0.0f to JiangnanInkWashCore.copy(alpha = 0.14f),
                                0.5f to JiangnanInkWashCore.copy(alpha = 0.42f),
                                1.0f to JiangnanInkWashCore.copy(alpha = 0.16f)
                            )
                        )
                )

                Spacer(modifier = Modifier.height(22.dp))

                // Poetic subtitle: "寻 味 · 识 城 · 顺 路"
                val tagT = taglineProgress.value
                Text(
                    text = "寻 味  ·  识 城  ·  顺 路",
                    fontFamily = JiangnanSerifFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    letterSpacing = 3.sp,
                    color = JiangnanSubtitleInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        alpha = tagT
                        translationY = (1f - tagT) * 10.dp.toPx()
                    }
                )

                Spacer(modifier = Modifier.height(7.dp))

                // Subtle italic serif brand mark: "WHERE-IN"
                val brandT = brandProgress.value
                Text(
                    text = "WHERE-IN",
                    fontFamily = JiangnanItalicSerifFamily,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 4.2.sp,
                    color = JiangnanBrandMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        alpha = brandT * 0.92f
                        translationY = (1f - brandT) * 6.dp.toPx()
                    }
                )
            }
        }
    }
}
