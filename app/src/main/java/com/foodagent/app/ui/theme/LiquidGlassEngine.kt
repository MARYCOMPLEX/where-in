package com.foodagent.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlin.math.min

/**
 * Dual-tier Haze CompositionLocals preventing self-recursion while delivering genuine
 * real-time GPU backdrop blur across both scrollable cards and floating glass chrome:
 *
 * - [LocalAuroraHazeState]: captures ONLY [LiquidGlassAuroraBackdrop]; consumed by scrollable cards.
 * - [LocalChromeHazeState]: captures [LiquidGlassAuroraBackdrop] + scrollable content; consumed by
 *   floating TopBar, WorkspaceTabBar, ComposerBar, and floating overlays.
 */
val LocalAuroraHazeState = compositionLocalOf<HazeState?> { null }
val LocalChromeHazeState = compositionLocalOf<HazeState?> { null }

/**
 * Five optical material tiers + three semantic glass tints calibrated 1:1 to our Figma
 * iOS 26 Liquid Glass Effect Styles (`Clear Capsule`, `Regular Control`, `Tinted Celadon CTA`,
 * `Sheet Frost`, `Dark Overlay`, `Mint`, `Amber`, `Rose`).
 */
enum class LiquidGlassTier {
    ClearCapsule,
    RegularControl,
    TintedCeladon,
    SheetFrost,
    DarkOverlay,
    MintTint,
    AmberTint,
    RoseTint
}

@Immutable
data class LiquidGlassVisualSpec(
    val fillColor: Color,
    val fallbackFillColor: Color,
    val contentColor: Color,
    val rimTopLeft: Color,
    val rimMidPrismatic: Color,
    val rimBottomRight: Color,
    val innerSheenTop: Color,
    val blurRadius: Dp,
    val shadowElevation: Dp,
    val shadowSpotColor: Color
)

