package com.foodagent.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.foodagent.app.R
import com.foodagent.app.core.model.ShopHashUtils

// Editorial Monochrome + Warm Stone + Low-Chroma Mineral palette
// Pure elevated white cards on warm alabaster canvas — restrained, spacious, architectural.
val PureWhite = Color(0xFFFFFFFF)
val CanvasGray = Color(0xFFF6F6F3)
val SurfaceGray50 = Color(0xFFF6F6F3)
val SurfaceGray100 = Color(0xFFEEECE7)
val SurfaceGray200 = Color(0xFFE5E3DD)
val BorderGray = Color(0xFFE6E4DE)
val BorderSubtle = Color(0xFFF0EEE9)

val InkPrimary = Color(0xFF141517)
val InkSecondary = Color(0xFF52565E)
val InkMuted = Color(0xFF8C9099)
val BrandCharcoal = Color(0xFF17181B)

// Refined Matte Terracotta (Food / Culinary accent — replaces saturated orange)
val AccentOrange = Color(0xFFA65A38)
val AccentOrangeBright = Color(0xFFC27856)
val AccentOrangeSoft = Color(0xFFF7F1EC)

// Botanical Forest Green (Success / Smooth status)
val AccentGreen = Color(0xFF2B6B52)
val AccentGreenSoft = Color(0xFFEDF5F1)

// Warm Ochre Sand (Notice / Queue caution)
val AccentAmber = Color(0xFF946224)
val AccentAmberBar = Color(0xFFB57D36)
val AccentAmberSoft = Color(0xFFF9F4EB)

// Muted Crimson Clay (Closing warning / Error)
val AccentRed = Color(0xFFB33A3A)
val AccentRedSoft = Color(0xFFFAF0F0)

// Deep Mineral Pine-Slate (Hotel / Stay accent — replaces electric violet)
val AccentViolet = Color(0xFF2D5B57)
val AccentVioletSoft = Color(0xFFEEF4F3)
val AccentVioletBorder = Color(0xFFD2E0DE)

// Architectural Steel Blue (Location / Map accent — replaces loud royal blue)
val AccentBlue = Color(0xFF2E5A88)
val AccentBlueSoft = Color(0xFFEFF3F8)

private val FoodAgentLightColors = lightColorScheme(
    primary = BrandCharcoal,
    onPrimary = PureWhite,
    primaryContainer = SurfaceGray100,
    onPrimaryContainer = InkPrimary,
    secondary = AccentOrange,
    onSecondary = PureWhite,
    background = CanvasGray,
    onBackground = InkPrimary,
    surface = PureWhite,
    onSurface = InkPrimary,
    surfaceVariant = CanvasGray,
    onSurfaceVariant = InkSecondary,
    outline = BorderGray,
    error = AccentRed,
    onError = PureWhite
)

@Composable
fun FoodAgentTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FoodAgentLightColors,
        content = content
    )
}

/**
 * Deterministic appetizing fallback photo when an upstream Dianping/XHS shop record
 * lacks a public cover image URL.
 */
fun fallbackShopDrawableRes(shopName: String, rank: Int = 0): Int {
    val key = ShopHashUtils.normalizeDedupKey(shopName)
    return when {
        "荣华" in key || "包" in key || "饺" in key || "烧麦" in key -> R.drawable.img_food_buns
        rank % 2 == 0 && rank > 0 -> R.drawable.img_food_buns
        else -> R.drawable.img_food_morning_tea
    }
}
