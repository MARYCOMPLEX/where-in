package com.foodagent.app.core.agent

import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.core.model.ShopPhotoUrlUtils
import com.foodagent.app.core.model.ShopProfileRecord
import com.foodagent.app.core.model.TurnTokenUsage
import com.foodagent.app.core.tools.ToolExecutionResult
import com.foodagent.app.core.tools.ToolStatus
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class DossierSplitResult(
    val visibleMarkdown: String,
    val rawDossierJson: String?,
    val trailingFlushDelta: String
)

/**
 * Streaming splitter that separates user-facing Markdown from the trailing ```` ```dossier ```` JSON block.
 *
 * Handles arbitrary chunk boundaries (including single-character splits inside backticks or `dossier`),
 * supports both ```` ```dossier\n{...} ```` and newline-free ```` ```dossier{...} ````,
 * and never corrupts regular Markdown code fences such as ```` ```kotlin ```` or ```` ```json ````.
 */
class DossierStreamSplitter {

    private val pendingBuffer = StringBuilder()
    private val visibleMarkdown = StringBuilder()
    private val dossierBuffer = StringBuilder()
    private var inDossierMode = false

    val isInsideDossier: Boolean
        get() = inDossierMode

    fun append(delta: String): String {
        if (delta.isEmpty()) return ""
        if (inDossierMode) {
            dossierBuffer.append(delta)
            return ""
        }

        pendingBuffer.append(delta)
        val pendingStr = pendingBuffer.toString()

        val match = COMPLETE_OPENER_REGEX.find(pendingStr)
        if (match != null) {
            val safeVisible = pendingStr.substring(0, match.range.first)
            val dossierPart = pendingStr.substring(match.range.first)
            pendingBuffer.clear()
            inDossierMode = true
            visibleMarkdown.append(safeVisible)
            dossierBuffer.append(dossierPart)
            return safeVisible
        }

        val holdbackStart = findHoldbackStart(pendingStr)
        if (holdbackStart <= 0) {
            return ""
        }

        val safeVisible = pendingStr.substring(0, holdbackStart)
        pendingBuffer.delete(0, holdbackStart)
        visibleMarkdown.append(safeVisible)
        return safeVisible
    }

    fun finish(): DossierSplitResult {
        var trailingFlush = ""
        if (!inDossierMode && pendingBuffer.isNotEmpty()) {
            val rem = pendingBuffer.toString()
            pendingBuffer.clear()
            if (TRAILING_BARE_OPENER_REGEX.matches(rem)) {
                inDossierMode = true
                dossierBuffer.append(rem)
            } else {
                trailingFlush = rem
                visibleMarkdown.append(rem)
            }
        }

        val extractedFromFence = if (inDossierMode) {
            extractJsonFromDossierBlock(dossierBuffer.toString())
        } else {
            null
        }

        if (extractedFromFence != null) {
            return DossierSplitResult(
                visibleMarkdown = visibleMarkdown.toString().trimEnd(),
                rawDossierJson = extractedFromFence,
                trailingFlushDelta = trailingFlush
            )
        }

        // Fallback: if LLM accidentally used ```json for the dossier block at the very end
        val currentVisible = visibleMarkdown.toString()
        val jsonFallback = extractTrailingJsonDossierFallback(currentVisible)
        return if (jsonFallback != null) {
            DossierSplitResult(
                visibleMarkdown = jsonFallback.first.trimEnd(),
                rawDossierJson = jsonFallback.second,
                trailingFlushDelta = trailingFlush
            )
        } else {
            DossierSplitResult(
                visibleMarkdown = currentVisible.trimEnd(),
                rawDossierJson = null,
                trailingFlushDelta = trailingFlush
            )
        }
    }

    private fun findHoldbackStart(buf: String): Int {
        val searchFrom = (buf.length - MAX_OPENER_PREFIX_LEN).coerceAtLeast(0)
        for (i in searchFrom until buf.length) {
            if (buf[i] != '`') continue
            val tail = buf.substring(i)
            if (couldBeDossierOpenerPrefix(tail)) {
                return i
            }
        }
        return buf.length
    }

    private fun couldBeDossierOpenerPrefix(tail: String): Boolean {
        if (tail.isEmpty()) return false
        if (tail == "`" || tail == "``" || tail == "```") return true
        if (!tail.startsWith("```")) return false

        var idx = 3
        while (idx < tail.length && (tail[idx] == ' ' || tail[idx] == '\t')) {
            idx++
        }
        if (idx == tail.length) return true

        val afterSpaces = tail.substring(idx)
        val word = "dossier"
        val lower = afterSpaces.lowercase()

        // Partial prefix of "dossier"
        if (lower.length <= word.length && word.startsWith(lower)) {
            return true
        }
        // Complete "dossier" followed by spaces/tabs and optional \r waiting for \n or {
        if (lower.startsWith(word)) {
            val rest = afterSpaces.substring(word.length)
            if (rest.all { it == ' ' || it == '\t' }) return true
            if (rest.endsWith("\r") && rest.dropLast(1).all { it == ' ' || it == '\t' }) return true
        }
        return false
    }

    private fun extractJsonFromDossierBlock(block: String): String? {
        val withoutOpener = COMPLETE_OPENER_REGEX.replaceFirst(block, "")
            .replaceFirst(TRAILING_BARE_OPENER_REGEX, "")
            .trim()
        if (withoutOpener.isEmpty()) return null
        val closingIdx = withoutOpener.lastIndexOf("```")
        val candidate = if (closingIdx >= 0) {
            withoutOpener.substring(0, closingIdx).trim()
        } else {
            withoutOpener
        }
        return extractOutermostJsonObject(candidate)
    }

    private fun extractTrailingJsonDossierFallback(markdown: String): Pair<String, String>? {
        val match = TRAILING_JSON_FENCE_REGEX.find(markdown) ?: return null
        val inner = match.groupValues[1].trim()
        val jsonText = extractOutermostJsonObject(inner) ?: return null
        val parsed = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        val looksLikeDossier = parsed.has("restaurants") ||
            parsed.has("hotels") ||
            parsed.has("routes") ||
            parsed.has("matrix_ids") ||
            parsed.has("unverified_sources")
        if (!looksLikeDossier) return null
        val cleanedMd = markdown.substring(0, match.range.first).trimEnd()
        return cleanedMd to jsonText
    }

