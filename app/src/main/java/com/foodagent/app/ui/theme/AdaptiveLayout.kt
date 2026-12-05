package com.foodagent.app.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.waterfall
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowWidthSizeClass
import kotlin.math.max

/**
 * Multi-form-factor screen size tier powered by official Jetpack `material3-adaptive`
 * [WindowWidthSizeClass] plus compact phone width discrimination (< 380dp).
 */
enum class ScreenSizeTier {
    /** Narrow compact phones (e.g. 360x800dp) */
    COMPACT,

    /** Standard & large flagship phones including curved/waterfall/punch-hole screens (380-599dp) */
    STANDARD,

    /** Foldables unfolded, tablets, and landscape wide viewports (>= 600dp) */
    MEDIUM
}

/**
 * Unified ergonomic sizing & safe-area metrics for Where-In v2.0.
 *
 * Combines:
 * 1. Official Android `WindowInsets.displayCutout` (notches, punch-holes, Dynamic Island / pills,
 *    landscape camera cutouts),
 * 2. Official Android `WindowInsets.waterfall` (curved / waterfall display bevel edges),
 * 3. A micro-curve OEM floor (`20.dp` on Standard phones) so micro-curved Android flagships whose
 *    ROM omits `waterfallInsets` still keep interactive cards and buttons comfortably clear of
 *    curved glass and edge-back system gestures,
 * 4. Official `androidx.compose.material3.adaptive` [WindowWidthSizeClass] for foldable 2-column
 *    grids and readable max-width centering.
 */
@Immutable
data class AdaptiveScreenSpec(
    val tier: ScreenSizeTier,
    val windowWidthDp: Int,
    val safeStartPadding: Dp,
    val safeEndPadding: Dp,
    val baseHorizontalGutter: Dp,
    val maxContentWidth: Dp,
    val maxSheetWidth: Dp,
    val gridColumns: Int,
    val topBarHeight: Dp,
    val primaryButtonHeight: Dp,
    val secondaryButtonHeight: Dp,
    val chipHeight: Dp,
    val composerHeight: Dp,
    val iconTouchSize: Dp,
    val hasWaterfallEdges: Boolean
) {
    val horizontalGutter: Dp get() = maxOf(safeStartPadding, safeEndPadding)
}

/**
 * Pure, JVM-testable calculation of [AdaptiveScreenSpec] from raw dp dimensions and system insets.
 */
fun computeAdaptiveScreenSpec(
    windowWidthDp: Int,
    waterfallStartDp: Float = 0f,
    waterfallEndDp: Float = 0f,
    cutoutStartDp: Float = 0f,
    cutoutEndDp: Float = 0f,
    isMediumOrExpandedWidth: Boolean = windowWidthDp >= 600
): AdaptiveScreenSpec {
    val tier = when {
        isMediumOrExpandedWidth || windowWidthDp >= 600 -> ScreenSizeTier.MEDIUM
        windowWidthDp < 380 -> ScreenSizeTier.COMPACT
        else -> ScreenSizeTier.STANDARD
    }

    val baseGutter = when (tier) {
        ScreenSizeTier.COMPACT -> 16f
        ScreenSizeTier.STANDARD -> 20f
        ScreenSizeTier.MEDIUM -> 28f
    }

    // Reserve at least 8dp of breathing room beyond any physical waterfall bevel or horizontal cutout.
    val edgeGuardStart = max(waterfallStartDp, cutoutStartDp).let { if (it > 0f) it + 8f else 0f }
    val edgeGuardEnd = max(waterfallEndDp, cutoutEndDp).let { if (it > 0f) it + 8f else 0f }

    val safeStart = max(baseGutter, edgeGuardStart)
    val safeEnd = max(baseGutter, edgeGuardEnd)

    return AdaptiveScreenSpec(
        tier = tier,
        windowWidthDp = windowWidthDp,
        safeStartPadding = safeStart.dp,
        safeEndPadding = safeEnd.dp,
        baseHorizontalGutter = baseGutter.dp,
        maxContentWidth = if (tier == ScreenSizeTier.MEDIUM) 680.dp else Dp.Unspecified,
        maxSheetWidth = if (tier == ScreenSizeTier.MEDIUM) 580.dp else Dp.Unspecified,
        gridColumns = if (windowWidthDp >= 640) 2 else 1,
        topBarHeight = if (tier == ScreenSizeTier.COMPACT) 58.dp else 60.dp,
        primaryButtonHeight = if (tier == ScreenSizeTier.COMPACT) 48.dp else 50.dp,
        secondaryButtonHeight = 44.dp,
        chipHeight = if (tier == ScreenSizeTier.COMPACT) 38.dp else 40.dp,
        composerHeight = if (tier == ScreenSizeTier.COMPACT) 52.dp else 54.dp,
        iconTouchSize = if (tier == ScreenSizeTier.COMPACT) 44.dp else 48.dp,
        hasWaterfallEdges = waterfallStartDp > 0f || waterfallEndDp > 0f
    )
}

