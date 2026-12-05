package com.foodagent.app.core.tools

import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.PinnedShop
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone

/**
 * Canonical execution outcome status shared across `tools-mcp` and `brain-engine`.
 */
enum class ToolStatus {
    OK_WITH_DATA,
    OK_EMPTY,
    UNAVAILABLE,
    TIMEOUT,
    CANCELLED,
    ERROR
}

/**
 * Standardized degradation & failure error codes emitted in `ToolExecutionResult.errorCode`.
 */
enum class ToolErrorCode {
    TOOL_DISABLED,
    TOOL_NOT_FOUND,
    INVALID_ARGUMENTS,

    // AMap
    AMAP_KEY_MISSING,
    AMAP_KEY_INVALID,        // 10001, 10002
    AMAP_KEY_TYPE_MISMATCH,  // 10009
    AMAP_QUOTA_EXCEEDED,     // 10003, 10044
    AMAP_RATE_LIMITED,       // 10004, 10019-10021, CUQPS
    AMAP_ROUTE_NOT_FOUND,
    AMAP_UPSTREAM_ERROR,
    GPS_UNAVAILABLE,

    // Ctrip
    CTRIP_CITY_NOT_FOUND,
    CTRIP_RISK_CONTROL,       // HTTP 432 / showAuthCode / whaleguard
    CTRIP_DETAIL_UNAVAILABLE, // hk.trip.com unreachable or empty RSC
    CTRIP_UPSTREAM_ERROR,

    // XHS / Dianping WebView
    PARSER_EMPTY,
    USER_CANCELLED,
    USER_CHALLENGE_TIMEOUT,
    BACKGROUND_WAIT_TIMEOUT,
    DAILY_QUOTA,
    CREDENTIAL_LEAK_BLOCKED,
    WEBVIEW_TIMEOUT,
    WEBVIEW_ERROR,

    // Common
    NETWORK_UNREACHABLE,
    TIMEOUT,
    CANCELLED,
    INTERNAL_ERROR
}

sealed interface ToolProgressEvent {
    data class Info(val message: String) : ToolProgressEvent
    data class AwaitingHumanChallenge(
        val platform: String,
        val platformLabel: String,
        val reason: String
    ) : ToolProgressEvent

    data class PausedInBackground(
        val platform: String,
        val platformLabel: String
    ) : ToolProgressEvent

    data class ResumedFromWait(
        val platform: String,
        val platformLabel: String
    ) : ToolProgressEvent
}

data class ToolCallInvocation(
    val callId: String,
    val toolName: String,
    val args: JSONObject
)

data class ToolExecutionContext(
    val sessionId: String,
    val turnId: String,
    val callId: String,
    val config: AppConfig,
    val ephemeralGpsWgs84: Pair<Double, Double>? = null,
    val pinnedShops: List<PinnedShop> = emptyList(),
    val nowEpochMs: Long = System.currentTimeMillis(),
    val timeZoneId: String = TimeZone.getDefault().id,
    val onProgress: (ToolProgressEvent) -> Unit = {}
)

data class ToolExecutionResult(
    val toolName: String,
    val status: ToolStatus,
    val factPayload: JSONObject = JSONObject(),
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val cacheHit: Boolean = false,
    val durationMs: Long = 0L,
    val pausedWaitMs: Long = 0L,
    val trimmedObservation: String = ""
)

interface OnDeviceToolExecutor {
    fun enabledToolNames(config: AppConfig): Set<String>
    fun openAiToolsFor(config: AppConfig): JSONArray
    suspend fun execute(
        toolName: String,
        args: JSONObject,
        context: ToolExecutionContext
    ): ToolExecutionResult

    suspend fun executeBatch(
        calls: List<ToolCallInvocation>,
        contextFactory: (callId: String) -> ToolExecutionContext
    ): List<Pair<ToolCallInvocation, ToolExecutionResult>>

    fun cancelActiveTools()
}

// -----------------------------------------------------------------------------
// Canonical 13 Tool Names & Step Mapping
// -----------------------------------------------------------------------------

object ToolNames {
    const val GEO_RESOLVE_LOCATION = "geo_resolve_location"
    const val GEO_SEARCH_AROUND = "geo_search_around"
    const val GEO_ROUTE_PLAN = "geo_route_plan"
    const val GEO_DISTANCE_MATRIX = "geo_distance_matrix"
    const val GEO_WEATHER = "geo_weather"
    const val GEO_TIME_CHECK = "geo_time_check"

    const val CTRIP_HOTEL_SEARCH = "ctrip_hotel_search"
    const val CTRIP_HOTEL_DETAIL = "ctrip_hotel_detail"

    const val XHS_NOTES_SEARCH = "xhs_notes_search"
    const val XHS_NOTE_COMMENTS = "xhs_note_comments"

    const val DIANPING_SHOP_SEARCH = "dianping_shop_search"
    const val DIANPING_SHOP_DETAIL = "dianping_shop_detail"

    const val LOCAL_HISTORY_SEARCH = "local_history_search"

    val AMAP_NETWORK_TOOLS: Set<String> = setOf(
        GEO_RESOLVE_LOCATION,
        GEO_SEARCH_AROUND,
        GEO_ROUTE_PLAN,
        GEO_DISTANCE_MATRIX,
        GEO_WEATHER
    )

    val AMAP_ALL_TOOLS: Set<String> = AMAP_NETWORK_TOOLS + GEO_TIME_CHECK
    val CTRIP_TOOLS: Set<String> = setOf(CTRIP_HOTEL_SEARCH, CTRIP_HOTEL_DETAIL)
    val XHS_TOOLS: Set<String> = setOf(XHS_NOTES_SEARCH, XHS_NOTE_COMMENTS)
    val DIANPING_TOOLS: Set<String> = setOf(DIANPING_SHOP_SEARCH, DIANPING_SHOP_DETAIL)
    val LOCAL_TOOLS: Set<String> = setOf(GEO_TIME_CHECK, LOCAL_HISTORY_SEARCH)

    val ALL_ORDERED: List<String> = listOf(
        XHS_NOTES_SEARCH,
        XHS_NOTE_COMMENTS,
        DIANPING_SHOP_SEARCH,
        DIANPING_SHOP_DETAIL,
        GEO_RESOLVE_LOCATION,
        GEO_SEARCH_AROUND,
        GEO_ROUTE_PLAN,
        GEO_DISTANCE_MATRIX,
        GEO_WEATHER,
        GEO_TIME_CHECK,
        CTRIP_HOTEL_SEARCH,
        CTRIP_HOTEL_DETAIL,
        LOCAL_HISTORY_SEARCH
    )

