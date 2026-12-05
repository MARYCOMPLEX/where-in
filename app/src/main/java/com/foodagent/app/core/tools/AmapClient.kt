package com.foodagent.app.core.tools

import com.foodagent.app.core.model.DiagnosticItem
import com.foodagent.app.core.model.DiagnosticStatus
import com.foodagent.app.core.model.ShopPhotoUrlUtils
import com.foodagent.app.core.storage.SecretKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Standard WGS-84 to GCJ-02 (Mars coordinate) conversion for Chinese map APIs (AMap).
 * Coordinates outside mainland China bounds are returned unchanged.
 */
object CoordTransform {
    private const val A = 6378245.0
    private const val EE = 0.00669342162296594323

    fun isOutOfChina(lat: Double, lng: Double): Boolean {
        return lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271
    }

    /**
     * Converts `(wgsLat, wgsLng)` into `(gcjLat, gcjLng)` rounded to 6 decimal places.
     */
    fun wgs84ToGcj02(wgsLat: Double, wgsLng: Double): Pair<Double, Double> {
        if (isOutOfChina(wgsLat, wgsLng)) {
            return round6(wgsLat) to round6(wgsLng)
        }
        var dLat = transformLat(wgsLng - 105.0, wgsLat - 35.0)
        var dLng = transformLng(wgsLng - 105.0, wgsLat - 35.0)
        val radLat = wgsLat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1.0 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((A * (1.0 - EE)) / (magic * sqrtMagic) * PI)
        dLng = (dLng * 180.0) / (A / sqrtMagic * cos(radLat) * PI)
        return round6(wgsLat + dLat) to round6(wgsLng + dLng)
    }

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLng(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }

    private fun round6(v: Double): Double = round(v * 1_000_000.0) / 1_000_000.0
}

