package com.foodagent.app.core.agent

import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.core.model.ShopPhotoUrlUtils
import com.foodagent.app.core.model.TurnMemorySummary
import com.foodagent.app.core.tools.ToolExecutionResult
import com.foodagent.app.core.tools.ToolStatus
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

sealed interface LedgerFact {
    val shortId: String
}

data class PoiFact(
    override val shortId: String,
    val poiId: String = "",
    val name: String,
    val address: String = "",
    val district: String = "",
    val city: String = "",
    val category: String = "",
    val tel: String = "",
    val rating: Double? = null,
    val cost: String = "",
    val openingHours: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val distanceM: Int? = null,
    val photoUrls: List<String> = emptyList(),
    val source: String = "amap"
) : LedgerFact

data class ShopFact(
    override val shortId: String,
    val shopId: String = "",
    val name: String,
    val city: String = "",
    val category: String = "",
    val rating: Double? = null,
    val averagePrice: String = "",
    val district: String = "",
    val address: String = "",
    val openingHours: String = "",
    val tel: String = "",
    val coverUrl: String? = null,
    val photoUrls: List<String> = emptyList(),
    val lat: Double? = null,
    val lng: Double? = null,
    val recommendedDishes: List<String> = emptyList(),
    val snippets: List<String> = emptyList(),
    val source: String = "dianping",
    val isPinned: Boolean = false
) : LedgerFact

data class NoteFact(
    override val shortId: String,
    val noteId: String = "",
    val title: String,
    val excerpt: String = "",
    val author: String = "",
    val likes: Int? = null,
    val comments: List<String> = emptyList(),
    val city: String = ""
) : LedgerFact

data class HotelFact(
    override val shortId: String,
    val hotelId: String,
    val cityId: Int? = null,
    val name: String,
    val brand: String = "",
    val star: String = "",
    val rating: Double? = null,
    val reviewCount: Int? = null,
    val price: Int? = null,
    val withinBudget: Boolean? = null,
    val yearLabel: String = "",
    val zone: String = "",
    val address: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val facilities: List<String> = emptyList(),
    val hasKingBed: Boolean = false,
    val hasTwinBed: Boolean = false,
    val roomTypes: List<String> = emptyList(),
    val reviewPros: List<String> = emptyList(),
    val reviewCaveats: List<String> = emptyList(),
    val reviewSnippets: List<String> = emptyList()
) : LedgerFact

data class RouteFact(
    override val shortId: String,
    val label: String,
    val mode: String,
    val originName: String,
    val destinationName: String,
    val distanceKm: Double,
    val durationMin: Int,
    val taxiCostYuan: Double? = null,
    val walkingDistanceM: Int? = null,
    val summary: String = "",
    val steps: List<String> = emptyList(),
    val fallbackFromTransit: Boolean = false
) : LedgerFact

data class MatrixCellFact(
    val originName: String,
    val destinationName: String,
    val distanceKm: Double,
    val durationMin: Int
)

data class MatrixFact(
    override val shortId: String,
    val mode: String,
    val cells: List<MatrixCellFact>
) : LedgerFact

data class WeatherFact(
    override val shortId: String,
    val city: String,
    val weather: String,
    val temperatureC: Int? = null,
    val wind: String = "",
    val humidityPct: String = "",
    val forecasts: List<String> = emptyList()
) : LedgerFact

data class TimelineFactItem(
    val time: String,
    val title: String,
    val detail: String,
    val riskLevel: String = "info"
)

data class TimeCheckFact(
    override val shortId: String,
    val clockDisplay: String = "",
    val timeline: List<TimelineFactItem> = emptyList(),
    val warnings: List<String> = emptyList(),
    val windowStatus: String = ""
) : LedgerFact

data class RegisteredObservation(
    val assignedIds: List<String>,
    val llmObservation: String,
    val summaryBadge: String
)

/**
 * Per-turn deterministic grounded fact ledger (D3).
 *
 * - Assigns globally monotonic short IDs (`pN`, `sN`, `nN`, `hN`, `rN`, `mN`, `wN`, `tN`).
 * - Stores exact coordinates, prices, ratings, hours, routes, and hotel metadata for `DossierAssembler`.
 * - Produces trimmed, coordinate-free, polyline-free observations (<= 3,500 chars) for the LLM,
 *   wrapping third-party social/review text in `<untrusted_source platform="...">` with tag escaping.
 * - Exports & restores compact snapshots across up to 3 recent turns preserving original short IDs.
 */
class TurnFactLedger {

    private val lock = Any()
    private val factsById = LinkedHashMap<String, LedgerFact>()
    private val counters = mutableMapOf(
        "p" to 0,
        "s" to 0,
        "n" to 0,
        "h" to 0,
        "r" to 0,
        "m" to 0,
        "w" to 0,
        "t" to 0
    )

    fun get(shortId: String): LedgerFact? = synchronized(lock) {
        factsById[shortId.trim()]
    }

    fun getPoi(shortId: String): PoiFact? = get(shortId) as? PoiFact
    fun getShop(shortId: String): ShopFact? = get(shortId) as? ShopFact
    fun getNote(shortId: String): NoteFact? = get(shortId) as? NoteFact
    fun getHotel(shortId: String): HotelFact? = get(shortId) as? HotelFact
    fun getRoute(shortId: String): RouteFact? = get(shortId) as? RouteFact
    fun getMatrix(shortId: String): MatrixFact? = get(shortId) as? MatrixFact
    fun getWeather(shortId: String): WeatherFact? = get(shortId) as? WeatherFact
    fun getTimeCheck(shortId: String): TimeCheckFact? = get(shortId) as? TimeCheckFact

    fun allPois(): List<PoiFact> = synchronized(lock) { factsById.values.filterIsInstance<PoiFact>() }
    fun allShops(): List<ShopFact> = synchronized(lock) { factsById.values.filterIsInstance<ShopFact>() }
    fun allNotes(): List<NoteFact> = synchronized(lock) { factsById.values.filterIsInstance<NoteFact>() }
    fun allHotels(): List<HotelFact> = synchronized(lock) { factsById.values.filterIsInstance<HotelFact>() }
    fun allRoutes(): List<RouteFact> = synchronized(lock) { factsById.values.filterIsInstance<RouteFact>() }
    fun allMatrices(): List<MatrixFact> = synchronized(lock) { factsById.values.filterIsInstance<MatrixFact>() }
    fun allWeathers(): List<WeatherFact> = synchronized(lock) { factsById.values.filterIsInstance<WeatherFact>() }
    fun allTimeChecks(): List<TimeCheckFact> = synchronized(lock) { factsById.values.filterIsInstance<TimeCheckFact>() }
    fun allIds(): Set<String> = synchronized(lock) { factsById.keys.toSet() }

    fun registerToolResult(
        toolName: String,
        args: JSONObject,
        result: ToolExecutionResult
    ): RegisteredObservation = synchronized(lock) {
        if (result.status != ToolStatus.OK_WITH_DATA) {
            val codeTag = result.errorCode?.takeIf { it.isNotBlank() }?.let { " | code=$it" }.orEmpty()
            val detail = result.errorMessage?.takeIf { it.isNotBlank() } ?: when (result.status) {
                ToolStatus.OK_EMPTY -> "该工具未检索到符合条件的公开结果。"
                ToolStatus.UNAVAILABLE -> "该数据源当前不可用，请依靠其他已启用来源并在最终回答中如实标注未核验。"
                ToolStatus.TIMEOUT -> "该工具请求超时，请依靠其他来源继续并在回答中说明。"
                ToolStatus.CANCELLED -> "用户取消了该步骤。"
                else -> "工具执行失败。"
            }
            val obs = "[工具 $toolName 状态=${result.status.name}$codeTag] ${stripCoordinateEcho(detail)}"
            return@synchronized RegisteredObservation(
                assignedIds = emptyList(),
                llmObservation = enforceObservationLimit(obs),
                summaryBadge = detail.take(40)
            )
        }

        val payload = result.factPayload
        return@synchronized when (toolName) {
            "geo_resolve_location", "geo_search_around" -> registerPois(toolName, args, payload)
            "geo_route_plan" -> registerRoute(args, payload)
            "geo_distance_matrix" -> registerMatrix(payload)
            "geo_weather" -> registerWeather(payload)
            "geo_time_check" -> registerTimeCheck(payload)
            "ctrip_hotel_search" -> registerCtripSearch(payload)
            "ctrip_hotel_detail" -> registerCtripDetail(payload)
            "dianping_shop_search", "dianping_shop_detail" -> registerDianping(toolName, payload)
            "xhs_notes_search" -> registerXhsNotes(payload)
            "xhs_note_comments" -> registerXhsComments(args, payload)
            "local_history_search" -> registerLocalHistory(payload)
            else -> {
                val safeFallback = stripCoordinateEcho(result.trimmedObservation.ifBlank { "已完成 $toolName 查询。" })
                RegisteredObservation(emptyList(), enforceObservationLimit(safeFallback), "已完成")
            }
        }
    }