    fun stepIdFor(toolName: String): String = when (toolName) {
        XHS_NOTES_SEARCH, XHS_NOTE_COMMENTS -> "step2"
        DIANPING_SHOP_SEARCH, DIANPING_SHOP_DETAIL -> "step5"
        CTRIP_HOTEL_SEARCH, CTRIP_HOTEL_DETAIL -> "step_ctrip"
        LOCAL_HISTORY_SEARCH -> "step_corpus"
        in AMAP_ALL_TOOLS -> "step_geo"
        else -> "step1"
    }
}

// -----------------------------------------------------------------------------
// Typed Domain Fact Structures (for TurnFactLedger & deterministic JSON output)
// -----------------------------------------------------------------------------

data class GeoPlaceFact(
    val poiId: String,
    val name: String,
    val longitude: Double,
    val latitude: Double,
    val address: String = "",
    val city: String = "",
    val district: String = "",
    val category: String = "",
    val tel: String? = null,
    val rating: Double? = null,
    val costYuan: Double? = null,
    val businessHours: String? = null,
    val distanceM: Int? = null,
    val photoUrls: List<String> = emptyList(),
    val coordinateSystem: String = "GCJ-02"
) {
    val locationStr: String
        get() = String.format(Locale.US, "%.6f,%.6f", longitude, latitude)

    fun toJson(): JSONObject = JSONObject().apply {
        put("poi_id", poiId)
        put("name", name)
        put("address", address)
        put("district", district)
        put("city", city)
        put("category", category)
        if (!tel.isNullOrBlank()) put("tel", tel)
        if (rating != null) put("rating", rating)
        if (costYuan != null) put("cost", costYuan)
        if (!businessHours.isNullOrBlank()) put("opening_hours", businessHours)
        put("lat", latitude)
        put("lng", longitude)
        if (distanceM != null) put("distance_m", distanceM)
        if (photoUrls.isNotEmpty()) {
            put("cover_url", photoUrls.first())
            put("photo_urls", JSONArray(photoUrls))
        }
        put("coordinate_system", coordinateSystem)
    }
}

data class GeoRouteStepFact(
    val instruction: String,
    val road: String = "",
    val distanceM: Int = 0,
    val durationS: Int = 0,
    val mode: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("instruction", instruction)
        put("road", road)
        put("distance_m", distanceM)
        put("duration_s", durationS)
        put("mode", mode)
    }
}

data class GeoRouteFact(
    val mode: String,
    val origin: GeoPlaceFact,
    val destination: GeoPlaceFact,
    val distanceM: Int,
    val durationS: Int,
    val taxiCostYuan: Double? = null,
    val tollsYuan: Double? = null,
    val trafficLights: Int? = null,
    val walkingDistanceM: Int? = null,
    val summary: String = "",
    val steps: List<GeoRouteStepFact> = emptyList(),
    val polyline: List<Pair<Double, Double>> = emptyList(),
    val fallbackFromTransit: Boolean = false,
    val label: String? = null,
    val coordinateSystem: String = "GCJ-02"
) {
    val distanceKm: Double
        get() = kotlin.math.round((distanceM / 1000.0) * 100.0) / 100.0

    val durationMin: Int
        get() = if (distanceM > 0) maxOf(1, kotlin.math.round(durationS / 60.0).toInt()) else 0

    fun toJson(): JSONObject = JSONObject().apply {
        put("mode", mode)
        put("fallback_from_transit", fallbackFromTransit)
        if (!label.isNullOrBlank()) put("label", label)
        put("origin_name", origin.name)
        put("destination_name", destination.name)
        put("origin", origin.toJson())
        put("destination", destination.toJson())
        put("distance_m", distanceM)
        put("distance_km", distanceKm)
        put("duration_s", durationS)
        put("duration_min", durationMin)
        if (taxiCostYuan != null) put("taxi_cost_yuan", taxiCostYuan)
        if (tollsYuan != null) put("tolls_yuan", tollsYuan)
        if (trafficLights != null) put("traffic_lights", trafficLights)
        if (walkingDistanceM != null) put("walking_distance_m", walkingDistanceM)
        put("summary", summary)
        put("steps", JSONArray().apply { steps.forEach { if (it.instruction.isNotBlank()) put(it.instruction) } })
        put("steps_detail", JSONArray().apply { steps.forEach { put(it.toJson()) } })
        put("polyline", JSONArray().apply {
            polyline.forEach { (lng, lat) ->
                put(JSONArray().put(lng).put(lat))
            }
        })
        put("polyline_point_count", polyline.size)
        put("coordinate_system", coordinateSystem)
    }
}

data class GeoMatrixCellFact(
    val originIndex: Int,
    val destinationIndex: Int,
    val originName: String,
    val destinationName: String,
    val originLocation: String,
    val destinationLocation: String,
    val distanceM: Int,
    val durationS: Int
) {
    val distanceKm: Double
        get() = kotlin.math.round((distanceM / 1000.0) * 100.0) / 100.0

    val durationMin: Int
        get() = if (distanceM > 0) maxOf(1, kotlin.math.round(durationS / 60.0).toInt()) else 0

    fun toJson(): JSONObject = JSONObject().apply {
        put("origin_index", originIndex)
        put("destination_index", destinationIndex)
        put("origin_name", originName)
        put("destination_name", destinationName)
        put("distance_m", distanceM)
        put("distance_km", distanceKm)
        put("duration_s", durationS)
        put("duration_min", durationMin)
    }
}

data class GeoWeatherForecastFact(
    val date: String,
    val dayWeather: String,
    val nightWeather: String,
    val dayTempC: Double?,
    val nightTempC: Double?,
    val dayWind: String,
    val dayPower: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("date", date)
        put("day_weather", dayWeather)
        put("night_weather", nightWeather)
        if (dayTempC != null) put("day_temp_c", dayTempC)
        if (nightTempC != null) put("night_temp_c", nightTempC)
        put("day_wind", dayWind)
        put("day_power", dayPower)
    }
}

data class GeoWeatherFact(
    val city: String,
    val province: String,
    val adcode: String,
    val liveWeather: String,
    val temperatureC: Double?,
    val windDirection: String,
    val windPower: String,
    val humidityPct: Double?,
    val reportTime: String,
    val forecasts: List<GeoWeatherForecastFact>
) {
    val windDisplay: String
        get() = listOf(
            if (windDirection.isNotBlank()) "${windDirection}风" else "",
            if (windPower.isNotBlank()) "${windPower}级" else ""
        ).filter { it.isNotBlank() }.joinToString(" ")

    fun toJson(): JSONObject = JSONObject().apply {
        put("city", city)
        put("province", province)
        put("adcode", adcode)
        put("weather", liveWeather)
        if (temperatureC != null) put("temperature_c", temperatureC)
        put("wind", windDisplay)
        put("wind_direction", windDirection)
        put("wind_power", windPower)
        if (humidityPct != null) put("humidity_pct", humidityPct)
        put("report_time", reportTime)
        put("forecasts", JSONArray().apply { forecasts.forEach { put(it.toJson()) } })
    }
}

