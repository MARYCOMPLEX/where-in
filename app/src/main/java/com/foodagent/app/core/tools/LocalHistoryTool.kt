package com.foodagent.app.core.tools

import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.core.storage.AgentCacheStore
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure on-device local history search tool (`local_history_search`).
 *
 * Queries `AgentCacheStore.searchShopProfiles` (plain SQLite `LIKE`, zero FTS5) and merges
 * matching shops from the user's active pinboard (`PinnedShop`), deduplicating by normalized
 * shop name while preserving pin status and archived fields.
 */
class LocalHistoryTool(
    private val cacheStore: AgentCacheStore
) {
    fun search(
        keyword: String = "",
        city: String = "",
        pinnedShops: List<PinnedShop> = emptyList(),
        limit: Int = 10,
        nowMs: Long = System.currentTimeMillis()
    ): JSONObject {
        val cleanKeyword = keyword.trim()
        val cleanCity = city.trim()
        val boundedLimit = limit.coerceIn(1, 20)

        val merged = LinkedHashMap<String, JSONObject>()
        val pinnedIds = pinnedShops.mapNotNull { it.id.trim().takeIf(String::isNotEmpty) }.toSet()
        val pinnedDedupKeys = pinnedShops
            .mapNotNull { ShopHashUtils.normalizeDedupKey(it.name).takeIf(String::isNotEmpty) }
            .toSet()

        // 1. Prioritize matching pinned shops from the active pinboard
        val kwLower = cleanKeyword.lowercase()
        val cityLower = cleanCity.lowercase()
        for (pin in pinnedShops) {
            val cityOk = cityLower.isEmpty() ||
                pin.address.lowercase().contains(cityLower) ||
                pin.district.lowercase().contains(cityLower) ||
                pin.name.lowercase().contains(cityLower)
            val kwOk = kwLower.isEmpty() ||
                pin.name.lowercase().contains(kwLower) ||
                pin.category.lowercase().contains(kwLower) ||
                pin.district.lowercase().contains(kwLower) ||
                pin.address.lowercase().contains(kwLower)
            if (!cityOk || !kwOk) continue

            val dedupKey = ShopHashUtils.normalizeDedupKey(pin.name).ifEmpty { pin.id }
            merged[dedupKey] = JSONObject().apply {
                put("shop_key", pin.id)
                put("name", pin.name)
                put("kind", "restaurant")
                put("city", cleanCity)
                put("district", pin.district)
                put("address", pin.address)
                put("category", pin.category)
                if (pin.rating != null) put("rating", pin.rating)
                put("average_price", pin.averagePrice.orEmpty())
                put("opening_hours", pin.openingHours)
                put("tel", "")
                if (pin.lat != null) put("lat", pin.lat)
                if (pin.lng != null) put("lng", pin.lng)
                put("is_pinned", true)
                put("tags", JSONArray())
                put("summary", "用户预选车已收藏门店")
            }
        }

        // 2. Query LocalAgentDatabase.shop_profiles via plain SQLite LIKE (no FTS5)
        val archived = cacheStore.searchShopProfiles(
            query = cleanKeyword,
            city = cleanCity,
            kind = null,
            limit = boundedLimit,
            nowMs = nowMs
        )
        for (record in archived) {
            val dedupKey = record.normalizedName.ifBlank { ShopHashUtils.normalizeDedupKey(record.name) }
                .ifBlank { record.profileKey }
            val matchedPinned = (record.profileKey.trim() in pinnedIds) || (dedupKey in pinnedDedupKeys)
            val existing = merged[dedupKey]
            if (existing != null) {
                if (matchedPinned) existing.put("is_pinned", true)
                // Enrich pinned shop with archived profile metadata (rating/hours/tel/coords/tags/summary)
                if (existing.optString("city").isBlank() && record.city.isNotBlank()) existing.put("city", record.city)
                if (existing.optString("district").isBlank() && record.district.isNotBlank()) existing.put("district", record.district)
                if (existing.optString("address").isBlank() && record.address.isNotBlank()) existing.put("address", record.address)
                if (existing.optString("category").isBlank() && record.category.isNotBlank()) existing.put("category", record.category)
                if (!existing.has("rating") && record.rating != null) existing.put("rating", record.rating)
                if (existing.optString("average_price").isBlank() && record.averagePrice.isNotBlank()) {
                    existing.put("average_price", record.averagePrice)
                }
                if (existing.optString("opening_hours").isBlank() && record.openingHours.isNotBlank()) {
                    existing.put("opening_hours", record.openingHours)
                }
                if (existing.optString("tel").isBlank() && record.tel.isNotBlank()) existing.put("tel", record.tel)
                if (!existing.has("lat") && record.lat != null) existing.put("lat", record.lat)
                if (!existing.has("lng") && record.lng != null) existing.put("lng", record.lng)
                if (record.tags.isNotEmpty()) existing.put("tags", JSONArray(record.tags))
                if (record.summary.isNotBlank()) existing.put("summary", record.summary)
            } else {
                merged[dedupKey] = JSONObject().apply {
                    put("shop_key", record.profileKey)
                    put("name", record.name)
                    put("kind", record.kind.ifBlank { "restaurant" })
                    put("city", record.city)
                    put("district", record.district)
                    put("address", record.address)
                    put("category", record.category)
                    if (record.rating != null) put("rating", record.rating)
                    put("average_price", record.averagePrice)
                    put("opening_hours", record.openingHours)
                    put("tel", record.tel)
                    if (record.lat != null) put("lat", record.lat)
                    if (record.lng != null) put("lng", record.lng)
                    put("is_pinned", matchedPinned)
                    put("tags", JSONArray(record.tags))
                    put("summary", record.summary)
                }
            }
        }

        val shopsArr = JSONArray()
        merged.values.take(boundedLimit).forEach { shopsArr.put(it) }

        return JSONObject().apply {
            put("status", "ok")
            put("keyword", cleanKeyword)
            put("city", cleanCity)
            put("count", shopsArr.length())
            put("shops", shopsArr)
        }
    }
}
