package com.foodagent.app.core.tools

import com.foodagent.app.core.model.DiagnosticItem
import com.foodagent.app.core.model.DiagnosticStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.round
import kotlin.math.roundToInt

class CtripApiException(
    val errorCode: ToolErrorCode,
    val userMessage: String,
    val status: ToolStatus = ToolStatus.UNAVAILABLE
) : RuntimeException(userMessage)

data class ResolvedCtripCity(
    val cityId: Int,
    val countryId: Int = 1,
    val name: String
)

/**
 * Pure-Kotlin on-device port of `G:\mcp\ctrip-protocol-mcp\ctrip_protocol\hotel_enriched.py`
 * and `client.py`.
 *
 * - `ctrip_hotel_search`: city resolution (`m.ctrip.com/restapi/soa2/34951/getHotelKeywords`),
 *   5 major hotel chain group expansions (华住会/首旅如家/锦江/亚朵/格林), keyword recall +
 *   `m.ctrip.com/webapp/hotels/list` `__NEXT_DATA__` SSR parsing.
 * - `ctrip_hotel_detail`: `hk.trip.com/hotels/detail/?cityId=...&hotelId=...` Next.js RSC
 *   extraction for room types, king/twin bed flags, multi-dimensional ratings & guest review
 *   positive/negative cues; honestly degrades to `UNAVAILABLE` on HTTP 432 risk control or
 *   `hk.trip.com` unreachability.
 */