data class CtripHotelFact(
    val hotelId: String,
    val cityId: Int,
    val name: String,
    val brand: String = "",
    val star: Int? = null,
    val rating: Double? = null,
    val reviewCount: Int? = null,
    val price: Int? = null,
    val currency: String = "CNY",
    val bookable: Boolean = false,
    val withinBudget: Boolean? = null,
    val budgetDeltaCny: Double? = null,
    val openYear: Int? = null,
    val renovationYear: Int? = null,
    val latestUpgradeYear: Int? = null,
    val yearLabel: String? = null,
    val meetsYearRequirement: Boolean? = null,
    val matchesPreferredBrand: Boolean? = null,
    val matchesAreaHint: Boolean? = null,
    val zone: String = "",
    val address: String = "",
    val sellingPoint: String = "",
    val longitude: Double? = null,
    val latitude: Double? = null,
    val facilities: List<String> = emptyList(),
    val hasKingBed: Boolean = false,
    val hasTwinBed: Boolean = false,
    val reviewPros: List<String> = emptyList(),
    val reviewCaveats: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("hotel_id", hotelId)
        put("city_id", cityId)
        put("name", name)
        put("brand", brand)
        if (star != null) put("star", star)
        if (rating != null) put("rating", rating)
        if (reviewCount != null) put("review_count", reviewCount)
        if (price != null) put("price", price)
        put("currency", currency)
        put("bookable", bookable)
        if (withinBudget != null) put("within_budget", withinBudget)
        if (budgetDeltaCny != null) put("budget_delta_cny", budgetDeltaCny)
        if (openYear != null) put("open_year", openYear)
        if (renovationYear != null) put("renovation_year", renovationYear)
        if (latestUpgradeYear != null) put("latest_upgrade_year", latestUpgradeYear)
        if (!yearLabel.isNullOrBlank()) put("year_label", yearLabel)
        if (meetsYearRequirement != null) put("meets_year_requirement", meetsYearRequirement)
        if (matchesPreferredBrand != null) put("matches_preferred_brand", matchesPreferredBrand)
        if (matchesAreaHint != null) put("matches_area_hint", matchesAreaHint)
        put("zone", zone)
        put("address", address)
        if (sellingPoint.isNotBlank()) put("selling_point", sellingPoint)
        if (latitude != null) put("lat", latitude)
        if (longitude != null) put("lng", longitude)
        put("facilities", JSONArray().apply { facilities.forEach { put(it) } })
        put("has_king_bed", hasKingBed)
        put("has_twin_bed", hasTwinBed)
        put("review_pros", JSONArray().apply { reviewPros.forEach { put(it) } })
        put("review_caveats", JSONArray().apply { reviewCaveats.forEach { put(it) } })
    }
}

// -----------------------------------------------------------------------------
// Authoritative OpenAI Function Calling Schema Catalog (Single Source of Truth)
// -----------------------------------------------------------------------------

object ToolCatalog {

    fun openAiToolsFor(enabledNames: Set<String>): JSONArray {
        val arr = JSONArray()
        for (name in ToolNames.ALL_ORDERED) {
            if (name in enabledNames) {
                toolSchemaByName(name)?.let { arr.put(it) }
            }
        }
        return arr
    }

