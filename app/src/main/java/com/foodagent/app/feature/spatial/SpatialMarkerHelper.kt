package com.foodagent.app.feature.spatial

import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.RestaurantCard
import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.core.model.SpatialMarker
import com.foodagent.app.core.model.SpatialPlan
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class MapCategoryFilter {
    ALL,
    FOOD,
    HOTEL
}

/**
 * Pure Kotlin helper for assembling, ordering, deduplicating, filtering, and serializing
 * numbered spatial markers for the WebView map (zero route polylines, zero Android dependencies).
 */
object SpatialMarkerHelper {

    private const val DEDUP_DISTANCE_KM = 0.25
    private val PAREN_SUFFIX_REGEX = Regex("[（(][^）)]*[）)]")
    private val UNCLOSED_PAREN_REGEX = Regex("[（(].*$")
    private val TRAILING_PUNCT_REGEX = Regex("[\\s·•・\\-—_/、，。：:;；|｜(（]+$")

    /**
     * Produces a clean, dignified display label without dangling parentheses or separators
     * (e.g. "会宾楼鼓楼店(泰州早茶早来泰州)" -> "会宾楼鼓楼店", "泰慢·小随园·早茶下午茶" -> "泰慢·小随园").
     */
    fun shortDisplayName(rawName: String, maxChars: Int = 9): String {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return ""
        val withoutParens = trimmed
            .replace(PAREN_SUFFIX_REGEX, "")
            .replace(UNCLOSED_PAREN_REGEX, "")
            .replace(TRAILING_PUNCT_REGEX, "")
            .trim()
        val base = if (withoutParens.length >= 2) withoutParens else trimmed
        // If still long and separated by middle-dot/dash, prefer leading clean segments
        val candidate = if (base.length > maxChars && base.contains('·')) {
            val parts = base.split('·').map { it.trim() }.filter { it.isNotEmpty() }
            val joined = StringBuilder()
            for (part in parts) {
                val next = if (joined.isEmpty()) part else "${joined}·$part"
                if (next.length <= maxChars || joined.isEmpty()) {
                    joined.clear()
                    joined.append(next)
                } else {
                    break
                }
            }
            joined.toString()
        } else {
            base
        }

        if (candidate.length <= maxChars) {
            return candidate.replace(TRAILING_PUNCT_REGEX, "").ifEmpty { candidate }
        }
        val clipped = candidate.take(maxChars - 1).replace(TRAILING_PUNCT_REGEX, "")
        return if (clipped.isNotEmpty()) "${clipped}…" else candidate.take(maxChars)
    }

    fun isValidCoord(lat: Double?, lng: Double?): Boolean {
        if (lat == null || lng == null) return false
        if (lat.isNaN() || lng.isNaN() || lat.isInfinite() || lng.isInfinite()) return false
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return false
        if (lat == 0.0 && lng == 0.0) return false
        return true
    }

    fun normalizeKind(rawKind: String?): String {
        val k = rawKind.orEmpty().trim().lowercase(Locale.US)
        return when {
            k.contains("hotel") || k.contains("stay") || k.contains("lodg") || k.contains("酒店") -> "hotel"
            k.contains("landmark") || k.contains("origin") || k.contains("station") || k.contains("景区") -> "landmark"
            else -> "restaurant"
        }
    }

    /**
     * Merges markers from [plan] (markers + hotelCandidates) and [restaurants] into a single
     * deduplicated list with contiguous 1-based sequence numbers (`order = 1..N`).
     */
    fun buildOrderedMarkers(
        plan: SpatialPlan?,
        restaurants: List<RestaurantCard> = emptyList()
    ): List<SpatialMarker> {
        val collected = mutableListOf<SpatialMarker>()

        fun tryAdd(candidate: SpatialMarker) {
            if (!isValidCoord(candidate.lat, candidate.lng)) return
            val cleanName = candidate.name.trim()
            if (cleanName.isEmpty()) return
            val normKey = ShopHashUtils.normalizeDedupKey(cleanName)
            val normKind = normalizeKind(candidate.kind)

            val existingIdx = collected.indexOfFirst { existing ->
                val sameName = normKey.isNotEmpty() &&
                    ShopHashUtils.normalizeDedupKey(existing.name) == normKey
                val distKm = haversineKm(existing.lat, existing.lng, candidate.lat, candidate.lng)
                sameName && distKm <= DEDUP_DISTANCE_KM
            }
            if (existingIdx >= 0) {
                val prev = collected[existingIdx]
                collected[existingIdx] = prev.copy(
                    address = prev.address.ifBlank { candidate.address },
                    openingHours = prev.openingHours.ifBlank { candidate.openingHours },
                    rating = prev.rating ?: candidate.rating,
                    price = prev.price.ifBlank { candidate.price },
                    queueStatus = prev.queueStatus.ifBlank { candidate.queueStatus },
                    badge = prev.badge.ifBlank { candidate.badge },
                    order = prev.order ?: candidate.order
                )
            } else {
                collected.add(
                    candidate.copy(
                        id = candidate.id.ifBlank { "mk_${collected.size + 1}" },
                        name = cleanName,
                        kind = normKind
                    )
                )
            }
        }

        // 1. Existing spatialPlan markers (preserving explicit order if provided)
        val sortedPlanMarkers = plan?.markers.orEmpty()
            .sortedWith(compareBy<SpatialMarker> { it.order ?: Int.MAX_VALUE })
        for (m in sortedPlanMarkers) {
            tryAdd(m)
        }

        // 2. Enrich with restaurant cards that have coordinates (in recommendation rank order)
        for (r in restaurants.sortedBy { it.rank }) {
            if (!isValidCoord(r.lat, r.lng)) continue
            tryAdd(
                SpatialMarker(
                    id = r.id.ifBlank { "rest_${r.rank}" },
                    order = r.rank.takeIf { it > 0 },
                    name = r.name,
                    kind = "restaurant",
                    lng = r.lng!!,
                    lat = r.lat!!,
                    address = r.address.ifBlank { r.district },
                    openingHours = r.openingHours,
                    rating = r.rating,
                    price = r.averagePrice.orEmpty(),
                    badge = r.category.ifBlank { r.oneLiner.take(14) }
                )
            )
        }

        // 3. Enrich with Ctrip hotel candidates that have coordinates
        plan?.hotelCandidates.orEmpty().forEachIndexed { idx, h ->
            if (!isValidCoord(h.lat, h.lng)) return@forEachIndexed
            val priceLabel = h.price?.let { "¥$it/晚" }.orEmpty()
            val badgeParts = listOf(h.brand, h.yearLabel).filter { it.isNotBlank() }.joinToString(" · ")
            tryAdd(
                SpatialMarker(
                    id = h.hotelId.ifBlank { "hotel_${idx + 1}" },
                    order = null,
                    name = h.name,
                    kind = "hotel",
                    lng = h.lng!!,
                    lat = h.lat!!,
                    address = h.address.ifBlank { h.zone },
                    openingHours = "24小时入住",
                    rating = h.rating,
                    price = priceLabel,
                    badge = badgeParts.ifBlank { "携程酒店候选" }
                )
            )
        }

        // Normalize to crisp contiguous 1..N sequence numbers
        return collected.mapIndexed { idx, marker ->
            marker.copy(
                id = marker.id.ifBlank { "mk_${idx + 1}" },
                order = idx + 1
            )
        }
    }

