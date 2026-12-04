package com.foodagent.app.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.foodagent.app.ui.theme.ScreenSizeTier
import com.foodagent.app.ui.theme.computeAdaptiveScreenSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {

    @Test
    fun compactPhone360Uses16dpGuttersAndErgonomicFloor() {
        val spec = computeAdaptiveScreenSpec(windowWidthDp = 360)
        assertEquals(ScreenSizeTier.COMPACT, spec.tier)
        assertEquals(16.dp, spec.safeStartPadding)
        assertEquals(16.dp, spec.safeEndPadding)
        assertEquals(1, spec.gridColumns)
        assertEquals(Dp.Unspecified, spec.maxContentWidth)
        assertEquals(48.dp, spec.primaryButtonHeight)
        assertEquals(44.dp, spec.secondaryButtonHeight)
        assertEquals(44.dp, spec.iconTouchSize)
        assertFalse(spec.hasWaterfallEdges)
    }

    @Test
    fun standardFlagship412ProtectsMicroCurvedEdgesEvenWithoutWaterfallInsets() {
        val spec = computeAdaptiveScreenSpec(windowWidthDp = 412)
        assertEquals(ScreenSizeTier.STANDARD, spec.tier)
        assertEquals(20.dp, spec.safeStartPadding)
        assertEquals(20.dp, spec.safeEndPadding)
        assertEquals(1, spec.gridColumns)
        assertEquals(50.dp, spec.primaryButtonHeight)
        assertEquals(44.dp, spec.secondaryButtonHeight)
        assertEquals(48.dp, spec.iconTouchSize)
        assertEquals(54.dp, spec.composerHeight)
    }

    @Test
    fun waterfallCurvedPhoneExpandsSafeHorizontalPaddingPastBevel() {
        val spec = computeAdaptiveScreenSpec(
            windowWidthDp = 412,
            waterfallStartDp = 14f,
            waterfallEndDp = 14f
        )
        assertEquals(ScreenSizeTier.STANDARD, spec.tier)
        assertTrue(spec.hasWaterfallEdges)
        assertEquals(22.dp, spec.safeStartPadding)
        assertEquals(22.dp, spec.safeEndPadding)
    }

    @Test
    fun landscapeAsymmetricNotchRespectsStartCutoutWithoutOverPaddingEnd() {
        val spec = computeAdaptiveScreenSpec(
            windowWidthDp = 820,
            cutoutStartDp = 36f,
            cutoutEndDp = 0f,
            isMediumOrExpandedWidth = true
        )
        assertEquals(ScreenSizeTier.MEDIUM, spec.tier)
        assertEquals(44.dp, spec.safeStartPadding)
        assertEquals(28.dp, spec.safeEndPadding)
        assertEquals(2, spec.gridColumns)
    }

    @Test
    fun foldable680SwitchesToMediumTwoColumnAndMaxContentWidth() {
        val spec = computeAdaptiveScreenSpec(
            windowWidthDp = 680,
            isMediumOrExpandedWidth = true
        )
        assertEquals(ScreenSizeTier.MEDIUM, spec.tier)
        assertEquals(28.dp, spec.safeStartPadding)
        assertEquals(28.dp, spec.safeEndPadding)
        assertEquals(2, spec.gridColumns)
        assertEquals(680.dp, spec.maxContentWidth)
        assertEquals(580.dp, spec.maxSheetWidth)

        // 600dp compact tablet / wide phone stays roomy single-column until >= 640dp
        val spec600 = computeAdaptiveScreenSpec(windowWidthDp = 600, isMediumOrExpandedWidth = true)
        assertEquals(1, spec600.gridColumns)
    }
}