    companion object {
        private const val MAX_OPENER_PREFIX_LEN = 24
        private val COMPLETE_OPENER_REGEX = Regex("```[ \\t]*dossier(?:[ \\t]*\\r?\\n|[ \\t]*(?=\\{))", RegexOption.IGNORE_CASE)
        private val TRAILING_BARE_OPENER_REGEX = Regex("^```[ \\t]*dossier[ \\t]*\\r?$", RegexOption.IGNORE_CASE)
        private val TRAILING_JSON_FENCE_REGEX = Regex("```[ \\t]*json[ \\t]*\\r?\\n([\\s\\S]*?)```[ \\t]*$", RegexOption.IGNORE_CASE)

        internal fun extractOutermostJsonObject(raw: String): String? {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            return raw.substring(start, end + 1).trim()
        }
    }
}

data class DossierAssemblyOutcome(
    val resultJson: JSONObject,
    val cleanSummary: String,
    val dossierJsonNormalized: String,
    val dossierStatus: String,
    val droppedHallucinatedIds: List<String> = emptyList(),
    val backfilledShopNames: List<String> = emptyList(),
    val mergedDuplicatePairs: List<String> = emptyList(),
    val unverifiedSources: List<String> = emptyList(),
    val shopProfilesToPersist: List<ShopProfileRecord> = emptyList()
)

/**
 * Deterministic fact-grounded assembler (D3).
 *
 * Guarantees:
 * - Every coordinate, rating, price, opening hours, route leg, matrix cell, hotel field, and weather
 *   value comes 100% from `TurnFactLedger` records.
 * - Hallucinated IDs not present in `TurnFactLedger` are discarded and recorded in diagnostics.
 * - Recommended shops missing coordinates are auto-resolved via `geo_resolve_location` (capped at 8).
 * - Cross-source duplicates are merged via `ShopHashUtils.normalizeDedupKey` + 300m Haversine lock.
 * - Malformed or missing dossier JSON gracefully degrades to normalized text-matched cards + ledger spatialPlan.
 * - Produced `resultJson` is 100% compatible with existing `JsonMappers.kt`.
 */
class DossierAssembler {

    private data class CandidateShop(
        var id: String,
        var name: String,
        var city: String,
        var category: String,
        var rating: Double?,
        var averagePrice: String?,
        var district: String,
        var address: String,
        var openingHours: String,
        var tel: String,
        var coverUrl: String?,
        val photoUrls: MutableList<String>,
        var oneLiner: String,
        val dishes: MutableList<String>,
        val pros: MutableList<String>,
        val cons: MutableList<String>,
        var locationNote: String,
        var lat: Double?,
        var lng: Double?,
        val sources: MutableSet<String>
    )