    fun filterMarkers(
        markers: List<SpatialMarker>,
        filter: MapCategoryFilter
    ): List<SpatialMarker> = when (filter) {
        MapCategoryFilter.ALL -> markers
        MapCategoryFilter.FOOD -> markers.filter { normalizeKind(it.kind) != "hotel" }
        MapCategoryFilter.HOTEL -> markers.filter { normalizeKind(it.kind) == "hotel" }
    }

    fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        return earthRadiusKm * 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
    }

    fun formatDistanceFromUser(
        marker: SpatialMarker,
        userLocationGcj02: Pair<Double, Double>?
    ): String? {
        if (userLocationGcj02 == null) return null
        val (uLat, uLng) = userLocationGcj02
        if (!isValidCoord(uLat, uLng) || !isValidCoord(marker.lat, marker.lng)) return null
        val km = haversineKm(uLat, uLng, marker.lat, marker.lng)
        return when {
            km < 1.0 -> "距我 ${(km * 1000.0).roundToInt().coerceAtLeast(10)}m"
            km < 100.0 -> String.format(Locale.US, "距我 %.1f km", km)
            else -> String.format(Locale.US, "距我 %d km", km.roundToInt())
        }
    }

    fun toPinnedShop(marker: SpatialMarker): PinnedShop = PinnedShop(
        id = marker.id.ifBlank { ShopHashUtils.computeRestaurantHash32(marker.name) },
        name = marker.name,
        category = if (normalizeKind(marker.kind) == "hotel") "酒店" else marker.badge.ifBlank { "餐饮" },
        rating = marker.rating,
        averagePrice = marker.price.takeIf { it.isNotBlank() },
        district = "",
        address = marker.address,
        openingHours = marker.openingHours,
        lat = marker.lat,
        lng = marker.lng
    )

    /**
     * Serializes the complete WebView state payload for `window.WhereInMap.setState(...)`.
     * Strictly contains ONLY ordered markers and optional user location (ZERO route polylines).
     */
    fun buildMapStateJson(
        markers: List<SpatialMarker>,
        selectedId: String?,
        userLocationGcj02: Pair<Double, Double>?,
        interactive: Boolean,
        topPadding: Int = 36,
        bottomPadding: Int = 28,
        autoFit: Boolean = true
    ): JSONObject {
        val arr = JSONArray()
        markers.forEachIndexed { idx, m ->
            if (!isValidCoord(m.lat, m.lng)) return@forEachIndexed
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("order", m.order ?: (idx + 1))
                    put("name", m.name)
                    put("shortName", shortDisplayName(m.name, maxChars = 9))
                    put("kind", normalizeKind(m.kind))
                    put("lat", m.lat)
                    put("lng", m.lng)
                }
            )
        }
        return JSONObject().apply {
            put("markers", arr)
            if (selectedId != null) put("selectedId", selectedId) else put("selectedId", JSONObject.NULL)
            if (userLocationGcj02 != null && isValidCoord(userLocationGcj02.first, userLocationGcj02.second)) {
                put(
                    "userLocation",
                    JSONObject().apply {
                        put("lat", userLocationGcj02.first)
                        put("lng", userLocationGcj02.second)
                    }
                )
            } else {
                put("userLocation", JSONObject.NULL)
            }
            put("interactive", interactive)
            put("topPadding", topPadding)
            put("bottomPadding", bottomPadding)
            put("autoFit", autoFit)
        }
    }
}
