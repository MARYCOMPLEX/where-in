package com.foodagent.app.feature.chat.components

import android.content.Context
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.foodagent.app.core.model.ShopPhotoUrlUtils
import com.foodagent.app.ui.theme.AccentOrangeBright
import com.foodagent.app.ui.theme.CeladonCanvas
import com.foodagent.app.ui.theme.CeladonDeepInk
import com.foodagent.app.ui.theme.CeladonPrimary
import com.foodagent.app.ui.theme.CeladonSoft
import com.foodagent.app.ui.theme.CeladonSoftBorder
import com.foodagent.app.ui.theme.GlassMuted
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.LiquidGlassBox
import com.foodagent.app.ui.theme.LiquidGlassDialogHost
import com.foodagent.app.ui.theme.LiquidGlassOrb
import com.foodagent.app.ui.theme.LiquidGlassPill
import com.foodagent.app.ui.theme.LiquidGlassTier
import com.foodagent.app.ui.theme.LocalAdaptiveScreenSpec
import com.foodagent.app.ui.theme.PureWhite
import com.foodagent.app.ui.theme.safeHorizontalEdges
import kotlinx.coroutines.launch
import java.util.Locale

private const val DESKTOP_IMAGE_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

/**
 * Builds a Coil [ImageRequest] normalized to HTTPS with platform-appropriate `Referer` and
 * `User-Agent` headers so Dianping (`meituan.net` / `dpfile.com`), AMap (`autonavi.com`),
 * and Xiaohongshu (`xhscdn.com`) CDN images load reliably without hotlink 403 failures.
 */
fun buildShopImageRequest(context: Context, rawUrl: String?): ImageRequest? {
    val normalized = ShopPhotoUrlUtils.normalize(rawUrl) ?: return null
    val host = runCatching { Uri.parse(normalized).host.orEmpty().lowercase(Locale.US) }.getOrDefault("")
    val referer = when {
        "meituan.net" in host || "dpfile.com" in host || "dianping.com" in host -> "https://www.dianping.com/"
        "xhscdn.com" in host || "xiaohongshu.com" in host -> "https://www.xiaohongshu.com/"
        "autonavi.com" in host || "amap.com" in host -> "https://ditu.amap.com/"
        else -> null
    }
    return ImageRequest.Builder(context)
        .data(normalized)
        .addHeader("User-Agent", DESKTOP_IMAGE_UA)
        .addHeader("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
        .apply {
            if (referer != null) addHeader("Referer", referer)
        }
        .crossfade(true)
        .build()
}

/**
 * Real merchant cover thumbnail with honest Celadon frosted fallback (NEVER displays deceptive
 * mismatched stock food photos when a shop has no fetched photo).
 */
@Composable
fun ShopCoverThumbnail(
    photoUrl: String?,
    shopName: String,
    category: String,
    size: Dp,
    cornerRadius: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val request = remember(photoUrl) { buildShopImageRequest(context, photoUrl) }
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(GlassMuted)
            .border(1.dp, CeladonSoftBorder.copy(alpha = 0.55f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (request != null) {
            SubcomposeAsyncImage(
                model = request,
                contentDescription = shopName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(CeladonSoft.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = CeladonPrimary.copy(alpha = 0.6f)
                        )
                    }
                },
                error = {
                    HonestShopThumbEmblem(category = category, compact = size < 56.dp)
                }
            )
        } else {
            HonestShopThumbEmblem(category = category, compact = size < 56.dp)
        }
    }
}