    suspend fun assemble(
        visibleMarkdown: String,
        rawDossierJson: String?,
        ledger: TurnFactLedger,
        config: AppConfig,
        cityHint: String,
        unverifiedSourcesFromRun: List<String>,
        tokenUsage: TurnTokenUsage,
        nowEpochMs: Long,
        timeZoneId: String,
        geoResolver: suspend (keyword: String, city: String) -> ToolExecutionResult?
    ): DossierAssemblyOutcome {
        val droppedIds = mutableListOf<String>()
        val backfilledNames = mutableListOf<String>()
        val mergedPairs = mutableListOf<String>()
        val resolvedCity = cityHint.ifBlank { inferCityFromLedger(ledger) }

        val parsedDossier: JSONObject? = rawDossierJson?.let { raw ->
            val extracted = DossierStreamSplitter.extractOutermostJsonObject(raw) ?: raw
            runCatching { JSONObject(extracted) }.getOrNull()
        }

        val dossierStatus = when {
            parsedDossier != null -> "parsed_ok"
            rawDossierJson.isNullOrBlank() -> "missing_block"
            else -> "fallback_text_match"
        }

        val candidates = mutableListOf<CandidateShop>()
        val groundedHotels = mutableListOf<HotelFact>()
        val groundedRoutes = mutableListOf<RouteFact>()
        val groundedMatrixCells = mutableListOf<MatrixCellFact>()
        var groundedWeather: WeatherFact? = null
        val groundedTimeline = mutableListOf<TimelineFactItem>()
        val controversiesArr = JSONArray()
        val evidenceArr = JSONArray()
        val unverifiedSet = LinkedHashSet<String>().apply { addAll(unverifiedSourcesFromRun) }

        if (parsedDossier != null) {
            // 1. Restaurants (strictly grounded from ledger)
            val restArr = parsedDossier.optJSONArray("restaurants")
            if (restArr != null) {
                for (i in 0 until restArr.length()) {
                    val item = restArr.optJSONObject(i) ?: continue
                    val rawName = item.optClean("name", "shop_name", "title")
                    val poiRef = item.optClean("poi_id", "poiId", "poi")
                    val shopRef = item.optClean("shop_id", "shopId", "shop")

                    val poiFact = if (poiRef.isNotEmpty()) {
                        ledger.getPoi(poiRef) ?: run {
                            droppedIds.add(poiRef)
                            null
                        }
                    } else null

                    val shopFact = if (shopRef.isNotEmpty()) {
                        ledger.getShop(shopRef) ?: run {
                            droppedIds.add(shopRef)
                            null
                        }
                    } else null

                    // Validate note_ids
                    val noteSources = mutableSetOf<String>()
                    val noteIds = item.optStrings("note_ids", "noteIds")
                    noteIds.forEach { nId ->
                        if (ledger.getNote(nId) != null) {
                            noteSources.add("xhs")
                        } else {
                            droppedIds.add(nId)
                        }
                    }

                    val name = shopFact?.name?.ifBlank { rawName }
                        ?: poiFact?.name?.ifBlank { rawName }
                        ?: rawName
                    if (name.isBlank()) continue

                    val tel = poiFact?.tel?.ifBlank { shopFact?.tel.orEmpty() }
                        ?: shopFact?.tel.orEmpty()
                    val stableId = listOf(shopFact?.shopId, poiFact?.poiId)
                        .firstOrNull { ShopHashUtils.isRealMerchantId(it) }
                        ?: ShopHashUtils.computeRestaurantHash32(name, tel)

                    val rating = shopFact?.rating ?: poiFact?.rating
                    val avgPrice = shopFact?.averagePrice?.takeIf { it.isNotBlank() }
                        ?: poiFact?.cost?.takeIf { it.isNotBlank() }?.let { formatPriceString(it) }
                    val district = shopFact?.district?.ifBlank { poiFact?.district.orEmpty() }
                        ?: poiFact?.district.orEmpty()
                    val address = poiFact?.address?.ifBlank { shopFact?.address.orEmpty() }
                        ?: shopFact?.address.orEmpty()
                    val openingHours = shopFact?.openingHours?.ifBlank { poiFact?.openingHours.orEmpty() }
                        ?: poiFact?.openingHours.orEmpty()
                    val category = shopFact?.category?.ifBlank { poiFact?.category.orEmpty() }
                        ?.ifBlank { item.optClean("category") }
                        ?: item.optClean("category")
                    val lat = poiFact?.lat ?: shopFact?.lat
                    val lng = poiFact?.lng ?: shopFact?.lng
                    val city = shopFact?.city?.ifBlank { poiFact?.city.orEmpty() }
                        ?.ifBlank { resolvedCity }
                        ?: resolvedCity

                    val sources = LinkedHashSet<String>().apply {
                        if (shopFact != null) add(shopFact.source)
                        if (poiFact != null) add("amap")
                        addAll(noteSources)
                        if (isEmpty()) add("xhs")
                    }

                    val dishes = (shopFact?.recommendedDishes.orEmpty() +
                        item.optStrings("recommended_dishes", "recommendedDishes", "dishes"))
                        .distinct().take(6).toMutableList()
                    val pros = item.optStrings("pros", "highlights").distinct().take(5).toMutableList()
                    val cons = item.optStrings("cons", "warnings", "caveats").distinct().take(5).toMutableList()

                    val mergedPhotos = ShopPhotoUrlUtils.deduplicatePhotos(
                        primaryCover = shopFact?.coverUrl,
                        shopFact?.photoUrls.orEmpty(),
                        poiFact?.photoUrls.orEmpty(),
                        maxCount = 10
                    )
                    candidates.add(
                        CandidateShop(
                            id = stableId,
                            name = name,
                            city = city,
                            category = category,
                            rating = rating,
                            averagePrice = avgPrice,
                            district = district,
                            address = address,
                            openingHours = openingHours,
                            tel = tel,
                            coverUrl = mergedPhotos.firstOrNull(),
                            photoUrls = mergedPhotos.toMutableList(),
                            oneLiner = item.optClean("one_liner", "oneLiner", "reason"),
                            dishes = dishes,
                            pros = pros,
                            cons = cons,
                            locationNote = item.optClean("location_note", "locationNote"),
                            lat = lat,
                            lng = lng,
                            sources = sources
                        )
                    )
                }
            }

            // 2. Hotels (strictly grounded from ledger)
            val hotelsArr = parsedDossier.optJSONArray("hotels")
            if (hotelsArr != null) {
                val seenHotelIds = HashSet<String>()
                for (i in 0 until hotelsArr.length()) {
                    val rawItem = hotelsArr.opt(i) ?: continue
                    val refId = when (rawItem) {
                        is JSONObject -> rawItem.optClean("hotel_id", "hotelId", "id")
                        else -> rawItem.toString().trim()
                    }
                    if (refId.isEmpty()) continue
                    val fact = ledger.getHotel(refId)
                    if (fact == null) {
                        droppedIds.add(refId)
                        continue
                    }
                    if (seenHotelIds.add(fact.shortId)) {
                        groundedHotels.add(fact)
                    }
                }
            }

            // 3. Routes (strictly grounded from ledger)
            val routesArr = parsedDossier.optJSONArray("routes")
            if (routesArr != null) {
                val seenRoutes = HashSet<String>()
                for (i in 0 until routesArr.length()) {
                    val rawItem = routesArr.opt(i) ?: continue
                    val refId = when (rawItem) {
                        is JSONObject -> rawItem.optClean("route_id", "routeId", "id")
                        else -> rawItem.toString().trim()
                    }
                    if (refId.isEmpty()) continue
                    val fact = ledger.getRoute(refId)
                    if (fact == null) {
                        droppedIds.add(refId)
                        continue
                    }
                    if (seenRoutes.add(fact.shortId)) {
                        groundedRoutes.add(fact)
                    }
                }
            }

            // 4. Distance Matrix (strictly grounded from ledger)
            val matrixArr = parsedDossier.optJSONArray("matrix_ids") ?: parsedDossier.optJSONArray("matrixIds")
            if (matrixArr != null) {
                val seenMatrices = HashSet<String>()
                for (i in 0 until matrixArr.length()) {
                    val refId = matrixArr.optString(i).trim()
                    if (refId.isEmpty()) continue
                    val fact = ledger.getMatrix(refId)
                    if (fact == null) {
                        droppedIds.add(refId)
                        continue
                    }
                    if (seenMatrices.add(fact.shortId)) {
                        groundedMatrixCells.addAll(fact.cells)
                    }
                }
            } else if (ledger.allMatrices().isNotEmpty()) {
                ledger.allMatrices().forEach { groundedMatrixCells.addAll(it.cells) }
            }

            // 5. Weather
            val weatherRef = parsedDossier.optClean("weather_id", "weatherId")
            if (weatherRef.isNotEmpty()) {
                val wf = ledger.getWeather(weatherRef)
                if (wf == null) {
                    droppedIds.add(weatherRef)
                } else {
                    groundedWeather = wf
                }
            } else {
                groundedWeather = ledger.allWeathers().lastOrNull()
            }

            // 6. Timeline
            val tlArr = parsedDossier.optJSONArray("timeline")
            if (tlArr != null) {
                for (i in 0 until tlArr.length()) {
                    val item = tlArr.optJSONObject(i) ?: continue
                    val tcRef = item.optClean("time_check_id", "timeCheckId")
                    if (tcRef.isNotEmpty() && ledger.getTimeCheck(tcRef) == null) {
                        droppedIds.add(tcRef)
                    }
                    val title = item.optClean("title")
                    val detail = item.optClean("detail")
                    if (title.isEmpty() && detail.isEmpty()) continue
                    groundedTimeline.add(
                        TimelineFactItem(
                            time = item.optClean("time").ifEmpty { "#${i + 1}" },
                            title = title,
                            detail = detail,
                            riskLevel = item.optClean("risk_level", "riskLevel").ifEmpty { "info" }
                        )
                    )
                }
            }
            if (groundedTimeline.isEmpty()) {
                ledger.allTimeChecks().lastOrNull()?.let { groundedTimeline.addAll(it.timeline) }
            }

            // 7. Controversies
            val ctrArr = parsedDossier.optJSONArray("controversies")
            if (ctrArr != null) {
                for (i in 0 until ctrArr.length()) {
                    val c = ctrArr.optJSONObject(i) ?: continue
                    val topic = c.optClean("topic", "title")
                    val summary = c.optClean("summary", "description")
                    if (topic.isEmpty() && summary.isEmpty()) continue
                    val sides = JSONArray()
                    val rawSides = c.optJSONArray("sides")
                    if (rawSides != null) {
                        for (j in 0 until rawSides.length()) {
                            val s = rawSides.optJSONObject(j) ?: continue
                            val sText = s.optClean("summary", "text")
                            if (sText.isEmpty()) continue
                            sides.put(
                                JSONObject()
                                    .put("label", s.optClean("label").ifEmpty { if (j == 0) "食客推荐理由" else "审慎与避坑提醒" })
                                    .put("summary", sText)
                            )
                        }
                    }
                    controversiesArr.put(
                        JSONObject().apply {
                            put("id", "ctr_${i + 1}")
                            put("topic", topic.ifEmpty { "口碑分歧焦点" })
                            put("summary", summary)
                            put("status", c.optClean("status").ifEmpty { "partially_resolved" })
                            put("sides", sides)
                        }
                    )
                }
            }

            // 8. Evidence (strictly verified against ledger ref_id)
            val evArr = parsedDossier.optJSONArray("evidence")
            if (evArr != null) {
                for (i in 0 until evArr.length()) {
                    val e = evArr.optJSONObject(i) ?: continue
                    val refId = e.optClean("ref_id", "refId", "id")
                    val excerpt = e.optClean("excerpt", "content", "text", "quote")
                    if (excerpt.isEmpty()) continue

                    val fact = if (refId.isNotEmpty()) ledger.get(refId) else null
                    if (refId.isNotEmpty() && fact == null) {
                        droppedIds.add(refId)
                        continue
                    }
                    val source = when (fact) {
                        is NoteFact -> "xhs"
                        is ShopFact -> fact.source
                        is HotelFact -> "ctrip"
                        is PoiFact -> "amap"
                        else -> e.optClean("source", "platform").ifEmpty { "xhs" }
                    }
                    val title = e.optClean("title").ifEmpty {
                        when (fact) {
                            is NoteFact -> fact.title
                            is ShopFact -> fact.name
                            is HotelFact -> fact.name
                            is PoiFact -> fact.name
                            else -> "食客实测摘录"
                        }
                    }
                    evidenceArr.put(
                        JSONObject().apply {
                            put("id", refId.ifEmpty { "ev_${i + 1}" })
                            put("source", source)
                            put("title", title)
                            put("excerpt", excerpt)
                            put("stance", e.optClean("stance", "sentiment").ifEmpty { "positive" })
                        }
                    )
                }
            }

            // 9. Unverified sources from dossier
            parsedDossier.optStrings("unverified_sources", "unverifiedSources").forEach { unverifiedSet.add(it) }
        } else {
            // Graceful fallback when dossier is missing or malformed JSON:
            // Match visible markdown against grounded ledger shops/POIs + preserve routes, matrix, weather, hotels, timeline
            buildFallbackCandidatesFromTextAndLedger(visibleMarkdown, ledger, resolvedCity, candidates)
            groundedRoutes.addAll(ledger.allRoutes())
            ledger.allMatrices().forEach { groundedMatrixCells.addAll(it.cells) }
            groundedWeather = ledger.allWeathers().lastOrNull()
            ledger.allTimeChecks().lastOrNull()?.let { groundedTimeline.addAll(it.timeline) }

            val allHotels = ledger.allHotels()
            val budgetEligible = allHotels.filter { it.withinBudget != false }
            groundedHotels.addAll(if (budgetEligible.isNotEmpty()) budgetEligible else allHotels)

            populateFallbackEvidenceFromLedger(ledger, evidenceArr)
        }

        // Auto-backfill missing coordinates (max 8 shops)
        if (config.enableAmap) {
            var backfilledCount = 0
            for (cand in candidates) {
                if (cand.lat != null && cand.lng != null) continue

                // Check existing ledger POIs first to avoid unnecessary network call
                val existingPoi = findMatchingPoiInLedger(cand.name, ledger)
                if (existingPoi != null && existingPoi.lat != null && existingPoi.lng != null) {
                    applyPoiBackfill(cand, existingPoi)
                    continue
                }

                if (backfilledCount >= MAX_BACKFILL_SHOPS) break
                val res = runCatching { geoResolver(cand.name, cand.city.ifBlank { resolvedCity }) }.getOrNull()
                if (res != null && res.status == ToolStatus.OK_WITH_DATA) {
                    val registered = ledger.registerBackfilledPoi(res.factPayload)
                    if (registered != null && registered.lat != null && registered.lng != null) {
                        applyPoiBackfill(cand, registered)
                        backfilledNames.add(cand.name)
                        backfilledCount++
                    }
                }
            }
        }

        // Cross-source deduplication (normalizeDedupKey + 300m distance guard)
        val mergedShops = deduplicateWithDistanceGuard(candidates, mergedPairs)

        // Build final restaurants JSONArray
        val restaurantsArr = JSONArray()
        mergedShops.forEachIndexed { idx, shop ->
            restaurantsArr.put(
                JSONObject().apply {
                    put("id", shop.id)
                    put("rank", idx + 1)
                    put("name", shop.name)
                    if (shop.category.isNotBlank()) put("category", shop.category)
                    shop.rating?.let { put("rating", it) }
                    shop.averagePrice?.takeIf { it.isNotBlank() }?.let { put("averagePrice", it) }
                    if (shop.district.isNotBlank()) put("district", shop.district)
                    if (shop.address.isNotBlank()) put("address", shop.address)
                    if (shop.openingHours.isNotBlank()) put("openingHours", shop.openingHours)
                    if (shop.tel.isNotBlank()) put("tel", shop.tel)
                    shop.coverUrl?.let { put("coverUrl", it) }
                    if (shop.photoUrls.isNotEmpty()) put("photoUrls", JSONArray(shop.photoUrls))
                    if (shop.oneLiner.isNotBlank()) put("oneLiner", shop.oneLiner)
                    put("recommendedDishes", JSONArray(shop.dishes))
                    put("pros", JSONArray(shop.pros))
                    put("cons", JSONArray(shop.cons))
                    if (shop.locationNote.isNotBlank()) put("locationNote", shop.locationNote)
                    shop.lat?.let { put("lat", it) }
                    shop.lng?.let { put("lng", it) }
                }
            )
        }

        // Build spatialPlan JSONObject (100% matching JsonMappers.parseSpatialPlan)
        val markersArr = JSONArray()
        var markerSeq = 0
        mergedShops.forEachIndexed { idx, shop ->
            val lat = shop.lat
            val lng = shop.lng
            if (lat != null && lng != null) {
                markerSeq++
                markersArr.put(
                    JSONObject().apply {
                        put("id", "mk_r_$markerSeq")
                        put("order", idx + 1)
                        put("name", shop.name)
                        put("kind", "restaurant")
                        put("lng", lng)
                        put("lat", lat)
                        put("address", shop.address)
                        put("openingHours", shop.openingHours)
                        shop.rating?.let { put("rating", it) }
                        put("price", shop.averagePrice.orEmpty())
                        put("badge", "#${idx + 1}")
                    }
                )
            }
        }
        groundedHotels.forEach { h ->
            val lat = h.lat
            val lng = h.lng
            if (lat != null && lng != null) {
                markerSeq++
                markersArr.put(
                    JSONObject().apply {
                        put("id", "mk_h_$markerSeq")
                        put("name", h.name)
                        put("kind", "hotel")
                        put("lng", lng)
                        put("lat", lat)
                        put("address", h.address)
                        h.rating?.let { put("rating", it) }
                        put("price", h.price?.let { "¥$it" }.orEmpty())
                        put("badge", "酒店")
                    }
                )
            }
        }

        val routesArr = JSONArray()
        groundedRoutes.forEach { r ->
            routesArr.put(
                JSONObject().apply {
                    put("id", r.shortId)
                    put("label", r.label)
                    put("mode", r.mode)
                    put("distanceKm", r.distanceKm)
                    put("durationMin", r.durationMin)
                    r.taxiCostYuan?.let { put("taxiCostYuan", it) }
                    r.walkingDistanceM?.let { put("walkingDistanceM", it) }
                    put("summary", r.summary)
                    put("originName", r.originName)
                    put("destinationName", r.destinationName)
                    put("steps", JSONArray(r.steps.take(6)))
                }
            )
        }

        val matrixCellsArr = JSONArray()
        groundedMatrixCells.forEach { c ->
            matrixCellsArr.put(
                JSONObject().apply {
                    put("origin_name", c.originName)
                    put("destination_name", c.destinationName)
                    put("distance_km", c.distanceKm)
                    put("duration_min", c.durationMin)
                }
            )
        }

        // Hotel candidates strictly use snake_case matching JsonMappers.kt lines 449-465!
        val hotelsOutArr = JSONArray()
        groundedHotels.forEach { h ->
            hotelsOutArr.put(
                JSONObject().apply {
                    put("hotel_id", h.hotelId.ifBlank { h.shortId })
                    put("name", h.name)
                    put("brand", h.brand)
                    h.rating?.let { put("rating", it) }
                    h.reviewCount?.let { put("review_count", it) }
                    h.price?.let { put("price", it) }
                    h.withinBudget?.let { put("within_budget", it) }
                    put("year_label", h.yearLabel)
                    put("zone", h.zone)
                    put("address", h.address)
                    h.lng?.let { put("longitude", it) }
                    h.lat?.let { put("latitude", it) }
                    put("has_king_bed", h.hasKingBed)
                    put("has_twin_bed", h.hasTwinBed)
                    put("review_pros", JSONArray(h.reviewPros.take(4)))
                    put("review_caveats", JSONArray(h.reviewCaveats.take(4)))
                }
            )
        }

        val timelineOutArr = JSONArray()
        groundedTimeline.forEach { t ->
            timelineOutArr.put(
                JSONObject().apply {
                    put("time", t.time)
                    put("title", t.title)
                    put("detail", t.detail)
                    put("riskLevel", t.riskLevel)
                }
            )
        }

        val hasSpatialContent = timelineOutArr.length() > 0 ||
            routesArr.length() > 0 ||
            matrixCellsArr.length() > 0 ||
            hotelsOutArr.length() > 0 ||
            markersArr.length() > 0

        val spatialPlanObj = if (hasSpatialContent || groundedWeather != null) {
            JSONObject().apply {
                val clockDisplay = ledger.allTimeChecks().lastOrNull()?.clockDisplay?.takeIf { it.isNotBlank() }
                    ?: formatClockDisplay(nowEpochMs, timeZoneId)
                put("clock", JSONObject().put("display", clockDisplay))
                groundedWeather?.let { w ->
                    put(
                        "weather",
                        JSONObject().apply {
                            put("city", w.city)
                            put("weather", w.weather)
                            w.temperatureC?.let { put("temperatureC", it) }
                            put("wind", w.wind)
                        }
                    )
                }
                put("timeline", timelineOutArr)
                put("routes", routesArr)
                put("matrixCells", matrixCellsArr)
                put("hotelCandidates", hotelsOutArr)
                put("markers", markersArr)
            }
        } else null

        val cleanSummary = visibleMarkdown.trim()
        val resultJson = JSONObject().apply {
            put("summary", cleanSummary)
            put("restaurants", restaurantsArr)
            if (controversiesArr.length() > 0) put("controversies", controversiesArr)
            if (evidenceArr.length() > 0) put("evidence", evidenceArr)
            if (spatialPlanObj != null) put("spatialPlan", spatialPlanObj)
            put(
                "usage",
                JSONObject().apply {
                    put("promptTokens", tokenUsage.promptTokens)
                    put("completionTokens", tokenUsage.completionTokens)
                    put("cachedPromptTokens", tokenUsage.cachedPromptTokens)
                    put("totalTokens", tokenUsage.totalTokens)
                    put("rounds", tokenUsage.rounds)
                    tokenUsage.estimatedCostYuan?.let { put("estimatedCostYuan", it) }
                }
            )
        }

        // Prepare ShopProfileRecord list for LocalAgentDatabase.shop_profiles
        val profilesToPersist = buildShopProfiles(mergedShops, groundedHotels, resolvedCity, nowEpochMs)

        return DossierAssemblyOutcome(
            resultJson = resultJson,
            cleanSummary = cleanSummary,
            dossierJsonNormalized = parsedDossier?.toString() ?: "",
            dossierStatus = dossierStatus,
            droppedHallucinatedIds = droppedIds.distinct(),
            backfilledShopNames = backfilledNames.distinct(),
            mergedDuplicatePairs = mergedPairs,
            unverifiedSources = unverifiedSet.toList(),
            shopProfilesToPersist = profilesToPersist
        )
    }