class CtripClient(
    private val mCtripBaseUrl: String = DEFAULT_M_CTRIP_BASE_URL,
    private val hkTripBaseUrl: String = DEFAULT_HK_TRIP_BASE_URL,
    private val httpClient: OkHttpClient = buildDefaultHttpClient(),
    private val todayProvider: () -> LocalDate = { LocalDate.now(ZoneId.of("Asia/Shanghai")) }
) {
    private val cityCache = ConcurrentHashMap<String, ResolvedCtripCity>()
    private val visitorId: String = "${System.currentTimeMillis()}.${UUID.randomUUID().toString().replace("-", "").take(11)}"

    fun cancelActiveCalls() {
        runCatching {
            httpClient.dispatcher.queuedCalls().forEach { if (it.request().tag() == CTRIP_CALL_TAG) it.cancel() }
            httpClient.dispatcher.runningCalls().forEach { if (it.request().tag() == CTRIP_CALL_TAG) it.cancel() }
        }
    }

    fun resolveHotelDates(checkInRaw: String?, checkOutRaw: String?): Pair<String, String> {
        val today = todayProvider()
        val ci = normalizeDate(checkInRaw?.takeIf { it.isNotBlank() } ?: "明天", today)
        val ciDate = LocalDate.parse(ci)
        val coDate = if (!checkOutRaw.isNullOrBlank()) {
            val parsed = LocalDate.parse(normalizeDate(checkOutRaw, today))
            if (!parsed.isAfter(ciDate)) ciDate.plusDays(1) else parsed
        } else {
            ciDate.plusDays(1)
        }
        return ciDate.toString() to coDate.toString()
    }

    suspend fun resolveCity(city: String): ResolvedCtripCity {
        val raw = city.trim()
        if (raw.isEmpty()) {
            throw CtripApiException(ToolErrorCode.INVALID_ARGUMENTS, "酒店目的地城市不能为空", ToolStatus.ERROR)
        }
        if (raw.all { it.isDigit() }) {
            return ResolvedCtripCity(cityId = raw.toInt(), countryId = 1, name = raw)
        }
        val cleanCity = if (raw.endsWith("市") && raw.length > 2) raw.dropLast(1) else raw
        cityCache[cleanCity]?.let { return it }

        val candidates = linkedSetOf(cleanCity, raw)
        for (q in candidates) {
            val payload = postHotelKeywords(q)
            val data = payload.optJSONObject("data") ?: continue
            val keywords = data.optJSONObject("mainKeywordList")?.optJSONArray("keywords") ?: continue
            for (i in 0 until keywords.length()) {
                val entry = keywords.optJSONObject(i) ?: continue
                val kwObj = entry.optJSONObject("keyword") ?: JSONObject()
                val content = kwObj.optJSONObject("keywordContentInfo") ?: JSONObject()
                val subItems = entry.optJSONArray("keywordSubItem")
                val candList = mutableListOf(entry)
                if (subItems != null) {
                    for (j in 0 until subItems.length()) {
                        subItems.optJSONObject(j)?.let { candList.add(it) }
                    }
                }
                for (cand in candList) {
                    val cityModel = cand.optJSONObject("cityModel")
                    val basic = cityModel?.optJSONObject("basicCityModel")
                    val cid = asInt(basic?.opt("cityId"))
                    if (cid != null && cid > 0) {
                        val displayName = cityModel?.optJSONObject("displayCityModel")?.optString("cityName").orEmpty()
                            .ifBlank { content.optString("keyword") }
                            .ifBlank { cleanCity }
                        val resolved = ResolvedCtripCity(
                            cityId = cid,
                            countryId = asInt(basic?.opt("countryId")) ?: 1,
                            name = toSimplifiedZh(displayName)
                        )
                        cityCache[cleanCity] = resolved
                        return resolved
                    }
                }
                val code = asInt(content.opt("keywordCode"))
                val kwType = asInt(content.opt("keywordType"))
                if (code != null && code > 0 && kwType == 32) {
                    val resolved = ResolvedCtripCity(
                        cityId = code,
                        countryId = 1,
                        name = toSimplifiedZh(content.optString("keyword").ifBlank { cleanCity })
                    )
                    cityCache[cleanCity] = resolved
                    return resolved
                }
            }
        }
        throw CtripApiException(ToolErrorCode.CTRIP_CITY_NOT_FOUND, "携程未能解析目的地城市「$city」")
    }

    suspend fun searchHotels(
        city: String,
        checkIn: String = "明天",
        checkOut: String? = null,
        keyword: String = "",
        area: String = "",
        brands: List<String> = emptyList(),
        maxPrice: Double? = null,
        minOpenOrRenovationYear: Int? = null,
        bedPreference: String = "",
        limit: Int = 8
    ): JSONObject {
        val (ci, co) = resolveHotelDates(checkIn, checkOut)
        val resolvedCity = resolveCity(city)
        val cityId = resolvedCity.cityId
        val cityName = resolvedCity.name
        val boundedLimit = limit.coerceIn(1, 12)

        val (expandedSubbrands, brandMatchTokens) = expandBrandTerms(brands, keyword = keyword)
        val nonBrandKw = stripBrandTokensFromKeyword(keyword)
        val effectiveArea = area.trim().ifBlank { nonBrandKw }
        val areaTokens = effectiveArea
            .split(Regex("""[\s,/、|｜·]+"""))
            .map { it.trim() }
            .filter { it.length >= 2 && it != cityName }
        val primaryLandmark = areaTokens.firstOrNull { tok ->
            val stripped = tok.replace(cityName, "")
            !tok.endsWith("区") && !tok.endsWith("县") && !tok.endsWith("市") && stripped.length >= 2
        }?.replace(cityName, "") ?: areaTokens.firstOrNull().orEmpty()

        val kwQueries = linkedSetOf<String>()
        if (expandedSubbrands.isNotEmpty()) {
            for (sb in expandedSubbrands.take(7)) {
                if (primaryLandmark.isNotEmpty()) kwQueries.add("$cityName $primaryLandmark $sb")
                kwQueries.add("$cityName $sb")
            }
        } else {
            for (at in areaTokens.take(3)) kwQueries.add("$cityName $at")
            if (keyword.isNotBlank()) kwQueries.add("$cityName ${keyword.trim()}")
            kwQueries.add(cityName)
        }

        val recalledKw = recallFromKeywordApi(
            cityName = cityName,
            queries = kwQueries.take(10),
            checkIn = ci,
            checkOut = co
        )

        // Recall structured hotel cards (live CNY price, open/renovation year, coords, facilities) from m.ctrip.com H5 SSR
        val h5Queries = linkedSetOf<String>()
        val baseH5Kw = primaryLandmark.ifBlank { effectiveArea }.ifBlank { keyword.trim() }
        h5Queries.add(baseH5Kw)
        if (expandedSubbrands.isNotEmpty()) {
            for (sb in expandedSubbrands.take(3)) {
                h5Queries.add(if (primaryLandmark.isNotEmpty()) "$primaryLandmark $sb" else sb)
            }
        }
        val recalledH5 = recallFromH5ListBatch(
            cityId = cityId,
            checkIn = ci,
            checkOut = co,
            keywords = h5Queries.toList()
        )

        val mergedSeeds = LinkedHashMap<String, HotelSeed>()
        for ((hid, row) in recalledH5) {
            mergedSeeds[hid] = row
        }
        for ((hid, row) in recalledKw) {
            val existing = mergedSeeds[hid]
            if (existing == null) {
                mergedSeeds[hid] = row
            } else {
                mergedSeeds[hid] = existing.copy(
                    name = existing.name.ifBlank { row.name },
                    rating = existing.rating ?: row.rating,
                    zone = existing.zone.ifBlank { row.zone },
                    longitude = existing.longitude ?: row.longitude,
                    latitude = existing.latitude ?: row.latitude
                )
            }
        }

        val bedNorm = bedPreference.trim()
        val wantKing = "大床" in bedNorm
        val wantTwin = "双床" in bedNorm || "标间" in bedNorm

        data class RankedHotel(
            val fact: CtripHotelFact,
            val hardOverBudget: Boolean,
            val areaMatchScore: Int,
            val budgetRank: Int,
            val yearRank: Int,
            val brandRank: Int,
            val bedRank: Int,
            val priceNeg: Double,
            val ratingScore: Double
        )

        val ranked = mergedSeeds.values.map { seed ->
            val pVal = seed.price?.toDouble()
            val openYr = seed.openYear
            val renoYr = seed.renovationYear
            val upYr = maxOf(openYr ?: 0, renoYr ?: 0).takeIf { it > 0 }
            val yearLabel = buildYearLabel(openYr, renoYr)
            val hay = "${seed.name} ${seed.zone} ${seed.address}"
            val nameAddrHay = "${seed.name} ${seed.address}"

            val withinBudget = if (maxPrice != null && pVal != null) pVal <= maxPrice else null
            val budgetDelta = if (maxPrice != null && pVal != null) round((pVal - maxPrice) * 10.0) / 10.0 else null
            val meetsYear = if (minOpenOrRenovationYear != null && upYr != null) upYr >= minOpenOrRenovationYear else null
            val matchesBrand = if (brandMatchTokens.isNotEmpty()) {
                brandMatchTokens.any { bt -> seed.name.contains(bt, ignoreCase = true) }
            } else {
                true
            }
            val distMatch = Regex("""距.*?直线\s*(\d+(?:\.\d+)?)\s*公里""").find(seed.zone)
            val farFromLandmark = (distMatch?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0) > 6.5
            val matchesArea = if (areaTokens.isEmpty()) {
                true
            } else {
                (!farFromLandmark && areaTokens.any { at ->
                    val stripped = at.replace(cityName, "")
                    hay.contains(at) || (stripped.length >= 2 && hay.contains(stripped))
                }) || areaTokens.any { at ->
                    val stripped = at.replace(cityName, "")
                    nameAddrHay.contains(at) || (stripped.length >= 2 && nameAddrHay.contains(stripped))
                }
            }
            val hasKing = seed.hasKingBed || "大床" in seed.sellingPoint
            val hasTwin = seed.hasTwinBed || "双床" in seed.sellingPoint
            val matchesBed = when {
                wantKing -> hasKing
                wantTwin -> hasTwin
                else -> true
            }
            val hardOverBudget = maxPrice != null && pVal != null && pVal > maxOf(maxPrice * 1.25, maxPrice + 45.0)

            val fact = CtripHotelFact(
                hotelId = seed.hotelId,
                cityId = cityId,
                name = seed.name,
                brand = inferHotelBrand(seed.name),
                star = seed.star,
                rating = seed.rating,
                reviewCount = seed.reviewCount,
                price = seed.price,
                currency = "CNY",
                bookable = seed.price != null,
                withinBudget = withinBudget,
                budgetDeltaCny = budgetDelta,
                openYear = openYr,
                renovationYear = renoYr,
                latestUpgradeYear = upYr,
                yearLabel = yearLabel,
                meetsYearRequirement = meetsYear,
                matchesPreferredBrand = if (brandMatchTokens.isNotEmpty()) matchesBrand else null,
                matchesAreaHint = if (areaTokens.isNotEmpty()) matchesArea else null,
                zone = seed.zone,
                address = seed.address,
                sellingPoint = seed.sellingPoint,
                longitude = seed.longitude,
                latitude = seed.latitude,
                facilities = seed.facilities.take(8),
                hasKingBed = hasKing,
                hasTwinBed = hasTwin
            )
            val bRank = when {
                withinBudget == true -> 1
                budgetDelta != null && budgetDelta <= 25.0 -> 0
                else -> -1
            }
            val yRank = when (meetsYear) {
                true -> 1
                null -> 0
                false -> -1
            }
            RankedHotel(
                fact = fact,
                hardOverBudget = hardOverBudget,
                areaMatchScore = if (matchesArea) 1 else 0,
                budgetRank = bRank,
                yearRank = yRank,
                brandRank = if (matchesBrand) 1 else 0,
                bedRank = if (matchesBed) 1 else 0,
                priceNeg = -(pVal ?: 9999.0),
                ratingScore = seed.rating ?: 0.0
            )
        }.sortedWith(
            compareByDescending<RankedHotel> { if (it.hardOverBudget) 0 else 1 }
                .thenByDescending { it.areaMatchScore }
                .thenByDescending { it.budgetRank }
                .thenByDescending { it.yearRank }
                .thenByDescending { it.brandRank }
                .thenByDescending { it.bedRank }
                .thenByDescending { it.priceNeg }
                .thenByDescending { it.ratingScore }
        )

        val inRange = ranked.filterNot { it.hardOverBudget }
        val finalList = (if (inRange.size >= 3) inRange else ranked).take(boundedLimit).map { it.fact }

        return JSONObject().apply {
            put("status", "ok")
            put("source", "ctrip")
            put("resolved_city", JSONObject().apply {
                put("city_id", resolvedCity.cityId)
                put("country_id", resolvedCity.countryId)
                put("name", resolvedCity.name)
            })
            put("check_in", ci)
            put("check_out", co)
            put("expanded_brands", JSONArray(expandedSubbrands))
            put("count", finalList.size)
            put("total_candidates_evaluated", mergedSeeds.size)
            put("hotels", JSONArray().apply { finalList.forEach { put(it.toJson()) } })
        }
    }

    suspend fun getHotelDetail(
        hotelId: String,
        city: String = "",
        cityId: Int? = null,
        checkIn: String = "明天",
        checkOut: String? = null
    ): JSONObject {
        val hid = hotelId.trim()
        if (hid.isEmpty()) {
            throw CtripApiException(ToolErrorCode.INVALID_ARGUMENTS, "hotel_id 不能为空", ToolStatus.ERROR)
        }
        val (ci, co) = resolveHotelDates(checkIn, checkOut)
        val resolvedCid = cityId ?: if (city.isNotBlank()) {
            runCatching { resolveCity(city).cityId }.getOrDefault(2)
        } else {
            2
        }

        val detailUrl = "${hkTripBaseUrl.trimEnd('/')}/hotels/detail/?cityId=$resolvedCid&hotelId=${URLEncoder.encode(hid, "UTF-8")}&checkIn=$ci&checkOut=$co&curr=CNY"
        val (detailCode, detailHtml) = try {
            httpGetText(detailUrl, mobile = false)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            throw CtripApiException(
                ToolErrorCode.CTRIP_DETAIL_UNAVAILABLE,
                "hk.trip.com 详情页当前不可达（${e.javaClass.simpleName}），酒店列表基础信息仍可用"
            )
        }

        checkRiskControl(detailCode, detailHtml, sourceLabel = "hk.trip.com 酒店详情")
        if (detailCode !in 200..299) {
            throw CtripApiException(
                ToolErrorCode.CTRIP_DETAIL_UNAVAILABLE,
                "hk.trip.com 详情页返回 HTTP $detailCode，酒店列表基础信息仍可用"
            )
        }

        val rscDetail = extractRscStream(detailHtml)
        if (rscDetail.isBlank()) {
            throw CtripApiException(
                ToolErrorCode.CTRIP_DETAIL_UNAVAILABLE,
                "hk.trip.com 详情页未返回可解析的 RSC 数据，酒店列表基础信息仍可用"
            )
        }

        var openYear: Int? = Regex("\"openYear\"\\s*:\\s*\"([^\"]*)\"").find(rscDetail)?.groupValues?.get(1)?.let { parseYear(it) }
        var renovationYear: Int? = Regex("\"fitmentYear\"\\s*:\\s*\"([^\"]*)\"").find(rscDetail)?.groupValues?.get(1)?.let { parseYear(it) }
        var nameZh = Regex("\"hotelName\"\\s*:\\s*\"([^\"]+)\"").find(rscDetail)?.groupValues?.get(1)?.let { toSimplifiedZh(it) }.orEmpty()
        var address = Regex("\"address\"\\s*:\\s*\"([^\"]+)\"").find(rscDetail)?.groupValues?.get(1)?.let { toSimplifiedZh(it) }.orEmpty()
        var lat: Double? = null
        var lng: Double? = null
        Regex("\"lat\"\\s*:\\s*\"?([0-9.]+)\"?\\s*,\\s*\"lng\"\\s*:\\s*\"?([0-9.]+)\"?").find(rscDetail)?.let { m ->
            lat = asDouble(m.groupValues[1])
            lng = asDouble(m.groupValues[2])
        }

        val highlights = mutableListOf<String>()
        (decodeJsonAfterKey(rscDetail, "\"highlights\":") as? JSONObject)?.optJSONArray("list")?.let { hlArr ->
            for (i in 0 until hlArr.length()) {
                val hl = hlArr.optJSONObject(i) ?: continue
                val t = toSimplifiedZh(hl.optString("title"))
                val d = toSimplifiedZh(hl.optString("desc"))
                val combined = when {
                    t.isNotEmpty() && d.isNotEmpty() -> "$t（$d）"
                    t.isNotEmpty() -> t
                    d.isNotEmpty() -> d
                    else -> ""
                }
                if (combined.isNotEmpty()) highlights.add(combined)
            }
        }

        val roomListArr = decodeJsonAfterKey(rscDetail, "\"roomList\":") as? JSONArray
        val physMapObj = decodeJsonAfterKey(rscDetail, "\"physicRoomMap\":") as? JSONObject
        val seenRooms = HashSet<String>()
        val roomsDetailArr = JSONArray()
        val roomNames = mutableListOf<String>()
        var hasKing = false
        var hasTwin = false

        if (roomListArr != null) {
            for (i in 0 until roomListArr.length()) {
                val rm = roomListArr.optJSONObject(i) ?: continue
                val rid = rm.optString("id").trim()
                val rName = toSimplifiedZh(rm.optString("name"))
                if (rName.isEmpty() || rName in IGNORED_ROOM_NAMES || !seenRooms.add(rName)) continue
                val pEntry = if (rid.isNotEmpty()) physMapObj?.optJSONObject(rid) else null
                val bedCat = classifyBedCategory(rName)
                if (bedCat == "king") hasKing = true
                if (bedCat == "twin") hasTwin = true
                roomNames.add(rName)
                roomsDetailArr.put(
                    JSONObject().apply {
                        if (rid.isNotEmpty()) put("room_id", rid)
                        put("name", rName)
                        put("bed_category", bedCat)
                        put("max_guests", asInt(pEntry?.opt("person")) ?: 2)
                        asInt(rm.opt("commentCount"))?.let { put("review_mentions", it) }
                    }
                )
            }
        }
        if (roomsDetailArr.length() == 0 && physMapObj != null) {
            val keys = physMapObj.keys()
            var count = 0
            while (keys.hasNext() && count < 10) {
                val rid = keys.next()
                val pEntry = physMapObj.optJSONObject(rid) ?: continue
                val rName = toSimplifiedZh(pEntry.optString("name"))
                if (rName.isEmpty() || !seenRooms.add(rName)) continue
                val bedCat = classifyBedCategory(rName)
                if (bedCat == "king") hasKing = true
                if (bedCat == "twin") hasTwin = true
                roomNames.add(rName)
                roomsDetailArr.put(
                    JSONObject().apply {
                        put("room_id", rid)
                        put("name", rName)
                        put("bed_category", bedCat)
                        put("max_guests", asInt(pEntry.opt("person")) ?: 2)
                    }
                )
                count++
            }
        }

        val reviews = mutableListOf<JSONObject>()
        val reviewContents = mutableListOf<String>()
        val dimSums = HashMap<String, Double>()
        val dimCnts = HashMap<String, Int>()
        var rating5: Double? = null

        val commentArr = decodeJsonAfterKey(rscDetail, "\"commentList\":") as? JSONArray
        if (commentArr != null) {
            for (i in 0 until minOf(commentArr.length(), 12)) {
                val rev = commentArr.optJSONObject(i) ?: continue
                val content = toSimplifiedZh(rev.optString("content"))
                if (content.isEmpty()) continue
                reviewContents.add(content)
                val rInfo = rev.optJSONObject("ratingInfo") ?: JSONObject()
                val fullScale = asDouble(rInfo.opt("fullRating")) ?: 10.0
                val scaleDiv = if (fullScale >= 9.5) 2.0 else 1.0
                val rAll = asDouble(rInfo.opt("ratingAll")) ?: asDouble(rev.opt("rating"))
                val r5 = rAll?.let { round((it / scaleDiv) * 10.0) / 10.0 }
                listOf(
                    "ratingLocation" to "location",
                    "ratingFacility" to "facility",
                    "ratingService" to "service",
                    "ratingRoom" to "cleanliness"
                ).forEach { (srcKey, dstKey) ->
                    val dv = asDouble(rInfo.opt(srcKey))
                    if (dv != null) {
                        dimSums[dstKey] = (dimSums[dstKey] ?: 0.0) + (dv / scaleDiv)
                        dimCnts[dstKey] = (dimCnts[dstKey] ?: 0) + 1
                    }
                }
                val uInfo = rev.optJSONObject("userInfo") ?: JSONObject()
                reviews.add(
                    JSONObject().apply {
                        put("review_id", rev.optString("id").ifBlank { "rev_${i + 1}" })
                        put("author", toSimplifiedZh(uInfo.optString("nickName").ifBlank { "住客" }))
                        val stayDate = rev.optString("checkinDate").take(10)
                        if (stayDate.isNotEmpty()) put("stay_date", stayDate)
                        val rName = toSimplifiedZh(rev.optString("roomName"))
                        if (rName.isNotEmpty()) put("room_name", rName)
                        if (r5 != null) put("rating", r5)
                        put("content", content.take(320))
                    }
                )
            }
            val validRatings = reviews.mapNotNull { if (it.has("rating") && !it.isNull("rating")) it.optDouble("rating") else null }
            if (validRatings.isNotEmpty()) {
                rating5 = round((validRatings.average()) * 10.0) / 10.0
            }
        }

        val ratingBreakdown = JSONObject()
        dimSums.forEach { (k, sum) ->
            val cnt = dimCnts[k] ?: 0
            if (cnt > 0) ratingBreakdown.put(k, round((sum / cnt) * 100.0) / 100.0)
        }

        // Best-effort live price preview from hk.trip.com optionId=Hotel list card
        var price: Int? = null
        var star: Int? = null
        var reviewCount: Int? = null
        val pricedRoomsArr = JSONArray()
        runCatching {
            val ciSlash = ci.replace("-", "/")
            val coSlash = co.replace("-", "/")
            val listUrl = "${hkTripBaseUrl.trimEnd('/')}/hotels/list?city=$resolvedCid&checkin=$ciSlash&checkout=$coSlash&curr=CNY&optionId=${URLEncoder.encode(hid, "UTF-8")}&optionType=Hotel"
            val (lCode, lHtml) = httpGetText(listUrl, mobile = false)
            if (lCode in 200..299) {
                val rscL = extractRscStream(lHtml)
                val hArr = decodeJsonAfterKey(rscL, "\"hotelList\":") as? JSONArray
                if (hArr != null) {
                    for (i in 0 until hArr.length()) {
                        val h = hArr.optJSONObject(i) ?: continue
                        val hInfo = h.optJSONObject("hotelInfo") ?: continue
                        val sumId = hInfo.optJSONObject("summary")?.opt("hotelId")?.toString().orEmpty()
                        if (sumId != hid) continue
                        if (nameZh.isEmpty()) {
                            nameZh = toSimplifiedZh(hInfo.optJSONObject("nameInfo")?.optString("name").orEmpty())
                        }
                        if (star == null) star = asInt(hInfo.optJSONObject("hotelStar")?.opt("star"))
                        val cInfo = hInfo.optJSONObject("commentInfo")
                        if (rating5 == null) {
                            asDouble(cInfo?.opt("commentScore"))?.let { sc10 ->
                                rating5 = round((if (sc10 > 5.0) sc10 / 2.0 else sc10) * 10.0) / 10.0
                            }
                        }
                        if (reviewCount == null) reviewCount = asInt(cInfo?.opt("commenterNumber"))
                        val roomInfos = h.optJSONArray("roomInfo")
                        if (roomInfos != null) {
                            for (j in 0 until roomInfos.length()) {
                                val rm = roomInfos.optJSONObject(j) ?: continue
                                val rSum = rm.optJSONObject("summary") ?: JSONObject()
                                val pInfo = rm.optJSONObject("priceInfo") ?: JSONObject()
                                val rmPrice = asDouble(pInfo.opt("price")) ?: asDouble(pInfo.opt("displayPrice"))
                                val rmPriceInt = rmPrice?.roundToInt()
                                if (rmPriceInt != null && (price == null || rmPriceInt < price!!)) {
                                    price = rmPriceInt
                                }
                                val rTitle = toSimplifiedZh(rSum.optString("saleRoomName").ifBlank { rSum.optString("roomName") })
                                if ("大床" in rTitle) hasKing = true
                                if ("双床" in rTitle) hasTwin = true
                                if ((rTitle.isNotEmpty() || rmPriceInt != null) && pricedRoomsArr.length() < 4) {
                                    pricedRoomsArr.put(
                                        JSONObject().apply {
                                            put("room_name", rTitle.ifBlank { "标准客房" })
                                            if (rmPriceInt != null) put("price", rmPriceInt)
                                            put("currency", "CNY")
                                        }
                                    )
                                }
                            }
                        }
                        break
                    }
                }
            }
        }

        val (posSignals, negSignals) = extractReviewSignals(reviewContents)
        val yearLabel = buildYearLabel(openYear, renovationYear)

        return JSONObject().apply {
            put("status", "ok")
            put("source", "ctrip")
            put("hotel_id", hid)
            put("city_id", resolvedCid)
            put("name", nameZh)
            put("brand", inferHotelBrand(nameZh))
            if (star != null) put("star", star)
            if (rating5 != null) put("rating", rating5)
            put("rating_breakdown", ratingBreakdown)
            if (reviewCount != null) put("review_count", reviewCount)
            if (price != null) put("price", price)
            put("currency", "CNY")
            put("bookable", price != null)
            if (openYear != null) put("open_year", openYear)
            if (renovationYear != null) put("renovation_year", renovationYear)
            if (!yearLabel.isNullOrBlank()) put("year_label", yearLabel)
            put("address", address)
            if (lat != null) put("lat", lat)
            if (lng != null) put("lng", lng)
            put("has_king_bed", hasKing)
            put("has_twin_bed", hasTwin)
            put("room_types", JSONArray(roomNames.take(8)))
            put("rooms_detail", roomsDetailArr)
            put("priced_rooms_preview", pricedRoomsArr)
            put("highlights", JSONArray(highlights.take(5)))
            put("review_pros", JSONArray(posSignals))
            put("review_caveats", JSONArray(negSignals))
            put("review_snippets", JSONArray().apply { reviews.take(5).forEach { put(it) } })
        }
    }

    suspend fun probeConnectivity(): DiagnosticItem {
        return try {
            val resolved = resolveCity("上海")
            DiagnosticItem(
                id = "ctrip",
                title = "携程酒店检索",
                status = DiagnosticStatus.OK,
                message = "连通正常（上海 city_id=${resolved.cityId}）"
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: CtripApiException) {
            DiagnosticItem(
                id = "ctrip",
                title = "携程酒店检索",
                status = if (e.errorCode == ToolErrorCode.CTRIP_RISK_CONTROL) DiagnosticStatus.WARN else DiagnosticStatus.ERROR,
                message = e.userMessage
            )
        } catch (e: Exception) {
            DiagnosticItem(
                id = "ctrip",
                title = "携程酒店检索",
                status = DiagnosticStatus.ERROR,
                message = "携程探测失败：${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    internal data class HotelSeed(
        val hotelId: String,
        val name: String,
        val star: Int? = null,
        val rating: Double? = null,
        val reviewCount: Int? = null,
        val zone: String = "",
        val address: String = "",
        val sellingPoint: String = "",
        val openYear: Int? = null,
        val renovationYear: Int? = null,
        val facilities: List<String> = emptyList(),
        val longitude: Double? = null,
        val latitude: Double? = null,
        val price: Int? = null,
        val hasKingBed: Boolean = false,
        val hasTwinBed: Boolean = false
    )

    private suspend fun postHotelKeywords(
        keyword: String,
        checkIn: String = "",
        checkOut: String = ""
    ): JSONObject {
        val body = JSONObject().apply {
            put("queryInfo", JSONObject().apply {
                put("keyword", keyword)
                put("actionType", "destination")
            })
            put("head", JSONObject().apply {
                put("platform", "PC")
                put("cver", "0")
                put("cid", visitorId)
                put("bu", "HBU")
                put("group", "ctrip")
                put("aid", "")
                put("sid", "")
                put("ouid", "")
                put("locale", "zh-CN")
                put("region", "CN")
                put("timezone", "8")
                put("currency", "CNY")
                put("pageId", "10650171190")
                put("vid", visitorId)
                put("guid", "")
                put("isSSR", false)
                put("extension", JSONArray().apply {
                    put(JSONObject().put("name", "cityId").put("value", ""))
                    put(JSONObject().put("name", "checkIn").put("value", checkIn))
                    put(JSONObject().put("name", "checkOut").put("value", checkOut))
                })
            })
        }
        val url = "${mCtripBaseUrl.trimEnd('/')}/restapi/soa2/34951/getHotelKeywords"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Origin", "https://hotels.ctrip.com")
            .header("Referer", "https://hotels.ctrip.com/")
            .tag(CTRIP_CALL_TAG)
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val (code, text) = try {
            awaitOkHttp(httpClient.newCall(req))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            throw CtripApiException(ToolErrorCode.NETWORK_UNREACHABLE, "携程关键词接口网络不可达：${e.javaClass.simpleName}")
        }
        checkRiskControl(code, text, sourceLabel = "携程关键词接口")
        if (code !in 200..299) {
            throw CtripApiException(ToolErrorCode.CTRIP_UPSTREAM_ERROR, "携程关键词接口返回 HTTP $code")
        }
        return runCatching { JSONObject(text) }.getOrElse {
            throw CtripApiException(ToolErrorCode.CTRIP_UPSTREAM_ERROR, "携程关键词接口返回非 JSON 响应")
        }
    }

    private suspend fun recallFromKeywordApi(
        cityName: String,
        queries: List<String>,
        checkIn: String,
        checkOut: String
    ): Map<String, HotelSeed> = coroutineScope {
        val cleanCity = if (cityName.endsWith("市") && cityName.length > 2) cityName.dropLast(1) else cityName
        val sem = Semaphore(4)
        val lists = queries.map { q ->
            async {
                sem.withPermit {
                    runCatching {
                        val payload = postHotelKeywords(q, checkIn = checkIn, checkOut = checkOut)
                        val kws = payload.optJSONObject("data")
                            ?.optJSONObject("mainKeywordList")
                            ?.optJSONArray("keywords") ?: return@runCatching emptyList<HotelSeed>()
                        val out = mutableListOf<HotelSeed>()
                        for (i in 0 until kws.length()) {
                            val entry = kws.optJSONObject(i) ?: continue
                            val kci = entry.optJSONObject("keyword")?.optJSONObject("keywordContentInfo") ?: continue
                            val typeName = kci.optString("typeName")
                            val kwType = asInt(kci.opt("keywordType"))
                            if (typeName != "酒店" && kwType != 64) continue
                            val hid = kci.optString("keywordId").ifBlank { kci.optString("keywordCode") }.trim()
                            if (hid.isEmpty() || !hid.all { it.isDigit() } || hid == "0") continue
                            val dispTexts = mutableListOf<String>()
                            val dispArr = kci.optJSONArray("displayTexts")
                            if (dispArr != null) {
                                for (j in 0 until dispArr.length()) {
                                    val valStr = dispArr.optJSONObject(j)?.optString("value").orEmpty()
                                    if (valStr.isNotEmpty()) dispTexts.add(valStr)
                                }
                            }
                            val metaLine = dispTexts.drop(1).joinToString(" / ")
                            val rawName = kci.optString("keyword").ifBlank { dispTexts.firstOrNull().orEmpty() }
                            if (cleanCity.isNotEmpty() && cleanCity !in metaLine && cleanCity !in rawName) continue
                            val scoreMatch = Regex("""([0-4]\.\d|5\.0)\s*分""").find(metaLine)
                            val rating5 = scoreMatch?.groupValues?.get(1)?.toDoubleOrNull()
                            val zoneParts = metaLine.split("/").map { it.trim() }
                                .filter { it.isNotEmpty() && "分" !in it && "中国" !in it }
                            val zone = zoneParts.lastOrNull().orEmpty()
                            val coord0 = kci.optJSONArray("coordinateItemList")?.optJSONObject(0)
                            out.add(
                                HotelSeed(
                                    hotelId = hid,
                                    name = toSimplifiedZh(rawName),
                                    rating = rating5,
                                    zone = toSimplifiedZh(zone),
                                    longitude = asDouble(coord0?.opt("longitude")),
                                    latitude = asDouble(coord0?.opt("latitude"))
                                )
                            )
                        }
                        out
                    }.getOrElse { exc ->
                        if (exc is CancellationException) throw exc
                        if (exc is CtripApiException && exc.errorCode == ToolErrorCode.CTRIP_RISK_CONTROL) throw exc
                        emptyList()
                    }
                }
            }
        }.awaitAll()

        val merged = LinkedHashMap<String, HotelSeed>()
        lists.flatten().forEach { seed ->
            merged.putIfAbsent(seed.hotelId, seed)
        }
        merged
    }

    private suspend fun recallFromH5ListBatch(
        cityId: Int,
        checkIn: String,
        checkOut: String,
        keywords: List<String>
    ): Map<String, HotelSeed> = coroutineScope {
        val sem = Semaphore(3)
        val maps = keywords.map { kw ->
            async {
                sem.withPermit {
                    recallFromH5List(cityId, checkIn, checkOut, kw)
                }
            }
        }.awaitAll()
        val merged = LinkedHashMap<String, HotelSeed>()
        maps.forEach { m ->
            m.forEach { (k, v) -> merged.putIfAbsent(k, v) }
        }
        merged
    }

    private suspend fun recallFromH5List(
        cityId: Int,
        checkIn: String,
        checkOut: String,
        keyword: String
    ): Map<String, HotelSeed> {
        val sb = StringBuilder("${mCtripBaseUrl.trimEnd('/')}/webapp/hotels/list?city=$cityId&checkin=$checkIn&checkout=$checkOut")
        if (keyword.isNotBlank()) {
            sb.append("&keyword=").append(URLEncoder.encode(keyword.trim(), "UTF-8"))
        }
        val (code, html) = try {
            httpGetText(sb.toString(), mobile = true)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            return emptyMap()
        }
        checkRiskControl(code, html, sourceLabel = "携程 H5 酒店列表")
        if (code !in 200..299) return emptyMap()
        return parseH5NextDataHotels(html)
    }

    internal fun parseH5NextDataHotels(html: String): Map<String, HotelSeed> {
        val out = LinkedHashMap<String, HotelSeed>()
        val match = NEXT_DATA_REGEX.find(html) ?: return out
        val nd = runCatching { JSONObject(match.groupValues[1]) }.getOrNull() ?: return out
        val cards = nd.optJSONObject("props")
            ?.optJSONObject("pageProps")
            ?.optJSONObject("initialState")
            ?.optJSONObject("ssrVM")
            ?.optJSONObject("listStatus")
            ?.optJSONArray("normalHotelCardList")
            ?: return out

        for (i in 0 until cards.length()) {
            val card = cards.optJSONObject(i) ?: continue
            val baseInfo = card.optJSONObject("baseInfo") ?: JSONObject()
            if (baseInfo.optBoolean("isAdHotel", false)) continue
            val hid = baseInfo.opt("hotelId")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                ?: baseInfo.opt("masterHotelId")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                ?: continue
            val ui = card.optJSONObject("baseUIInfo") ?: JSONObject()
            val name = toSimplifiedZh(ui.optJSONObject("name")?.optString("hotelName").orEmpty())
            if (name.isEmpty()) continue
            val star = asInt(ui.optJSONObject("hotelStar")?.opt("star"))
            val comm = ui.optJSONObject("commentInfo") ?: JSONObject()
            val rating5 = asDouble(comm.opt("score"))
            val revCnt = asInt(comm.opt("commentCountDesc"))
            val distPos = ui.optJSONObject("distanceAndPosition")?.optString("distanceAndPosition").orEmpty()
            val sellPt = ui.optJSONObject("oneSentenceSellPoint")?.optString("sellingPointSentence").orEmpty()

            val dHead = card.optJSONObject("detailInfo")?.optJSONObject("detailHeadInfo") ?: JSONObject()
            val hBase = dHead.optJSONObject("hotelBaseInfo") ?: JSONObject()
            val openYrRaw = hBase.optString("openYear")
            val openYr = if ("装修" !in openYrRaw) parseYear(openYrRaw) else null
            val renoYr = if ("装修" in openYrRaw) parseYear(openYrRaw) else null
            val addr = toSimplifiedZh(dHead.optJSONObject("hotelPositionInfo")?.optString("address").orEmpty())
            val facs = mutableListOf<String>()
            val facArr = dHead.optJSONObject("hotelFacilityBelt")?.optJSONArray("facilityList")
            if (facArr != null) {
                for (j in 0 until facArr.length()) {
                    val desc = toSimplifiedZh(facArr.optJSONObject(j)?.optString("facilityDesc").orEmpty())
                    if (desc.isNotEmpty()) facs.add(desc)
                }
            }

            var lng: Double? = null
            var lat: Double? = null
            val coordList = baseInfo.optJSONObject("hotelCoordinate")?.optJSONArray("coordinateList")
            if (coordList != null) {
                for (j in 0 until coordList.length()) {
                    val cItem = coordList.optJSONObject(j) ?: continue
                    if (asInt(cItem.opt("coordinateType")) == 2) {
                        lng = asDouble(cItem.opt("longitude"))
                        lat = asDouble(cItem.opt("latitude"))
                        break
                    }
                }
            }
            val priceVal = asDouble(card.optJSONObject("priceInfo")?.opt("price"))?.roundToInt()

            out[hid] = HotelSeed(
                hotelId = hid,
                name = name,
                star = star,
                rating = rating5,
                reviewCount = revCnt,
                zone = toSimplifiedZh(distPos),
                address = addr,
                sellingPoint = toSimplifiedZh(sellPt),
                openYear = openYr,
                renovationYear = renoYr,
                facilities = facs.take(8),
                longitude = lng,
                latitude = lat,
                price = priceVal
            )
        }
        return out
    }

    private fun checkRiskControl(httpCode: Int, body: String, sourceLabel: String) {
        if (httpCode == 432) {
            throw CtripApiException(
                ToolErrorCode.CTRIP_RISK_CONTROL,
                "$sourceLabel 触发携程风控（HTTP 432），已跳过酒店抓取"
            )
        }
        val low = body.take(4096).lowercase(Locale.US)
        if ("\"showauthcode\":true" in low || "\"showauthcode\": true" in low || "whaleguard" in low) {
            throw CtripApiException(
                ToolErrorCode.CTRIP_RISK_CONTROL,
                "$sourceLabel 触发携程人机验证风控，已跳过酒店抓取"
            )
        }
    }

    private suspend fun httpGetText(url: String, mobile: Boolean): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", if (mobile) MOBILE_UA else DESKTOP_UA)
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .tag(CTRIP_CALL_TAG)
            .get()
            .build()
        return awaitOkHttp(httpClient.newCall(req))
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
        const val DEFAULT_M_CTRIP_BASE_URL = "https://m.ctrip.com"
        const val DEFAULT_HK_TRIP_BASE_URL = "https://hk.trip.com"
        private const val CTRIP_CALL_TAG = "ctrip_client_call"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val MOBILE_UA =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"

        private val NEXT_DATA_REGEX = Regex("""<script[^>]*id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
        private const val RSC_PUSH_PREFIX = "self.__next_f.push([1,\""
        private val IGNORED_ROOM_NAMES = setOf("所有房型", "All Room Types", "其他", "Other")

        private val BRAND_GROUP_EXPANSIONS: List<Triple<List<String>, String, List<String>>> = listOf(
            Triple(
                listOf("华住", "华住会", "huazhu"),
                "华住会",
                listOf("汉庭", "全季", "你好酒店", "海友", "桔子", "星程", "漫心")
            ),
            Triple(
                listOf("如家", "首旅", "首旅如家", "homeinn"),
                "首旅如家",
                listOf("如家", "如家精选", "如家商旅", "派柏")
            ),
            Triple(
                listOf("锦江", "jinjiang"),
                "锦江",
                listOf("锦江之星", "维也纳", "丽枫", "白玉兰", "7天", "锦江都城")
            ),
            Triple(
                listOf("亚朵", "atour"),
                "亚朵",
                listOf("亚朵", "轻居")
            ),
            Triple(
                listOf("格林", "格林豪泰", "greentree"),
                "格林酒店",
                listOf("格林豪泰", "格美", "格雅", "贝壳")
            )
        )

        private val SUBBRAND_TO_GROUP: LinkedHashMap<String, String> = linkedMapOf(
            "汉庭" to "华住会·汉庭",
            "全季" to "华住会·全季",
            "你好" to "华住会·你好",
            "海友" to "华住会·海友",
            "桔子" to "华住会·桔子",
            "星程" to "华住会·星程",
            "漫心" to "华住会·漫心",
            "禧玥" to "华住会·禧玥",
            "城际" to "华住会·城际",
            "如家精选" to "首旅如家·如家精选",
            "如家商旅" to "首旅如家·如家商旅",
            "如家·neo" to "首旅如家·如家neo",
            "派柏" to "首旅如家·派柏云",
            "如家" to "首旅如家·如家",
            "莫泰" to "首旅如家·莫泰",
            "锦江都城" to "锦江·锦江都城",
            "锦江之星" to "锦江·锦江之星",
            "维也纳" to "锦江·维也纳",
            "丽枫" to "锦江·丽枫",
            "白玉兰" to "锦江·白玉兰",
            "7天" to "锦江·7天",
            "亚朵" to "亚朵集团·亚朵",
            "轻居" to "亚朵集团·轻居",
            "格林豪泰" to "格林·格林豪泰",
            "智选假日" to "洲际·智选假日",
            "希尔顿欢朋" to "希尔顿欢朋"
        )

        private const val TRAD_CHARS =
            "雙高級豪華房間標準商務親無窗內樓層號區東門車鐵場館價錢優惠環境衞生乾淨隔音點評條則優缺點開業裝修設施服務態熱推薦總體體驗棟花園廣場風電視機網線空調熱水壺免費停車場洗衣服早餐廳湯麪餛飩蟹黃包點心漢華錦麗萬賓亞際國衛"
        private const val SIMP_CHARS =
            "双高级豪华房间标准商务亲无窗内楼层号区东门车铁场馆价钱优惠环境卫生干净隔音点评条则优缺点开业装修设施服务态热推荐总体体验栋花园广场风电视机网线空调热水壶免费停车场洗衣服早餐厅汤面馄饨蟹黄包点心汉华锦丽万宾亚际国卫"

        private val TRAD_MAP: Map<Char, Char> = TRAD_CHARS.zip(SIMP_CHARS).toMap()

        private val POSITIVE_REVIEW_CUES: List<Pair<String, List<String>>> = listOf(
            "位置优越出行方便" to listOf("位置好", "地理位置", "出行方便", "交通便利", "走路都能到", "步行可达", "走到老街"),
            "全新/新装修设施新" to listOf("很新", "新开业", "新装修", "智能客控", "投屏", "机器人"),
            "干净卫生整洁" to listOf("干净", "整洁", "卫生间干湿分离", "一尘不染"),
            "安静好眠" to listOf("安静", "隔音好", "床垫舒服", "睡得很好"),
            "免费停车便利" to listOf("免费停车", "有停车场", "停车方便", "停车位不要钱"),
            "周边美食早餐丰富" to listOf("早餐丰富", "边上就有早餐", "早茶", "楼下吃", "好吃"),
            "高性价比" to listOf("性价比高", "性价比很高", "实惠", "物超所值", "价格便宜")
        )

        private val NEGATIVE_REVIEW_CUES: List<Pair<String, List<String>>> = listOf(
            "隔音欠佳" to listOf("隔音差", "隔音不好", "隔音一般", "隔音真的有点", "有点吵", "噪音", "听得清", "穿透力"),
            "新装修气味提醒" to listOf("有味道", "装修味", "甲醛", "异味", "味道有点大"),
            "房间面积偏小" to listOf("房间较小", "房间偏小", "面积小", "有点小", "比较局促", "转身"),
            "无窗/内窗提醒" to listOf("无窗", "内窗", "暗窗", "通风一般"),
            "设施偏旧" to listOf("设施老旧", "装修老", "有些旧", "年代感"),
            "停车不便" to listOf("停车不方便", "车位少", "车位紧张", "不好停车")
        )

        private val WEEKDAY_CN_MAP = mapOf(
            "一" to 1, "1" to 1,
            "二" to 2, "2" to 2,
            "三" to 3, "3" to 3,
            "四" to 4, "4" to 4,
            "五" to 5, "5" to 5,
            "六" to 6, "6" to 6,
            "日" to 7, "天" to 7, "7" to 7
        )

        fun toSimplifiedZh(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            val trimmed = raw.trim()
            val sb = StringBuilder(trimmed.length)
            for (ch in trimmed) {
                sb.append(TRAD_MAP[ch] ?: ch)
            }
            return sb.toString()
        }

        fun inferHotelBrand(hotelName: String): String {
            val clean = toSimplifiedZh(hotelName)
            for ((token, label) in SUBBRAND_TO_GROUP) {
                if (token in clean) return label
            }
            return ""
        }

        fun expandBrandTerms(rawBrands: List<String>, keyword: String = ""): Pair<List<String>, List<String>> {
            val inputs = mutableListOf<String>()
            for (b in rawBrands) {
                if (b.isNotBlank()) {
                    inputs.addAll(b.trim().split(Regex("""[\s,/、|｜+]+""")))
                }
            }
            if (keyword.isNotBlank()) {
                val lowKw = keyword.lowercase(Locale.US)
                for ((triggers, _, _) in BRAND_GROUP_EXPANSIONS) {
                    for (trig in triggers) {
                        if (trig in lowKw) inputs.add(trig)
                    }
                }
                for (sub in SUBBRAND_TO_GROUP.keys) {
                    if (sub in keyword) inputs.add(sub)
                }
            }

            val buckets = mutableListOf<List<String>>()
            val matchTokens = mutableListOf<String>()
            for (rawTok in inputs) {
                val tok = rawTok.trim()
                if (tok.isEmpty()) continue
                val low = tok.lowercase(Locale.US)
                var matchedGroup = false
                for ((triggers, _, expanded) in BRAND_GROUP_EXPANSIONS) {
                    if (low in triggers || triggers.any { it in low }) {
                        matchedGroup = true
                        buckets.add(expanded)
                        for (sub in expanded) {
                            val shortTok = sub.replace("酒店", "")
                            if (shortTok !in matchTokens) matchTokens.add(shortTok)
                        }
                    }
                }
                if (!matchedGroup) {
                    buckets.add(listOf(tok))
                    val shortTok = tok.replace("酒店", "")
                    if (shortTok.isNotEmpty() && shortTok !in matchTokens) matchTokens.add(shortTok)
                }
            }

            val subbrands = mutableListOf<String>()
            val maxLen = buckets.maxOfOrNull { it.size } ?: 0
            for (idx in 0 until maxLen) {
                for (b in buckets) {
                    if (idx < b.size && b[idx] !in subbrands) {
                        subbrands.add(b[idx])
                    }
                }
            }
            return subbrands to matchTokens
        }

        fun stripBrandTokensFromKeyword(keyword: String): String {
            if (keyword.isBlank()) return ""
            val allBrandWords = HashSet<String>().apply {
                BRAND_GROUP_EXPANSIONS.forEach { (trigs, _, _) -> addAll(trigs) }
                SUBBRAND_TO_GROUP.keys.forEach {
                    add(it.lowercase(Locale.US))
                    add(it.replace("酒店", "").lowercase(Locale.US))
                }
                add("酒店")
                add("连锁")
                add("宾馆")
            }
            return keyword.trim()
                .split(Regex("""[\s,/、|｜+]+"""))
                .map { it.trim() }
                .filter { it.isNotEmpty() && it.lowercase(Locale.US) !in allBrandWords }
                .joinToString(" ")
        }

        fun extractRscStream(html: String): String {
            val chunks = mutableListOf<String>()
            var searchFrom = 0
            while (searchFrom < html.length) {
                val startMarker = html.indexOf(RSC_PUSH_PREFIX, searchFrom)
                if (startMarker < 0) break
                val strStart = startMarker + RSC_PUSH_PREFIX.length
                var idx = strStart
                var escaped = false
                var strEnd = -1
                while (idx < html.length) {
                    val c = html[idx]
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '"') {
                        strEnd = idx
                        break
                    }
                    idx++
                }
                if (strEnd < 0) break
                val rawStr = html.substring(strStart, strEnd)
                searchFrom = strEnd + 1
                if (rawStr.isEmpty()) continue
                runCatching {
                    val decoded = JSONArray("[\"$rawStr\"]").getString(0)
                    chunks.add(decoded)
                }
            }
            return chunks.joinToString("\n")
        }

        /**
         * Decodes the first balanced JSON object or array immediately following `keyPrefix`.
         */
        fun decodeJsonAfterKey(blob: String, keyPrefix: String): Any? {
            val pos = blob.indexOf(keyPrefix)
            if (pos < 0) return null
            var idx = pos + keyPrefix.length
            while (idx < blob.length && blob[idx].isWhitespace()) idx++
            if (idx >= blob.length) return null
            val openChar = blob[idx]
            val closeChar = when (openChar) {
                '{' -> '}'
                '[' -> ']'
                else -> return null
            }
            var depth = 0
            var inString = false
            var escaped = false
            var endIdx = -1
            for (i in idx until blob.length) {
                val c = blob[i]
                if (inString) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '"') {
                        inString = false
                    }
                } else {
                    when (c) {
                        '"' -> inString = true
                        openChar -> depth++
                        closeChar -> {
                            depth--
                            if (depth == 0) {
                                endIdx = i + 1
                                break
                            }
                        }
                    }
                }
            }
            if (endIdx <= idx) return null
            val snippet = blob.substring(idx, endIdx)
            return runCatching {
                if (openChar == '{') JSONObject(snippet) else JSONArray(snippet)
            }.getOrNull()
        }

        fun extractReviewSignals(reviewContents: List<String>): Pair<List<String>, List<String>> {
            val fullText = reviewContents.joinToString("\n")
            val pos = mutableListOf<String>()
            val neg = mutableListOf<String>()
            for ((label, cues) in POSITIVE_REVIEW_CUES) {
                if (cues.any { it in fullText } && label !in pos) pos.add(label)
            }
            for ((label, cues) in NEGATIVE_REVIEW_CUES) {
                if (cues.any { it in fullText } && label !in neg) neg.add(label)
            }
            return pos.take(5) to neg.take(4)
        }

        fun normalizeDate(raw: String, today: LocalDate): String {
            val text = raw.trim().replace("/", "-")
            if (text in setOf("今天", "今日", "今晚", "今夜")) return today.toString()
            if (text in setOf("明天", "明日", "明晚")) return today.plusDays(1).toString()
            if (text in setOf("后天", "后日")) return today.plusDays(2).toString()
            if (text == "大后天") return today.plusDays(3).toString()

            Regex("""(\d+)\s*天后""").matchEntire(text)?.let { m ->
                return today.plusDays(m.groupValues[1].toLong()).toString()
            }
            Regex("""(本周|这周|下周|本星期|这星期|下星期|本礼拜|这礼拜|下礼拜|周|星期|礼拜)([一二三四五六日天1-7])""")
                .matchEntire(text)?.let { m ->
                    val prefix = m.groupValues[1]
                    val targetWd = WEEKDAY_CN_MAP[m.groupValues[2]] ?: 1
                    val curWd = today.dayOfWeek.value // 1=Mon..7=Sun
                    val daysAhead = if (prefix.startsWith("下")) {
                        (7 - curWd) + targetWd
                    } else {
                        val diff = targetWd - curWd
                        if (diff < 0) diff + 7 else diff
                    }
                    return today.plusDays(daysAhead.toLong()).toString()
                }
            Regex("""(\d{1,2})月(\d{1,2})[日号]?""").matchEntire(text)?.let { m ->
                val month = m.groupValues[1].toInt().coerceIn(1, 12)
                val day = m.groupValues[2].toInt().coerceIn(1, 31)
                var candidate = runCatching { LocalDate.of(today.year, month, day) }.getOrNull()
                if (candidate != null) {
                    if (candidate.isBefore(today)) candidate = candidate.plusYears(1)
                    return candidate.toString()
                }
            }
            return runCatching { LocalDate.parse(text).toString() }.getOrElse {
                today.plusDays(1).toString()
            }
        }

        private fun classifyBedCategory(roomName: String): String = when {
            listOf("大床", "特大床", "超大床", "King", "Queen").any { roomName.contains(it, ignoreCase = true) } -> "king"
            listOf("双床", "标间", "两张床", "Twin", "2 Double").any { roomName.contains(it, ignoreCase = true) } -> "twin"
            else -> "family_or_other"
        }

        private fun buildYearLabel(openYear: Int?, renovationYear: Int?): String? = when {
            openYear != null && renovationYear != null && renovationYear > openYear ->
                "${openYear}年开业 · ${renovationYear}年装修"
            renovationYear != null && openYear == null -> "${renovationYear}年装修"
            openYear != null -> "${openYear}年开业"
            else -> null
        }

        private fun parseYear(raw: String?): Int? {
            if (raw.isNullOrBlank()) return null
            val m = Regex("""(19\d{2}|20\d{2})""").find(raw) ?: return null
            val yr = m.groupValues[1].toIntOrNull() ?: return null
            return if (yr in 1980..2035) yr else null
        }

        private fun asDouble(value: Any?): Double? {
            if (value == null || value == JSONObject.NULL || value is Boolean) return null
            if (value is Number) {
                val d = value.toDouble()
                return if (!d.isNaN() && !d.isInfinite()) d else null
            }
            val cleaned = value.toString().replace(Regex("""[^\d.-]"""), "")
            if (cleaned.isEmpty() || cleaned in setOf("-", ".", "-.")) return null
            return cleaned.toDoubleOrNull()
        }

        private fun asInt(value: Any?): Int? = asDouble(value)?.roundToInt()

        fun buildDefaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(14, TimeUnit.SECONDS)
                .writeTimeout(6, TimeUnit.SECONDS)
                .build()
        }
    }
}