fun liquidGlassSpecFor(tier: LiquidGlassTier): LiquidGlassVisualSpec = when (tier) {
    LiquidGlassTier.ClearCapsule -> LiquidGlassVisualSpec(
        fillColor = Color(0xA6FFFFFF),       // ~65% over live GPU blur
        fallbackFillColor = Color(0xDEFFFFFF),
        contentColor = InkPrimary,
        rimTopLeft = Color(0xF5FFFFFF),      // Crisp 120° top-left specular highlight
        rimMidPrismatic = Color(0x6699F6E4), // Subtle celadon-cyan edge dispersion
        rimBottomRight = Color(0xB8FFFFFF),  // Soft caustic bounce rim
        innerSheenTop = Color(0x4DFFFFFF),
        blurRadius = 16.dp,
        shadowElevation = 6.dp,
        shadowSpotColor = Color(0x240B2628)
    )

    LiquidGlassTier.RegularControl -> LiquidGlassVisualSpec(
        fillColor = Color(0xB8FFFFFF),       // ~72% translucent glass card
        fallbackFillColor = Color(0xEBFFFFFF),
        contentColor = InkPrimary,
        rimTopLeft = Color(0xFAFFFFFF),
        rimMidPrismatic = Color(0x5299F6E4),
        rimBottomRight = Color(0xA8D7E8E5),
        innerSheenTop = Color(0x40FFFFFF),
        blurRadius = 18.dp,
        shadowElevation = 8.dp,
        shadowSpotColor = Color(0x1E0B2628)
    )

    LiquidGlassTier.TintedCeladon -> LiquidGlassVisualSpec(
        fillColor = Color(0xDB0D7A72),       // Luminous Celadon optical tint
        fallbackFillColor = Color(0xF00D7A72),
        contentColor = PureWhite,
        rimTopLeft = Color(0xAD99F6E4),      // Glowing aquamarine rim
        rimMidPrismatic = Color(0x665EEAD4),
        rimBottomRight = Color(0x59064E49),
        innerSheenTop = Color(0x38FFFFFF),
        blurRadius = 14.dp,
        shadowElevation = 9.dp,
        shadowSpotColor = Color(0x550D7A72)
    )

    LiquidGlassTier.SheetFrost -> LiquidGlassVisualSpec(
        fillColor = Color(0xE0F8FCFB),       // High-legibility frosted glass sheet
        fallbackFillColor = Color(0xF5F8FCFB),
        contentColor = InkPrimary,
        rimTopLeft = Color(0xFFFFFFFF),
        rimMidPrismatic = Color(0x66A7F3D0),
        rimBottomRight = Color(0xB8DCEAE7),
        innerSheenTop = Color(0x59FFFFFF),
        blurRadius = 24.dp,
        shadowElevation = 16.dp,
        shadowSpotColor = Color(0x2E071B1D)
    )

    LiquidGlassTier.DarkOverlay -> LiquidGlassVisualSpec(
        fillColor = Color(0xD60B1D1F),       // Deep obsidian celadon-ink glass
        fallbackFillColor = Color(0xEB0B1D1F),
        contentColor = PureWhite,
        rimTopLeft = Color(0x5CFFFFFF),
        rimMidPrismatic = Color(0x405EEAD4),
        rimBottomRight = Color(0x26FFFFFF),
        innerSheenTop = Color(0x22FFFFFF),
        blurRadius = 16.dp,
        shadowElevation = 8.dp,
        shadowSpotColor = Color(0x40051112)
    )

    LiquidGlassTier.MintTint -> LiquidGlassVisualSpec(
        fillColor = Color(0xD6CCFBF1),
        fallbackFillColor = Color(0xEDCCFBF1),
        contentColor = CeladonDark,
        rimTopLeft = Color(0xE6FFFFFF),
        rimMidPrismatic = Color(0x6614B8A6),
        rimBottomRight = Color(0x705EEAD4),
        innerSheenTop = Color(0x45FFFFFF),
        blurRadius = 14.dp,
        shadowElevation = 3.dp,
        shadowSpotColor = Color(0x1F0D7A72)
    )

    LiquidGlassTier.AmberTint -> LiquidGlassVisualSpec(
        fillColor = Color(0xDBFEF3C7),
        fallbackFillColor = Color(0xF0FEF3C7),
        contentColor = AmberInk,
        rimTopLeft = Color(0xEBFFFFFF),
        rimMidPrismatic = Color(0x66F59E0B),
        rimBottomRight = Color(0x70FCD34D),
        innerSheenTop = Color(0x40FFFFFF),
        blurRadius = 14.dp,
        shadowElevation = 3.dp,
        shadowSpotColor = Color(0x1FD97706)
    )

    LiquidGlassTier.RoseTint -> LiquidGlassVisualSpec(
        fillColor = Color(0xDBFFE4E6),
        fallbackFillColor = Color(0xF0FFE4E6),
        contentColor = RosePrimary,
        rimTopLeft = Color(0xEBFFFFFF),
        rimMidPrismatic = Color(0x66FB7185),
        rimBottomRight = Color(0x70FDA4AF),
        innerSheenTop = Color(0x40FFFFFF),
        blurRadius = 14.dp,
        shadowElevation = 3.dp,
        shadowSpotColor = Color(0x1FBE123C)
    )
}

/**
 * Full-bleed luminous Celadon-Jade / Warm Sky-Amber atmospheric Aurora canvas matching
 * Figma Screens 01-06. Renders silky radial light waves at 120fps so every floating Liquid Glass
 * pill, card, tab bar, and composer visibly refracts rich luminous gradients behind it.
 */