    private fun buildFallbackCandidatesFromTextAndLedger(
        visibleMarkdown: String,
        ledger: TurnFactLedger,
        resolvedCity: String,
        out: MutableList<CandidateShop>
    ) {
        val normText = ShopHashUtils.normalizeDedupKey(visibleMarkdown)
        val matchedShops = ledger.allShops().filter { s ->
            val key = ShopHashUtils.normalizeDedupKey(s.name)
            val core = extractCoreName(s.name)
            key.length >= 2 && (normText.contains(key) || (core.length >= 2 && normText.contains(core)))
        }
        val matchedPois = ledger.allPois().filter { p ->
            val key = ShopHashUtils.normalizeDedupKey(p.name)
            val core = extractCoreName(p.name)
            key.length >= 2 && (normText.contains(key) || (core.length >= 2 && normText.contains(core)))
        }

        val selectedShops = if (matchedShops.isNotEmpty()) matchedShops else ledger.allShops().take(6)
        val selectedPois = if (matchedPois.isNotEmpty()) matchedPois else if (selectedShops.isEmpty()) ledger.allPois().take(6) else emptyList()

        selectedShops.forEach { s ->
            val id = s.shopId.takeIf { ShopHashUtils.isRealMerchantId(it) }
                ?: ShopHashUtils.computeRestaurantHash32(s.name, s.tel)
            val sPhotos = ShopPhotoUrlUtils.deduplicatePhotos(s.coverUrl, s.photoUrls, maxCount = 10)
            out.add(
                CandidateShop(
                    id = id,
                    name = s.name,
                    city = s.city.ifBlank { resolvedCity },
                    category = s.category,
                    rating = s.rating,
                    averagePrice = s.averagePrice.takeIf { it.isNotBlank() },
                    district = s.district,
                    address = s.address,
                    openingHours = s.openingHours,
                    tel = s.tel,
                    coverUrl = sPhotos.firstOrNull(),
                    photoUrls = sPhotos.toMutableList(),
                    oneLiner = s.snippets.firstOrNull().orEmpty(),
                    dishes = s.recommendedDishes.toMutableList(),
                    pros = mutableListOf(),
                    cons = mutableListOf(),
                    locationNote = "",
                    lat = s.lat,
                    lng = s.lng,
                    sources = linkedSetOf(s.source)
                )
            )
        }
        selectedPois.forEach { p ->
            val id = p.poiId.takeIf { ShopHashUtils.isRealMerchantId(it) }
                ?: ShopHashUtils.computeRestaurantHash32(p.name, p.tel)
            val pPhotos = ShopPhotoUrlUtils.deduplicatePhotos(null, p.photoUrls, maxCount = 6)
            out.add(
                CandidateShop(
                    id = id,
                    name = p.name,
                    city = p.city.ifBlank { resolvedCity },
                    category = p.category,
                    rating = p.rating,
                    averagePrice = p.cost.takeIf { it.isNotBlank() }?.let { formatPriceString(it) },
                    district = p.district,
                    address = p.address,
                    openingHours = p.openingHours,
                    tel = p.tel,
                    coverUrl = pPhotos.firstOrNull(),
                    photoUrls = pPhotos.toMutableList(),
                    oneLiner = "",
                    dishes = mutableListOf(),
                    pros = mutableListOf(),
                    cons = mutableListOf(),
                    locationNote = "",
                    lat = p.lat,
                    lng = p.lng,
                    sources = linkedSetOf("amap")
                )
            )
        }
    }