@Composable
private fun HonestShopThumbEmblem(category: String, compact: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(CeladonSoft.copy(alpha = 0.85f), CeladonCanvas)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(4.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Restaurant,
                contentDescription = null,
                tint = CeladonPrimary,
                modifier = Modifier.size(if (compact) 18.dp else 22.dp)
            )
            if (!compact && category.isNotBlank()) {
                Text(
                    text = category.take(4),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CeladonPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Multi-photo swipeable Liquid Glass hero gallery for `ShopDetailBottomSheet`:
 * - Slide #0 is guaranteed to be the real Dianping storefront cover (when collected);
 * - Supports horizontal swipe across Dianping album + AMap photos with `1 / N 相册` badge,
 *   animated page dots, and tap-to-open full-screen gallery lightbox;
 * - When zero real photos are available, renders an honest Celadon storefront card with a
 *   direct link to view the real album on Dianping instead of a misleading stock food image.
 */
@Composable
fun ShopDetailHeroPhotoCarousel(
    photos: List<String>,
    shopName: String,
    category: String,
    rating: Double?,
    rank: Int,
    onOpenDianpingAlbum: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var lightboxInitialPage by remember(shopName, photos) { mutableStateOf<Int?>(null) }

    if (photos.isNotEmpty()) {
        val pagerState = rememberPagerState(pageCount = { photos.size })
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(216.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(CeladonDeepInk.copy(alpha = 0.08f))
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val url = photos[page]
                val req = remember(url) { buildShopImageRequest(context, url) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { lightboxInitialPage = page },
                    contentAlignment = Alignment.Center
                ) {
                    if (req != null) {
                        SubcomposeAsyncImage(
                            model = req,
                            contentDescription = "$shopName 门店实拍 ${page + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            loading = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(CeladonCanvas),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(26.dp),
                                        strokeWidth = 2.5.dp,
                                        color = CeladonPrimary
                                    )
                                }
                            },
                            error = {
                                HonestShopHeroPlaceholder(
                                    category = category,
                                    onOpenDianpingAlbum = onOpenDianpingAlbum
                                )
                            }
                        )
                    } else {
                        HonestShopHeroPlaceholder(
                            category = category,
                            onOpenDianpingAlbum = onOpenDianpingAlbum
                        )
                    }
                }
            }

            // Subtle bottom contrast vignette so page dots & album counter pill stay crisp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0x66081618))
                        )
                    )
            )

            // Top-Left Rating & Provenance Pill
            HeroRatingPill(
                rating = rating,
                rank = rank,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
            )

            // Top-Right Close Orb
            LiquidGlassOrb(
                icon = Icons.Outlined.Close,
                contentDescription = "关闭",
                onClick = onClose,
                size = 38.dp,
                iconSize = 18.dp,
                tier = LiquidGlassTier.DarkOverlay,
                hazeState = null,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
            )

            // Bottom-Center Page Indicator Dots (when multi-photo, spring-elastic width)
            if (photos.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dotCount = minOf(photos.size, 8)
                    repeat(dotCount) { idx ->
                        val active = pagerState.currentPage == idx ||
                            (idx == dotCount - 1 && pagerState.currentPage >= dotCount)
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 16.dp else 5.dp,
                            animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
                            label = "hero_dot_width"
                        )
                        val dotColor by animateColorAsState(
                            targetValue = if (active) PureWhite else PureWhite.copy(alpha = 0.50f),
                            animationSpec = tween(180),
                            label = "hero_dot_color"
                        )
                        Box(
                            modifier = Modifier
                                .height(5.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                }
            }

            // Bottom-Right Multi-Photo Album Counter / Fullscreen Trigger Pill
            LiquidGlassBox(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp),
                tier = LiquidGlassTier.DarkOverlay,
                cornerRadius = 999.dp,
                hazeState = null,
                onClick = { lightboxInitialPage = pagerState.currentPage }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoLibrary,
                        contentDescription = null,
                        tint = PureWhite,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (photos.size > 1) "${pagerState.currentPage + 1} / ${photos.size} 相册" else "查看原图",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PureWhite
                    )
                }
            }
        }
    } else {
        // Honest Empty-Photo Storefront Header (zero deceptive mismatched stock food photos!)
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(176.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, CeladonSoftBorder, RoundedCornerShape(24.dp))
        ) {
            HonestShopHeroPlaceholder(
                category = category,
                onOpenDianpingAlbum = onOpenDianpingAlbum
            )
            HeroRatingPill(
                rating = rating,
                rank = rank,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
            )
            LiquidGlassOrb(
                icon = Icons.Outlined.Close,
                contentDescription = "关闭",
                onClick = onClose,
                size = 38.dp,
                iconSize = 18.dp,
                tier = LiquidGlassTier.DarkOverlay,
                hazeState = null,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
            )
        }
    }

    val openPage = lightboxInitialPage
    if (openPage != null && photos.isNotEmpty()) {
        ShopPhotoLightboxDialog(
            shopName = shopName,
            photos = photos,
            initialPage = openPage,
            onDismiss = { lightboxInitialPage = null }
        )
    }
}

@Composable
private fun HeroRatingPill(
    rating: Double?,
    rank: Int,
    modifier: Modifier = Modifier
) {
    LiquidGlassBox(
        modifier = modifier,
        tier = LiquidGlassTier.DarkOverlay,
        cornerRadius = 999.dp,
        hazeState = null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (rating != null) {
                Text(
                    text = "★ ${String.format(Locale.US, "%.1f", rating)}",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentOrangeBright
                )
            }
            Text(
                text = "· 多源核验 #$rank",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = PureWhite
            )
        }
    }
}