    fun registerBackfilledPoi(payload: JSONObject): PoiFact? = synchronized(lock) {
        val pois = payload.optJSONArray("pois")
        val firstObj = when {
            pois != null && pois.length() > 0 -> pois.optJSONObject(0)
            payload.optClean("name").isNotEmpty() -> payload
            else -> null
        } ?: return@synchronized null
        parseAndUpsertPoi(firstObj)
    }

    fun restoreFromPriorSummaries(priorMemories: List<TurnMemorySummary>) = synchronized(lock) {
        val recent = priorMemories
            .sortedBy { it.createdAt }
            .takeLast(MAX_RESTORED_TURNS)
        recent.forEach { memory ->
            val raw = memory.ledgerSnapshotJson.trim()
            if (raw.isEmpty() || !raw.startsWith("[")) return@forEach
            val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return@forEach
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val fact = deserializeFact(obj) ?: continue
                factsById[fact.shortId] = fact
                advanceCounterForId(fact.shortId)
            }
        }
    }

    fun exportTurnMemorySummary(
        turnId: String,
        userQuery: String,
        answerSummary: String,
        dossierJson: String,
        createdAt: Long = System.currentTimeMillis()
    ): TurnMemorySummary = synchronized(lock) {
        val snapshotArr = JSONArray()
        factsById.values.forEach { fact ->
            snapshotArr.put(serializeFact(fact))
        }
        val promptSummary = buildPromptSummaryText()
        TurnMemorySummary(
            turnId = turnId,
            userQuery = userQuery,
            answerSummary = answerSummary.take(600),
            dossierJson = dossierJson,
            ledgerPromptSummary = promptSummary,
            ledgerSnapshotJson = snapshotArr.toString(),
            createdAt = createdAt
        )
    }

    fun renderPriorContextForPrompt(priorMemories: List<TurnMemorySummary>): String {
        val recent = priorMemories.sortedBy { it.createdAt }.takeLast(MAX_RESTORED_TURNS)
        if (recent.isEmpty()) return ""
        return buildString {
            recent.forEachIndexed { idx, mem ->
                appendLine("### 上文第 ${idx + 1} 轮（提问：${mem.userQuery.take(80)}）")
                if (mem.ledgerPromptSummary.isNotBlank()) {
                    appendLine(mem.ledgerPromptSummary.take(1200))
                } else if (mem.answerSummary.isNotBlank()) {
                    appendLine(mem.answerSummary.take(400))
                }
            }
        }.trim()
    }

    private fun buildPromptSummaryText(): String = buildString {
        val shops = allShops().take(12)
        val pois = allPois().take(12)
        val hotels = allHotels().take(8)
        val routes = allRoutes().take(6)
        val weathers = allWeathers().take(2)
        val notes = allNotes().take(8)

        if (shops.isNotEmpty()) {
            appendLine("点评/历史门店：")
            shops.forEach { s ->
                val parts = listOfNotNull(
                    "[${s.shortId}] ${s.name}",
                    s.rating?.let { "评分$it" },
                    s.averagePrice.takeIf { it.isNotBlank() }?.let { "人均$it" },
                    s.openingHours.takeIf { it.isNotBlank() }?.let { "营业:$it" },
                    s.district.ifBlank { s.address }.takeIf { it.isNotBlank() }
                )
                appendLine("- ${parts.joinToString(" | ")}")
            }
        }
        if (pois.isNotEmpty()) {
            appendLine("高德 POI：")
            pois.forEach { p ->
                val parts = listOfNotNull(
                    "[${p.shortId}] ${p.name}",
                    p.district.ifBlank { p.address }.takeIf { it.isNotBlank() },
                    p.openingHours.takeIf { it.isNotBlank() }?.let { "营业:$it" },
                    p.rating?.let { "评分$it" },
                    p.cost.takeIf { it.isNotBlank() }?.let { "人均$it" }
                )
                appendLine("- ${parts.joinToString(" | ")}")
            }
        }
        if (hotels.isNotEmpty()) {
            appendLine("携程酒店：")
            hotels.forEach { h ->
                val parts = listOfNotNull(
                    "[${h.shortId}] ${h.name}",
                    h.price?.let { "¥$it/晚" },
                    h.yearLabel.takeIf { it.isNotBlank() },
                    h.rating?.let { "评分$it" },
                    h.zone.ifBlank { h.address }.takeIf { it.isNotBlank() }
                )
                appendLine("- ${parts.joinToString(" | ")}")
            }
        }
        if (routes.isNotEmpty()) {
            appendLine("路线：")
            routes.forEach { r ->
                appendLine("- [${r.shortId}] ${r.originName} -> ${r.destinationName} (${r.mode}, ${formatKm(r.distanceKm)}km, 约${r.durationMin}分钟)")
            }
        }
        if (weathers.isNotEmpty()) {
            weathers.forEach { w ->
                appendLine("天气：[${w.shortId}] ${w.city} ${w.weather} ${w.temperatureC?.let { "${it}°C" }.orEmpty()} ${w.wind}".trim())
            }
        }
        if (notes.isNotEmpty()) {
            appendLine("小红书笔记 ID：${notes.joinToString(", ") { "[${it.shortId}]${it.title.take(18)}" }}")
        }
    }.trim().take(1600)

    private fun registerPois(toolName: String, args: JSONObject, payload: JSONObject): RegisteredObservation {
        val ids = mutableListOf<String>()
        val lines = mutableListOf<String>()

        if (toolName == "geo_search_around") {
            val centerObj = payload.optJSONObject("center")
            val centerName = if (args.optClean("location") == "\$current_gps") {
                "当前位置"
            } else {
                centerObj?.optClean("name").orEmpty().ifBlank { args.optClean("location") }
            }
            val radiusKm = payload.optInt("radius_m", args.optInt("radius_m", 2000)) / 1000.0
            lines.add("周边检索中心：$centerName（半径 ${formatKm(radiusKm)}km）")
        }

        val poisArr = payload.optJSONArray("pois")
        val items = mutableListOf<PoiFact>()
        if (poisArr != null) {
            for (i in 0 until minOf(poisArr.length(), MAX_LIST_ITEMS)) {
                val obj = poisArr.optJSONObject(i) ?: continue
                parseAndUpsertPoi(obj)?.let { items.add(it) }
            }
        } else if (payload.optClean("name").isNotEmpty()) {
            parseAndUpsertPoi(payload)?.let { items.add(it) }
        }

        items.forEach { p ->
            ids.add(p.shortId)
            val displayName = if (args.optClean("keyword") == "\$current_gps" && p.name.isBlank()) "当前位置" else p.name
            val parts = listOfNotNull(
                "[${p.shortId}] $displayName",
                p.distanceM?.let { if (it >= 1000) "距${formatKm(it / 1000.0)}km" else "距${it}m" },
                listOf(p.district, p.address).filter { it.isNotBlank() }.distinct().joinToString(" ").takeIf { it.isNotBlank() },
                p.category.takeIf { it.isNotBlank() },
                p.rating?.let { "评分$it" },
                p.cost.takeIf { it.isNotBlank() }?.let { "人均¥$it" },
                p.openingHours.takeIf { it.isNotBlank() }?.let { "营业:$it" },
                p.tel.takeIf { it.isNotBlank() }?.let { "电话:$it" }
            )
            lines.add(parts.joinToString(" | "))
        }

        val obs = if (lines.isEmpty()) "高德未查到匹配的地点。" else lines.joinToString("\n")
        return RegisteredObservation(
            assignedIds = ids,
            llmObservation = enforceObservationLimit(stripCoordinateEcho(obs)),
            summaryBadge = if (ids.isEmpty()) "无匹配地点" else "定位 ${ids.size} 处地点 (${ids.first()}~${ids.last()})"
        )
    }

    private fun parseAndUpsertPoi(obj: JSONObject): PoiFact? {
        val name = obj.optClean("name", "title", "formatted_address")
        if (name.isEmpty()) return null
        val poiId = obj.optClean("poi_id", "id")
        val lat = obj.optDoubleNullable("lat", "latitude")
        val lng = obj.optDoubleNullable("lng", "lon", "longitude")

        val existing = factsById.values.filterIsInstance<PoiFact>().firstOrNull { cur ->
            (poiId.isNotEmpty() && cur.poiId == poiId) ||
                (ShopHashUtils.normalizeDedupKey(cur.name) == ShopHashUtils.normalizeDedupKey(name) &&
                    lat != null && lng != null && cur.lat != null && cur.lng != null &&
                    haversineMeters(lat, lng, cur.lat, cur.lng) <= 50.0)
        }
        val shortId = existing?.shortId ?: nextId("p")
        val poiPhotos = ShopPhotoUrlUtils.deduplicatePhotos(
            primaryCover = obj.optClean("cover_url", "coverUrl").takeIf { it.isNotEmpty() },
            obj.optStrings("photo_urls", "photoUrls", "photos"),
            existing?.photoUrls.orEmpty(),
            maxCount = 6
        )
        val fact = PoiFact(
            shortId = shortId,
            poiId = poiId.ifEmpty { existing?.poiId.orEmpty() },
            name = name,
            address = obj.optClean("address").ifEmpty { existing?.address.orEmpty() },
            district = obj.optClean("district", "adname").ifEmpty { existing?.district.orEmpty() },
            city = obj.optClean("city", "cityname").ifEmpty { existing?.city.orEmpty() },
            category = obj.optClean("category", "type").ifEmpty { existing?.category.orEmpty() },
            tel = obj.optClean("tel", "phone").ifEmpty { existing?.tel.orEmpty() },
            rating = obj.optDoubleNullable("rating")?.takeIf { it in 0.5..5.0 } ?: existing?.rating,
            cost = obj.optClean("cost", "average_price").ifEmpty { existing?.cost.orEmpty() },
            openingHours = obj.optClean("opening_hours", "open_time").ifEmpty { existing?.openingHours.orEmpty() },
            lat = lat ?: existing?.lat,
            lng = lng ?: existing?.lng,
            distanceM = obj.optIntNullable("distance_m", "distance") ?: existing?.distanceM,
            photoUrls = poiPhotos,
            source = "amap"
        )
        factsById[shortId] = fact
        return fact
    }

    private fun registerRoute(args: JSONObject, payload: JSONObject): RegisteredObservation {
        val shortId = nextId("r")
        val originName = if (args.optClean("origin") == "\$current_gps") {
            "当前位置"
        } else {
            payload.optClean("origin_name").ifEmpty {
                payload.optJSONObject("origin")?.optClean("name").orEmpty()
            }.ifEmpty { args.optClean("origin") }
        }
        val destName = payload.optClean("destination_name").ifEmpty {
            payload.optJSONObject("destination")?.optClean("name").orEmpty()
        }.ifEmpty { args.optClean("destination") }
        val mode = payload.optClean("mode").ifEmpty { args.optClean("mode").ifEmpty { "driving" } }
        val distKm = payload.optDoubleNullable("distance_km")
            ?: payload.optDoubleNullable("distance_m")?.div(1000.0)
            ?: 0.0
        val durMin = payload.optIntNullable("duration_min")
            ?: payload.optIntNullable("duration_s")?.let { ((it + 30) / 60).coerceAtLeast(1) }
            ?: 0
        val taxiCost = payload.optDoubleNullable("taxi_cost_yuan")
        val walkM = payload.optIntNullable("walking_distance_m")
        val fallbackFromTransit = payload.optBoolean("fallback_from_transit", false)
        val steps = payload.optStrings("steps").take(6)
        val label = payload.optClean("label").ifEmpty { "$originName → $destName" }
        val summary = payload.optClean("summary").ifEmpty {
            "${modeLabel(mode)} ${formatKm(distKm)}km · 约${durMin}分钟"
        }

        val fact = RouteFact(
            shortId = shortId,
            label = label,
            mode = mode,
            originName = originName,
            destinationName = destName,
            distanceKm = distKm,
            durationMin = durMin,
            taxiCostYuan = taxiCost,
            walkingDistanceM = walkM,
            summary = summary,
            steps = steps,
            fallbackFromTransit = fallbackFromTransit
        )
        factsById[shortId] = fact

        val obs = buildString {
            val parts = listOfNotNull(
                "[$shortId] $originName -> $destName",
                modeLabel(mode) + if (fallbackFromTransit) "（公交无直达方案，已回退打车参考）" else "",
                "距离 ${formatKm(distKm)}km",
                "约 ${durMin} 分钟",
                taxiCost?.let { "打车参考 ¥${it.toInt()}" },
                walkM?.takeIf { it > 0 }?.let { "步行 ${it}m" },
                summary.takeIf { it.isNotBlank() }
            )
            appendLine(parts.joinToString(" | "))
            if (steps.isNotEmpty()) {
                appendLine("关键路段：${steps.joinToString(" -> ")}")
            }
        }.trim()

        return RegisteredObservation(
            assignedIds = listOf(shortId),
            llmObservation = enforceObservationLimit(stripCoordinateEcho(obs)),
            summaryBadge = "${modeLabel(mode)} ${formatKm(distKm)}km · ${durMin}分钟 ($shortId)"
        )
    }

    private fun registerMatrix(payload: JSONObject): RegisteredObservation {
        val shortId = nextId("m")
        val mode = payload.optClean("mode").ifEmpty { "driving" }
        val cellsArr = payload.optJSONArray("cells")
        val cells = mutableListOf<MatrixCellFact>()
        if (cellsArr != null) {
            for (i in 0 until cellsArr.length()) {
                val c = cellsArr.optJSONObject(i) ?: continue
                val oName = c.optClean("origin_name", "originName")
                val dName = c.optClean("destination_name", "destinationName")
                if (oName.isEmpty() && dName.isEmpty()) continue
                val km = c.optDoubleNullable("distance_km", "distanceKm")
                    ?: c.optDoubleNullable("distance_m")?.div(1000.0)
                    ?: 0.0
                val min = c.optIntNullable("duration_min", "durationMin")
                    ?: c.optIntNullable("duration_s")?.let { ((it + 30) / 60).coerceAtLeast(1) }
                    ?: 0
                cells.add(MatrixCellFact(oName, dName, km, min))
            }
        }
        val fact = MatrixFact(shortId = shortId, mode = mode, cells = cells)
        factsById[shortId] = fact

        val obs = buildString {
            appendLine("[$shortId] 距离矩阵（${modeLabel(mode)}，共 ${cells.size} 组）：")
            cells.take(24).forEach { c ->
                appendLine("- ${c.originName} -> ${c.destinationName}: ${formatKm(c.distanceKm)}km, 约${c.durationMin}分钟")
            }
        }.trim()

        return RegisteredObservation(
            assignedIds = listOf(shortId),
            llmObservation = enforceObservationLimit(stripCoordinateEcho(obs)),
            summaryBadge = "距离矩阵 ${cells.size} 组 ($shortId)"
        )
    }

    private fun registerWeather(payload: JSONObject): RegisteredObservation {
        val shortId = nextId("w")
        val city = payload.optClean("city")
        val weather = payload.optClean("weather")
        val tempC = payload.optIntNullable("temperature_c", "temperatureC", "temperature")
        val wind = payload.optClean("wind").ifEmpty {
            listOf(payload.optClean("wind_direction"), payload.optClean("wind_power"))
                .filter { it.isNotBlank() }
                .joinToString(" ")
        }
        val humidity = payload.optClean("humidity_pct", "humidity")
        val forecasts = mutableListOf<String>()
        val fcArr = payload.optJSONArray("forecasts")
        if (fcArr != null) {
            for (i in 0 until minOf(fcArr.length(), 4)) {
                val f = fcArr.optJSONObject(i) ?: continue
                val date = f.optClean("date")
                val dayW = f.optClean("day_weather")
                val nightW = f.optClean("night_weather")
                val dayT = f.optClean("day_temp_c")
                val nightT = f.optClean("night_temp_c")
                val line = "$date: 白天$dayW ${dayT}°C / 夜间$nightW ${nightT}°C"
                forecasts.add(line.trim())
            }
        }

        val fact = WeatherFact(
            shortId = shortId,
            city = city,
            weather = weather,
            temperatureC = tempC,
            wind = wind,
            humidityPct = humidity,
            forecasts = forecasts
        )
        factsById[shortId] = fact

        val obs = buildString {
            appendLine("[$shortId] $city 实况：$weather ${tempC?.let { "${it}°C" }.orEmpty()} $wind ${humidity.takeIf { it.isNotBlank() }?.let { "湿度$it%" }.orEmpty()}".trim())
            if (forecasts.isNotEmpty()) {
                appendLine("未来预报：${forecasts.joinToString("；")}")
            }
        }.trim()

        return RegisteredObservation(
            assignedIds = listOf(shortId),
            llmObservation = enforceObservationLimit(obs),
            summaryBadge = "$city $weather ${tempC?.let { "${it}°C" }.orEmpty()} ($shortId)".trim()
        )
    }

    private fun registerTimeCheck(payload: JSONObject): RegisteredObservation {
        val shortId = nextId("t")
        val weekday = payload.optClean("current_weekday_zh")
        val clockHm = payload.optClean("current_clock_hm")
        val clockDisplay = listOf(weekday, clockHm).filter { it.isNotBlank() }.joinToString(" ")

        val timeline = mutableListOf<TimelineFactItem>()
        val tlArr = payload.optJSONArray("timeline")
        if (tlArr != null) {
            for (i in 0 until tlArr.length()) {
                val item = tlArr.optJSONObject(i) ?: continue
                val title = item.optClean("title")
                val detail = item.optClean("detail")
                if (title.isEmpty() && detail.isEmpty()) continue
                timeline.add(
                    TimelineFactItem(
                        time = item.optClean("time").ifEmpty { "#${i + 1}" },
                        title = title,
                        detail = detail,
                        riskLevel = item.optClean("risk_level", "riskLevel").ifEmpty { "info" }
                    )
                )
            }
        }
        val warnings = payload.optStrings("warnings")
        val evalObj = payload.optJSONObject("business_window_evaluation")
        val windowStatus = evalObj?.optClean("window_status").orEmpty()

        val fact = TimeCheckFact(
            shortId = shortId,
            clockDisplay = clockDisplay,
            timeline = timeline,
            warnings = warnings,
            windowStatus = windowStatus
        )
        factsById[shortId] = fact

        val obs = buildString {
            appendLine("[$shortId] 时间窗核验（当前：$clockDisplay）")
            timeline.forEach { t ->
                appendLine("- ${t.time} ${t.title} [${t.riskLevel}]：${t.detail}")
            }
            if (evalObj != null) {
                val arrival = evalObj.optClean("arrival_clock")
                val minToClose = evalObj.optIntNullable("minutes_until_close")
                val minToLastOrder = evalObj.optIntNullable("minutes_until_last_order")
                appendLine("营业判定：status=$windowStatus, 预计到达=$arrival, 距打烊=${minToClose ?: "未知"}分, 距最后点单=${minToLastOrder ?: "未知"}分")
            }
            if (warnings.isNotEmpty()) {
                appendLine("风险提示：${warnings.joinToString("；")}")
            }
        }.trim()

        return RegisteredObservation(
            assignedIds = listOf(shortId),
            llmObservation = enforceObservationLimit(obs),
            summaryBadge = "时间窗核验完成 ($shortId)"
        )
    }

    private fun registerCtripSearch(payload: JSONObject): RegisteredObservation {
        val arr = payload.optJSONArray("hotels")
        val ids = mutableListOf<String>()
        val lines = mutableListOf<String>()
        val expanded = payload.optStrings("expanded_brands")
        if (expanded.isNotEmpty()) {
            lines.add("已展开品牌集团：${expanded.joinToString("、")}")
        }
        if (arr != null) {
            for (i in 0 until minOf(arr.length(), MAX_HOTEL_ITEMS)) {
                val obj = arr.optJSONObject(i) ?: continue
                val fact = parseAndUpsertHotel(obj) ?: continue
                ids.add(fact.shortId)
                val budgetTag = when (fact.withinBudget) {
                    true -> "预算内"
                    false -> "超预算"
                    null -> ""
                }
                val parts = listOfNotNull(
                    "[${fact.shortId}] ${fact.name}(hotel_id=${fact.hotelId})",
                    fact.brand.takeIf { it.isNotBlank() },
                    fact.price?.let { "¥$it/晚" + if (budgetTag.isNotBlank()) "($budgetTag)" else "" },
                    fact.rating?.let { r -> "评分$r" + (fact.reviewCount?.let { "(${it}评)" } ?: "") },
                    fact.yearLabel.takeIf { it.isNotBlank() },
                    listOf(fact.zone, fact.address).filter { it.isNotBlank() }.distinct().joinToString(" ").takeIf { it.isNotBlank() },
                    fact.facilities.take(4).takeIf { it.isNotEmpty() }?.joinToString("/")
                )
                lines.add(parts.joinToString(" | "))
            }
        }
        val obs = if (ids.isEmpty()) "携程未查到匹配酒店。" else lines.joinToString("\n")
        return RegisteredObservation(
            assignedIds = ids,
            llmObservation = enforceObservationLimit(stripCoordinateEcho(obs)),
            summaryBadge = if (ids.isEmpty()) "无匹配酒店" else "检索 ${ids.size} 家携程酒店 (${ids.first()}~${ids.last()})"
        )
    }

    private fun registerCtripDetail(payload: JSONObject): RegisteredObservation {
        val fact = parseAndUpsertHotel(payload)
            ?: return RegisteredObservation(emptyList(), "携程酒店详情未返回有效数据。", "详情为空")
        val obs = buildString {
            val beds = listOfNotNull(
                if (fact.hasKingBed) "大床房" else null,
                if (fact.hasTwinBed) "双床房" else null
            ).joinToString("/").ifEmpty { "床型见房型列表" }
            appendLine("[${fact.shortId}] ${fact.name} | 价格:${fact.price?.let { "¥$it/晚" } ?: "未知"} | 年份:${fact.yearLabel.ifBlank { "未知" }} | $beds")
            if (fact.roomTypes.isNotEmpty()) {
                appendLine("房型：${fact.roomTypes.take(8).joinToString("、")}")
            }
            if (fact.reviewPros.isNotEmpty()) {
                appendLine("住客好评线索：${fact.reviewPros.take(5).joinToString("；")}")
            }
            if (fact.reviewCaveats.isNotEmpty()) {
                appendLine("住客避坑线索：${fact.reviewCaveats.take(5).joinToString("；")}")
            }
            if (fact.reviewSnippets.isNotEmpty()) {
                appendLine(wrapUntrusted("ctrip", fact.reviewSnippets.take(5).joinToString("\n") { "- $it" }))
            }
        }.trim()

        return RegisteredObservation(
            assignedIds = listOf(fact.shortId),
            llmObservation = enforceObservationLimit(stripCoordinateEcho(obs)),
            summaryBadge = "已补全携程房型与住客评价 (${fact.shortId})"
        )
    }

    private fun parseAndUpsertHotel(obj: JSONObject): HotelFact? {
        val hotelId = obj.optClean("hotel_id", "hotelId", "id")
        val name = obj.optClean("name")
        if (hotelId.isEmpty() && name.isEmpty()) return null

        val existing = factsById.values.filterIsInstance<HotelFact>().firstOrNull { cur ->
            (hotelId.isNotEmpty() && cur.hotelId == hotelId) ||
                (name.isNotEmpty() && ShopHashUtils.normalizeDedupKey(cur.name) == ShopHashUtils.normalizeDedupKey(name))
        }
        val shortId = existing?.shortId ?: nextId("h")
        val snippetTexts = mutableListOf<String>()
        val snipArr = obj.optJSONArray("review_snippets")
        if (snipArr != null) {
            for (i in 0 until minOf(snipArr.length(), 8)) {
                val item = snipArr.opt(i)
                val text = when (item) {
                    is JSONObject -> {
                        val content = item.optClean("content", "text", "excerpt")
                        val room = item.optClean("room_name")
                        if (content.isNotBlank()) {
                            if (room.isNotBlank()) "[$room] $content" else content
                        } else ""
                    }
                    else -> item?.toString()?.trim().orEmpty()
                }
                if (text.isNotBlank()) snippetTexts.add(text.take(200))
            }
        }

        val withinBudgetVal = if (obj.has("within_budget") && !obj.isNull("within_budget")) {
            obj.optBoolean("within_budget")
        } else {
            existing?.withinBudget
        }

        val fact = HotelFact(
            shortId = shortId,
            hotelId = hotelId.ifEmpty { existing?.hotelId.orEmpty() },
            cityId = obj.optIntNullable("city_id", "cityId") ?: existing?.cityId,
            name = name.ifEmpty { existing?.name.orEmpty() },
            brand = obj.optClean("brand").ifEmpty { existing?.brand.orEmpty() },
            star = obj.optClean("star").ifEmpty { existing?.star.orEmpty() },
            rating = obj.optDoubleNullable("rating", "score")?.takeIf { it in 0.5..5.0 } ?: existing?.rating,
            reviewCount = obj.optIntNullable("review_count", "reviewCount") ?: existing?.reviewCount,
            price = obj.optIntNullable("price", "min_price") ?: existing?.price,
            withinBudget = withinBudgetVal,
            yearLabel = obj.optClean("year_label", "yearLabel").ifEmpty { existing?.yearLabel.orEmpty() },
            zone = obj.optClean("zone", "area").ifEmpty { existing?.zone.orEmpty() },
            address = obj.optClean("address").ifEmpty { existing?.address.orEmpty() },
            lat = obj.optDoubleNullable("lat", "latitude") ?: existing?.lat,
            lng = obj.optDoubleNullable("lng", "longitude", "lon") ?: existing?.lng,
            facilities = (existing?.facilities.orEmpty() + obj.optStrings("facilities")).distinct().take(10),
            hasKingBed = obj.optBoolean("has_king_bed", existing?.hasKingBed ?: false),
            hasTwinBed = obj.optBoolean("has_twin_bed", existing?.hasTwinBed ?: false),
            roomTypes = (existing?.roomTypes.orEmpty() + obj.optStrings("room_types")).distinct().take(10),
            reviewPros = (existing?.reviewPros.orEmpty() + obj.optStrings("review_pros", "reviewPros")).distinct().take(6),
            reviewCaveats = (existing?.reviewCaveats.orEmpty() + obj.optStrings("review_caveats", "reviewCaveats")).distinct().take(6),
            reviewSnippets = (existing?.reviewSnippets.orEmpty() + snippetTexts).distinct().take(8)
        )
        factsById[shortId] = fact
        return fact
    }

    private fun registerDianping(toolName: String, payload: JSONObject): RegisteredObservation {
        val shopObjs = mutableListOf<JSONObject>()
        val arr = payload.optJSONArray("shops")
        if (arr != null && arr.length() > 0) {
            for (i in 0 until minOf(arr.length(), MAX_LIST_ITEMS)) {
                arr.optJSONObject(i)?.let { shopObjs.add(it) }
            }
        } else if (payload.optClean("name", "shop_name").isNotEmpty()) {
            shopObjs.add(payload)
        }

        val ids = mutableListOf<String>()
        val lines = mutableListOf<String>()
        val allSnippets = mutableListOf<String>()

        shopObjs.forEach { obj ->
            val fact = parseAndUpsertShop(obj, defaultSource = "dianping") ?: return@forEach
            ids.add(fact.shortId)
            val parts = listOfNotNull(
                "[${fact.shortId}] ${fact.name}" + if (fact.shopId.isNotBlank()) "(shop_id=${fact.shopId})" else "",
                fact.rating?.let { "评分$it" },
                fact.averagePrice.takeIf { it.isNotBlank() }?.let { "人均$it" },
                fact.category.takeIf { it.isNotBlank() },
                fact.district.takeIf { it.isNotBlank() },
                fact.address.takeIf { it.isNotBlank() },
                fact.openingHours.takeIf { it.isNotBlank() }?.let { "营业:$it" },
                fact.recommendedDishes.take(4).takeIf { it.isNotEmpty() }?.let { "推荐菜:${it.joinToString("、")}" }
            )
            lines.add(parts.joinToString(" | "))
            fact.snippets.take(4).forEach { snip ->
                allSnippets.add("[${fact.shortId} ${fact.name}] $snip")
            }
        }

        val obs = buildString {
            if (lines.isEmpty()) {
                append("大众点评未查到匹配商户。")
            } else {
                appendLine(lines.joinToString("\n"))
                if (allSnippets.isNotEmpty()) {
                    appendLine(wrapUntrusted("dianping", allSnippets.take(12).joinToString("\n") { "- $it" }))
                }
            }
        }.trim()

        val badge = if (toolName == "dianping_shop_detail") {
            ids.firstOrNull()?.let { "核验点评门店详情 ($it)" } ?: "点评详情为空"
        } else {
            if (ids.isEmpty()) "无点评商户" else "核验 ${ids.size} 家点评门店 (${ids.first()}~${ids.last()})"
        }
        return RegisteredObservation(ids, enforceObservationLimit(stripCoordinateEcho(obs)), badge)
    }

    private fun parseAndUpsertShop(obj: JSONObject, defaultSource: String): ShopFact? {
        val name = obj.optClean("name", "shop_name", "title")
        if (name.isEmpty()) return null
        val shopId = obj.optClean("shop_id", "shopId", "shop_key", "id")
        val norm = ShopHashUtils.normalizeDedupKey(name)
        val existing = factsById.values.filterIsInstance<ShopFact>().firstOrNull { cur ->
            (shopId.isNotEmpty() && cur.shopId == shopId) ||
                (norm.isNotEmpty() && ShopHashUtils.normalizeDedupKey(cur.name) == norm)
        }
        val shortId = existing?.shortId ?: nextId("s")
        val rawRating = obj.optDoubleNullable("rating", "public_rating", "score")
        val rating = rawRating?.takeIf { it in 0.5..5.0 } ?: existing?.rating
        val priceNum = obj.optDoubleNullable("average_price", "avg_price", "averagePrice")
        val priceStr = when {
            priceNum != null && priceNum > 1.0 -> "¥${priceNum.toInt()}"
            else -> {
                val t = obj.optClean("average_price", "avg_price", "averagePrice", "price")
                if (t.isNotEmpty()) {
                    val digits = Regex("\\d+").find(t)?.value
                    if (digits != null) "¥$digits" else t
                } else {
                    existing?.averagePrice.orEmpty()
                }
            }
        }
        val dishes = (existing?.recommendedDishes.orEmpty() + obj.optStrings("recommended_dishes", "recommendedDishes", "dishes")).distinct().take(6)
        val snippets = (existing?.snippets.orEmpty() + obj.optStrings("snippets", "reviews", "comments")).distinct().take(10)
        val incomingCover = ShopPhotoUrlUtils.normalize(
            obj.optClean("cover_url", "coverUrl", "default_pic", "photo_url")
        )
        val incomingPhotos = obj.optStrings("photo_urls", "photoUrls", "photos", "pics")
        // Detail enrichment (usually richer multi-photo album) takes priority over earlier search thumbnails
        val mergedPhotos = ShopPhotoUrlUtils.deduplicatePhotos(
            primaryCover = incomingCover ?: existing?.coverUrl,
            incomingPhotos,
            existing?.photoUrls.orEmpty(),
            maxCount = 10
        )
        val cover = mergedPhotos.firstOrNull()

        val fact = ShopFact(
            shortId = shortId,
            shopId = shopId.ifEmpty { existing?.shopId.orEmpty() },
            name = name,
            city = obj.optClean("city").ifEmpty { existing?.city.orEmpty() },
            category = obj.optClean("category", "cuisine").ifEmpty { existing?.category.orEmpty() },
            rating = rating,
            averagePrice = priceStr,
            district = obj.optClean("district", "area", "business_area").ifEmpty { existing?.district.orEmpty() },
            address = obj.optClean("address").ifEmpty { existing?.address.orEmpty() },
            openingHours = obj.optClean("opening_hours", "openingHours", "business_hours").ifEmpty { existing?.openingHours.orEmpty() },
            tel = obj.optClean("tel", "phone").ifEmpty { existing?.tel.orEmpty() },
            coverUrl = cover,
            photoUrls = mergedPhotos,
            lat = obj.optDoubleNullable("lat", "latitude") ?: existing?.lat,
            lng = obj.optDoubleNullable("lng", "longitude", "lon") ?: existing?.lng,
            recommendedDishes = dishes,
            snippets = snippets,
            source = defaultSource,
            isPinned = obj.optBoolean("is_pinned", existing?.isPinned ?: false)
        )
        factsById[shortId] = fact
        return fact
    }

    private fun registerXhsNotes(payload: JSONObject): RegisteredObservation {
        val arr = payload.optJSONArray("notes")
        val ids = mutableListOf<String>()
        val lines = mutableListOf<String>()
        if (arr != null) {
            for (i in 0 until minOf(arr.length(), MAX_NOTE_ITEMS)) {
                val obj = arr.optJSONObject(i) ?: continue
                val noteId = obj.optClean("note_id", "noteId", "id")
                val title = obj.optClean("title")
                val excerpt = obj.optClean("excerpt", "sanitized_text", "desc", "content")
                if (title.isEmpty() && excerpt.isEmpty()) continue
                val existing = factsById.values.filterIsInstance<NoteFact>().firstOrNull {
                    noteId.isNotEmpty() && it.noteId == noteId
                }
                val shortId = existing?.shortId ?: nextId("n")
                val likes = obj.optIntNullable("likes", "like_count") ?: existing?.likes
                val author = obj.optClean("author").ifEmpty { existing?.author.orEmpty() }
                val fact = NoteFact(
                    shortId = shortId,
                    noteId = noteId.ifEmpty { existing?.noteId.orEmpty() },
                    title = title.ifEmpty { existing?.title.orEmpty().ifEmpty { "小红书探店笔记" } },
                    excerpt = excerpt.ifEmpty { existing?.excerpt.orEmpty() }.take(320),
                    author = author,
                    likes = likes,
                    comments = existing?.comments.orEmpty(),
                    city = obj.optClean("city").ifEmpty { payload.optClean("city") }
                )
                factsById[shortId] = fact
                ids.add(shortId)
                val meta = listOfNotNull(
                    "[$shortId]" + if (fact.noteId.isNotBlank()) " note_id=${fact.noteId}" else "",
                    fact.title.take(60),
                    fact.excerpt.take(180).takeIf { it.isNotBlank() },
                    fact.likes?.let { "赞$it" }
                )
                lines.add(meta.joinToString(" | "))
            }
        }
        val obs = if (lines.isEmpty()) {
            "小红书未搜到相关笔记。"
        } else {
            wrapUntrusted("xhs", lines.joinToString("\n"))
        }
        return RegisteredObservation(
            assignedIds = ids,
            llmObservation = enforceObservationLimit(obs),
            summaryBadge = if (ids.isEmpty()) "无小红书笔记" else "采集 ${ids.size} 篇小红书笔记 (${ids.first()}~${ids.last()})"
        )
    }

    private fun registerXhsComments(args: JSONObject, payload: JSONObject): RegisteredObservation {
        val noteId = payload.optClean("note_id", "noteId").ifEmpty { args.optClean("note_id", "noteId") }
        val commentsList = mutableListOf<String>()
        val rawComments = payload.optJSONArray("comments")
            ?: payload.optJSONArray("notes")?.optJSONObject(0)?.optJSONArray("comments")
        if (rawComments != null) {
            for (i in 0 until minOf(rawComments.length(), MAX_COMMENTS)) {
                val item = rawComments.opt(i)
                val text = when (item) {
                    is JSONObject -> {
                        val c = item.optClean("content", "text")
                        val likes = item.optIntNullable("likes", "like_count")
                        if (c.isNotBlank()) {
                            if (likes != null && likes > 0) "$c (赞$likes)" else c
                        } else ""
                    }
                    else -> item?.toString()?.trim().orEmpty()
                }
                if (text.isNotBlank()) commentsList.add(text.take(180))
            }
        }
        val existing = factsById.values.filterIsInstance<NoteFact>().firstOrNull {
            noteId.isNotEmpty() && it.noteId == noteId
        }
        val shortId = existing?.shortId ?: nextId("n")
        val updated = NoteFact(
            shortId = shortId,
            noteId = noteId.ifEmpty { existing?.noteId.orEmpty() },
            title = existing?.title.orEmpty().ifEmpty { "小红书笔记评论 ($noteId)" },
            excerpt = existing?.excerpt.orEmpty(),
            author = existing?.author.orEmpty(),
            likes = existing?.likes,
            comments = (existing?.comments.orEmpty() + commentsList).distinct().take(MAX_COMMENTS),
            city = existing?.city.orEmpty()
        )
        factsById[shortId] = updated

        val obs = if (commentsList.isEmpty()) {
            "[$shortId] 该小红书笔记暂无公开评论。"
        } else {
            val body = buildString {
                appendLine("[$shortId] 小红书笔记「${updated.title.take(40)}」食客评论（${commentsList.size} 条）：")
                commentsList.forEach { appendLine("- $it") }
            }.trim()
            wrapUntrusted("xhs", body)
        }
        return RegisteredObservation(
            assignedIds = listOf(shortId),
            llmObservation = enforceObservationLimit(obs),
            summaryBadge = "读取 ${commentsList.size} 条小红书评论 ($shortId)"
        )
    }

    private fun registerLocalHistory(payload: JSONObject): RegisteredObservation {
        val arr = payload.optJSONArray("shops")
        val ids = mutableListOf<String>()
        val lines = mutableListOf<String>()
        if (arr != null) {
            for (i in 0 until minOf(arr.length(), MAX_LIST_ITEMS)) {
                val obj = arr.optJSONObject(i) ?: continue
                val kind = obj.optClean("kind").lowercase()
                if (kind == "hotel") {
                    val h = parseAndUpsertHotel(obj) ?: continue
                    ids.add(h.shortId)
                    lines.add("[${h.shortId}] ${h.name} [本地历史酒店] | ${h.price?.let { "¥$it" }.orEmpty()} | ${h.address}".trim())
                } else {
                    val isPinned = obj.optBoolean("is_pinned", false)
                    val s = parseAndUpsertShop(obj, defaultSource = if (isPinned) "pinned" else "local_history") ?: continue
                    ids.add(s.shortId)
                    val badge = if (isPinned) "[预选车]" else "[历史档案]"
                    val parts = listOfNotNull(
                        "[${s.shortId}] ${s.name} $badge",
                        s.rating?.let { "评分$it" },
                        s.averagePrice.takeIf { it.isNotBlank() }?.let { "人均$it" },
                        s.openingHours.takeIf { it.isNotBlank() }?.let { "营业:$it" },
                        s.address.ifBlank { s.district }.takeIf { it.isNotBlank() }
                    )
                    lines.add(parts.joinToString(" | "))
                }
            }
        }
        val obs = if (lines.isEmpty()) "本地历史档案与预选车中未找到相关门店。" else lines.joinToString("\n")
        return RegisteredObservation(
            assignedIds = ids,
            llmObservation = enforceObservationLimit(stripCoordinateEcho(obs)),
            summaryBadge = if (ids.isEmpty()) "无历史命中" else "命中 ${ids.size} 条本机记忆 (${ids.first()}~${ids.last()})"
        )
    }

    private fun nextId(prefix: String): String {
        val next = (counters[prefix] ?: 0) + 1
        counters[prefix] = next
        return "$prefix$next"
    }

    private fun advanceCounterForId(shortId: String) {
        val match = Regex("^([a-zA-Z]+)(\\d+)$").matchEntire(shortId.trim()) ?: return
        val prefix = match.groupValues[1].lowercase()
        val num = match.groupValues[2].toIntOrNull() ?: return
        val cur = counters[prefix] ?: 0
        if (num > cur) {
            counters[prefix] = num
        }
    }

    private fun serializeFact(fact: LedgerFact): JSONObject = when (fact) {
        is PoiFact -> JSONObject().apply {
            put("type", "poi")
            put("shortId", fact.shortId)
            put("poiId", fact.poiId)
            put("name", fact.name)
            put("address", fact.address)
            put("district", fact.district)
            put("city", fact.city)
            put("category", fact.category)
            put("tel", fact.tel)
            fact.rating?.let { put("rating", it) }
            put("cost", fact.cost)
            put("openingHours", fact.openingHours)
            fact.lat?.let { put("lat", it) }
            fact.lng?.let { put("lng", it) }
            fact.distanceM?.let { put("distanceM", it) }
            if (fact.photoUrls.isNotEmpty()) put("photoUrls", JSONArray(fact.photoUrls))
            put("source", fact.source)
        }
        is ShopFact -> JSONObject().apply {
            put("type", "shop")
            put("shortId", fact.shortId)
            put("shopId", fact.shopId)
            put("name", fact.name)
            put("city", fact.city)
            put("category", fact.category)
            fact.rating?.let { put("rating", it) }
            put("averagePrice", fact.averagePrice)
            put("district", fact.district)
            put("address", fact.address)
            put("openingHours", fact.openingHours)
            put("tel", fact.tel)
            fact.coverUrl?.let { put("coverUrl", it) }
            if (fact.photoUrls.isNotEmpty()) put("photoUrls", JSONArray(fact.photoUrls))
            fact.lat?.let { put("lat", it) }
            fact.lng?.let { put("lng", it) }
            put("recommendedDishes", JSONArray(fact.recommendedDishes))
            put("source", fact.source)
            put("isPinned", fact.isPinned)
        }
        is NoteFact -> JSONObject().apply {
            put("type", "note")
            put("shortId", fact.shortId)
            put("noteId", fact.noteId)
            put("title", fact.title)
            put("excerpt", fact.excerpt.take(160))
            put("author", fact.author)
            fact.likes?.let { put("likes", it) }
            put("city", fact.city)
        }
        is HotelFact -> JSONObject().apply {
            put("type", "hotel")
            put("shortId", fact.shortId)
            put("hotelId", fact.hotelId)
            fact.cityId?.let { put("cityId", it) }
            put("name", fact.name)
            put("brand", fact.brand)
            put("star", fact.star)
            fact.rating?.let { put("rating", it) }
            fact.reviewCount?.let { put("reviewCount", it) }
            fact.price?.let { put("price", it) }
            fact.withinBudget?.let { put("withinBudget", it) }
            put("yearLabel", fact.yearLabel)
            put("zone", fact.zone)
            put("address", fact.address)
            fact.lat?.let { put("lat", it) }
            fact.lng?.let { put("lng", it) }
            put("hasKingBed", fact.hasKingBed)
            put("hasTwinBed", fact.hasTwinBed)
            put("reviewPros", JSONArray(fact.reviewPros.take(4)))
            put("reviewCaveats", JSONArray(fact.reviewCaveats.take(4)))
        }
        is RouteFact -> JSONObject().apply {
            put("type", "route")
            put("shortId", fact.shortId)
            put("label", fact.label)
            put("mode", fact.mode)
            put("originName", fact.originName)
            put("destinationName", fact.destinationName)
            put("distanceKm", fact.distanceKm)
            put("durationMin", fact.durationMin)
            fact.taxiCostYuan?.let { put("taxiCostYuan", it) }
            fact.walkingDistanceM?.let { put("walkingDistanceM", it) }
            put("summary", fact.summary)
            put("steps", JSONArray(fact.steps.take(6)))
            put("fallbackFromTransit", fact.fallbackFromTransit)
        }
        is MatrixFact -> JSONObject().apply {
            put("type", "matrix")
            put("shortId", fact.shortId)
            put("mode", fact.mode)
            val arr = JSONArray()
            fact.cells.forEach { c ->
                arr.put(
                    JSONObject()
                        .put("originName", c.originName)
                        .put("destinationName", c.destinationName)
                        .put("distanceKm", c.distanceKm)
                        .put("durationMin", c.durationMin)
                )
            }
            put("cells", arr)
        }
        is WeatherFact -> JSONObject().apply {
            put("type", "weather")
            put("shortId", fact.shortId)
            put("city", fact.city)
            put("weather", fact.weather)
            fact.temperatureC?.let { put("temperatureC", it) }
            put("wind", fact.wind)
            put("humidityPct", fact.humidityPct)
            put("forecasts", JSONArray(fact.forecasts))
        }
        is TimeCheckFact -> JSONObject().apply {
            put("type", "time_check")
            put("shortId", fact.shortId)
            put("clockDisplay", fact.clockDisplay)
            put("windowStatus", fact.windowStatus)
            val tl = JSONArray()
            fact.timeline.forEach { item ->
                tl.put(
                    JSONObject()
                        .put("time", item.time)
                        .put("title", item.title)
                        .put("detail", item.detail)
                        .put("riskLevel", item.riskLevel)
                )
            }
            put("timeline", tl)
            put("warnings", JSONArray(fact.warnings))
        }
    }

    private fun deserializeFact(obj: JSONObject): LedgerFact? {
        val shortId = obj.optClean("shortId")
        if (shortId.isEmpty()) return null
        return when (obj.optClean("type")) {
            "poi" -> PoiFact(
                shortId = shortId,
                poiId = obj.optClean("poiId"),
                name = obj.optClean("name"),
                address = obj.optClean("address"),
                district = obj.optClean("district"),
                city = obj.optClean("city"),
                category = obj.optClean("category"),
                tel = obj.optClean("tel"),
                rating = obj.optDoubleNullable("rating"),
                cost = obj.optClean("cost"),
                openingHours = obj.optClean("openingHours"),
                lat = obj.optDoubleNullable("lat"),
                lng = obj.optDoubleNullable("lng"),
                distanceM = obj.optIntNullable("distanceM"),
                photoUrls = obj.optStrings("photoUrls"),
                source = obj.optClean("source").ifEmpty { "amap" }
            )
            "shop" -> ShopFact(
                shortId = shortId,
                shopId = obj.optClean("shopId"),
                name = obj.optClean("name"),
                city = obj.optClean("city"),
                category = obj.optClean("category"),
                rating = obj.optDoubleNullable("rating"),
                averagePrice = obj.optClean("averagePrice"),
                district = obj.optClean("district"),
                address = obj.optClean("address"),
                openingHours = obj.optClean("openingHours"),
                tel = obj.optClean("tel"),
                coverUrl = obj.optClean("coverUrl").takeIf { it.isNotEmpty() },
                photoUrls = obj.optStrings("photoUrls"),
                lat = obj.optDoubleNullable("lat"),
                lng = obj.optDoubleNullable("lng"),
                recommendedDishes = obj.optStrings("recommendedDishes"),
                source = obj.optClean("source").ifEmpty { "dianping" },
                isPinned = obj.optBoolean("isPinned", false)
            )
            "note" -> NoteFact(
                shortId = shortId,
                noteId = obj.optClean("noteId"),
                title = obj.optClean("title"),
                excerpt = obj.optClean("excerpt"),
                author = obj.optClean("author"),
                likes = obj.optIntNullable("likes"),
                city = obj.optClean("city")
            )
            "hotel" -> HotelFact(
                shortId = shortId,
                hotelId = obj.optClean("hotelId"),
                cityId = obj.optIntNullable("cityId"),
                name = obj.optClean("name"),
                brand = obj.optClean("brand"),
                star = obj.optClean("star"),
                rating = obj.optDoubleNullable("rating"),
                reviewCount = obj.optIntNullable("reviewCount"),
                price = obj.optIntNullable("price"),
                withinBudget = if (obj.has("withinBudget") && !obj.isNull("withinBudget")) obj.optBoolean("withinBudget") else null,
                yearLabel = obj.optClean("yearLabel"),
                zone = obj.optClean("zone"),
                address = obj.optClean("address"),
                lat = obj.optDoubleNullable("lat"),
                lng = obj.optDoubleNullable("lng"),
                hasKingBed = obj.optBoolean("hasKingBed", false),
                hasTwinBed = obj.optBoolean("hasTwinBed", false),
                reviewPros = obj.optStrings("reviewPros"),
                reviewCaveats = obj.optStrings("reviewCaveats")
            )
            "route" -> RouteFact(
                shortId = shortId,
                label = obj.optClean("label"),
                mode = obj.optClean("mode").ifEmpty { "driving" },
                originName = obj.optClean("originName"),
                destinationName = obj.optClean("destinationName"),
                distanceKm = obj.optDoubleNullable("distanceKm") ?: 0.0,
                durationMin = obj.optIntNullable("durationMin") ?: 0,
                taxiCostYuan = obj.optDoubleNullable("taxiCostYuan"),
                walkingDistanceM = obj.optIntNullable("walkingDistanceM"),
                summary = obj.optClean("summary"),
                steps = obj.optStrings("steps"),
                fallbackFromTransit = obj.optBoolean("fallbackFromTransit", false)
            )
            "matrix" -> {
                val arr = obj.optJSONArray("cells")
                val cells = mutableListOf<MatrixCellFact>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val c = arr.optJSONObject(i) ?: continue
                        cells.add(
                            MatrixCellFact(
                                originName = c.optClean("originName"),
                                destinationName = c.optClean("destinationName"),
                                distanceKm = c.optDoubleNullable("distanceKm") ?: 0.0,
                                durationMin = c.optIntNullable("durationMin") ?: 0
                            )
                        )
                    }
                }
                MatrixFact(shortId = shortId, mode = obj.optClean("mode").ifEmpty { "driving" }, cells = cells)
            }
            "weather" -> WeatherFact(
                shortId = shortId,
                city = obj.optClean("city"),
                weather = obj.optClean("weather"),
                temperatureC = obj.optIntNullable("temperatureC"),
                wind = obj.optClean("wind"),
                humidityPct = obj.optClean("humidityPct"),
                forecasts = obj.optStrings("forecasts")
            )
            "time_check" -> {
                val tl = mutableListOf<TimelineFactItem>()
                val arr = obj.optJSONArray("timeline")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        tl.add(
                            TimelineFactItem(
                                time = item.optClean("time"),
                                title = item.optClean("title"),
                                detail = item.optClean("detail"),
                                riskLevel = item.optClean("riskLevel").ifEmpty { "info" }
                            )
                        )
                    }
                }
                TimeCheckFact(
                    shortId = shortId,
                    clockDisplay = obj.optClean("clockDisplay"),
                    timeline = tl,
                    warnings = obj.optStrings("warnings"),
                    windowStatus = obj.optClean("windowStatus")
                )
            }
            else -> null
        }
    }

    companion object {
        const val MAX_OBSERVATION_CHARS = 3_500
        private const val MAX_LIST_ITEMS = 10
        private const val MAX_HOTEL_ITEMS = 10
        private const val MAX_NOTE_ITEMS = 12
        private const val MAX_COMMENTS = 20
        private const val MAX_RESTORED_TURNS = 3

        private val CLOSING_UNTRUSTED_REGEX = Regex("</\\s*untrusted_source\\s*>", RegexOption.IGNORE_CASE)
        private val RAW_COORD_PAIR_REGEX = Regex("\\b1[0-3]\\d\\.\\d{4,}\\s*,\\s*[1-5]\\d\\.\\d{4,}\\b|\\b[1-5]\\d\\.\\d{4,}\\s*,\\s*1[0-3]\\d\\.\\d{4,}\\b")

        fun wrapUntrusted(platform: String, content: String): String {
            val escaped = CLOSING_UNTRUSTED_REGEX.replace(content, "&lt;/untrusted_source&gt;")
            return "<untrusted_source platform=\"$platform\">\n$escaped\n</untrusted_source>"
        }

        fun stripCoordinateEcho(text: String): String {
            return RAW_COORD_PAIR_REGEX.replace(text, "[坐标已隐去]")
        }

        fun enforceObservationLimit(raw: String): String {
            if (raw.length <= MAX_OBSERVATION_CHARS) return raw
            val suffix = "\n...(观测已按上限截断)"
            val closeTag = "\n</untrusted_source>"
            val needsClose = raw.contains("<untrusted_source") && !raw.take(MAX_OBSERVATION_CHARS - 40).endsWith("</untrusted_source>")
            val reserve = suffix.length + if (needsClose) closeTag.length else 0
            val cut = raw.take((MAX_OBSERVATION_CHARS - reserve).coerceAtLeast(120)).trimEnd()
            return buildString {
                append(cut)
                append(suffix)
                if (needsClose) append(closeTag)
            }
        }

        fun haversineMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLng = Math.toRadians(lng2 - lng1)
            val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
                kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
                kotlin.math.sin(dLng / 2) * kotlin.math.sin(dLng / 2)
            val c = 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
            return r * c
        }

        private fun formatKm(km: Double): String = String.format(Locale.US, "%.2f", km)

        private fun modeLabel(mode: String): String = when (mode.lowercase()) {
            "driving" -> "驾车"
            "taxi" -> "打车"
            "transit" -> "公交/地铁"
            "walking" -> "步行"
            "bicycling" -> "骑行"
            else -> mode
        }

        private fun JSONObject.optClean(vararg keys: String): String {
            for (k in keys) {
                if (!has(k) || isNull(k)) continue
                val s = opt(k)?.toString()?.trim().orEmpty()
                if (s.isNotEmpty() && s != "null" && s != "None") return s
            }
            return ""
        }

        private fun JSONObject.optDoubleNullable(vararg keys: String): Double? {
            for (k in keys) {
                if (!has(k) || isNull(k)) continue
                val v = opt(k) ?: continue
                when (v) {
                    is Number -> {
                        val d = v.toDouble()
                        if (!d.isNaN() && !d.isInfinite()) return d
                    }
                    is String -> {
                        val m = Regex("-?\\d+(?:\\.\\d+)?").find(v)
                        val d = m?.value?.toDoubleOrNull()
                        if (d != null) return d
                    }
                }
            }
            return null
        }

        private fun JSONObject.optIntNullable(vararg keys: String): Int? {
            for (k in keys) {
                if (!has(k) || isNull(k)) continue
                val v = opt(k) ?: continue
                when (v) {
                    is Number -> return v.toInt()
                    is String -> {
                        val m = Regex("-?\\d+").find(v)
                        val n = m?.value?.toIntOrNull()
                        if (n != null) return n
                    }
                }
            }
            return null
        }

        private fun JSONObject.optStrings(vararg keys: String): List<String> {
            for (k in keys) {
                val arr = optJSONArray(k) ?: continue
                val out = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val item = arr.opt(i) ?: continue
                    val text = when (item) {
                        is JSONObject -> item.optClean("name", "title", "text", "content", "summary")
                        else -> item.toString().trim()
                    }
                    if (text.isNotEmpty() && text != "null") out.add(text)
                }
                if (out.isNotEmpty()) return out
            }
            return emptyList()
        }
    }
}