    fun toolSchemaByName(toolName: String): JSONObject? = when (toolName) {
        ToolNames.XHS_NOTES_SEARCH -> buildFunctionTool(
            name = ToolNames.XHS_NOTES_SEARCH,
            description = "【核心餐饮口碑源】检索小红书真实食客探店笔记、红黑榜、推荐菜与避坑经验。只读查询。",
            properties = JSONObject().apply {
                put("keyword", stringProp("检索关键词，建议包含城市+品类或店名，如「泰州早茶 避坑」「苏州狮山 本地人烧烤」。"))
                put("city", stringProp("可选城市名，用于标注归属城市。"))
                put("limit", intProp("最多返回笔记条数（1-12，默认 10）。", 1, 12, 10))
            },
            required = listOf("keyword")
        )

        ToolNames.XHS_NOTE_COMMENTS -> buildFunctionTool(
            name = ToolNames.XHS_NOTE_COMMENTS,
            description = "【核心餐饮口碑源】读取指定小红书笔记下方的真实食客评论，核实排队、踩雷、性价比与真实评价。只读查询。",
            properties = JSONObject().apply {
                put("note_id", stringProp("小红书笔记 ID（来自 xhs_notes_search 返回的 note_id）。"))
                put("limit", intProp("最多返回评论条数（1-25，默认 20）。", 1, 25, 20))
            },
            required = listOf("note_id")
        )

        ToolNames.DIANPING_SHOP_SEARCH -> buildFunctionTool(
            name = ToolNames.DIANPING_SHOP_SEARCH,
            description = "【核心餐饮事实源】在大众点评检索商户列表，获取 shop_id、真实评分、人均消费、商圈与基础地址。只读查询。",
            properties = JSONObject().apply {
                put("keyword", stringProp("商户名称或城市+美食关键词，如「泰州 古月楼」「泰州早茶」。"))
                put("city", stringProp("可选城市名。"))
                put("limit", intProp("最多返回商户数量（1-10，默认 10）。", 1, 10, 10))
            },
            required = listOf("keyword")
        )

        ToolNames.DIANPING_SHOP_DETAIL -> buildFunctionTool(
            name = ToolNames.DIANPING_SHOP_DETAIL,
            description = "【核心餐饮事实源】按大众点评 shop_id 核验门店详细地址、营业时间、评分、人均消费、招牌菜与公开食客评价（自动剥离个人券与会员价）。只读查询。",
            properties = JSONObject().apply {
                put("shop_id", stringProp("大众点评商户 ID（来自 dianping_shop_search 返回的 shop_id）。"))
                put("city", stringProp("可选城市名。"))
            },
            required = listOf("shop_id")
        )

        ToolNames.GEO_RESOLVE_LOCATION -> buildFunctionTool(
            name = ToolNames.GEO_RESOLVE_LOCATION,
            description = "将餐厅、酒店、车站、地标名或 \$current_gps 解析为高德 GCJ-02 精确位置、规范地址、商圈、评分、人均与营业时间。只读查询。",
            properties = JSONObject().apply {
                put("keyword", stringProp("地点/店名/地址，或传 \"\$current_gps\" 查询当前位置。"))
                put("city", stringProp("可选城市名，用于消歧（如「泰州」「苏州」）。"))
                put("limit", intProp("最多返回候选数（1-20，默认 5）。", 1, 20, 5))
            },
            required = listOf("keyword")
        )

        ToolNames.GEO_SEARCH_AROUND -> buildFunctionTool(
            name = ToolNames.GEO_SEARCH_AROUND,
            description = "以指定地点名称或 \$current_gps 为中心，按距离由近到远检索周边餐厅、夜宵、酒店或交通站点。只读查询。",
            properties = JSONObject().apply {
                put("location", stringProp("中心点地名、\"\$current_gps\" 或 \"lng,lat\"。"))
                put("keyword", stringProp("可选关键词，如「早茶」「烧烤」「咖啡」。"))
                put("types", stringProp("可选高德 POI 分类过滤。"))
                put("city", stringProp("可选城市名。"))
                put("radius_m", intProp("搜索半径（米，100-50000，默认 2000）。", 100, 50_000, 2000))
                put("limit", intProp("最多返回 POI 数（1-20，默认 8）。", 1, 20, 8))
            },
            required = listOf("location")
        )

        ToolNames.GEO_ROUTE_PLAN -> buildFunctionTool(
            name = ToolNames.GEO_ROUTE_PLAN,
            description = "规划真实路网路线，返回准确里程、通勤耗时、打车参考费与关键路段；支持 driving/taxi/transit/walking/bicycling，公交无方案自动回退打车参考。只读查询。",
            properties = JSONObject().apply {
                put("origin", stringProp("起点地名、酒店/车站名或 \"\$current_gps\"。"))
                put("destination", stringProp("终点餐厅/酒店/地标名。"))
                put("city", stringProp("城市名（公交规划必填/建议填写）。"))
                put("mode", JSONObject().apply {
                    put("type", "string")
                    put("enum", JSONArray(listOf("driving", "taxi", "transit", "walking", "bicycling")))
                    put("description", "出行方式，默认 driving。")
                })
                put("waypoints", JSONObject().apply {
                    put("type", "array")
                    put("items", JSONObject().put("type", "string"))
                    put("description", "可选驾车途经点列表（最多 6 个）。")
                })
                put("label", stringProp("可选路线标签，如「我的路线」「朋友从泰州站出发」。"))
            },
            required = listOf("origin", "destination")
        )

        ToolNames.GEO_DISTANCE_MATRIX -> buildFunctionTool(
            name = ToolNames.GEO_DISTANCE_MATRIX,
            description = "批量测算多个起点（如酒店/用户/朋友）到多个候选餐厅的真实路网距离与耗时，用于多方汇合与选址对比。只读查询。",
            properties = JSONObject().apply {
                put("origins", JSONObject().apply {
                    put("type", "array")
                    put("items", JSONObject().put("type", "string"))
                    put("description", "起点名称列表（1-10 个，支持 \"\$current_gps\"）。")
                })
                put("destinations", JSONObject().apply {
                    put("type", "array")
                    put("items", JSONObject().put("type", "string"))
                    put("description", "终点餐厅/地标名称列表（1-10 个）。")
                })
                put("city", stringProp("可选城市名。"))
                put("mode", JSONObject().apply {
                    put("type", "string")
                    put("enum", JSONArray(listOf("driving", "walking")))
                    put("description", "测算模式：driving 或 walking，默认 driving。")
                })
            },
            required = listOf("origins", "destinations")
        )

        ToolNames.GEO_WEATHER -> buildFunctionTool(
            name = ToolNames.GEO_WEATHER,
            description = "查询目标城市实时天气与未来 4 天预报，辅助步行/打车与室内外就餐决策。只读查询。",
            properties = JSONObject().apply {
                put("city", stringProp("城市名或区县名，如「泰州」「苏州」。"))
            },
            required = listOf("city")
        )

        ToolNames.GEO_TIME_CHECK -> buildFunctionTool(
            name = ToolNames.GEO_TIME_CHECK,
            description = "本地精确时钟与时间轴推演引擎：累加路程/休整/排队分钟数，并按 30 分钟最后点单缓冲核验到达时间与店铺营业时间（支持跨午夜、24小时、分段营业），严防吃闭门羹。只读计算。",
            properties = JSONObject().apply {
                put("reference_time", stringProp("起始参考时间（\"HH:MM\" 或 ISO-8601），省略则使用当前真实时刻。"))
                put("offsets_minutes", JSONObject().apply {
                    put("type", "array")
                    put("description", "按顺序累加的行程耗时节点列表。")
                    put("items", JSONObject().apply {
                        put("type", "object")
                        put("properties", JSONObject().apply {
                            put("label", stringProp("节点说明，如「到酒店」「休整」「前往早茶店」。"))
                            put("add_minutes", intProp("增加分钟数。", -1440, 4320, 0))
                        })
                        put("required", JSONArray(listOf("label", "add_minutes")))
                    })
                })
                put("business_hours", stringProp("门店营业时间文本，如「06:30-13:30」「11:00-14:00, 17:00-21:00」「17:00-02:00」「营业至20:30」。"))
                put("arrival_time", stringProp("可选显式到达时刻（\"HH:MM\" 或 ISO-8601）；未填时使用 offsets_minutes 累加终点。"))
                put("dine_minutes", intProp("预计用餐耗时（分钟，默认 45）。", 0, 360, 45))
                put("last_order_buffer_minutes", intProp("最后点单提前缓冲（分钟，默认 30）。", 0, 180, 30))
            },
            required = emptyList()
        )

        ToolNames.CTRIP_HOTEL_SEARCH -> buildFunctionTool(
            name = ToolNames.CTRIP_HOTEL_SEARCH,
            description = "按城市、入住离店日期、商圈地标、连锁品牌集团（自动展开华住会/首旅如家/锦江/亚朵/格林子品牌）、每晚预算、最早开业/装修年份筛选携程真实酒店候选，返回房价、年份、评分、地址与设施。只读查询。",
            properties = JSONObject().apply {
                put("city", stringProp("目的地城市名或携程城市 ID，如「泰州」「苏州」。"))
                put("check_in", stringProp("入住日期，推荐 YYYY-MM-DD（也支持 明天/本周五/下周六），默认明天。"))
                put("check_out", stringProp("离店日期，留空默认入住次日（1晚）。"))
                put("keyword", stringProp("可选酒店名、商圈或地标关键词。"))
                put("area", stringProp("优先靠近的行政区、商圈或景区名称。"))
                put("brands", JSONObject().apply {
                    put("type", "array")
                    put("items", JSONObject().put("type", "string"))
                    put("description", "连锁品牌或集团偏好列表，如 [\"华住会\", \"如家\"]。")
                })
                put("max_price", JSONObject().apply {
                    put("type", "number")
                    put("description", "每晚预算上限（人民币元，如 200）。")
                })
                put("min_open_or_renovation_year", intProp("要求最早开业或最近装修年份，如 2024。", 1990, 2035, 2020))
                put("bed_preference", stringProp("床型偏好，如「大床」「双床」。"))
                put("limit", intProp("最多返回酒店数（1-12，默认 8）。", 1, 12, 8))
            },
            required = listOf("city")
        )

        ToolNames.CTRIP_HOTEL_DETAIL -> buildFunctionTool(
            name = ToolNames.CTRIP_HOTEL_DETAIL,
            description = "按携程 hotel_id 获取单家酒店房型清单（大床/双床）、多维评分与真实住客评价正负线索（隔音、装修味、面积、停车、位置等）。只读查询。",
            properties = JSONObject().apply {
                put("hotel_id", stringProp("携程酒店数字 ID（来自 ctrip_hotel_search）。"))
                put("city", stringProp("酒店所在城市名，如「泰州」。"))
                put("city_id", intProp("可选携程数字 city_id。", 1, 999_999, 1))
                put("check_in", stringProp("入住日期（YYYY-MM-DD 或自然日期）。"))
                put("check_out", stringProp("离店日期，留空默认次日。"))
            },
            required = listOf("hotel_id")
        )

        ToolNames.LOCAL_HISTORY_SEARCH -> buildFunctionTool(
            name = ToolNames.LOCAL_HISTORY_SEARCH,
            description = "检索本机历史调研档案（shop_profiles）与当前店铺预选车，快速复用此前核验过的店铺评分、人均、营业时间与地址。只读查询。",
            properties = JSONObject().apply {
                put("keyword", stringProp("可选店名、品类或商圈关键词。"))
                put("city", stringProp("可选城市名过滤。"))
                put("limit", intProp("最多返回条数（1-20，默认 10）。", 1, 20, 10))
            },
            required = emptyList()
        )

        else -> null
    }