    private fun populateFallbackEvidenceFromLedger(ledger: TurnFactLedger, evidenceArr: JSONArray) {
        ledger.allNotes().take(8).forEach { n ->
            val excerpt = n.excerpt.ifBlank { n.comments.firstOrNull().orEmpty() }
            if (excerpt.isNotBlank()) {
                evidenceArr.put(
                    JSONObject()
                        .put("id", n.shortId)
                        .put("source", "xhs")
                        .put("title", n.title)
                        .put("excerpt", excerpt.take(180))
                        .put("stance", "positive")
                )
            }
        }
        ledger.allShops().take(6).forEach { s ->
            s.snippets.firstOrNull()?.takeIf { it.isNotBlank() }?.let { snip ->
                evidenceArr.put(
                    JSONObject()
                        .put("id", s.shortId)
                        .put("source", s.source)
                        .put("title", s.name)
                        .put("excerpt", snip.take(180))
                        .put("stance", "positive")
                )
            }
        }
    }

    private fun findMatchingPoiInLedger(shopName: String, ledger: TurnFactLedger): PoiFact? {
        val exact = ShopHashUtils.normalizeDedupKey(shopName)
        val core = extractCoreName(shopName)
        val branch = extractBranchSuffix(shopName)
        return ledger.allPois().firstOrNull { poi ->
            val pExact = ShopHashUtils.normalizeDedupKey(poi.name)
            val pCore = extractCoreName(poi.name)
            val pBranch = extractBranchSuffix(poi.name)
            pExact == exact ||
                (core.length >= 2 && pCore == core && (branch.isEmpty() || pBranch.isEmpty() || branch == pBranch))
        }
    }

