package com.foodagent.app.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font as PlatformFont
import android.graphics.fonts.FontFamily as PlatformFontFamily
import android.graphics.fonts.FontVariationAxis
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.foodagent.app.R
import com.foodagent.app.core.model.ShopHashUtils
import java.util.concurrent.ConcurrentHashMap

// =============================================================================
// Celadon Liquid Glass Palette (青瓷液态玻璃 · iOS 26 Calibrated)
// Luminous porcelain-celadon aurora canvas + optical glass tints + mineral turn tokens.
// =============================================================================
val PureWhite = Color(0xFFFFFFFF)
val CeladonCanvas = Color(0xFFEDF6F5)
val CeladonCanvasTop = Color(0xFFE5F4F2)
val CeladonCanvasBottom = Color(0xFFF5F9F8)

val GlassSurface = Color(0xB8FFFFFF)
val GlassSurfaceSoft = Color(0xD9F7FBFA)
val GlassMuted = Color(0xB8EEF6F5)
val GlassBorder = Color(0xFFD5E6E3)
val GlassBorderSubtle = Color(0xFFE4F0EE)
val GlassHighlight = Color(0xF5FFFFFF)
val DarkGlassSurface = Color(0xE00B1D1F)

// Primary Celadon & Deep Ink (Calibrated 1:1 with Figma iOS 26 Prototype)
val CeladonPrimary = Color(0xFF0D7A72)
val CeladonDark = Color(0xFF0F5954)
val CeladonSoft = Color(0xFFCCFBF1)
val CeladonSoftBorder = Color(0xFF99E6D8)
val CeladonDeepInk = Color(0xFF0B1D1F)

// Semantic Liquid Glass Tints (Mint / Amber / Rose)
val MintSoft = Color(0xFFCCFBF1)
val AmberSoftGlass = Color(0xFFFEF3C7)
val AmberInk = Color(0xFF92400E)
val RoseSoft = Color(0xFFFFE4E6)
val RosePrimary = Color(0xFFBE123C)

// Multi-Turn Mineral Marker Palette
val TurnColor1 = Color(0xFF0F8B7D) // 第1轮：青瓷绿
val TurnColor2 = Color(0xFFC46A2B) // 第2轮：釉陶橘
val TurnColor3 = Color(0xFF2E628C) // 第3轮：靛青蓝
val TurnColor4 = Color(0xFF6E5A94) // 第4轮：苍苔紫
val TurnColor5 = Color(0xFF3D7A56) // 第5轮：松针绿
val TurnColor6 = Color(0xFFA65063) // 第6轮：胭脂陶

val TurnSoft1 = Color(0xFFE4F4F1)
val TurnSoft2 = Color(0xFFFBF0E7)
val TurnSoft3 = Color(0xFFEBF3FA)
val TurnSoft4 = Color(0xFFF2EFF8)
val TurnSoft5 = Color(0xFFEAF5EE)
val TurnSoft6 = Color(0xFFFAEEF1)

val AppleGpsBlue = Color(0xFF007AFF)

// Backward-compatible semantic aliases unified to Celadon Liquid Glass
val CanvasGray = CeladonCanvas
val SurfaceGray50 = CeladonCanvas
val SurfaceGray100 = GlassMuted
val SurfaceGray200 = Color(0xFFE2ECEA)
val BorderGray = GlassBorder
val BorderSubtle = GlassBorderSubtle

val InkPrimary = Color(0xFF102022)
val InkSecondary = Color(0xFF475C5E)
val InkMuted = Color(0xFF7B9092)
val BrandCharcoal = CeladonDeepInk

val AccentOrange = Color(0xFFC46A2B)
val AccentOrangeBright = Color(0xFFD98245)
val AccentOrangeSoft = Color(0xFFFBF0E7)

val AccentGreen = CeladonPrimary
val AccentGreenSoft = CeladonSoft