@Composable
private fun HonestShopHeroPlaceholder(
    category: String,
    onOpenDianpingAlbum: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        CeladonSoft.copy(alpha = 0.72f),
                        CeladonCanvas,
                        Color(0xFFFAF3E6).copy(alpha = 0.78f)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 56.dp, start = 16.dp, end = 16.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Storefront,
                    contentDescription = null,
                    tint = CeladonPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (category.isNotBlank()) "$category · 暂未采集到门店实拍图" else "暂未采集到门店实拍图",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkSecondary
                )
            }
            LiquidGlassPill(
                text = "去大众点评查看真实封面与相册 →",
                tier = LiquidGlassTier.ClearCapsule,
                hazeState = null,
                textColor = CeladonPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                minHeight = 32.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 5.dp),
                onClick = onOpenDianpingAlbum
            )
        }
    }
}

/**
 * Full-screen swipeable Liquid Glass photo gallery lightbox using [LiquidGlassDialogHost]
 * (edge-to-edge cutout & safe-area compliant).
 */
@Composable
private fun ShopPhotoLightboxDialog(
    shopName: String,
    photos: List<String>,
    initialPage: Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val spec = LocalAdaptiveScreenSpec.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, (photos.size - 1).coerceAtLeast(0)),
        pageCount = { photos.size }
    )

    LiquidGlassDialogHost(
        onDismissRequest = onDismiss,
        blurRadiusPx = 64,
        dimAmount = 0.62f,
        verticalSafeMargin = 10.dp
    ) {
        LiquidGlassBox(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .safeHorizontalEdges(spec = spec),
            tier = LiquidGlassTier.DarkOverlay,
            cornerRadius = 28.dp,
            hazeState = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = shopName,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = PureWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "实拍相册 · 第 ${pagerState.currentPage + 1} / ${photos.size} 张 · 左右滑动切换",
                            fontSize = 12.sp,
                            color = PureWhite.copy(alpha = 0.72f)
                        )
                    }
                    LiquidGlassOrb(
                        icon = Icons.Outlined.Close,
                        contentDescription = "关闭相册",
                        onClick = onDismiss,
                        size = 38.dp,
                        iconSize = 18.dp,
                        tier = LiquidGlassTier.ClearCapsule,
                        hazeState = null
                    )
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF071112))
                ) { page ->
                    val req = remember(photos[page]) { buildShopImageRequest(context, photos[page]) }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (req != null) {
                            SubcomposeAsyncImage(
                                model = req,
                                contentDescription = "$shopName 原图 ${page + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                                loading = {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(30.dp),
                                        strokeWidth = 2.5.dp,
                                        color = CeladonSoft
                                    )
                                },
                                error = {
                                    Text(
                                        text = "该实拍图暂无法加载",
                                        fontSize = 13.sp,
                                        color = PureWhite.copy(alpha = 0.7f)
                                    )
                                }
                            )
                        }
                    }
                }

                if (photos.size > 1) {
                    val thumbStripState = rememberLazyListState()
                    LaunchedEffect(pagerState.currentPage) {
                        val vw = thumbStripState.layoutInfo.viewportSize.width
                        val itemW = thumbStripState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 120
                        val offset = if (vw > 0) -((vw - itemW) / 2).coerceAtLeast(0) else 0
                        thumbStripState.animateScrollToItem(pagerState.currentPage, offset)
                    }
                    LazyRow(
                        state = thumbStripState,
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        itemsIndexed(photos) { idx, url ->
                            val selected = pagerState.currentPage == idx
                            val thumbReq = remember(url) { buildShopImageRequest(context, url) }
                            val thumbBorder by animateColorAsState(
                                targetValue = if (selected) CeladonSoft else PureWhite.copy(alpha = 0.25f),
                                animationSpec = tween(180),
                                label = "lightbox_thumb_border"
                            )
                            val thumbScale by animateFloatAsState(
                                targetValue = if (selected) 1.04f else 0.94f,
                                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium),
                                label = "lightbox_thumb_scale"
                            )
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .graphicsLayer {
                                        scaleX = thumbScale
                                        scaleY = thumbScale
                                    }
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = thumbBorder,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        scope.launch { pagerState.animateScrollToPage(idx) }
                                    }
                            ) {
                                if (thumbReq != null) {
                                    SubcomposeAsyncImage(
                                        model = thumbReq,
                                        contentDescription = "缩略图 ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
