package com.foodagent.app.feature.spatial

import com.foodagent.app.core.model.ChatMessage
import com.foodagent.app.core.model.MessageRole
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

enum class MapScope {
    CONVERSATION,
    PINNED
}

data class MapTurnLegendItem(
    val turnIndex: Int,
    val colorHex: String,
    val shortLabel: String,
    val promptText: String,
    val timestampMs: Long,
    val markerCount: Int,
    val assistantMessageId: String
)

data class ConversationMapBundle(
    val markers: List<SpatialMarker>,
    val turns: List<MapTurnLegendItem>
) {
    val isEmpty: Boolean get() = markers.isEmpty()
}

/**
 * Pure Kotlin helper for assembling, ordering, deduplicating, filtering, and serializing
 * turn-colored spatial markers for the WebView map (zero route polylines, zero Android dependencies).
 */
object SpatialMarkerHelper {

    private const val DEDUP_DISTANCE_KM = 0.25
    private val PAREN_SUFFIX_REGEX = Regex("[（(][^）)]*[）)]")
    private val UNCLOSED_PAREN_REGEX = Regex("[（(].*$")
    private val TRAILING_PUNCT_REGEX = Regex("[\\s·•・\\-—_/、，。：:;；|｜(（]+$")

    private val TURN_HEX_PALETTE = listOf(
        "#0F8B7D", // Turn 1: Celadon Green (青瓷绿)
        "#C46A2B", // Turn 2: Terracotta Orange (釉陶橘)
        "#2E628C", // Turn 3: Mineral Indigo (靛青蓝)
        "#6E5A94", // Turn 4: Moss Purple (苍苔紫)
        "#3D7A56", // Turn 5: Pine Green (松针绿)
        "#A65063"  // Turn 6: Clay Rose (胭脂陶)
    )