val AccentAmber = Color(0xFFA66B1F)
val AccentAmberBar = Color(0xFFC98A32)
val AccentAmberSoft = Color(0xFFFAF3E6)

val AccentRed = Color(0xFFC43B3B)
val AccentRedSoft = Color(0xFFFCF0F0)

val AccentViolet = Color(0xFF2E628C)
val AccentVioletSoft = Color(0xFFEBF3FA)
val AccentVioletBorder = Color(0xFFC8DCEE)

val AccentBlue = Color(0xFF2E628C)
val AccentBlueSoft = Color(0xFFEBF3FA)

private val turnColorPalette = listOf(
    TurnColor1,
    TurnColor2,
    TurnColor3,
    TurnColor4,
    TurnColor5,
    TurnColor6
)

private val turnSoftPalette = listOf(
    TurnSoft1,
    TurnSoft2,
    TurnSoft3,
    TurnSoft4,
    TurnSoft5,
    TurnSoft6
)

private val turnHexPalette = listOf(
    "#0F8B7D",
    "#C46A2B",
    "#2E628C",
    "#6E5A94",
    "#3D7A56",
    "#A65063"
)

fun turnColorForIndex(turnIndex: Int): Color {
    if (turnIndex <= 0) return TurnColor1
    return turnColorPalette[(turnIndex - 1) % turnColorPalette.size]
}

fun turnSoftColorForIndex(turnIndex: Int): Color {
    if (turnIndex <= 0) return TurnSoft1
    return turnSoftPalette[(turnIndex - 1) % turnSoftPalette.size]
}

fun turnHexForIndex(turnIndex: Int): String {
    if (turnIndex <= 0) return turnHexPalette[0]
    return turnHexPalette[(turnIndex - 1) % turnHexPalette.size]
}

// =============================================================================
// Calibrated Typography: Inter-VF (Latin/Digits/Tabular) + Noto Sans SC VF (CJK)
// Uses PingFang-SC optical weights (390 / 480 / 560 / 590) via CustomFallbackBuilder on API 29+.
// =============================================================================

@RequiresApi(Build.VERSION_CODES.Q)
private object InterNotoFallbackLoader : AndroidFont.TypefaceLoader {
    private val cache = ConcurrentHashMap<String, Typeface>()

    override fun loadBlocking(context: Context, font: AndroidFont): Typeface? {
        val spec = font as? InterNotoAndroidFont ?: return null
        val key = "${spec.latinWeight}_${spec.cjkWeight}"
        return cache.getOrPut(key) {
            runCatching {
                val res = context.resources
                val interFont = PlatformFont.Builder(res, R.font.inter_vf)
                    .setWeight(spec.latinWeight)
                    .setFontVariationSettings(arrayOf(FontVariationAxis("wght", spec.latinWeight.toFloat())))
                    .build()
                val notoFont = PlatformFont.Builder(res, R.font.noto_sans_sc_vf)
                    .setWeight(spec.cjkWeight)
                    .setFontVariationSettings(arrayOf(FontVariationAxis("wght", spec.cjkWeight.toFloat())))
                    .build()
                Typeface.CustomFallbackBuilder(PlatformFontFamily.Builder(interFont).build())
                    .addCustomFallback(PlatformFontFamily.Builder(notoFont).build())
                    .build()
            }.getOrElse {
                Typeface.DEFAULT
            }
        }
    }

    override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface? {
        return loadBlocking(context, font)
    }
}

@OptIn(ExperimentalTextApi::class)
@RequiresApi(Build.VERSION_CODES.Q)
private class InterNotoAndroidFont(
    override val weight: FontWeight,
    val latinWeight: Int,
    val cjkWeight: Int
) : AndroidFont(
    loadingStrategy = FontLoadingStrategy.Blocking,
    typefaceLoader = InterNotoFallbackLoader,
    variationSettings = FontVariation.Settings()
) {
    override val style: FontStyle = FontStyle.Normal
}