    private fun buildFunctionTool(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String>
    ): JSONObject = JSONObject().apply {
        put("type", "function")
        put("function", JSONObject().apply {
            put("name", name)
            put("description", description)
            put("parameters", JSONObject().apply {
                put("type", "object")
                put("properties", properties)
                put("required", JSONArray(required))
            })
        })
    }

    private fun stringProp(description: String): JSONObject = JSONObject().apply {
        put("type", "string")
        put("description", description)
    }

    private fun intProp(description: String, min: Int, max: Int, defaultValue: Int): JSONObject = JSONObject().apply {
        put("type", "integer")
        put("description", description)
        put("minimum", min)
        put("maximum", max)
        put("default", defaultValue)
    }
}

// -----------------------------------------------------------------------------
// Deterministic Trimmed Observation Formatter (<= 3500 chars, zero coords/polylines)
// -----------------------------------------------------------------------------

object ToolObservationFormatter {
    const val MAX_OBSERVATION_CHARS = 3500
    private val RAW_COORD_PAIR_REGEX = Regex("""-?\d{2,3}\.\d{4,}\s*,\s*-?\d{1,2}\.\d{4,}""")
    private val CLOSING_UNTRUSTED_TAG_REGEX = Regex("""</\s*untrusted_source\s*>""", RegexOption.IGNORE_CASE)

    fun escapeUntrustedContent(raw: String): String {
        return CLOSING_UNTRUSTED_TAG_REGEX.replace(raw, "[untrusted_source_end]")
    }

    fun wrapUntrusted(platform: String, content: String): String {
        val safeBody = escapeUntrustedContent(content.trim())
        return "<untrusted_source platform=\"$platform\">\n$safeBody\n</untrusted_source>"
    }

    fun format(
        toolName: String,
        status: ToolStatus,
        factPayload: JSONObject,
        errorCode: String? = null,
        errorMessage: String? = null,
        usedCurrentGps: Boolean = false,
        idProvider: ((prefix: String, index: Int) -> String)? = null
    ): String {
        if (status != ToolStatus.OK_WITH_DATA && status != ToolStatus.OK_EMPTY) {
            val codeTag = errorCode?.takeIf { it.isNotBlank() } ?: status.name
            val detail = errorMessage?.takeIf { it.isNotBlank() } ?: "数据源暂不可用"
            return capLength("[$toolName] 状态=${status.name} ($codeTag): $detail")
        }

        val idOf: (String, Int) -> String = { prefix, index ->
            idProvider?.invoke(prefix, index) ?: "$prefix${index + 1}"
        }

        val rawText = when (toolName) {
            ToolNames.GEO_RESOLVE_LOCATION -> formatGeoPois(factPayload, isAround = false, idOf = idOf)
            ToolNames.GEO_SEARCH_AROUND -> formatGeoPois(factPayload, isAround = true, idOf = idOf)
            ToolNames.GEO_ROUTE_PLAN -> formatGeoRoute(factPayload, idOf)
            ToolNames.GEO_DISTANCE_MATRIX -> formatGeoMatrix(factPayload, idOf)
            ToolNames.GEO_WEATHER -> formatGeoWeather(factPayload, idOf)
            ToolNames.GEO_TIME_CHECK -> formatGeoTimeCheck(factPayload, idOf)
            ToolNames.CTRIP_HOTEL_SEARCH -> formatCtripHotels(factPayload, idOf)
            ToolNames.CTRIP_HOTEL_DETAIL -> formatCtripHotelDetail(factPayload, idOf)
            ToolNames.XHS_NOTES_SEARCH -> formatXhsNotes(factPayload, idOf)
            ToolNames.XHS_NOTE_COMMENTS -> formatXhsComments(factPayload, idOf)
            ToolNames.DIANPING_SHOP_SEARCH -> formatDianpingSearch(factPayload, idOf)
            ToolNames.DIANPING_SHOP_DETAIL -> formatDianpingDetail(factPayload, idOf)
            ToolNames.LOCAL_HISTORY_SEARCH -> formatLocalHistory(factPayload, idOf)
            else -> "[$toolName] 已完成"
        }

        val sanitized = if (usedCurrentGps) {
            RAW_COORD_PAIR_REGEX.replace(rawText, "当前位置")
        } else {
            rawText
        }
        return capLength(sanitized)
    }

    private fun formatGeoPois(
        payload: JSONObject,
        isAround: Boolean,
        idOf: (String, Int) -> String
    ): String {
        val pois = payload.optJSONArray("pois") ?: JSONArray()
        if (pois.length() == 0) {
            return if (isAround) "周边检索未命中匹配地点。" else "未解析到匹配地点，请更换更清晰的地名或补充城市名。"
        }
        val sb = StringBuilder()
        if (isAround) {
            val centerName = payload.optJSONObject("center")?.optString("name").orEmpty().ifBlank { "指定中心" }
            val radiusKm = payload.optInt("radius_m", 2000) / 1000.0
            sb.appendLine(String.format(Locale.US, "周边检索（中心：%s，半径 %.1f km，共 %d 处）：", centerName, radiusKm, pois.length()))
        } else {
            val q = payload.optString("query").ifBlank { "地点" }
            sb.appendLine("地点解析「$q」（共 ${pois.length()} 处）：")
        }
        val limit = minOf(pois.length(), 10)
        for (i in 0 until limit) {
            val p = pois.optJSONObject(i) ?: continue
            val parts = mutableListOf<String>()
            parts.add("[${idOf("p", i)}] ${p.optString("name")}")
            val distM = if (p.has("distance_m") && !p.isNull("distance_m")) p.optInt("distance_m", -1) else -1
            if (distM >= 0) parts.add(String.format(Locale.US, "距%.2fkm", distM / 1000.0))
            val locText = listOf(p.optString("district"), p.optString("address")).filter { it.isNotBlank() }.joinToString(" ")
            if (locText.isNotBlank()) parts.add(locText)
            val cat = p.optString("category")
            if (cat.isNotBlank()) parts.add(cat.substringBefore(";"))
            if (p.has("rating") && !p.isNull("rating")) parts.add("评分${p.optDouble("rating")}")
            if (p.has("cost") && !p.isNull("cost")) parts.add("人均¥${p.optDouble("cost").toInt()}")
            val hours = p.optString("opening_hours")
            if (hours.isNotBlank()) parts.add("营业 $hours")
            val tel = p.optString("tel")
            if (tel.isNotBlank()) parts.add("电话 $tel")
            sb.appendLine(parts.joinToString(" | "))
        }
        return sb.toString().trim()
    }