@Composable
fun LiquidGlassAuroraBackdrop(
    warmTheme: Boolean = false,
    modifier: Modifier = Modifier
) {
    val topBlob by animateColorAsState(
        targetValue = if (warmTheme) Color(0x3D0EA5E9) else Color(0x4A14B8A6),
        animationSpec = tween(durationMillis = 550),
        label = "aurora_top_left"
    )
    val topRightBlob by animateColorAsState(
        targetValue = if (warmTheme) Color(0x40FBBF24) else Color(0x36F59E0B),
        animationSpec = tween(durationMillis = 550),
        label = "aurora_top_right"
    )
    val midLeftBlob by animateColorAsState(
        targetValue = if (warmTheme) Color(0x4214B8A6) else Color(0x3338BDF8),
        animationSpec = tween(durationMillis = 550),
        label = "aurora_mid_left"
    )
    val bottomRightBlob by animateColorAsState(
        targetValue = if (warmTheme) Color(0x28FB7185) else Color(0x420D9488),
        animationSpec = tween(durationMillis = 550),
        label = "aurora_bottom_right"
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        CeladonCanvasTop,
                        CeladonCanvas,
                        CeladonCanvasBottom
                    )
                )
            )
    ) {
        val w = size.width
        val h = size.height
        val baseRadius = min(w, h)

        // Top-left Celadon / Sky aura behind floating TopBar & Welcome header
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(topBlob, topBlob.copy(alpha = 0f)),
                center = Offset(w * 0.14f, h * 0.08f),
                radius = baseRadius * 0.78f
            ),
            radius = baseRadius * 0.78f,
            center = Offset(w * 0.14f, h * 0.08f)
        )

        // Top-right warm golden sunlight glow behind action pills
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(topRightBlob, topRightBlob.copy(alpha = 0f)),
                center = Offset(w * 0.90f, h * 0.19f),
                radius = baseRadius * 0.65f
            ),
            radius = baseRadius * 0.65f,
            center = Offset(w * 0.90f, h * 0.19f)
        )

        // Mid-left cool sky / teal wash behind scrolling cards
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(midLeftBlob, midLeftBlob.copy(alpha = 0f)),
                center = Offset(w * 0.08f, h * 0.62f),
                radius = baseRadius * 0.72f
            ),
            radius = baseRadius * 0.72f,
            center = Offset(w * 0.08f, h * 0.62f)
        )

        // Bottom-right luminous jade wave behind floating Composer dock
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(bottomRightBlob, bottomRightBlob.copy(alpha = 0f)),
                center = Offset(w * 0.86f, h * 0.86f),
                radius = baseRadius * 0.74f
            ),
            radius = baseRadius * 0.74f,
            center = Offset(w * 0.86f, h * 0.86f)
        )
    }
}

/**
 * Provides dual-layer Haze backdrop hosting:
 * - [auroraContent] is captured into [LocalAuroraHazeState] (consumed by inner cards)
 * - [auroraContent] + [scrollableContent] are captured into [LocalChromeHazeState] (consumed by
 *   floating [floatingOverlay] chrome such as TopBar, WorkspaceTabBar, and ComposerBar).
 */
@Composable
fun LiquidGlassStageHost(
    warmAurora: Boolean = false,
    modifier: Modifier = Modifier,
    scrollableContent: @Composable BoxScope.() -> Unit,
    floatingOverlay: @Composable BoxScope.() -> Unit
) {
    val auroraHazeState = remember { HazeState() }
    val chromeHazeState = remember { HazeState() }

    CompositionLocalProvider(
        LocalAuroraHazeState provides auroraHazeState,
        LocalChromeHazeState provides chromeHazeState
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            // Capture layer for floating chrome (Aurora + live scrollable cards/photos)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = chromeHazeState)
            ) {
                // Capture layer for scrollable cards (Aurora only -> zero recursion)
                LiquidGlassAuroraBackdrop(
                    warmTheme = warmAurora,
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = auroraHazeState)
                )

                scrollableContent()
            }

            // Floating iOS 26 glass chrome sitting cleanly above the captured live stage
            floatingOverlay()
        }
    }
}

/**
 * Progressive edge blur scrim (`HazeProgressive.verticalGradient`) matching Figma's
 * `LiquidGlass/Progressive Edge Blur` for top status bar and bottom composer transitions.
 */
@Composable
fun LiquidGlassProgressiveEdgeScrim(
    isTop: Boolean,
    height: Dp,
    modifier: Modifier = Modifier,
    tintColor: Color = CeladonCanvasTop,
    hazeState: HazeState? = LocalChromeHazeState.current
) {
    val edgeColors = if (isTop) {
        listOf(tintColor.copy(alpha = 0.84f), tintColor.copy(alpha = 0.36f), Color.Transparent)
    } else {
        listOf(Color.Transparent, tintColor.copy(alpha = 0.42f), tintColor.copy(alpha = 0.90f))
    }

    val blurMod = if (hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = tintColor,
                tint = HazeTint(tintColor.copy(alpha = 0.28f)),
                blurRadius = 20.dp,
                noiseFactor = 0.02f
            )
        ) {
            progressive = HazeProgressive.verticalGradient(
                startIntensity = if (isTop) 1f else 0f,
                endIntensity = if (isTop) 0f else 1f
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .then(blurMod)
            .background(Brush.verticalGradient(edgeColors))
    )
}