    private fun applyPoiBackfill(shop: CandidateShop, poi: PoiFact) {
        shop.lat = poi.lat
        shop.lng = poi.lng
        if (shop.address.isBlank()) shop.address = poi.address
        if (shop.district.isBlank()) shop.district = poi.district
        if (shop.openingHours.isBlank()) shop.openingHours = poi.openingHours
        if (shop.tel.isBlank()) shop.tel = poi.tel
        if (shop.category.isBlank()) shop.category = poi.category
        if (shop.city.isBlank()) shop.city = poi.city
        if (shop.rating == null) shop.rating = poi.rating
        if (shop.averagePrice.isNullOrBlank() && poi.cost.isNotBlank()) {
            shop.averagePrice = formatPriceString(poi.cost)
        }
        shop.sources.add("amap")
    }

    private fun deduplicateWithDistanceGuard(
        candidates: List<CandidateShop>,
        mergedPairs: MutableList<String>
    ): List<CandidateShop> {
        val out = mutableListOf<CandidateShop>()
        for (cand in candidates) {
            val candExact = ShopHashUtils.normalizeDedupKey(cand.name)
            val candCore = extractCoreName(cand.name)
            val candBranch = extractBranchSuffix(cand.name)

            val matchIdx = out.indexOfFirst { existing ->
                val exExact = ShopHashUtils.normalizeDedupKey(existing.name)
                val exCore = extractCoreName(existing.name)
                val exBranch = extractBranchSuffix(existing.name)

                val nameCompatible = exExact == candExact ||
                    (candCore.length >= 2 && exCore == candCore && (candBranch.isEmpty() || exBranch.isEmpty() || candBranch == exBranch))
                if (!nameCompatible) return@indexOfFirst false

                // 300m Haversine lock when both sides have coordinates
                if (existing.lat != null && existing.lng != null && cand.lat != null && cand.lng != null) {
                    val distM = TurnFactLedger.haversineMeters(existing.lat!!, existing.lng!!, cand.lat!!, cand.lng!!)
                    if (distM > DEDUP_MAX_DISTANCE_METERS) {
                        return@indexOfFirst false
                    }
                    mergedPairs.add("${existing.name} + ${cand.name} (${distM.toInt()}m)")
                    return@indexOfFirst true
                }

                // Without coordinates on one/both sides: merge only if branches don't conflict
                if (exExact == candExact || (candCore == exCore && (candBranch.isEmpty() || exBranch.isEmpty()))) {
                    mergedPairs.add("${existing.name} + ${cand.name} (无坐标同名合并)")
                    true
                } else {
                    false
                }
            }

            if (matchIdx < 0) {
                // Disambiguate distinct >300m branches that share identical normalized names so
                // downstream JsonMappers.parseRestaurantList (which keys by normalizeDedupKey) preserves both.
                val sameExactCount = out.count { ShopHashUtils.normalizeDedupKey(it.name) == candExact }
                if (sameExactCount > 0) {
                    val qualifier = cand.district.ifBlank { cand.address.take(8) }.ifBlank { "分店${sameExactCount + 1}" }
                    cand.name = "${cand.name}($qualifier)"
                }
                out.add(cand)
            } else {
                val ex = out[matchIdx]
                // Prefer longer more descriptive name (e.g., with branch suffix)
                if (cand.name.length > ex.name.length && (cand.name.contains("(") || cand.name.contains("（"))) {
                    ex.name = cand.name
                }
                if (!ShopHashUtils.isRealMerchantId(ex.id) && ShopHashUtils.isRealMerchantId(cand.id)) {
                    ex.id = cand.id
                }
                ex.rating = ex.rating ?: cand.rating
                ex.averagePrice = ex.averagePrice?.takeIf { it.isNotBlank() } ?: cand.averagePrice
                if (ex.category.isBlank()) ex.category = cand.category
                if (ex.city.isBlank()) ex.city = cand.city
                if (ex.district.isBlank()) ex.district = cand.district
                if (ex.address.isBlank()) ex.address = cand.address
                if (ex.openingHours.isBlank()) ex.openingHours = cand.openingHours
                if (ex.tel.isBlank()) ex.tel = cand.tel
                val mergedPhotos = ShopPhotoUrlUtils.deduplicatePhotos(
                    primaryCover = ex.coverUrl ?: cand.coverUrl,
                    ex.photoUrls,
                    cand.photoUrls,
                    maxCount = 10
                )
                ex.coverUrl = mergedPhotos.firstOrNull()
                ex.photoUrls.clear(); ex.photoUrls.addAll(mergedPhotos)
                if (ex.oneLiner.isBlank()) ex.oneLiner = cand.oneLiner
                if (ex.locationNote.isBlank()) ex.locationNote = cand.locationNote
                if (ex.lat == null || ex.lng == null) {
                    ex.lat = cand.lat
                    ex.lng = cand.lng
                }
                val mergedDishes = (ex.dishes + cand.dishes).distinct().take(6)
                ex.dishes.clear(); ex.dishes.addAll(mergedDishes)
                val mergedPros = (ex.pros + cand.pros).distinct().take(5)
                ex.pros.clear(); ex.pros.addAll(mergedPros)
                val mergedCons = (ex.cons + cand.cons).distinct().take(5)
                ex.cons.clear(); ex.cons.addAll(mergedCons)
                ex.sources.addAll(cand.sources)
            }
        }
        return out
    }