val LocalAdaptiveScreenSpec = staticCompositionLocalOf {
    computeAdaptiveScreenSpec(windowWidthDp = 412)
}

@Composable
fun ProvideAdaptiveScreenSpec(content: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    val layoutDirection = LocalLayoutDirection.current
    val adaptiveInfo = currentWindowAdaptiveInfo()
    val widthSizeClass = adaptiveInfo.windowSizeClass.windowWidthSizeClass
    val isMediumOrExpanded = widthSizeClass == WindowWidthSizeClass.MEDIUM ||
        widthSizeClass == WindowWidthSizeClass.EXPANDED

    val waterfallPadding = WindowInsets.waterfall.asPaddingValues()
    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()

    val spec = computeAdaptiveScreenSpec(
        windowWidthDp = configuration.screenWidthDp,
        waterfallStartDp = waterfallPadding.calculateLeftPadding(layoutDirection).value,
        waterfallEndDp = waterfallPadding.calculateRightPadding(layoutDirection).value,
        cutoutStartDp = cutoutPadding.calculateLeftPadding(layoutDirection).value,
        cutoutEndDp = cutoutPadding.calculateRightPadding(layoutDirection).value,
        isMediumOrExpandedWidth = isMediumOrExpanded
    )

    CompositionLocalProvider(LocalAdaptiveScreenSpec provides spec) {
        content()
    }
}

/**
 * Top bar safe area: clears BOTH status bar AND any display cutout (notch, waterdrop, punch-hole,
 * Dynamic Island / pill camera) cleanly without double-counting.
 */
@Composable
fun Modifier.safeTopBarPadding(): Modifier = this.windowInsetsPadding(
    WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top)
)

/**
 * Bottom dock / sheet safe area: clears navigation bar / gesture pill, any bottom cutout,
 * and optionally the software keyboard (IME).
 */
@Composable
fun Modifier.safeBottomDockPadding(includeIme: Boolean = false): Modifier {
    val base = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
    val merged = if (includeIme) base.union(WindowInsets.ime) else base
    return this.windowInsetsPadding(merged.only(WindowInsetsSides.Bottom))
}

/**
 * Horizontal safe padding that respects curved/waterfall bevels, landscape camera cutouts,
 * and responsive Compact/Standard/Medium gutters.
 */
@Composable
fun Modifier.safeHorizontalEdges(
    spec: AdaptiveScreenSpec = LocalAdaptiveScreenSpec.current,
    extraHorizontal: Dp = 0.dp
): Modifier = this.padding(
    start = spec.safeStartPadding + extraHorizontal,
    end = spec.safeEndPadding + extraHorizontal
)

/**
 * Computes safe minimum and maximum height bounds (in dp) for a scrollable `HorizontalPager`
 * hosted inside a `ModalBottomSheet` (e.g. Pinboard or Settings) so bottom CTAs, headers, and
 * system navigation bars / bottom cutouts NEVER push sheet content off-screen even on compact
 * phones, landscape windows, or 1.3x font scaling.
 */
fun computeResponsiveSheetPagerBounds(
    screenHeightDp: Int,
    topReserveDp: Int = 56,
    bottomInsetDp: Int = 0,
    sheetChromeReserveDp: Int = 240,
    preferredMinDp: Int = 220,
    preferredMaxDp: Int = 460
): Pair<Dp, Dp> {
    val usableSheetBudget = (screenHeightDp - topReserveDp - bottomInsetDp - sheetChromeReserveDp)
        .coerceAtLeast(140)
    val maxDp = usableSheetBudget.coerceAtMost(preferredMaxDp)
    val minDp = preferredMinDp.coerceAtMost(maxDp)
    return minDp.dp to maxDp.dp
}

/**
 * Centers page content within a readable maximum width on Medium/Foldable displays while
 * filling edge-to-edge (with safe horizontal gutters) on Compact & Standard phones.
 */
@Composable
fun AdaptiveCenteredBox(
    modifier: Modifier = Modifier,
    maxWidthOverride: Dp? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val spec = LocalAdaptiveScreenSpec.current
    val resolvedMax = maxWidthOverride ?: spec.maxContentWidth
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = if (resolvedMax != Dp.Unspecified) {
                Modifier.fillMaxWidth().widthIn(max = resolvedMax)
            } else {
                Modifier.fillMaxWidth()
            },
            content = content
        )
    }
}