@OptIn(ExperimentalTextApi::class)
val CeladonFontFamily: FontFamily by lazy {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        FontFamily(
            InterNotoAndroidFont(FontWeight.Normal, latinWeight = 400, cjkWeight = 390),
            InterNotoAndroidFont(FontWeight.Medium, latinWeight = 500, cjkWeight = 480),
            InterNotoAndroidFont(FontWeight.SemiBold, latinWeight = 600, cjkWeight = 560),
            InterNotoAndroidFont(FontWeight.Bold, latinWeight = 700, cjkWeight = 590)
        )
    } else {
        FontFamily(
            Font(
                resId = R.font.noto_sans_sc_vf,
                weight = FontWeight.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(390))
            ),
            Font(
                resId = R.font.noto_sans_sc_vf,
                weight = FontWeight.Medium,
                variationSettings = FontVariation.Settings(FontVariation.weight(480))
            ),
            Font(
                resId = R.font.noto_sans_sc_vf,
                weight = FontWeight.SemiBold,
                variationSettings = FontVariation.Settings(FontVariation.weight(560))
            ),
            Font(
                resId = R.font.noto_sans_sc_vf,
                weight = FontWeight.Bold,
                variationSettings = FontVariation.Settings(FontVariation.weight(590))
            )
        )
    }
}

private val defaultTypo = Typography()
private fun TextStyle.withCeladonFont(): TextStyle = copy(
    fontFamily = CeladonFontFamily,
    fontFeatureSettings = "tnum"
)

val CeladonTypography = Typography(
    displayLarge = defaultTypo.displayLarge.withCeladonFont().copy(fontSize = 32.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold),
    displayMedium = defaultTypo.displayMedium.withCeladonFont().copy(fontSize = 28.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
    displaySmall = defaultTypo.displaySmall.withCeladonFont().copy(fontSize = 26.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
    headlineLarge = defaultTypo.headlineLarge.withCeladonFont().copy(fontSize = 24.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold),
    headlineMedium = defaultTypo.headlineMedium.withCeladonFont().copy(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
    headlineSmall = defaultTypo.headlineSmall.withCeladonFont().copy(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleLarge = defaultTypo.titleLarge.withCeladonFont().copy(fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold),
    titleMedium = defaultTypo.titleMedium.withCeladonFont().copy(fontSize = 17.5.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = defaultTypo.titleSmall.withCeladonFont().copy(fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = defaultTypo.bodyLarge.withCeladonFont().copy(fontSize = 15.5.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = defaultTypo.bodyMedium.withCeladonFont().copy(fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.Normal),
    bodySmall = defaultTypo.bodySmall.withCeladonFont().copy(fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
    labelLarge = defaultTypo.labelLarge.withCeladonFont().copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = defaultTypo.labelMedium.withCeladonFont().copy(fontSize = 13.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
    labelSmall = defaultTypo.labelSmall.withCeladonFont().copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
)

private val FoodAgentLightColors = lightColorScheme(
    primary = CeladonPrimary,
    onPrimary = PureWhite,
    primaryContainer = CeladonSoft,
    onPrimaryContainer = CeladonDark,
    secondary = TurnColor3,
    onSecondary = PureWhite,
    background = CeladonCanvas,
    onBackground = InkPrimary,
    surface = GlassSurface,
    onSurface = InkPrimary,
    surfaceVariant = GlassMuted,
    onSurfaceVariant = InkSecondary,
    outline = GlassBorder,
    outlineVariant = GlassBorderSubtle,
    error = AccentRed,
    onError = PureWhite
)

@Composable
fun FoodAgentTheme(content: @Composable () -> Unit) {
    ProvideAdaptiveScreenSpec {
        MaterialTheme(
            colorScheme = FoodAgentLightColors,
            typography = CeladonTypography,
            content = content
        )
    }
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