    private fun formatGeoRoute(payload: JSONObject, idOf: (String, Int) -> String): String {
        val sb = StringBuilder()
        val rid = idOf("r", 0)
        val label = payload.optString("label").ifBlank {
            "${payload.optString("origin_name")} -> ${payload.optString("destination_name")}"
        }
        val mode = payload.optString("mode", "driving")
        val distKm = payload.optDouble("distance_km", 0.0)
        val durMin = payload.optInt("duration_min", 0)
        val header = mutableListOf("[$rid] $label", "方式:$mode", String.format(Locale.US, "%.2fkm", distKm), "约${durMin}分钟")
        if (payload.has("taxi_cost_yuan") && !payload.isNull("taxi_cost_yuan")) {
            header.add("打车参考¥${payload.optDouble("taxi_cost_yuan").toInt()}")
        }
        if (payload.has("walking_distance_m") && !payload.isNull("walking_distance_m")) {
            val walkM = payload.optInt("walking_distance_m", 0)
            if (walkM > 0) header.add("含步行${walkM}m")
        }
        sb.appendLine(header.joinToString(" | "))
        val summary = payload.optString("summary")
        if (summary.isNotBlank()) sb.appendLine("摘要：$summary")
        val steps = payload.optJSONArray("steps")
        if (steps != null && steps.length() > 0) {
            sb.appendLine("关键路段：")
            for (i in 0 until minOf(steps.length(), 6)) {
                val st = steps.optString(i).trim()
                if (st.isNotEmpty()) sb.appendLine("- $st")
            }
        }
        return sb.toString().trim()
    }

    private fun formatGeoMatrix(payload: JSONObject, idOf: (String, Int) -> String): String {
        val cells = payload.optJSONArray("cells") ?: JSONArray()
        if (cells.length() == 0) return "距离矩阵无有效结果。"
        val sb = StringBuilder()
        sb.appendLine("[${idOf("m", 0)}] 距离矩阵（${payload.optString("mode", "driving")}，共 ${cells.length()} 组）：")
        for (i in 0 until minOf(cells.length(), 25)) {
            val c = cells.optJSONObject(i) ?: continue
            sb.appendLine(
                String.format(
                    Locale.US,
                    "- %s -> %s：%.2f km，约 %d 分钟",
                    c.optString("origin_name"),
                    c.optString("destination_name"),
                    c.optDouble("distance_km", 0.0),
                    c.optInt("duration_min", 0)
                )
            )
        }
        return sb.toString().trim()
    }

    private fun formatGeoWeather(payload: JSONObject, idOf: (String, Int) -> String): String {
        val sb = StringBuilder()
        val wid = idOf("w", 0)
        val city = payload.optString("city")
        val weather = payload.optString("weather")
        val temp = if (payload.has("temperature_c") && !payload.isNull("temperature_c")) "${payload.optDouble("temperature_c").toInt()}°C" else ""
        val wind = payload.optString("wind")
        val hum = if (payload.has("humidity_pct") && !payload.isNull("humidity_pct")) "湿度${payload.optDouble("humidity_pct").toInt()}%" else ""
        sb.appendLine("[$wid] $city 实况：${listOf(weather, temp, wind, hum).filter { it.isNotBlank() }.joinToString(" ")}")
        val casts = payload.optJSONArray("forecasts")
        if (casts != null && casts.length() > 0) {
            for (i in 0 until minOf(casts.length(), 4)) {
                val c = casts.optJSONObject(i) ?: continue
                val dTemp = if (c.has("day_temp_c") && !c.isNull("day_temp_c")) "${c.optDouble("day_temp_c").toInt()}" else "?"
                val nTemp = if (c.has("night_temp_c") && !c.isNull("night_temp_c")) "${c.optDouble("night_temp_c").toInt()}" else "?"
                sb.appendLine("- ${c.optString("date")}：白天${c.optString("day_weather")} / 夜间${c.optString("night_weather")}，${nTemp}~${dTemp}°C")
            }
        }
        return sb.toString().trim()
    }

    private fun formatGeoTimeCheck(payload: JSONObject, idOf: (String, Int) -> String): String {
        val sb = StringBuilder()
        val tid = idOf("t", 0)
        sb.appendLine(
            "[$tid] 当前 ${payload.optString("current_date")} ${payload.optString("current_weekday_zh")} ${payload.optString("current_clock_hm")} | 起点 ${payload.optString("anchor_clock_hm")} -> 预计到达 ${payload.optString("final_clock_hm")}"
        )
        val milestones = payload.optJSONArray("milestones")
        if (milestones != null && milestones.length() > 0) {
            for (i in 0 until milestones.length()) {
                val m = milestones.optJSONObject(i) ?: continue
                sb.appendLine("- ${m.optString("clock_hm")} ${m.optString("label")}（+${m.optInt("add_minutes")}分，累计${m.optInt("cumulative_minutes")}分）")
            }
        }
        val eval = payload.optJSONObject("business_window_evaluation")
        if (eval != null) {
            val status = eval.optString("window_status")
            val rawHours = eval.optString("business_hours_raw")
            sb.append("营业校验（$rawHours）：$status")
            if (eval.has("minutes_until_close") && !eval.isNull("minutes_until_close")) {
                sb.append("，距打烊${eval.optInt("minutes_until_close")}分")
            }
            if (eval.has("minutes_until_last_order") && !eval.isNull("minutes_until_last_order")) {
                sb.append("，距最后点单${eval.optInt("minutes_until_last_order")}分")
            }
            if (eval.has("estimated_finish_clock") && !eval.isNull("estimated_finish_clock")) {
                sb.append("，预计用餐至${eval.optString("estimated_finish_clock")}")
            }
            if (eval.has("minutes_until_next_open") && !eval.isNull("minutes_until_next_open")) {
                sb.append("，距下次开门${eval.optInt("minutes_until_next_open")}分(${eval.optString("next_open_window")})")
            }
            sb.appendLine()
        }
        val warnings = payload.optJSONArray("warnings")
        if (warnings != null && warnings.length() > 0) {
            for (i in 0 until warnings.length()) {
                sb.appendLine("⚠ ${warnings.optString(i)}")
            }
        }
        return sb.toString().trim()
    }