    fun turnHexForIndex(turnIndex: Int): String {
        if (turnIndex <= 0) return TURN_HEX_PALETTE[0]
        return TURN_HEX_PALETTE[(turnIndex - 1) % TURN_HEX_PALETTE.size]
    }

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
     * Derives a concise 4-8 character topic label for a conversation turn to show in the legend.
     */
    fun deriveTurnShortLabel(prompt: String, turnMarkers: List<SpatialMarker>): String {
        val p = prompt.trim()
        val hasHotels = turnMarkers.any { normalizeKind(it.kind) == "hotel" }
        val hasFoods = turnMarkers.any { normalizeKind(it.kind) != "hotel" }
        return when {
            "酒店" in p || "住宿" in p || (hasHotels && !hasFoods) -> {
                when {
                    "200" in p -> "200内酒店"
                    "华住" in p || "如家" in p -> "连锁酒店候选"
                    else -> "酒店候选"
                }
            }
            "早茶" in p && "小吃" in p -> "早茶与小吃"
            "早茶" in p -> "本地早茶"
            "小吃" in p || "烧饼" in p || "夜市" in p -> "特色小吃"
            "夜宵" in p || "烧烤" in p -> "夜宵烧烤"
            "咖啡" in p || "下午茶" in p -> "咖啡下午茶"
            "排程" in p || "行程" in p || "汇合" in p || "顺路" in p -> "行程排程"
            p.isNotBlank() -> {
                val cleaned = p
                    .replace(Regex("^(帮我|请帮我|请问|顺便帮我|我想|给我|查一下|找一家|找一下|推荐一下|推荐)"), "")
                    .replace(Regex("[，。！？?!、；;：:\\s]+.*$"), "")
                    .trim()
                if (cleaned.length >= 2) cleaned.take(8) else p.take(8)
            }
            else -> if (hasHotels) "酒店候选" else "候选点位"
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
        collectMarkersFromTurn(
            plan = plan,
            restaurants = restaurants,
            turnIndex = 1,
            turnLabel = "",
            turnPrompt = "",
            turnTimestampMs = 0L,
            target = collected
        )
        return collected.mapIndexed { idx, marker ->
            marker.copy(
                id = marker.id.ifBlank { "mk_${idx + 1}" },
                order = idx + 1
            )
        }
    }

    /**
     * Aggregates ALL retrieved markers across ALL turns of a conversation, stamping each marker
     * with its originating 1-based `turnIndex`, concise `turnLabel`, verbatim `turnPrompt`, and
     * building the corresponding multi-turn color legend (`MapTurnLegendItem`).
     */
    fun buildConversationMarkers(messages: List<ChatMessage>): ConversationMapBundle {
        val collected = mutableListOf<SpatialMarker>()
        val turnMetaByIndex = LinkedHashMap<Int, Triple<String, Long, String>>() // turnIdx -> (prompt, ts, assistantMsgId)
        val turnRawMarkers = LinkedHashMap<Int, MutableList<SpatialMarker>>()

        var currentTurnIndex = 0
        var currentPrompt = ""
        var currentTimestamp = 0L

        for (msg in messages) {
            if (msg.role == MessageRole.USER) {
                currentTurnIndex += 1
                currentPrompt = msg.content.trim()
                currentTimestamp = msg.createdAt
            } else {
                val turnIdx = if (currentTurnIndex <= 0) 1 else currentTurnIndex
                val perTurnLocal = mutableListOf<SpatialMarker>()
                collectMarkersFromTurn(
                    plan = msg.spatialPlan,
                    restaurants = msg.restaurants,
                    turnIndex = turnIdx,
                    turnLabel = "",
                    turnPrompt = currentPrompt,
                    turnTimestampMs = if (currentTimestamp > 0L) currentTimestamp else msg.createdAt,
                    target = perTurnLocal
                )
                if (perTurnLocal.isNotEmpty()) {
                    val label = deriveTurnShortLabel(currentPrompt, perTurnLocal)
                    turnMetaByIndex.putIfAbsent(
                        turnIdx,
                        Triple(
                            currentPrompt.ifBlank { "第 $turnIdx 轮探店检索" },
                            if (currentTimestamp > 0L) currentTimestamp else msg.createdAt,
                            msg.id
                        )
                    )
                    val stamped = perTurnLocal.map { it.copy(turnLabel = label) }
                    turnRawMarkers.getOrPut(turnIdx) { mutableListOf() }.addAll(stamped)
                    for (m in stamped) {
                        mergeCandidateIntoList(m, collected)
                    }
                }
            }
        }

        val orderedMarkers = collected.mapIndexed { idx, marker ->
            marker.copy(
                id = marker.id.ifBlank { "mk_${idx + 1}" },
                order = idx + 1
            )
        }

        // Count unique deduplicated markers belonging to each turn
        val countsByTurn = orderedMarkers.groupingBy { it.turnIndex }.eachCount()
        val turns = turnMetaByIndex.entries.mapNotNull { (turnIdx, triple) ->
            val count = countsByTurn[turnIdx] ?: 0
            if (count <= 0) return@mapNotNull null
            val firstMarker = orderedMarkers.firstOrNull { it.turnIndex == turnIdx }
            val shortLabel = firstMarker?.turnLabel?.takeIf { it.isNotBlank() }
                ?: deriveTurnShortLabel(triple.first, turnRawMarkers[turnIdx].orEmpty())
            MapTurnLegendItem(
                turnIndex = turnIdx,
                colorHex = turnHexForIndex(turnIdx),
                shortLabel = shortLabel,
                promptText = triple.first,
                timestampMs = triple.second,
                markerCount = count,
                assistantMessageId = triple.third
            )
        }

        return ConversationMapBundle(markers = orderedMarkers, turns = turns)
    }

    /**
     * Builds the user's Pinned Subset markers (`我的预选`), preserving each item's turn index,
     * turn prompt, and sequence number from the active conversation when available, and gracefully
     * including cross-session geocoded pinned shops/hotels too.
     */
    fun buildPinnedSubsetMarkers(
        conversationMarkers: List<SpatialMarker>,
        pinnedShops: List<PinnedShop>
    ): List<SpatialMarker> {
        if (pinnedShops.isEmpty()) return emptyList()
        val out = mutableListOf<SpatialMarker>()
        val usedKeys = HashSet<String>()

        // Put pinned hotel first (if any), followed by pinned restaurants
        val orderedPins = pinnedShops.sortedBy { if (it.isHotel) 0 else 1 }

        for (pin in orderedPins) {
            val normPinName = ShopHashUtils.normalizeDedupKey(pin.name)
            val matched = conversationMarkers.firstOrNull { mk ->
                mk.id == pin.id ||
                    (normPinName.isNotEmpty() && ShopHashUtils.normalizeDedupKey(mk.name) == normPinName)
            }
            if (matched != null) {
                val dedupKey = ShopHashUtils.normalizeDedupKey(matched.name).ifEmpty { matched.id }
                if (usedKeys.add(dedupKey)) {
                    out.add(matched)
                }
            } else if (isValidCoord(pin.lat, pin.lng)) {
                val dedupKey = normPinName.ifEmpty { pin.id }
                if (usedKeys.add(dedupKey)) {
                    out.add(
                        SpatialMarker(
                            id = pin.id,
                            order = out.size + 1,
                            name = pin.name,
                            kind = if (pin.isHotel) "hotel" else "restaurant",
                            lng = pin.lng!!,
                            lat = pin.lat!!,
                            address = pin.address.ifBlank { pin.district },
                            openingHours = pin.openingHours,
                            rating = pin.rating,
                            price = pin.averagePrice.orEmpty(),
                            badge = if (pin.isHotel) {
                                listOf(pin.brand, pin.yearLabel).filter { it.isNotBlank() }.joinToString(" · ")
                                    .ifBlank { "已选起点酒店" }
                            } else {
                                pin.category.ifBlank { "预选门店" }
                            },
                            turnIndex = 0,
                            turnLabel = "跨会话预选",
                            turnPrompt = "来自之前会话加入预选车的收藏点位",
                            turnTimestampMs = pin.pinnedAt,
                            tel = pin.tel
                        )
                    )
                }
            }
        }
        return out
    }

    private fun collectMarkersFromTurn(
        plan: SpatialPlan?,
        restaurants: List<RestaurantCard>,
        turnIndex: Int,
        turnLabel: String,
        turnPrompt: String,
        turnTimestampMs: Long,
        target: MutableList<SpatialMarker>
    ) {
        val sortedPlanMarkers = plan?.markers.orEmpty()
            .sortedWith(compareBy<SpatialMarker> { it.order ?: Int.MAX_VALUE })
        for (m in sortedPlanMarkers) {
            mergeCandidateIntoList(
                m.copy(
                    turnIndex = turnIndex,
                    turnLabel = m.turnLabel.ifBlank { turnLabel },
                    turnPrompt = m.turnPrompt.ifBlank { turnPrompt },
                    turnTimestampMs = if (m.turnTimestampMs > 0L) m.turnTimestampMs else turnTimestampMs
                ),
                target
            )
        }

        for (r in restaurants.sortedBy { it.rank }) {
            if (!isValidCoord(r.lat, r.lng)) continue
            mergeCandidateIntoList(
                SpatialMarker(
                    id = r.id.ifBlank { "rest_${turnIndex}_${r.rank}" },
                    order = r.rank.takeIf { it > 0 },
                    name = r.name,
                    kind = "restaurant",
                    lng = r.lng!!,
                    lat = r.lat!!,
                    address = r.address.ifBlank { r.district },
                    openingHours = r.openingHours,
                    rating = r.rating,
                    price = r.averagePrice.orEmpty(),
                    badge = r.category.ifBlank { r.oneLiner.take(14) },
                    turnIndex = turnIndex,
                    turnLabel = turnLabel,
                    turnPrompt = turnPrompt,
                    turnTimestampMs = turnTimestampMs,
                    tel = r.tel
                ),
                target
            )
        }

        plan?.hotelCandidates.orEmpty().forEachIndexed { idx, h ->
            if (!isValidCoord(h.lat, h.lng)) return@forEachIndexed
            val priceLabel = h.price?.let { "¥$it/晚" }.orEmpty()
            val badgeParts = listOf(h.brand, h.yearLabel).filter { it.isNotBlank() }.joinToString(" · ")
            mergeCandidateIntoList(
                SpatialMarker(
                    id = h.hotelId.ifBlank { "hotel_${turnIndex}_${idx + 1}" },
                    order = null,
                    name = h.name,
                    kind = "hotel",
                    lng = h.lng!!,
                    lat = h.lat!!,
                    address = h.address.ifBlank { h.zone },
                    openingHours = "24h 前台",
                    rating = h.rating,
                    price = priceLabel,
                    badge = badgeParts.ifBlank { "携程酒店候选" },
                    turnIndex = turnIndex,
                    turnLabel = turnLabel,
                    turnPrompt = turnPrompt,
                    turnTimestampMs = turnTimestampMs
                ),
                target
            )
        }
    }

    private fun mergeCandidateIntoList(
        candidate: SpatialMarker,
        collected: MutableList<SpatialMarker>
    ) {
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
                order = prev.order ?: candidate.order,
                tel = prev.tel.ifBlank { candidate.tel }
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

    fun filterMarkers(
        markers: List<SpatialMarker>,
        filter: MapCategoryFilter,
        turnFilter: Int? = null
    ): List<SpatialMarker> {
        val byTurn = if (turnFilter != null) {
            markers.filter { it.turnIndex == turnFilter }
        } else {
            markers
        }
        return when (filter) {
            MapCategoryFilter.ALL -> byTurn
            MapCategoryFilter.FOOD -> byTurn.filter { normalizeKind(it.kind) != "hotel" }
            MapCategoryFilter.HOTEL -> byTurn.filter { normalizeKind(it.kind) == "hotel" }
        }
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

    fun toPinnedShop(marker: SpatialMarker): PinnedShop {
        val isHotel = normalizeKind(marker.kind) == "hotel"
        return PinnedShop(
            id = marker.id.ifBlank { ShopHashUtils.computeRestaurantHash32(marker.name) },
            name = marker.name,
            category = if (isHotel) "酒店" else marker.badge.ifBlank { "餐饮" },
            rating = marker.rating,
            averagePrice = marker.price.takeIf { it.isNotBlank() },
            district = "",
            address = marker.address,
            openingHours = marker.openingHours,
            lat = marker.lat,
            lng = marker.lng,
            kind = if (isHotel) "hotel" else "restaurant",
            tel = marker.tel,
            brand = if (isHotel) marker.badge.substringBefore(" · ").trim() else "",
            yearLabel = if (isHotel && marker.badge.contains("·")) marker.badge.substringAfter("·").trim() else ""
        )
    }

    /**
     * Serializes the complete WebView state payload for `window.WhereInMap.setState(...)`.
     * Strictly contains ONLY ordered turn-colored markers and optional user location (ZERO route polylines).
     */
    fun buildMapStateJson(
        markers: List<SpatialMarker>,
        selectedId: String?,
        userLocationGcj02: Pair<Double, Double>?,
        interactive: Boolean,
        topPadding: Int = 36,
        bottomPadding: Int = 28,
        autoFit: Boolean = true,
        pinnedIds: Set<String> = emptySet(),
        pinnedNormNames: Set<String> = emptySet()
    ): JSONObject {
        val arr = JSONArray()
        markers.forEachIndexed { idx, m ->
            if (!isValidCoord(m.lat, m.lng)) return@forEachIndexed
            val normName = ShopHashUtils.normalizeDedupKey(m.name)
            val isPinned = m.id in pinnedIds || (normName.isNotEmpty() && normName in pinnedNormNames)
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("order", m.order ?: (idx + 1))
                    put("name", m.name)
                    put("shortName", shortDisplayName(m.name, maxChars = 9))
                    put("kind", normalizeKind(m.kind))
                    put("lat", m.lat)
                    put("lng", m.lng)
                    put("turnIndex", m.turnIndex)
                    put("turnColor", turnHexForIndex(m.turnIndex))
                    put("isPinned", isPinned)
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