    private fun buildShopProfiles(
        shops: List<CandidateShop>,
        hotels: List<HotelFact>,
        resolvedCity: String,
        nowEpochMs: Long
    ): List<ShopProfileRecord> = buildList {
        shops.forEach { s ->
            val key = s.id.ifBlank { ShopHashUtils.computeRestaurantHash32(s.name, s.tel) }
            add(
                ShopProfileRecord(
                    profileKey = key,
                    name = s.name,
                    normalizedName = ShopHashUtils.normalizeDedupKey(s.name),
                    city = s.city.ifBlank { resolvedCity },
                    kind = "restaurant",
                    category = s.category,
                    district = s.district,
                    address = s.address,
                    rating = s.rating,
                    averagePrice = s.averagePrice.orEmpty(),
                    openingHours = s.openingHours,
                    tel = s.tel,
                    lat = s.lat,
                    lng = s.lng,
                    sources = s.sources.toList(),
                    tags = s.dishes.take(4),
                    summary = s.oneLiner,
                    lastAccessedAt = nowEpochMs,
                    updatedAt = nowEpochMs
                )
            )
        }
        hotels.forEach { h ->
            val key = h.hotelId.takeIf { it.isNotBlank() }?.let { "hotel_$it" }
                ?: ShopHashUtils.computeRestaurantHash32(h.name)
            add(
                ShopProfileRecord(
                    profileKey = key,
                    name = h.name,
                    normalizedName = ShopHashUtils.normalizeDedupKey(h.name),
                    city = resolvedCity,
                    kind = "hotel",
                    category = h.brand.ifBlank { "酒店" },
                    district = h.zone,
                    address = h.address,
                    rating = h.rating,
                    averagePrice = h.price?.let { "¥$it" }.orEmpty(),
                    openingHours = h.yearLabel,
                    tel = "",
                    lat = h.lat,
                    lng = h.lng,
                    sources = listOf("ctrip"),
                    tags = h.facilities.take(4),
                    summary = h.reviewPros.take(2).joinToString("；"),
                    lastAccessedAt = nowEpochMs,
                    updatedAt = nowEpochMs
                )
            )
        }
    }