    private fun formatCtripHotels(payload: JSONObject, idOf: (String, Int) -> String): String {
        val hotels = payload.optJSONArray("hotels") ?: JSONArray()
        val city = payload.optJSONObject("resolved_city")?.optString("name").orEmpty()
        val ci = payload.optString("check_in")
        val co = payload.optString("check_out")
        if (hotels.length() == 0) {
            return "携程酒店检索（$city $ci~$co）未找到符合条件的候选酒店。"
        }
        val sb = StringBuilder()
        val expanded = payload.optJSONArray("expanded_brands")
        val brandNote = if (expanded != null && expanded.length() > 0) {
            val list = (0 until expanded.length()).map { expanded.optString(it) }.filter { it.isNotBlank() }
            if (list.isNotEmpty()) "，展开品牌：${list.joinToString("/")}" else ""
        } else ""
        sb.appendLine("携程酒店检索（$city $ci~$co$brandNote，共 ${hotels.length()} 家）：")
        for (i in 0 until minOf(hotels.length(), 10)) {
            val h = hotels.optJSONObject(i) ?: continue
            val parts = mutableListOf<String>()
            parts.add("[${idOf("h", i)}] ${h.optString("name")} (hotel_id=${h.optString("hotel_id")})")
            val brand = h.optString("brand")
            if (brand.isNotBlank()) parts.add(brand)
            if (h.has("price") && !h.isNull("price")) {
                val budgetMark = when {
                    !h.has("within_budget") || h.isNull("within_budget") -> ""
                    h.optBoolean("within_budget") -> "(预算内)"
                    else -> "(超预算)"
                }
                parts.add("¥${h.optInt("price")}/晚$budgetMark")
            } else {
                parts.add("房价待查详情")
            }
            if (h.has("rating") && !h.isNull("rating")) {
                val cnt = if (h.has("review_count") && !h.isNull("review_count")) "(${h.optInt("review_count")}评)" else ""
                parts.add("${h.optDouble("rating")}分$cnt")
            }
            val yr = h.optString("year_label")
            if (yr.isNotBlank()) parts.add(yr)
            val zone = h.optString("zone").ifBlank { h.optString("address") }
            if (zone.isNotBlank()) parts.add(zone.take(48))
            sb.appendLine(parts.joinToString(" | "))
        }
        return sb.toString().trim()
    }

    private fun formatCtripHotelDetail(payload: JSONObject, idOf: (String, Int) -> String): String {
        val sb = StringBuilder()
        val hid = idOf("h", 0)
        val header = mutableListOf("[$hid] ${payload.optString("name")} (hotel_id=${payload.optString("hotel_id")})")
        if (payload.has("price") && !payload.isNull("price")) header.add("¥${payload.optInt("price")}/晚")
        if (payload.has("rating") && !payload.isNull("rating")) header.add("${payload.optDouble("rating")}分")
        val yr = payload.optString("year_label")
        if (yr.isNotBlank()) header.add(yr)
        val bed = listOfNotNull(
            if (payload.optBoolean("has_king_bed")) "有大床" else null,
            if (payload.optBoolean("has_twin_bed")) "有双床" else null
        ).joinToString("/")
        if (bed.isNotBlank()) header.add(bed)
        sb.appendLine(header.joinToString(" | "))
        val addr = payload.optString("address")
        if (addr.isNotBlank()) sb.appendLine("地址：$addr")
        val rooms = payload.optJSONArray("room_types")
        if (rooms != null && rooms.length() > 0) {
            val list = (0 until minOf(rooms.length(), 8)).map { rooms.optString(it) }.filter { it.isNotBlank() }
            if (list.isNotEmpty()) sb.appendLine("房型：${list.joinToString("、")}")
        }
        val pros = payload.optJSONArray("review_pros")
        if (pros != null && pros.length() > 0) {
            sb.appendLine("住客正面线索：${(0 until pros.length()).map { pros.optString(it) }.joinToString("、")}")
        }
        val caveats = payload.optJSONArray("review_caveats")
        if (caveats != null && caveats.length() > 0) {
            sb.appendLine("住客避坑线索：${(0 until caveats.length()).map { caveats.optString(it) }.joinToString("、")}")
        }
        val snippets = payload.optJSONArray("review_snippets")
        if (snippets != null && snippets.length() > 0) {
            val revBuf = StringBuilder()
            for (i in 0 until minOf(snippets.length(), 5)) {
                val rv = snippets.optJSONObject(i) ?: continue
                val date = rv.optString("stay_date")
                val room = rv.optString("room_name")
                val rating = if (rv.has("rating") && !rv.isNull("rating")) "${rv.optDouble("rating")}分" else ""
                val content = rv.optString("content").take(180)
                if (content.isNotBlank()) {
                    revBuf.appendLine("- [${listOf(date, room, rating).filter { it.isNotBlank() }.joinToString(" ")}] $content")
                }
            }
            if (revBuf.isNotEmpty()) {
                sb.appendLine(wrapUntrusted("ctrip", revBuf.toString()))
            }
        }
        return sb.toString().trim()
    }

    private fun formatXhsNotes(payload: JSONObject, idOf: (String, Int) -> String): String {
        val notes = payload.optJSONArray("notes") ?: JSONArray()
        if (notes.length() == 0) return "小红书检索「${payload.optString("keyword")}」无相关公开笔记。"
        val inner = StringBuilder()
        inner.appendLine("小红书笔记检索「${payload.optString("keyword")}」（共 ${notes.length()} 条）：")
        for (i in 0 until minOf(notes.length(), 12)) {
            val n = notes.optJSONObject(i) ?: continue
            val nid = idOf("n", i)
            val noteId = n.optString("note_id")
            val title = n.optString("title").take(120)
            val excerpt = n.optString("excerpt").ifBlank { n.optString("sanitized_text") }.take(220)
            val likes = if (n.has("likes") && !n.isNull("likes")) " | 赞${n.optInt("likes")}" else ""
            inner.appendLine("[$nid] note_id=$noteId$likes | $title")
            if (excerpt.isNotBlank() && excerpt != title) {
                inner.appendLine("  摘录：$excerpt")
            }
        }
        return wrapUntrusted("xhs", inner.toString())
    }