/**
 * Core optical Liquid Glass modifier:
 * 1. Real-time GPU backdrop blur (`hazeEffect`) when a sibling [hazeState] is provided,
 * 2. Translucent glass fill + subtle upper specular reflection wash,
 * 3. Crisp 120° directional specular + prismatic dispersion border stroke,
 * 4. Optional elastic press scale & rim highlight surge.
 */
@Composable
fun Modifier.liquidGlassSurface(
    tier: LiquidGlassTier = LiquidGlassTier.RegularControl,
    cornerRadius: Dp = 22.dp,
    hazeState: HazeState? = LocalAuroraHazeState.current,
    customBorderColor: Color? = null,
    pressed: Boolean = false,
    shadowElevationOverride: Dp? = null
): Modifier {
    val spec = liquidGlassSpecFor(tier)
    val shape = RoundedCornerShape(cornerRadius)
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "glass_press_scale"
    )
    val rimBoost by animateFloatAsState(
        targetValue = if (pressed) 1.25f else 1f,
        animationSpec = tween(140),
        label = "glass_rim_boost"
    )

    val effectiveElevation = shadowElevationOverride ?: spec.shadowElevation
    val density = LocalDensity.current
    val radiusPx = with(density) { cornerRadius.toPx() }
    val strokeWidthPx = with(density) { 1.15.dp.toPx() }

    val hazeMod = if (hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = spec.fallbackFillColor,
                tint = HazeTint(spec.fillColor),
                blurRadius = spec.blurRadius,
                noiseFactor = 0.03f
            )
        )
    } else {
        Modifier.background(spec.fallbackFillColor, shape)
    }

    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(
            if (effectiveElevation > 0.dp) {
                Modifier.shadow(
                    elevation = effectiveElevation,
                    shape = shape,
                    ambientColor = spec.shadowSpotColor,
                    spotColor = spec.shadowSpotColor,
                    clip = false
                )
            } else Modifier
        )
        .clip(shape)
        .then(hazeMod)
        .drawWithContent {
            // Subtle top-left optical sheen inside the glass volume
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        spec.innerSheenTop.copy(alpha = (spec.innerSheenTop.alpha * rimBoost).coerceAtMost(0.75f)),
                        Color.Transparent,
                        Color.Transparent
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width * 0.65f, size.height * 0.72f)
                )
            )

            drawContent()

            // 120° directional specular + prismatic dispersion rim
            val rimBrush = if (customBorderColor != null) {
                Brush.linearGradient(
                    colors = listOf(
                        spec.rimTopLeft,
                        customBorderColor,
                        customBorderColor.copy(alpha = 0.55f)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
            } else {
                Brush.linearGradient(
                    colors = listOf(
                        spec.rimTopLeft,
                        spec.rimMidPrismatic,
                        spec.rimBottomRight
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width * 0.92f, size.height)
                )
            }
            val inset = strokeWidthPx / 2f
            val effectiveRadius = min(radiusPx, min(size.width, size.height) / 2f)
            drawRoundRect(
                brush = rimBrush,
                topLeft = Offset(inset, inset),
                size = Size(size.width - strokeWidthPx, size.height - strokeWidthPx),
                cornerRadius = CornerRadius(effectiveRadius, effectiveRadius),
                style = Stroke(width = strokeWidthPx)
            )
        }
}

/**
 * Interactive Liquid Glass Container Box with built-in spring press physics and optional haptics.
 */
