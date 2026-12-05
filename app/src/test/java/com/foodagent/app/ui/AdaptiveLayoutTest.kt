package com.foodagent.app.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.foodagent.app.ui.theme.ScreenSizeTier
import com.foodagent.app.ui.theme.computeAdaptiveScreenSpec
import com.foodagent.app.ui.theme.computeResponsiveSheetPagerBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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

    @Test
    fun responsiveSheetPagerNeverOverflowsCompactPhoneWithThreeButtonNavAndCutout() {
        // Short 620dp phone + 48dp 3-button nav bar + 56dp top cutout/status reserve + 250dp Pinboard header/CTA
        val (minDp, maxDp) = computeResponsiveSheetPagerBounds(
            screenHeightDp = 620,
            topReserveDp = 56,
            bottomInsetDp = 48,
            sheetChromeReserveDp = 250,
            preferredMinDp = 200,
            preferredMaxDp = 420
        )
        assertTrue("minDp ($minDp) must never exceed maxDp ($maxDp)", minDp <= maxDp)
        // Total vertical budget: 56 + 48 + 250 + maxDp = 620 -> zero bottom clipping!
        assertTrue("Sheet total height must stay within 620dp viewport", 56 + 48 + 250 + maxDp.value <= 620f)
        assertEquals(266.dp, maxDp)
        assertEquals(200.dp, minDp)
    }

    @Test
    fun responsiveSheetPagerHandlesLandscapeAndUltraShortScreensSafely() {
        // Landscape / split-screen height 420dp with 48dp nav bar
        val (minDp, maxDp) = computeResponsiveSheetPagerBounds(
            screenHeightDp = 420,
            topReserveDp = 44,
            bottomInsetDp = 48,
            sheetChromeReserveDp = 220,
            preferredMinDp = 240,
            preferredMaxDp = 470
        )
        assertEquals(140.dp, minDp)
        assertEquals(140.dp, maxDp)
        assertTrue(minDp <= maxDp)
    }

    @Test
    fun responsiveSheetPagerExpandsToPreferredMaxOnFlagshipPhones() {
        val (minDp, maxDp) = computeResponsiveSheetPagerBounds(
            screenHeightDp = 915,
            topReserveDp = 56,
            bottomInsetDp = 24,
            sheetChromeReserveDp = 196,
            preferredMinDp = 240,
            preferredMaxDp = 470
        )
        assertEquals(240.dp, minDp)
        assertEquals(470.dp, maxDp)
    }

    @Test
    fun architecturalGuardAllFullScreenOverlaysAndDialogsRespectEdgeToEdgeCutoutPolicy() {
        // Locate app/src/main/java regardless of Gradle working directory (root or :app module)
        val candidates = listOf(
            File("src/main/java/com/foodagent/app"),
            File("app/src/main/java/com/foodagent/app")
        )
        val srcRoot = candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main/java/com/foodagent/app from ${File(".").absolutePath}")

        val ktFiles = srcRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("Expected Kotlin source files under $srcRoot", ktFiles.size >= 20)

        // 1. Full-screen Map Explorer MUST NOT regress back to a raw Android Dialog window
        val mapFile = ktFiles.first { it.name == "MapSurfaceSlot.kt" }
        val mapSource = mapFile.readText(Charsets.UTF_8)
        assertFalse(
            "MapSurfaceSlot.kt must render in-Activity edge-to-edge overlay with BackHandler, never Dialog(...)",
            Regex("""\bDialog\s*\(""").containsMatchIn(mapSource)
        )
        assertTrue("MapSurfaceSlot.kt must handle system back via BackHandler", "BackHandler(" in mapSource)
        assertTrue("MapSurfaceSlot.kt must apply safeTopBarPadding()", ".safeTopBarPadding()" in mapSource)
        assertTrue("MapSurfaceSlot.kt must apply safeBottomDockPadding()", ".safeBottomDockPadding(" in mapSource)

        // 2. ZERO raw Dialog(...) calls outside LiquidGlassEngine.kt (every modal MUST use LiquidGlassDialogHost)
        val rawDialogRegex = Regex("""(?<!\w)Dialog\s*\(""")
        val offendingRawDialogs = ktFiles
            .filter { it.name != "LiquidGlassEngine.kt" }
            .filter { rawDialogRegex.containsMatchIn(it.readText(Charsets.UTF_8)) }
            .map { it.name }
        assertTrue(
            "All floating dialogs must use LiquidGlassDialogHost for edge-to-edge cutout + safe-area clamping; raw Dialog( found in: $offendingRawDialogs",
            offendingRawDialogs.isEmpty()
        )

        // 3. Every ModalBottomSheet(...) across the app MUST pass contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
        //    and apply ApplyWindowBehindBlur + safeBottomDockPadding so nav-bar / cutout insets never double-pad or clip!
        val sheetCallRegex = Regex("""ModalBottomSheet\s*\(""")
        ktFiles.forEach { file ->
            val content = file.readText(Charsets.UTF_8)
            val sheetMatches = sheetCallRegex.findAll(content).count()
            if (sheetMatches > 0) {
                val zeroInsetsMatches = Regex("""contentWindowInsets\s*=\s*\{\s*WindowInsets\(\s*0\s*,\s*0\s*,\s*0\s*,\s*0\s*\)\s*\}""")
                    .findAll(content).count()
                assertEquals(
                    "${file.name}: Every ModalBottomSheet must set contentWindowInsets = { WindowInsets(0, 0, 0, 0) } to avoid double bottom nav padding or bottom glass gap",
                    sheetMatches,
                    zeroInsetsMatches
                )
                assertTrue(
                    "${file.name}: ModalBottomSheet must invoke ApplyWindowBehindBlur for cutout-safe edge-to-edge blur",
                    "ApplyWindowBehindBlur(" in content
                )
                assertTrue(
                    "${file.name}: ModalBottomSheet content must apply safeBottomDockPadding",
                    ".safeBottomDockPadding(" in content
                )
            }
        }
    }
}