    private fun formatXhsComments(payload: JSONObject, idOf: (String, Int) -> String): String {
        val comments = payload.optJSONArray("comments") ?: JSONArray()
        val noteId = payload.optString("note_id")
        val noteTitle = payload.optString("note_title").trim().take(120)
        val noteDesc = payload.optString("note_desc").trim().take(360)
        if (comments.length() == 0) {
            if (noteDesc.isNotEmpty() || noteTitle.isNotEmpty()) {
                val inner = StringBuilder()
                inner.appendLine("小红书笔记 [${idOf("n", 0)}](note_id=$noteId) 暂无公开评论。")
                if (noteTitle.isNotEmpty()) inner.appendLine("标题：$noteTitle")
                if (noteDesc.isNotEmpty()) inner.appendLine("正文：$noteDesc")
                return wrapUntrusted("xhs", inner.toString())
            }
            return "小红书笔记 $noteId 暂无公开评论。"
        }
        val inner = StringBuilder()
        inner.appendLine("小红书笔记 [${idOf("n", 0)}](note_id=$noteId) 食客评论（共 ${comments.length()} 条）：")
        if (noteTitle.isNotEmpty()) inner.appendLine("标题：$noteTitle")
        if (noteDesc.isNotEmpty()) inner.appendLine("正文摘录：$noteDesc")
        for (i in 0 until minOf(comments.length(), 20)) {
            val c = comments.optJSONObject(i) ?: continue
            val likes = c.optInt("likes", c.optInt("like_count", 0))
            val content = c.optString("content").take(160)
            if (content.isNotBlank()) {
                inner.appendLine("- (赞$likes) $content")
            }
        }
        return wrapUntrusted("xhs", inner.toString())
    }

    private fun formatDianpingSearch(payload: JSONObject, idOf: (String, Int) -> String): String {
        val shops = payload.optJSONArray("shops") ?: JSONArray()
        if (shops.length() == 0) return "大众点评检索「${payload.optString("keyword")}」无相关商户。"
        val sb = StringBuilder()
        sb.appendLine("大众点评商户检索「${payload.optString("keyword")}」（共 ${shops.length()} 家）：")
        val allSnippets = mutableListOf<String>()
        for (i in 0 until minOf(shops.length(), 10)) {
            val s = shops.optJSONObject(i) ?: continue
            val parts = mutableListOf<String>()
            parts.add("[${idOf("s", i)}] ${s.optString("name")} (shop_id=${s.optString("shop_id")})")
            if (s.has("rating") && !s.isNull("rating")) parts.add("评分${s.optDouble("rating")}")
            val avg = s.optString("average_price").ifBlank { s.optString("avg_price") }
            if (avg.isNotBlank()) parts.add("人均$avg")
            val dist = s.optString("district")
            if (dist.isNotBlank()) parts.add(dist)
            val addr = s.optString("address")
            if (addr.isNotBlank()) parts.add(addr)
            val hours = s.optString("opening_hours")
            if (hours.isNotBlank()) parts.add("营业 $hours")
            sb.appendLine(parts.joinToString(" | "))
            val sn = s.optJSONArray("snippets")
            if (sn != null) {
                for (j in 0 until minOf(sn.length(), 2)) {
                    val txt = sn.optString(j).trim()
                    if (txt.isNotEmpty()) allSnippets.add("${s.optString("name")}：$txt")
                }
            }
        }
        if (allSnippets.isNotEmpty()) {
            sb.appendLine(wrapUntrusted("dianping", allSnippets.take(8).joinToString("\n") { "- $it" }))
        }
        return sb.toString().trim()
    }

    private fun formatDianpingDetail(payload: JSONObject, idOf: (String, Int) -> String): String {
        val name = payload.optString("name")
        if (name.isBlank()) return "大众点评该商户信息为空或已歇业。"
        val sb = StringBuilder()
        val parts = mutableListOf("[${idOf("s", 0)}] $name (shop_id=${payload.optString("shop_id")})")
        if (payload.has("rating") && !payload.isNull("rating")) parts.add("评分${payload.optDouble("rating")}")
        val avg = payload.optString("average_price").ifBlank { payload.optString("avg_price") }
        if (avg.isNotBlank()) parts.add("人均$avg")
        val hours = payload.optString("opening_hours")
        if (hours.isNotBlank()) parts.add("营业 $hours")
        sb.appendLine(parts.joinToString(" | "))
        val addr = payload.optString("address")
        if (addr.isNotBlank()) sb.appendLine("地址：$addr")
        val dishes = payload.optJSONArray("recommended_dishes")
        if (dishes != null && dishes.length() > 0) {
            val dList = (0 until minOf(dishes.length(), 6)).map { dishes.optString(it) }.filter { it.isNotBlank() }
            if (dList.isNotEmpty()) sb.appendLine("招牌菜：${dList.joinToString("、")}")
        }
        val snippets = payload.optJSONArray("snippets")
        if (snippets != null && snippets.length() > 0) {
            val sList = (0 until minOf(snippets.length(), 6)).map { snippets.optString(it) }.filter { it.isNotBlank() }
            if (sList.isNotEmpty()) {
                sb.appendLine(wrapUntrusted("dianping", sList.joinToString("\n") { "- $it" }))
            }
        }
        return sb.toString().trim()
    }

    private fun formatLocalHistory(payload: JSONObject, idOf: (String, Int) -> String): String {
        val shops = payload.optJSONArray("shops") ?: JSONArray()
        if (shops.length() == 0) return "本机历史档案与预选车暂无匹配店铺。"
        val sb = StringBuilder()
        sb.appendLine("本机历史档案与预选车命中 ${shops.length()} 家：")
        for (i in 0 until minOf(shops.length(), 10)) {
            val s = shops.optJSONObject(i) ?: continue
            val prefix = if (s.optString("kind") == "hotel") "h" else "s"
            val tag = if (s.optBoolean("is_pinned")) "[已预选]" else "[历史档案]"
            val parts = mutableListOf("[${idOf(prefix, i)}] ${s.optString("name")} $tag")
            if (s.has("rating") && !s.isNull("rating")) parts.add("评分${s.optDouble("rating")}")
            val avg = s.optString("average_price")
            if (avg.isNotBlank()) parts.add("人均$avg")
            val hours = s.optString("opening_hours")
            if (hours.isNotBlank()) parts.add("营业 $hours")
            val addr = s.optString("address").ifBlank { s.optString("district") }
            if (addr.isNotBlank()) parts.add(addr)
            sb.appendLine(parts.joinToString(" | "))
        }
        return sb.toString().trim()
    }

    private fun capLength(text: String): String {
        if (text.length <= MAX_OBSERVATION_CHARS) return text
        val suffix = "\n...[观测已裁剪]"
        val closingTag = "\n</untrusted_source>"
        val needsClosingTag = text.contains("<untrusted_source") && !text.take(MAX_OBSERVATION_CHARS - suffix.length - closingTag.length).contains("</untrusted_source>")
        val reserve = suffix.length + if (needsClosingTag) closingTag.length else 0
        val cut = (MAX_OBSERVATION_CHARS - reserve).coerceAtLeast(100)
        val trimmed = text.take(cut).substringBeforeLast('\n', text.take(cut))
        return buildString {
            append(trimmed)
            append(suffix)
            if (needsClosingTag) append(closingTag)
        }.take(MAX_OBSERVATION_CHARS)
    }
}