@Composable
fun LiquidGlassBox(
    modifier: Modifier = Modifier,
    tier: LiquidGlassTier = LiquidGlassTier.RegularControl,
    cornerRadius: Dp = 22.dp,
    hazeState: HazeState? = LocalAuroraHazeState.current,
    customBorderColor: Color? = null,
    shadowElevation: Dp? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val clickMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled
        ) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
    } else Modifier

    Box(
        modifier = modifier
            .liquidGlassSurface(
                tier = tier,
                cornerRadius = cornerRadius,
                hazeState = hazeState,
                customBorderColor = customBorderColor,
                pressed = pressed && onClick != null,
                shadowElevationOverride = shadowElevation
            )
            .then(clickMod),
        contentAlignment = contentAlignment,
        content = content
    )
}

/**
 * Circular iOS 26 Liquid Glass Orb button (≡ Menu, Settings, Close ✕, Send →, Map Controls).
 */
@Composable
fun LiquidGlassOrb(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    iconSize: Dp = 20.dp,
    tier: LiquidGlassTier = LiquidGlassTier.ClearCapsule,
    iconTint: Color? = null,
    hazeState: HazeState? = LocalChromeHazeState.current,
    enabled: Boolean = true
) {
    val spec = liquidGlassSpecFor(tier)
    LiquidGlassBox(
        modifier = modifier.size(size),
        tier = tier,
        cornerRadius = size / 2,
        hazeState = hazeState,
        enabled = enabled,
        onClick = onClick,
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint ?: spec.contentColor,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Capsule iOS 26 Liquid Glass Pill button/badge with optional leading glowing dot or vector icon
 * and elastic spring press feel.
 */
@Composable
fun LiquidGlassPill(
    text: String,
    modifier: Modifier = Modifier,
    tier: LiquidGlassTier = LiquidGlassTier.ClearCapsule,
    hazeState: HazeState? = LocalAuroraHazeState.current,
    leadingDotColor: Color? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    textColor: Color? = null,
    fontSize: TextUnit = 13.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    minHeight: Dp = 36.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 13.dp, vertical = 7.dp),
    shadowElevation: Dp? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val spec = liquidGlassSpecFor(tier)
    val fg = textColor ?: spec.contentColor

    LiquidGlassBox(
        modifier = modifier.heightIn(min = minHeight),
        tier = tier,
        cornerRadius = 999.dp,
        hazeState = hazeState,
        shadowElevation = shadowElevation,
        enabled = enabled,
        onClick = onClick,
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (leadingDotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(leadingDotColor)
                )
            }
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = text,
                fontSize = fontSize,
                fontWeight = fontWeight,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

/**
 * Authentic iOS 26 Sliding Liquid Glass Segmented Capsule Bar!
 *
 * When [animatedPosition] is driven by `HorizontalPager`'s `currentPage + currentPageOffsetFraction`,
 * the active glass lens glides in 1:1 silky lockstep with the user's swipe gesture; when driven by
 * a discrete index, it animates smoothly with an Apple Gentle Spring!
 */
@Composable
fun LiquidGlassSlidingSegmentBar(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    continuousPosition: Float? = null,
    activeTier: LiquidGlassTier = LiquidGlassTier.TintedCeladon,
    trackTier: LiquidGlassTier = LiquidGlassTier.ClearCapsule,
    hazeState: HazeState? = LocalChromeHazeState.current,
    height: Dp = 44.dp,
    fontSize: TextUnit = 13.5.sp
) {
    if (labels.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    val activeSpec = liquidGlassSpecFor(activeTier)
    val clampedIndex = selectedIndex.coerceIn(0, labels.lastIndex)

    LiquidGlassBox(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        tier = trackTier,
        cornerRadius = height / 2,
        hazeState = hazeState
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
        ) {
            val count = labels.size
            val slotWidth = maxWidth / count
            val targetOffset = if (continuousPosition != null) {
                slotWidth * continuousPosition.coerceIn(0f, (count - 1).toFloat())
            } else {
                slotWidth * clampedIndex
            }
            val animatedOffset by animateDpAsState(
                targetValue = targetOffset,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = 440f
                ),
                label = "sliding_glass_lens"
            )
            val lensOffset = if (continuousPosition != null) targetOffset else animatedOffset

            // Sliding Active Liquid Glass Lens Capsule
            Box(
                modifier = Modifier
                    .offset(x = lensOffset)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .liquidGlassSurface(
                        tier = activeTier,
                        cornerRadius = 999.dp,
                        hazeState = null,
                        shadowElevationOverride = 4.dp
                    )
            )

            // Foreground Labels
            Row(modifier = Modifier.fillMaxSize()) {
                labels.forEachIndexed { idx, label ->
                    val isSelected = idx == clampedIndex
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) activeSpec.contentColor else InkSecondary,
                        animationSpec = tween(180),
                        label = "seg_text_$idx"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (!isSelected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(idx)
                                }
                            }
                            .padding(horizontal = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = fontSize,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = textColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Enables native Android 12+ (API 31+) OS compositor behind-window blur AND full edge-to-edge
 * cutout/system-bar extension for Dialogs and ModalBottomSheets so:
 * 1. The live app behind the sheet/dialog genuinely blurs all the way under punch-holes & nav bars;
 * 2. Secondary Dialog windows NEVER get pushed downward by a punch-hole/notch status bar strip
 *    and NEVER clip bottom controls off-screen.
 */
@Composable
fun ApplyWindowBehindBlur(
    blurRadiusPx: Int = 52,
    dimAmount: Float = 0.34f,
    matchParentDialogWindow: Boolean = false
) {
    val view = LocalView.current
    SideEffect {
        val dialogWindow: Window? = (view.parent as? DialogWindowProvider)?.window
        val window: Window? = dialogWindow ?: view.context.findActivityWindow()
        if (window != null) {
            window.setDimAmount(dimAmount)
            if (dialogWindow != null) {
                runCatching {
                    WindowCompat.setDecorFitsSystemWindows(dialogWindow, false)
                    @Suppress("DEPRECATION")
                    dialogWindow.statusBarColor = android.graphics.Color.TRANSPARENT
                    @Suppress("DEPRECATION")
                    dialogWindow.navigationBarColor = android.graphics.Color.TRANSPARENT
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        dialogWindow.isNavigationBarContrastEnforced = false
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val lp = dialogWindow.attributes
                        lp.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        } else {
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                        }
                        dialogWindow.attributes = lp
                    }
                    if (matchParentDialogWindow) {
                        dialogWindow.setLayout(
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.MATCH_PARENT
                        )
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    val lp = window.attributes
                    lp.blurBehindRadius = blurRadiusPx
                    window.attributes = lp
                }
            }
        }
    }
}

/**
 * Unified Edge-to-Edge Liquid Glass Dialog Host.
 *
 * Guarantees that EVERY floating modal dialog (Confirm, Diagnostic Logs, QR Auth, Verification
 * WebView) extends its Gaussian blur scrim seamlessly under punch-holes/notches/nav bars while
 * strictly centering and constraining its interactive card inside `safeTopBarPadding() ∩
 * safeBottomDockPadding(includeIme = true)` so bottom buttons can NEVER be clipped off-screen.
 */
@Composable
fun LiquidGlassDialogHost(
    onDismissRequest: () -> Unit,
    dismissOnClickOutside: Boolean = true,
    blurRadiusPx: Int = 56,
    dimAmount: Float = 0.36f,
    verticalSafeMargin: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = dismissOnClickOutside
        )
    ) {
        ApplyWindowBehindBlur(
            blurRadiusPx = blurRadiusPx,
            dimAmount = dimAmount,
            matchParentDialogWindow = true
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    if (dismissOnClickOutside) onDismissRequest()
                }
                .safeTopBarPadding()
                .safeBottomDockPadding(includeIme = true)
                .padding(vertical = verticalSafeMargin),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
                contentAlignment = Alignment.Center,
                content = content
            )
        }
    }
}

private tailrec fun Context.findActivityWindow(): Window? = when (this) {
    is Activity -> window
    is ContextWrapper -> baseContext.findActivityWindow()
    else -> null
}

/**
 * Standard iOS 26 frosted sheet drag handle (`42×5.dp` pill).
 */
@Composable
fun LiquidGlassSheetDragHandle() {
    Box(
        modifier = Modifier
            .padding(top = 12.dp, bottom = 6.dp)
            .width(42.dp)
            .height(5.dp)
            .clip(CircleShape)
            .background(InkPrimary.copy(alpha = 0.18f))
    )
}