object GeoMath {
    private val LNG_LAT_REGEX = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*$""")

    fun parseLngLat(raw: String?): Pair<Double, Double>? {
        if (raw.isNullOrBlank()) return null
        val m = LNG_LAT_REGEX.matchEntire(raw) ?: return null
        val lng = m.groupValues[1].toDoubleOrNull() ?: return null
        val lat = m.groupValues[2].toDoubleOrNull() ?: return null
        if (lng !in -180.0..180.0 || lat !in -90.0..90.0) return null
        return (round(lng * 1_000_000.0) / 1_000_000.0) to (round(lat * 1_000_000.0) / 1_000_000.0)
    }

    fun formatLngLat(lng: Double, lat: Double): String {
        return String.format(Locale.US, "%.6f,%.6f", lng, lat)
    }

    fun haversineDistanceM(lng1: Double, lat1: Double, lng2: Double, lat2: Double): Int {
        val r = 6_371_000.0
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dPhi = Math.toRadians(lat2 - lat1)
        val dLambda = Math.toRadians(lng2 - lng1)
        val a = sin(dPhi / 2.0) * sin(dPhi / 2.0) +
            cos(phi1) * cos(phi2) * sin(dLambda / 2.0) * sin(dLambda / 2.0)
        return (2.0 * r * atan2(sqrt(a), sqrt(maxOf(0.0, 1.0 - a)))).roundToInt()
    }

    fun downsamplePolyline(
        points: List<Pair<Double, Double>>,
        maxPoints: Int = 96
    ): List<Pair<Double, Double>> {
        if (points.isEmpty()) return emptyList()
        val deduped = ArrayList<Pair<Double, Double>>(points.size)
        deduped.add(points.first())
        for (i in 1 until points.size) {
            val pt = points[i]
            val prev = deduped.last()
            if (abs(pt.first - prev.first) > 1e-6 || abs(pt.second - prev.second) > 1e-6) {
                deduped.add(pt)
            }
        }
        if (deduped.size <= maxPoints) {
            return deduped.map { (lng, lat) ->
                (round(lng * 1_000_000.0) / 1_000_000.0) to (round(lat * 1_000_000.0) / 1_000_000.0)
            }
        }
        if (maxPoints <= 2) {
            val first = deduped.first()
            val last = deduped.last()
            return listOf(
                (round(first.first * 1_000_000.0) / 1_000_000.0) to (round(first.second * 1_000_000.0) / 1_000_000.0),
                (round(last.first * 1_000_000.0) / 1_000_000.0) to (round(last.second * 1_000_000.0) / 1_000_000.0)
            )
        }
        val sampled = ArrayList<Pair<Double, Double>>(maxPoints)
        val lastIdx = deduped.size - 1
        for (i in 0 until maxPoints) {
            val idx = round(i.toDouble() * lastIdx / (maxPoints - 1)).toInt().coerceIn(0, lastIdx)
            val (lng, lat) = deduped[idx]
            sampled.add((round(lng * 1_000_000.0) / 1_000_000.0) to (round(lat * 1_000_000.0) / 1_000_000.0))
        }
        return sampled
    }
}

class AmapApiException(
    val errorCode: ToolErrorCode,
    val userMessage: String,
    val status: ToolStatus = ToolStatus.UNAVAILABLE,
    val retryable: Boolean = false
) : RuntimeException(userMessage)

/**
 * Pure-Kotlin on-device port of `G:\mcp\gd-mcp\src\gd_mcp\providers\amap.py`.
 *
 * Key invariants:
 * - API key is injected ONLY by `SecretKeyStore.createAmapAuthInterceptor()` for `restapi.amap.com`
 *   (or localhost when `allowLocalhostHttpForTests = true`), and redacted from all error messages.
 * - Global 360ms pacing (`rateMutex`) stays safely under AMap's 3-QPS free tier.
 * - Automatic 450ms / 850ms / 1350ms backoff retry on `CUQPS` and `10019`–`10021`.
 * - Supports `$current_gps` placeholder converted on-device from WGS-84 to GCJ-02 (never cached).
 * - Exact 1-based `origin_id` offset handling in `/v3/distance`.
 * - Graceful transit -> taxi fallback when no transit routes exist.
 */
class AmapClient(
    private val secretKeyStore: SecretKeyStore,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = buildDefaultHttpClient(secretKeyStore),
    private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
    private val backoffDelaysMs: LongArray = longArrayOf(450L, 850L, 1350L)
) {
    private val rateMutex = Mutex()
    private var nextSlotMs = 0L

    private val placeCacheLock = Any()
    private val placeCache = object : LinkedHashMap<String, GeoPlaceFact>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GeoPlaceFact>?): Boolean {
            return size > MAX_PLACE_CACHE_SIZE
        }
    }

    fun cancelActiveCalls() {
        runCatching {
            httpClient.dispatcher.queuedCalls().forEach { if (it.request().tag() == AMAP_CALL_TAG) it.cancel() }
            httpClient.dispatcher.runningCalls().forEach { if (it.request().tag() == AMAP_CALL_TAG) it.cancel() }
        }
    }

    suspend fun resolveLocation(
        keyword: String,
        city: String? = null,
        limit: Int = 5,
        ephemeralGpsWgs84: Pair<Double, Double>? = null
    ): JSONObject {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) {
            throw AmapApiException(ToolErrorCode.INVALID_ARGUMENTS, "地点关键词不能为空", ToolStatus.ERROR)
        }

        val isCurrentGps = isCurrentGpsPlaceholder(trimmed)
        val coords: Pair<Double, Double>? = if (isCurrentGps) {
            resolveCurrentGpsGcj02(ephemeralGpsWgs84)
        } else {
            GeoMath.parseLngLat(trimmed)
        }

        if (coords != null) {
            val locStr = GeoMath.formatLngLat(coords.first, coords.second)
            val data = getJson(
                path = "/v3/geocode/regeo",
                params = mapOf(
                    "location" to locStr,
                    "extensions" to "base"
                )
            )
            val regeo = data.optJSONObject("regeocode") ?: JSONObject()
            val comp = regeo.optJSONObject("addressComponent") ?: JSONObject()
            val formatted = asAmapString(regeo.opt("formatted_address")).ifBlank {
                if (isCurrentGps) "当前位置" else locStr
            }
            val place = GeoPlaceFact(
                poiId = if (isCurrentGps) "current_gps" else locStr,
                name = if (isCurrentGps) "当前位置（$formatted）" else formatted,
                longitude = coords.first,
                latitude = coords.second,
                address = formatted,
                city = asAmapString(comp.opt("city")).ifBlank { asAmapString(comp.opt("province")) },
                district = asAmapString(comp.opt("district"))
            )
            return JSONObject().apply {
                put("status", "ok")
                put("provider", "amap")
                put("coordinate_system", "GCJ-02")
                put("query", if (isCurrentGps) "当前位置" else trimmed)
                put("count", 1)
                put("pois", JSONArray().put(place.toJson()))
            }
        }

        val boundedLimit = limit.coerceIn(1, 20)
        val poiData = getJson(
            path = "/v3/place/text",
            params = mapOf(
                "keywords" to trimmed,
                "city" to city.orEmpty().trim(),
                "citylimit" to "false",
                "offset" to boundedLimit.toString(),
                "page" to "1",
                "extensions" to "all"
            )
        )
        val places = mutableListOf<GeoPlaceFact>()
        val rawPois = poiData.optJSONArray("pois")
        if (rawPois != null) {
            for (i in 0 until rawPois.length()) {
                val raw = rawPois.optJSONObject(i) ?: continue
                poiToPlace(raw)?.let { places.add(it) }
                if (places.size >= boundedLimit) break
            }
        }

        if (places.isEmpty()) {
            // Fallback to address geocoder when POI search has no hit
            val geoData = getJson(
                path = "/v3/geocode/geo",
                params = mapOf(
                    "address" to trimmed,
                    "city" to city.orEmpty().trim()
                )
            )
            val geocodes = geoData.optJSONArray("geocodes")
            if (geocodes != null) {
                for (i in 0 until minOf(geocodes.length(), boundedLimit)) {
                    val raw = geocodes.optJSONObject(i) ?: continue
                    val loc = GeoMath.parseLngLat(asAmapString(raw.opt("location"))) ?: continue
                    val formatted = asAmapString(raw.opt("formatted_address")).ifBlank { trimmed }
                    places.add(
                        GeoPlaceFact(
                            poiId = GeoMath.formatLngLat(loc.first, loc.second),
                            name = formatted,
                            longitude = loc.first,
                            latitude = loc.second,
                            address = formatted,
                            city = asAmapString(raw.opt("city")).ifBlank { asAmapString(raw.opt("province")) },
                            district = asAmapString(raw.opt("district")),
                            category = asAmapString(raw.opt("level"))
                        )
                    )
                }
            }
        }

        return JSONObject().apply {
            put("status", "ok")
            put("provider", "amap")
            put("coordinate_system", "GCJ-02")
            put("query", trimmed)
            put("count", places.size)
            put("pois", JSONArray().apply { places.forEach { put(it.toJson()) } })
        }
    }

    suspend fun searchAround(
        location: String,
        keyword: String = "",
        types: String? = null,
        city: String? = null,
        radiusM: Int = 2000,
        limit: Int = 8,
        ephemeralGpsWgs84: Pair<Double, Double>? = null
    ): JSONObject {
        val center = coercePlace(location, city = city, ephemeralGpsWgs84 = ephemeralGpsWgs84)
        val boundedRadius = radiusM.coerceIn(100, 50_000)
        val boundedLimit = limit.coerceIn(1, 20)
        val data = getJson(
            path = "/v3/place/around",
            params = mapOf(
                "location" to center.locationStr,
                "keywords" to keyword.trim(),
                "types" to types.orEmpty().trim(),
                "city" to (city?.takeIf { it.isNotBlank() } ?: center.city).trim(),
                "radius" to boundedRadius.toString(),
                "sortrule" to "distance",
                "offset" to boundedLimit.toString(),
                "page" to "1",
                "extensions" to "all"
            )
        )
        val items = mutableListOf<GeoPlaceFact>()
        val rawPois = data.optJSONArray("pois")
        if (rawPois != null) {
            for (i in 0 until rawPois.length()) {
                val raw = rawPois.optJSONObject(i) ?: continue
                poiToPlace(raw)?.let { items.add(it) }
                if (items.size >= boundedLimit) break
            }
        }
        return JSONObject().apply {
            put("status", "ok")
            put("provider", "amap")
            put("coordinate_system", "GCJ-02")
            put("center", center.toJson())
            put("radius_m", boundedRadius)
            put("count", items.size)
            put("pois", JSONArray().apply { items.forEach { put(it.toJson()) } })
        }
    }

    suspend fun routePlan(
        origin: String,
        destination: String,
        city: String? = null,
        mode: String = "driving",
        waypoints: List<String>? = null,
        label: String? = null,
        ephemeralGpsWgs84: Pair<Double, Double>? = null
    ): JSONObject {
        val normMode = mode.trim().lowercase().ifBlank { "driving" }
        val origPlace = coercePlace(origin, city = city, ephemeralGpsWgs84 = ephemeralGpsWgs84)
        val destPlace = coercePlace(destination, city = city, ephemeralGpsWgs84 = ephemeralGpsWgs84)
        var effectiveCity = listOf(city.orEmpty(), origPlace.city, destPlace.city)
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()

        val plan: GeoRouteFact = when (normMode) {
            "driving", "taxi" -> {
                val wpPlaces = (waypoints ?: emptyList()).take(6).map { wp ->
                    coercePlace(wp, city = effectiveCity.ifBlank { null }, ephemeralGpsWgs84 = ephemeralGpsWgs84)
                }
                val params = LinkedHashMap<String, String>().apply {
                    put("origin", origPlace.locationStr)
                    put("destination", destPlace.locationStr)
                    if (wpPlaces.isNotEmpty()) {
                        put("waypoints", wpPlaces.joinToString(";") { it.locationStr })
                    }
                    put("extensions", "all")
                    put("strategy", "0")
                }
                val data = getJson("/v3/direction/driving", params)
                val route = data.optJSONObject("route") ?: JSONObject()
                val paths = route.optJSONArray("paths")
                val best = paths?.optJSONObject(0)
                    ?: throw AmapApiException(ToolErrorCode.AMAP_ROUTE_NOT_FOUND, "未找到起点到终点的驾车路线")
                val pts = mutableListOf(origPlace.longitude to origPlace.latitude)
                val steps = mutableListOf<GeoRouteStepFact>()
                val rawSteps = best.optJSONArray("steps")
                if (rawSteps != null) {
                    for (i in 0 until rawSteps.length()) {
                        val st = rawSteps.optJSONObject(i) ?: continue
                        pts.addAll(parsePolylineSegment(st.opt("polyline")))
                        steps.add(
                            GeoRouteStepFact(
                                instruction = asAmapString(st.opt("instruction")),
                                road = asAmapString(st.opt("road")),
                                distanceM = asAmapInt(st.opt("distance")),
                                durationS = asAmapInt(st.opt("duration")),
                                mode = normMode
                            )
                        )
                    }
                }
                pts.add(destPlace.longitude to destPlace.latitude)
                val distM = asAmapInt(best.opt("distance"))
                val durS = asAmapInt(best.opt("duration"))
                var taxiCost = asAmapOptionalDouble(route.opt("taxi_cost"))
                if (taxiCost == null && distM > 0) {
                    val km = distM / 1000.0
                    taxiCost = round((11.0 + maxOf(0.0, km - 3.0) * 2.5) * 10.0) / 10.0
                }
                val durMin = maxOf(1, round(durS / 60.0).toInt())
                val kmLabel = String.format(Locale.US, "%.1f", distM / 1000.0)
                GeoRouteFact(
                    mode = normMode,
                    origin = origPlace,
                    destination = destPlace,
                    distanceM = distM,
                    durationS = durS,
                    taxiCostYuan = taxiCost,
                    tollsYuan = asAmapOptionalDouble(best.opt("tolls")),
                    trafficLights = asAmapString(best.opt("traffic_lights")).takeIf { it.isNotEmpty() }?.let { asAmapInt(it) },
                    summary = "${origPlace.name} -> ${destPlace.name} ($kmLabel km, ~$durMin min)",
                    steps = steps.take(24),
                    polyline = GeoMath.downsamplePolyline(pts, MAX_POLYLINE_POINTS),
                    label = label
                )
            }

            "walking" -> {
                val data = getJson(
                    "/v3/direction/walking",
                    mapOf("origin" to origPlace.locationStr, "destination" to destPlace.locationStr)
                )
                val route = data.optJSONObject("route") ?: JSONObject()
                val best = route.optJSONArray("paths")?.optJSONObject(0)
                    ?: throw AmapApiException(ToolErrorCode.AMAP_ROUTE_NOT_FOUND, "未找到步行路线（距离可能超出步行上限）")
                val pts = mutableListOf(origPlace.longitude to origPlace.latitude)
                val steps = mutableListOf<GeoRouteStepFact>()
                val rawSteps = best.optJSONArray("steps")
                if (rawSteps != null) {
                    for (i in 0 until rawSteps.length()) {
                        val st = rawSteps.optJSONObject(i) ?: continue
                        pts.addAll(parsePolylineSegment(st.opt("polyline")))
                        steps.add(
                            GeoRouteStepFact(
                                instruction = asAmapString(st.opt("instruction")),
                                road = asAmapString(st.opt("road")),
                                distanceM = asAmapInt(st.opt("distance")),
                                durationS = asAmapInt(st.opt("duration")),
                                mode = "walking"
                            )
                        )
                    }
                }
                pts.add(destPlace.longitude to destPlace.latitude)
                val distM = asAmapInt(best.opt("distance"))
                val durS = asAmapInt(best.opt("duration"))
                val durMin = maxOf(1, round(durS / 60.0).toInt())
                GeoRouteFact(
                    mode = "walking",
                    origin = origPlace,
                    destination = destPlace,
                    distanceM = distM,
                    durationS = durS,
                    walkingDistanceM = distM,
                    summary = "步行 $distM m (~$durMin min)",
                    steps = steps.take(24),
                    polyline = GeoMath.downsamplePolyline(pts, MAX_POLYLINE_POINTS),
                    label = label
                )
            }

            "bicycling" -> {
                val data = getJson(
                    "/v4/direction/bicycling",
                    mapOf("origin" to origPlace.locationStr, "destination" to destPlace.locationStr)
                )
                val inner = data.optJSONObject("data") ?: JSONObject()
                val best = inner.optJSONArray("paths")?.optJSONObject(0)
                    ?: throw AmapApiException(ToolErrorCode.AMAP_ROUTE_NOT_FOUND, "未找到骑行路线")
                val pts = mutableListOf(origPlace.longitude to origPlace.latitude)
                val steps = mutableListOf<GeoRouteStepFact>()
                val rawSteps = best.optJSONArray("steps")
                if (rawSteps != null) {
                    for (i in 0 until rawSteps.length()) {
                        val st = rawSteps.optJSONObject(i) ?: continue
                        pts.addAll(parsePolylineSegment(st.opt("polyline")))
                        steps.add(
                            GeoRouteStepFact(
                                instruction = asAmapString(st.opt("instruction")),
                                road = asAmapString(st.opt("road")),
                                distanceM = asAmapInt(st.opt("distance")),
                                durationS = asAmapInt(st.opt("duration")),
                                mode = "bicycling"
                            )
                        )
                    }
                }
                pts.add(destPlace.longitude to destPlace.latitude)
                val distM = asAmapInt(best.opt("distance"))
                val durS = asAmapInt(best.opt("duration"))
                val durMin = maxOf(1, round(durS / 60.0).toInt())
                val kmLabel = String.format(Locale.US, "%.1f", distM / 1000.0)
                GeoRouteFact(
                    mode = "bicycling",
                    origin = origPlace,
                    destination = destPlace,
                    distanceM = distM,
                    durationS = durS,
                    summary = "骑行 $kmLabel km (~$durMin min)",
                    steps = steps.take(24),
                    polyline = GeoMath.downsamplePolyline(pts, MAX_POLYLINE_POINTS),
                    label = label
                )
            }

            "transit" -> {
                if (effectiveCity.isBlank()) {
                    val regeo = runCatching {
                        resolveLocation(origPlace.locationStr, limit = 1)
                    }.getOrNull()
                    effectiveCity = regeo?.optJSONArray("pois")?.optJSONObject(0)?.optString("city").orEmpty()
                }
                if (effectiveCity.isBlank()) effectiveCity = "上海"

                val data = getJson(
                    "/v3/direction/transit/integrated",
                    mapOf(
                        "origin" to origPlace.locationStr,
                        "destination" to destPlace.locationStr,
                        "city" to effectiveCity,
                        "cityd" to destPlace.city.ifBlank { effectiveCity },
                        "strategy" to "0",
                        "nightflag" to "1"
                    )
                )
                val route = data.optJSONObject("route") ?: JSONObject()
                val transits = route.optJSONArray("transits")
                val taxiCost = asAmapOptionalDouble(route.opt("taxi_cost"))
                val bestTr = transits?.optJSONObject(0)
                if (bestTr == null) {
                    // Graceful fallback to taxi when transit has no active lines (late night / short hop)
                    val fallbackJson = routePlan(
                        origin = origPlace.locationStr,
                        destination = destPlace.locationStr,
                        city = effectiveCity,
                        mode = "taxi",
                        label = label,
                        ephemeralGpsWgs84 = ephemeralGpsWgs84
                    )
                    fallbackJson.put("origin_name", origPlace.name)
                    fallbackJson.put("destination_name", destPlace.name)
                    fallbackJson.put("origin", origPlace.toJson())
                    fallbackJson.put("destination", destPlace.toJson())
                    fallbackJson.put("fallback_from_transit", true)
                    val fbKm = String.format(Locale.US, "%.1f", fallbackJson.optDouble("distance_km", 0.0))
                    val fbMin = fallbackJson.optInt("duration_min", 1)
                    fallbackJson.put(
                        "summary",
                        "当前无直达公交/地铁方案，已回退打车参考：${origPlace.name} -> ${destPlace.name} ($fbKm km, ~$fbMin min)"
                    )
                    return fallbackJson
                }

                val pts = mutableListOf(origPlace.longitude to origPlace.latitude)
                val steps = mutableListOf<GeoRouteStepFact>()
                val lineNames = mutableListOf<String>()
                val segments = bestTr.optJSONArray("segments")
                if (segments != null) {
                    for (i in 0 until segments.length()) {
                        val seg = segments.optJSONObject(i) ?: continue
                        val walking = seg.optJSONObject("walking")
                        if (walking != null) {
                            val wDist = asAmapInt(walking.opt("distance"))
                            val wDur = asAmapInt(walking.opt("duration"))
                            if (wDist > 0) {
                                steps.add(
                                    GeoRouteStepFact(
                                        instruction = "步行 $wDist 米",
                                        distanceM = wDist,
                                        durationS = wDur,
                                        mode = "walking"
                                    )
                                )
                            }
                            val wSteps = walking.optJSONArray("steps")
                            if (wSteps != null) {
                                for (j in 0 until wSteps.length()) {
                                    val wst = wSteps.optJSONObject(j) ?: continue
                                    pts.addAll(parsePolylineSegment(wst.opt("polyline")))
                                }
                            }
                        }
                        val bus = seg.optJSONObject("bus")
                        val buslines = bus?.optJSONArray("buslines")
                        val bl = buslines?.optJSONObject(0)
                        if (bl != null) {
                            val bName = asAmapString(bl.opt("name"))
                            val dep = asAmapString(bl.optJSONObject("departure_stop")?.opt("name"))
                            val arr = asAmapString(bl.optJSONObject("arrival_stop")?.opt("name"))
                            if (bName.isNotEmpty()) lineNames.add(bName.substringBefore("("))
                            steps.add(
                                GeoRouteStepFact(
                                    instruction = "乘坐 $bName ($dep -> $arr)",
                                    road = bName,
                                    distanceM = asAmapInt(bl.opt("distance")),
                                    durationS = asAmapInt(bl.opt("duration")),
                                    mode = "transit"
                                )
                            )
                            pts.addAll(parsePolylineSegment(bl.opt("polyline")))
                        }
                        val railway = seg.optJSONObject("railway")
                        val rName = asAmapString(railway?.opt("name"))
                        if (railway != null && rName.isNotEmpty()) {
                            lineNames.add(rName)
                            steps.add(
                                GeoRouteStepFact(
                                    instruction = "乘列车 $rName",
                                    road = rName,
                                    distanceM = asAmapInt(railway.opt("distance")),
                                    durationS = asAmapInt(railway.opt("time")),
                                    mode = "railway"
                                )
                            )
                        }
                    }
                }
                pts.add(destPlace.longitude to destPlace.latitude)
                val distM = asAmapInt(bestTr.opt("distance")).takeIf { it > 0 } ?: asAmapInt(route.opt("distance"))
                val durS = asAmapInt(bestTr.opt("duration"))
                val walkM = asAmapInt(bestTr.opt("walking_distance"))
                val transitLabel = if (lineNames.isNotEmpty()) lineNames.joinToString(" -> ") else "步行/公交"
                val durMin = maxOf(1, round(durS / 60.0).toInt())
                GeoRouteFact(
                    mode = "transit",
                    origin = origPlace,
                    destination = destPlace,
                    distanceM = distM,
                    durationS = durS,
                    taxiCostYuan = taxiCost,
                    walkingDistanceM = walkM,
                    summary = "公共交通 ($transitLabel)，全程 ~$durMin min (含步行 $walkM m)",
                    steps = steps.take(24),
                    polyline = GeoMath.downsamplePolyline(pts, MAX_POLYLINE_POINTS),
                    label = label
                )
            }

            else -> throw AmapApiException(
                ToolErrorCode.INVALID_ARGUMENTS,
                "不支持的出行方式：$mode（支持 driving/taxi/transit/walking/bicycling）",
                ToolStatus.ERROR
            )
        }

        return plan.toJson().apply {
            put("status", "ok")
            put("provider", "amap")
        }
    }

    suspend fun distanceMatrix(
        origins: List<String>,
        destinations: List<String>,
        city: String? = null,
        mode: String = "driving",
        ephemeralGpsWgs84: Pair<Double, Double>? = null
    ): JSONObject {
        val cleanOrigins = origins.map { it.trim() }.filter { it.isNotEmpty() }.take(10)
        val cleanDests = destinations.map { it.trim() }.filter { it.isNotEmpty() }.take(10)
        if (cleanOrigins.isEmpty() || cleanDests.isEmpty()) {
            throw AmapApiException(ToolErrorCode.INVALID_ARGUMENTS, "起点与终点列表均不能为空", ToolStatus.ERROR)
        }
        val normMode = if (mode.trim().equals("walking", ignoreCase = true)) "walking" else "driving"
        val origPlaces = cleanOrigins.map { coercePlace(it, city = city, ephemeralGpsWgs84 = ephemeralGpsWgs84) }
        val destPlaces = cleanDests.map { coercePlace(it, city = city, ephemeralGpsWgs84 = ephemeralGpsWgs84) }
        val amapType = if (normMode == "walking") "3" else "1"
        val originsJoined = origPlaces.joinToString("|") { it.locationStr }

        val cells = mutableListOf<GeoMatrixCellFact>()
        destPlaces.forEachIndexed { dIdx, dPlace ->
            val data = getJson(
                path = "/v3/distance",
                params = mapOf(
                    "origins" to originsJoined,
                    "destination" to dPlace.locationStr,
                    "type" to amapType
                )
            )
            val results = data.optJSONArray("results")
            if (results != null) {
                for (i in 0 until results.length()) {
                    val row = results.optJSONObject(i) ?: continue
                    // CRITICAL: AMap origin_id is 1-based!
                    val oIdx = maxOf(0, asAmapInt(row.opt("origin_id"), default = 1) - 1)
                    if (oIdx >= origPlaces.size) continue
                    val oPlace = origPlaces[oIdx]
                    cells.add(
                        GeoMatrixCellFact(
                            originIndex = oIdx,
                            destinationIndex = dIdx,
                            originName = oPlace.name,
                            destinationName = dPlace.name,
                            originLocation = oPlace.locationStr,
                            destinationLocation = dPlace.locationStr,
                            distanceM = asAmapInt(row.opt("distance")),
                            durationS = asAmapInt(row.opt("duration"))
                        )
                    )
                }
            }
        }
        cells.sortWith(compareBy<GeoMatrixCellFact> { it.originIndex }.thenBy { it.destinationIndex })

        return JSONObject().apply {
            put("status", "ok")
            put("provider", "amap")
            put("coordinate_system", "GCJ-02")
            put("mode", normMode)
            put("origins", JSONArray().apply { origPlaces.forEach { put(it.toJson()) } })
            put("destinations", JSONArray().apply { destPlaces.forEach { put(it.toJson()) } })
            put("cells", JSONArray().apply { cells.forEach { put(it.toJson()) } })
            put("count", cells.size)
        }
    }

    suspend fun weather(city: String): JSONObject {
        val target = city.trim()
        if (target.isEmpty()) {
            throw AmapApiException(ToolErrorCode.INVALID_ARGUMENTS, "天气查询城市不能为空", ToolStatus.ERROR)
        }
        val liveData = getJson(
            path = "/v3/weather/weatherInfo",
            params = mapOf("city" to target, "extensions" to "base")
        )
        val forecastData = getJson(
            path = "/v3/weather/weatherInfo",
            params = mapOf("city" to target, "extensions" to "all")
        )
        val liveObj = liveData.optJSONArray("lives")?.optJSONObject(0) ?: JSONObject()
        val fObj = forecastData.optJSONArray("forecasts")?.optJSONObject(0) ?: JSONObject()
        val castsArr = fObj.optJSONArray("casts")
        val forecasts = mutableListOf<GeoWeatherForecastFact>()
        if (castsArr != null) {
            for (i in 0 until minOf(castsArr.length(), 4)) {
                val c = castsArr.optJSONObject(i) ?: continue
                forecasts.add(
                    GeoWeatherForecastFact(
                        date = asAmapString(c.opt("date")),
                        dayWeather = asAmapString(c.opt("dayweather")),
                        nightWeather = asAmapString(c.opt("nightweather")),
                        dayTempC = asAmapOptionalDouble(c.opt("daytemp")),
                        nightTempC = asAmapOptionalDouble(c.opt("nighttemp")),
                        dayWind = asAmapString(c.opt("daywind")),
                        dayPower = asAmapString(c.opt("daypower"))
                    )
                )
            }
        }
        val fact = GeoWeatherFact(
            city = asAmapString(liveObj.opt("city")).ifBlank { asAmapString(fObj.opt("city")).ifBlank { target } },
            province = asAmapString(liveObj.opt("province")).ifBlank { asAmapString(fObj.opt("province")) },
            adcode = asAmapString(liveObj.opt("adcode")).ifBlank { asAmapString(fObj.opt("adcode")) },
            liveWeather = asAmapString(liveObj.opt("weather")),
            temperatureC = asAmapOptionalDouble(liveObj.opt("temperature")),
            windDirection = asAmapString(liveObj.opt("winddirection")),
            windPower = asAmapString(liveObj.opt("windpower")),
            humidityPct = asAmapOptionalDouble(liveObj.opt("humidity")),
            reportTime = asAmapString(liveObj.opt("reporttime")),
            forecasts = forecasts
        )
        return fact.toJson().apply {
            put("status", "ok")
            put("provider", "amap")
        }
    }

    suspend fun probeConnectivity(): DiagnosticItem {
        if (!secretKeyStore.hasAmapApiKey()) {
            return DiagnosticItem(
                id = "amap",
                title = "高德地理与路网",
                status = DiagnosticStatus.WARN,
                message = "未填写高德 Web 服务 Key（地理与路线面板将自动降级跳过）"
            )
        }
        return try {
            val w = weather("北京")
            val weatherText = w.optString("weather").ifBlank { "正常" }
            val temp = if (w.has("temperature_c") && !w.isNull("temperature_c")) "${w.optDouble("temperature_c").toInt()}°C" else ""
            DiagnosticItem(
                id = "amap",
                title = "高德地理与路网",
                status = DiagnosticStatus.OK,
                message = "连通正常（北京实况：$weatherText $temp）".trim()
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: AmapApiException) {
            val status = when (e.errorCode) {
                ToolErrorCode.AMAP_KEY_MISSING, ToolErrorCode.AMAP_QUOTA_EXCEEDED, ToolErrorCode.AMAP_RATE_LIMITED ->
                    DiagnosticStatus.WARN
                else -> DiagnosticStatus.ERROR
            }
            DiagnosticItem(
                id = "amap",
                title = "高德地理与路网",
                status = status,
                message = secretKeyStore.redact(e.userMessage)
            )
        } catch (e: Exception) {
            DiagnosticItem(
                id = "amap",
                title = "高德地理与路网",
                status = DiagnosticStatus.ERROR,
                message = secretKeyStore.redact("高德探测失败：${e.message ?: e.javaClass.simpleName}")
            )
        }
    }

    private suspend fun coercePlace(
        spec: String,
        city: String? = null,
        ephemeralGpsWgs84: Pair<Double, Double>? = null
    ): GeoPlaceFact {
        val trimmed = spec.trim()
        if (isCurrentGpsPlaceholder(trimmed)) {
            val (gcjLng, gcjLat) = resolveCurrentGpsGcj02(ephemeralGpsWgs84)
            return GeoPlaceFact(
                poiId = "current_gps",
                name = "当前位置",
                longitude = gcjLng,
                latitude = gcjLat,
                city = city.orEmpty().trim()
            )
        }

        val parsedCoords = GeoMath.parseLngLat(trimmed)
        if (parsedCoords != null) {
            val loc = GeoMath.formatLngLat(parsedCoords.first, parsedCoords.second)
            return GeoPlaceFact(
                poiId = loc,
                name = loc,
                longitude = parsedCoords.first,
                latitude = parsedCoords.second,
                city = city.orEmpty().trim()
            )
        }

        val cacheKey = "${city.orEmpty().trim()}::$trimmed"
        synchronized(placeCacheLock) {
            placeCache[cacheKey]?.let { return it }
        }

        val resolvedJson = resolveLocation(keyword = trimmed, city = city, limit = 1)
        val firstPoi = resolvedJson.optJSONArray("pois")?.optJSONObject(0)
            ?: throw AmapApiException(
                ToolErrorCode.AMAP_UPSTREAM_ERROR,
                "无法解析地点「${trimmed.take(40)}」，请提供更清晰的地名或补充城市名"
            )
        val place = GeoPlaceFact(
            poiId = firstPoi.optString("poi_id"),
            name = firstPoi.optString("name"),
            longitude = firstPoi.optDouble("lng"),
            latitude = firstPoi.optDouble("lat"),
            address = firstPoi.optString("address"),
            city = firstPoi.optString("city"),
            district = firstPoi.optString("district"),
            category = firstPoi.optString("category"),
            tel = firstPoi.optString("tel").takeIf { it.isNotBlank() },
            rating = if (firstPoi.has("rating") && !firstPoi.isNull("rating")) firstPoi.optDouble("rating") else null,
            costYuan = if (firstPoi.has("cost") && !firstPoi.isNull("cost")) firstPoi.optDouble("cost") else null,
            businessHours = firstPoi.optString("opening_hours").takeIf { it.isNotBlank() },
            distanceM = if (firstPoi.has("distance_m") && !firstPoi.isNull("distance_m")) firstPoi.optInt("distance_m") else null
        )
        synchronized(placeCacheLock) {
            placeCache[cacheKey] = place
        }
        return place
    }

    private fun resolveCurrentGpsGcj02(ephemeralGpsWgs84: Pair<Double, Double>?): Pair<Double, Double> {
        if (ephemeralGpsWgs84 == null) {
            throw AmapApiException(
                ToolErrorCode.GPS_UNAVAILABLE,
                "未获取本机定位，请改用具体地名、商圈或酒店名称作为起点"
            )
        }
        val (wgsLat, wgsLng) = ephemeralGpsWgs84
        val (gcjLat, gcjLng) = CoordTransform.wgs84ToGcj02(wgsLat, wgsLng)
        return gcjLng to gcjLat
    }

    private suspend fun pacedGet(path: String, params: Map<String, String>): Pair<Int, String> {
        if (minIntervalMs > 0L) {
            rateMutex.withLock {
                val now = System.currentTimeMillis()
                val waitMs = nextSlotMs - now
                if (waitMs > 0L) delay(waitMs)
                nextSlotMs = System.currentTimeMillis() + minIntervalMs
            }
        }
        val parsedBase = baseUrl.trimEnd('/').toHttpUrlOrNull()
            ?: throw AmapApiException(ToolErrorCode.AMAP_UPSTREAM_ERROR, "高德接口基础地址非法")
        val urlBuilder = parsedBase.newBuilder()
        path.trimStart('/').split('/').filter { it.isNotEmpty() }.forEach { urlBuilder.addPathSegment(it) }
        params.forEach { (k, v) ->
            if (v.isNotEmpty()) urlBuilder.addQueryParameter(k, v)
        }
        urlBuilder.addQueryParameter("output", "JSON")

        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("Accept", "application/json")
            .tag(AMAP_CALL_TAG)
            .get()
            .build()

        return try {
            awaitOkHttp(httpClient.newCall(request))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: SocketTimeoutException) {
            throw AmapApiException(
                ToolErrorCode.TIMEOUT,
                "高德接口响应超时，请稍后重试",
                ToolStatus.TIMEOUT,
                retryable = true
            )
        } catch (e: UnknownHostException) {
            throw AmapApiException(
                ToolErrorCode.NETWORK_UNREACHABLE,
                "无法连接高德服务，请检查手机网络连接",
                ToolStatus.UNAVAILABLE,
                retryable = false
            )
        } catch (e: ConnectException) {
            throw AmapApiException(
                ToolErrorCode.NETWORK_UNREACHABLE,
                "高德网络连接失败，请检查网络状态",
                ToolStatus.UNAVAILABLE,
                retryable = true
            )
        } catch (e: IOException) {
            throw AmapApiException(
                ToolErrorCode.AMAP_UPSTREAM_ERROR,
                secretKeyStore.redact("高德网络请求异常：${e.message ?: e.javaClass.simpleName}"),
                ToolStatus.UNAVAILABLE,
                retryable = true
            )
        }
    }

    private suspend fun getJson(path: String, params: Map<String, String>): JSONObject {
        if (!secretKeyStore.hasAmapApiKey()) {
            throw AmapApiException(
                ToolErrorCode.AMAP_KEY_MISSING,
                "未配置高德 Web 服务 Key，请在设置页填写"
            )
        }

        val maxAttempts = backoffDelaysMs.size + 1
        for (attempt in 0 until maxAttempts) {
            val (httpCode, rawBody) = pacedGet(path, params)
            if (httpCode >= 400) {
                throw AmapApiException(
                    ToolErrorCode.AMAP_UPSTREAM_ERROR,
                    "高德接口返回 HTTP $httpCode",
                    retryable = httpCode >= 500
                )
            }
            val data = runCatching { JSONObject(rawBody) }.getOrElse {
                throw AmapApiException(ToolErrorCode.AMAP_UPSTREAM_ERROR, "高德接口返回了非 JSON 响应")
            }

            // v4 bicycling uses errcode == 0, v3 uses status == "1"
            if (data.has("errcode") && !data.isNull("errcode")) {
                val errcode = asAmapInt(data.opt("errcode"), default = 0)
                if (errcode != 0) {
                    val errmsg = asAmapString(data.opt("errmsg"))
                        .ifBlank { asAmapString(data.opt("errdetail")) }
                        .ifBlank { "errcode=$errcode" }
                    if (errmsg.uppercase(Locale.US).contains("CUQPS") && attempt < backoffDelaysMs.size) {
                        delay(backoffDelaysMs[attempt])
                        continue
                    }
                    if (errmsg.uppercase(Locale.US).contains("CUQPS")) {
                        throw AmapApiException(ToolErrorCode.AMAP_RATE_LIMITED, "高德骑行接口并发限流，请稍后重试")
                    }
                    throw AmapApiException(ToolErrorCode.AMAP_UPSTREAM_ERROR, "高德骑行路线错误：$errmsg")
                }
                return data
            }

            val status = asAmapString(data.opt("status"))
            val infocode = asAmapString(data.opt("infocode"))
            if (status != "1") {
                val info = asAmapString(data.opt("info")).ifBlank { "provider error" }
                val isTransientQps = infocode in TRANSIENT_QPS_CODES || info.uppercase(Locale.US).contains("CUQPS")
                if (isTransientQps && attempt < backoffDelaysMs.size) {
                    delay(backoffDelaysMs[attempt])
                    continue
                }
                throw mapAmapErrorCode(infocode, info)
            }
            return data
        }

        throw AmapApiException(ToolErrorCode.AMAP_RATE_LIMITED, "高德接口并发限流，重试后仍超限")
    }

    private fun mapAmapErrorCode(infocode: String, info: String): AmapApiException {
        val safeInfo = secretKeyStore.redact(info)
        return when (infocode) {
            "10001" -> AmapApiException(
                ToolErrorCode.AMAP_KEY_INVALID,
                "高德 Key 无效或不存在（10001），请检查设置页填写的高德 Web 服务 Key"
            )
            "10002" -> AmapApiException(
                ToolErrorCode.AMAP_KEY_INVALID,
                "高德接口服务权限不足（10002），请确认已开通 Web 服务权限"
            )
            "10009" -> AmapApiException(
                ToolErrorCode.AMAP_KEY_TYPE_MISMATCH,
                "高德 Key 平台类型不匹配（10009），请使用「Web 服务」类型 Key 而非 Android SDK Key"
            )
            "10003" -> AmapApiException(
                ToolErrorCode.AMAP_QUOTA_EXCEEDED,
                "高德每日调用配额已用尽（10003）"
            )
            "10044" -> AmapApiException(
                ToolErrorCode.AMAP_QUOTA_EXCEEDED,
                "高德账户当日并发或总量超限（10044）"
            )
            "10004", "10019", "10020", "10021" -> AmapApiException(
                ToolErrorCode.AMAP_RATE_LIMITED,
                "高德接口并发限流（$infocode：$safeInfo），请稍后重试",
                retryable = true
            )
            else -> {
                if (safeInfo.uppercase(Locale.US).contains("CUQPS")) {
                    AmapApiException(ToolErrorCode.AMAP_RATE_LIMITED, "高德接口并发限流（$safeInfo），请稍后重试", retryable = true)
                } else {
                    AmapApiException(ToolErrorCode.AMAP_UPSTREAM_ERROR, "高德地理查询失败（$infocode：$safeInfo）")
                }
            }
        }
    }

    private fun poiToPlace(raw: JSONObject): GeoPlaceFact? {
        val locStr = asAmapString(raw.opt("location")).ifBlank { asAmapString(raw.opt("entr_location")) }
        val loc = GeoMath.parseLngLat(locStr) ?: return null
        val bizExt = raw.optJSONObject("biz_ext") ?: JSONObject()
        val hours = listOf(
            asAmapString(bizExt.opt("opentime2")),
            asAmapString(bizExt.opt("open_time")),
            asAmapString(raw.opt("opentime2"))
        ).firstOrNull { it.isNotEmpty() }
        val tel = asAmapString(raw.opt("tel")).takeIf { it.isNotEmpty() }
        val distRaw = asAmapString(raw.opt("distance"))
        val distM = if (distRaw.isNotEmpty()) asAmapInt(distRaw) else null
        val formattedLoc = GeoMath.formatLngLat(loc.first, loc.second)
        val rawPhotos = raw.optJSONArray("photos")
        val extractedPhotos = buildList {
            if (rawPhotos != null) {
                for (i in 0 until rawPhotos.length()) {
                    val item = rawPhotos.opt(i) ?: continue
                    val rawUrl = when (item) {
                        is JSONObject -> asAmapString(item.opt("url"))
                        is String -> asAmapString(item)
                        else -> ""
                    }
                    if (rawUrl.isNotEmpty()) add(rawUrl)
                }
            }
        }
        val cleanPhotos = ShopPhotoUrlUtils.deduplicatePhotos(null, extractedPhotos, maxCount = 6)
        return GeoPlaceFact(
            poiId = asAmapString(raw.opt("id")).ifBlank { formattedLoc },
            name = asAmapString(raw.opt("name")).ifBlank { formattedLoc },
            longitude = loc.first,
            latitude = loc.second,
            address = asAmapString(raw.opt("address")),
            city = asAmapString(raw.opt("cityname")),
            district = asAmapString(raw.opt("adname")),
            category = asAmapString(raw.opt("type")),
            tel = tel,
            rating = asAmapOptionalDouble(bizExt.opt("rating")),
            costYuan = asAmapOptionalDouble(bizExt.opt("cost")),
            businessHours = hours,
            distanceM = distM,
            photoUrls = cleanPhotos
        )
    }

    private fun parsePolylineSegment(raw: Any?): List<Pair<Double, Double>> {
        val text = asAmapString(raw)
        if (text.isEmpty()) return emptyList()
        val pts = mutableListOf<Pair<Double, Double>>()
        for (pair in text.split(';')) {
            GeoMath.parseLngLat(pair)?.let { pts.add(it) }
        }
        return pts
    }

    /** Normalizes AMap's notorious `[]` empty-array-as-string quirk into a clean String. */
    private fun asAmapString(value: Any?): String {
        if (value == null || value == JSONObject.NULL || value is JSONArray || value is JSONObject) return ""
        return when (value) {
            is String -> {
                val trimmed = value.trim()
                if (trimmed == "[]" || trimmed == "null") "" else trimmed
            }
            is Number -> value.toString()
            else -> ""
        }
    }

    private fun asAmapOptionalDouble(value: Any?): Double? {
        val text = asAmapString(value)
        if (text.isEmpty()) return null
        val num = text.toDoubleOrNull() ?: return null
        return if (num >= 0.0 && !num.isNaN() && !num.isInfinite()) {
            round(num * 100.0) / 100.0
        } else {
            null
        }
    }

    private fun asAmapInt(value: Any?, default: Int = 0): Int {
        val text = asAmapString(value)
        if (text.isEmpty()) return default
        return text.toDoubleOrNull()?.roundToInt() ?: default
    }

    private suspend fun awaitOkHttp(call: Call): Pair<Int, String> = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    if (cont.isActive) cont.resume(resp.code to body)
                }
            }
        })
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://restapi.amap.com"
        const val DEFAULT_MIN_INTERVAL_MS = 360L
        const val CURRENT_GPS_PLACEHOLDER = "\$current_gps"
        private const val MAX_POLYLINE_POINTS = 96
        private const val MAX_PLACE_CACHE_SIZE = 256
        private const val AMAP_CALL_TAG = "amap_client_call"
        private val TRANSIENT_QPS_CODES = setOf("10019", "10020", "10021")

        fun isCurrentGpsPlaceholder(raw: String?): Boolean {
            return raw?.trim()?.equals(CURRENT_GPS_PLACEHOLDER, ignoreCase = true) == true
        }

        fun argsContainCurrentGps(args: JSONObject): Boolean {
            val keys = args.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val v = args.opt(key)
                when (v) {
                    is String -> if (v.contains(CURRENT_GPS_PLACEHOLDER, ignoreCase = true)) return true
                    is JSONArray -> {
                        for (i in 0 until v.length()) {
                            if (v.optString(i, "").contains(CURRENT_GPS_PLACEHOLDER, ignoreCase = true)) return true
                        }
                    }
                    is JSONObject -> if (argsContainCurrentGps(v)) return true
                }
            }
            return false
        }

        fun buildDefaultHttpClient(secretKeyStore: SecretKeyStore): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .writeTimeout(6, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .addInterceptor(secretKeyStore.createAmapAuthInterceptor())
                .build()
        }
    }
}