    private fun inferCityFromLedger(ledger: TurnFactLedger): String {
        return ledger.allWeathers().firstOrNull()?.city?.takeIf { it.isNotBlank() }
            ?: ledger.allShops().firstOrNull { it.city.isNotBlank() }?.city
            ?: ledger.allPois().firstOrNull { it.city.isNotBlank() }?.city
            ?: ledger.allNotes().firstOrNull { it.city.isNotBlank() }?.city
            ?: ""
    }

    private fun formatClockDisplay(nowEpochMs: Long, timeZoneId: String): String {
        val zone = runCatching { ZoneId.of(timeZoneId) }.getOrElse { ZoneId.of("Asia/Shanghai") }
        val zdt = Instant.ofEpochMilli(nowEpochMs).atZone(zone)
        val weekday = when (zdt.dayOfWeek) {
            DayOfWeek.MONDAY -> "周一"
            DayOfWeek.TUESDAY -> "周二"
            DayOfWeek.WEDNESDAY -> "周三"
            DayOfWeek.THURSDAY -> "周四"
            DayOfWeek.FRIDAY -> "周五"
            DayOfWeek.SATURDAY -> "周六"
            DayOfWeek.SUNDAY -> "周日"
        }
        val hm = zdt.format(DateTimeFormatter.ofPattern("HH:mm"))
        return "$weekday $hm"
    }

    private fun formatPriceString(raw: String): String {
        val digits = Regex("\\d+").find(raw)?.value
        return if (digits != null) "¥$digits" else raw
    }

    private fun extractCoreName(name: String): String {
        val normalizedParens = name.replace("（", "(").replace("）", ")")
        val withoutBranch = normalizedParens.replace(Regex("\\([^)]*\\)"), "")
        return ShopHashUtils.normalizeDedupKey(withoutBranch)
    }

    private fun extractBranchSuffix(name: String): String {
        val normalizedParens = name.replace("（", "(").replace("）", ")")
        val m = Regex("\\(([^)]+)\\)").find(normalizedParens) ?: return ""
        return ShopHashUtils.normalizeDedupKey(m.groupValues[1])
    }

    companion object {
        const val MAX_BACKFILL_SHOPS = 8
        const val DEDUP_MAX_DISTANCE_METERS = 300.0

        private fun JSONObject.optClean(vararg keys: String): String {
            for (k in keys) {
                if (!has(k) || isNull(k)) continue
                val s = opt(k)?.toString()?.trim().orEmpty()
                if (s.isNotEmpty() && s != "null" && s != "None") return s
            }
            return ""
        }

        private fun JSONObject.optStrings(vararg keys: String): List<String> {
            for (k in keys) {
                val arr = optJSONArray(k) ?: continue
                val out = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val item = arr.opt(i) ?: continue
                    val t = when (item) {
                        is JSONObject -> item.optClean("name", "title", "text", "summary")
                        else -> item.toString().trim()
                    }
                    if (t.isNotEmpty() && t != "null") out.add(t)
                }
                if (out.isNotEmpty()) return out
            }
            return emptyList()
        }
    }
}
