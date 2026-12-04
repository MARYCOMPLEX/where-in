package com.foodagent.app.core.edge

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * First-class on-device Dianping adapter running inside `IsolatedWebViewEngine` under
 * per-platform serial gentle rate-limiting, dual-path read-only extraction (public rendered
 * initial state / JSON-LD first, multi-set CSS + 4s SPA hydration fallback), strict public
 * shop-profile whitelist (stripping personal coupons / group-buy member discounts), honest
 * `ok_empty` vs `unavailable(PARSER_EMPTY)` separation, and slider verification promotion.
 */
class OnDeviceDianpingRunner(
    private val driver: WebViewExtractionDriver,
    val rateLimiter: PlatformGentleRateLimiter = PlatformGentleRateLimiter(),
    private val enableInternalCache: Boolean = false
) : EdgeCapabilityRunner {

    override val supportedCapabilities: Set<String> = setOf(
        "dianping.shop.search",
        "dianping.shop.detail",
        "dianping_shop_search",
        "dianping_shop_detail"
    )

    private data class CacheEntry(
        val resultStatus: String,
        val payload: JSONObject,
        val expiresAtMs: Long
    )

    private val l0Cache = ConcurrentHashMap<String, CacheEntry>()

    override suspend fun execute(
        capabilityId: String,
        schemaVersion: String,
        args: JSONObject,
        callbacks: EdgeExecutionCallbacks
    ): EdgeToolExecutionOutput {
        val canonicalCap = normalizeCapability(capabilityId)
            ?: return EdgeToolExecutionOutput("unavailable", "EXECUTOR_UNAVAILABLE")

        val cacheKey = "$canonicalCap:$schemaVersion:${args.toString()}"
        if (enableInternalCache) {
            val now = System.currentTimeMillis()
            l0Cache[cacheKey]?.let { cached ->
                if (cached.expiresAtMs > now) {
                    val cloned = JSONObject(cached.payload.toString()).put("edge_l0_cache_hit", true)
                    return EdgeToolExecutionOutput(
                        resultStatus = cached.resultStatus,
                        payload = cloned
                    )
                }
            }
        }

        val targetUrl = buildTargetUrl(canonicalCap, args)
            ?: return EdgeToolExecutionOutput("error", "DIANPING_MISSING_QUERY_OR_SHOP_ID")
        val resolvedCallId = callbacks.callId.ifBlank { "dp_${System.currentTimeMillis()}" }
        val script = buildExtractScript(canonicalCap, resolvedCallId)

        val extracted = rateLimiter.withSerialGentlePermit("dianping") {
            driver.extractWithLifecycle(
                callId = resolvedCallId,
                platform = "dianping",
                targetUrl = targetUrl,
                extractScriptJs = script,
                onAwaitingUser = callbacks.onAwaitingUser,
                onResumedRunning = callbacks.onResumedRunning,
                onBackgroundSuspended = callbacks.onBackgroundSuspended,
                onBackgroundResumed = callbacks.onBackgroundResumed
            )
        }

        return when (extracted) {
            is WebViewExtractionResult.CancelledByUser -> EdgeToolExecutionOutput(
                resultStatus = "cancelled",
                errorCode = "USER_CANCELLED",
                pausedWaitMs = extracted.pausedWaitMs
            )
            is WebViewExtractionResult.ChallengeTimeout -> EdgeToolExecutionOutput(
                resultStatus = "timeout",
                errorCode = "USER_CHALLENGE_TIMEOUT",
                pausedWaitMs = extracted.pausedWaitMs
            )
            is WebViewExtractionResult.BackgroundTimeout -> EdgeToolExecutionOutput(
                resultStatus = "timeout",
                errorCode = "BACKGROUND_WAIT_TIMEOUT",
                pausedWaitMs = extracted.pausedWaitMs
            )
            is WebViewExtractionResult.Failed -> EdgeToolExecutionOutput(
                resultStatus = "error",
                errorCode = extracted.errorCode,
                pausedWaitMs = extracted.pausedWaitMs
            )
            is WebViewExtractionResult.Success -> {
                val leaked = EdgePayloadSanitizer.findForbiddenKey(extracted.payload)
                if (leaked != null) {
                    return EdgeToolExecutionOutput(
                        resultStatus = "error",
                        errorCode = "BLOCKED_FORBIDDEN_CREDENTIAL_$leaked",
                        pausedWaitMs = extracted.pausedWaitMs
                    )
                }
                val explicitEmpty = extracted.payload.optBoolean("explicit_empty", false)
                val sanitized = sanitizePublicShopPayload(canonicalCap, args, extracted.payload)
                val hasData = (sanitized.optJSONArray("shops")?.length() ?: 0) > 0 ||
                    sanitized.optString("name").isNotBlank()

                if (hasData) {
                    if (enableInternalCache) {
                        l0Cache[cacheKey] = CacheEntry(
                            resultStatus = "ok_with_data",
                            payload = JSONObject(sanitized.toString()),
                            expiresAtMs = System.currentTimeMillis() + 5 * 60 * 1000L
                        )
                    }
                    EdgeToolExecutionOutput(
                        resultStatus = "ok_with_data",
                        payload = sanitized,
                        pausedWaitMs = extracted.pausedWaitMs
                    )
                } else if (explicitEmpty) {
                    sanitized.put("explicit_empty", true)
                    if (enableInternalCache) {
                        l0Cache[cacheKey] = CacheEntry(
                            resultStatus = "ok_empty",
                            payload = JSONObject(sanitized.toString()),
                            expiresAtMs = System.currentTimeMillis() + 2 * 60 * 1000L
                        )
                    }
                    EdgeToolExecutionOutput(
                        resultStatus = "ok_empty",
                        payload = sanitized,
                        pausedWaitMs = extracted.pausedWaitMs
                    )
                } else {
                    // Honest parser failure: never mask selector drift / blank DOM as ok_empty!
                    sanitized.put("parser_empty", true)
                    EdgeToolExecutionOutput(
                        resultStatus = "unavailable",
                        errorCode = "PARSER_EMPTY",
                        payload = sanitized,
                        pausedWaitMs = extracted.pausedWaitMs
                    )
                }
            }
        }
    }

    private fun normalizeCapability(capabilityId: String): String? {
        return when (capabilityId) {
            "dianping.shop.search", "dianping_shop_search" -> "dianping.shop.search"
            "dianping.shop.detail", "dianping_shop_detail" -> "dianping.shop.detail"
            else -> null
        }
    }

    private fun buildTargetUrl(canonicalCap: String, args: JSONObject): String? {
        return when (canonicalCap) {
            "dianping.shop.search" -> {
                val rawKw = optClean(args, "keyword").ifBlank { optClean(args, "shop_name") }
                if (rawKw.isEmpty()) return null
                val explicitCityId = args.optInt("city_id", args.optInt("cityId", 0)).takeIf { it > 0 }
                val explicitCity = optClean(args, "city")
                val (cityId, matchedCity) = resolveCityIdAndMatch(explicitCityId, explicitCity, rawKw)
                val effectiveKw = normalizeKeywordForCity(rawKw, matchedCity)
                "https://www.dianping.com/search/keyword/$cityId/10_${encodePathSegment(effectiveKw)}"
            }
            "dianping.shop.detail" -> {
                val shopId = optClean(args, "shop_id").ifBlank { optClean(args, "shopId") }
                if (shopId.isEmpty()) return null
                "https://www.dianping.com/shop/${encodePathSegment(shopId)}"
            }
            else -> null
        }
    }

    /**
     * Strict public shop-profile field whitelist:
     * keeps ONLY public display fields (`shop_id`, `name`, `city`, `district`, `category`,
     * `address`, `opening_hours`, `public_rating`/`rating`, `avg_price`/`average_price`, `tel`,
     * `recommended_dishes`, `snippets`, `collected_at`); drops personal coupons, group-buy
     * member deals, VIP discounts, and any account metadata; filters fake scores `<= 0.5`.
     */
    private fun sanitizePublicShopPayload(
        canonicalCap: String,
        args: JSONObject,
        raw: JSONObject
    ): JSONObject {
        val collectedAt = Instant.now().toString()
        val city = optClean(args, "city")
        val out = JSONObject().apply {
            put("source_channel", "android_edge_dianping_webview")
            put("collected_at", collectedAt)
            if (city.isNotEmpty()) put("city", city)
        }
        if (canonicalCap == "dianping.shop.search") {
            val maxItems = args.optInt("limit", 10).coerceIn(1, 10)
            val rawShops = raw.optJSONArray("shops") ?: JSONArray()
            val cleanShops = JSONArray()
            val seen = HashSet<String>()
            for (i in 0 until rawShops.length()) {
                val s = rawShops.optJSONObject(i) ?: continue
                val cleanItem = sanitizeShopObject(s, defaultCity = city, fallbackShopId = "", collectedAt = collectedAt)
                    ?: continue
                val dedup = cleanItem.optString("shop_id").ifBlank { cleanItem.optString("name") }
                if (!seen.add(dedup)) continue
                cleanShops.put(cleanItem)
                if (cleanShops.length() >= maxItems) break
            }
            out.put("keyword", optClean(args, "keyword").ifBlank { optClean(args, "shop_name") })
            out.put("shops", cleanShops)
        } else {
            val fallbackId = optClean(args, "shop_id").ifBlank { optClean(args, "shopId") }
            val cleanItem = sanitizeShopObject(raw, defaultCity = city, fallbackShopId = fallbackId, collectedAt = collectedAt)
            if (cleanItem != null) {
                val keys = cleanItem.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    out.put(k, cleanItem.opt(k))
                }
                out.put("shops", JSONArray().put(JSONObject(cleanItem.toString())))
            } else {
                out.put("shop_id", fallbackId)
                out.put("name", "")
                out.put("shops", JSONArray())
            }
        }
        return out
    }

    private fun sanitizeShopObject(
        raw: JSONObject,
        defaultCity: String,
        fallbackShopId: String,
        collectedAt: String
    ): JSONObject? {
        val name = optClean(raw, "name").take(120)
        if (name.isEmpty()) return null
        val shopId = optClean(raw, "shop_id").ifBlank { optClean(raw, "shopId") }.ifBlank { fallbackShopId }
        val rating = parseValidPublicRating(raw)
        val avgPrice = optClean(raw, "avg_price").ifBlank { optClean(raw, "average_price") }.take(40)
        val district = optClean(raw, "district").ifBlank { optClean(raw, "region") }.take(80)
        val category = optClean(raw, "category").take(80)
        val address = optClean(raw, "address").take(200)
        val openingHours = optClean(raw, "opening_hours").ifBlank { optClean(raw, "business_hours") }.take(120)
        val tel = optClean(raw, "tel").take(40)
        val reviewCount = parsePositiveInt(raw.opt("review_count") ?: raw.opt("reviewCount"))
        val dishes = extractCleanStringList(raw.optJSONArray("recommended_dishes"), maxItems = 6, maxLen = 40)
        val snippets = extractCleanStringList(
            raw.optJSONArray("snippets") ?: raw.optJSONArray("review_snippets"),
            maxItems = 8,
            maxLen = 280
        )

        return JSONObject().apply {
            put("shop_id", shopId)
            put("name", name)
            put("city", optClean(raw, "city").ifBlank { defaultCity })
            put("district", district)
            put("category", category)
            put("address", address)
            put("opening_hours", openingHours)
            if (rating != null) {
                put("public_rating", rating)
                put("rating", rating)
            }
            if (reviewCount != null) {
                put("review_count", reviewCount)
            }
            put("avg_price", avgPrice)
            put("average_price", avgPrice)
            if (tel.isNotEmpty()) put("tel", tel)
            if (dishes.length() > 0) put("recommended_dishes", dishes)
            if (snippets.length() > 0) put("snippets", snippets)
            put("collected_at", collectedAt)
        }
    }

    private fun parsePositiveInt(raw: Any?): Int? {
        if (raw == null || raw == JSONObject.NULL) return null
        val n = when (raw) {
            is Number -> raw.toInt()
            is String -> Regex("\\d+").find(raw.replace(",", ""))?.value?.toIntOrNull()
            else -> null
        }
        return n?.takeIf { it > 0 }
    }

    private fun parseValidPublicRating(raw: JSONObject): Double? {
        val candidates = listOf("public_rating", "rating", "score")
        for (k in candidates) {
            if (!raw.has(k) || raw.isNull(k)) continue
            val v = raw.opt(k)
            val parsed = when (v) {
                is Number -> v.toDouble()
                is String -> Regex("\\d+(?:\\.\\d+)?").find(v)?.value?.toDoubleOrNull()
                else -> null
            } ?: continue
            if (parsed.isNaN() || parsed.isInfinite()) continue
            val normalized = if (parsed > 5.0 && parsed <= 50.0) parsed / 10.0 else parsed
            if (normalized > 0.5 && normalized <= 5.0) {
                return kotlin.math.round(normalized * 10.0) / 10.0
            }
        }
        return null
    }

    private fun extractCleanStringList(arr: JSONArray?, maxItems: Int, maxLen: Int): JSONArray {
        val out = JSONArray()
        if (arr == null) return out
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim().take(maxLen)
            if (s.isNotEmpty() && s != "null" && seen.add(s)) {
                out.put(s)
                if (out.length() >= maxItems) break
            }
        }
        return out
    }

    private fun optClean(obj: JSONObject, key: String): String {
        if (!obj.has(key) || obj.isNull(key)) return ""
        val raw = obj.opt(key)?.toString()?.trim().orEmpty()
        return if (raw == "null" || raw == "undefined") "" else raw
    }

    companion object {
        /**
         * Verified Dianping desktop `city_id` dictionary aligned with `dz-engine` MCP service.
         */
        private val CITY_NAME_MAP: Map<String, Int> = mapOf(
            "上海" to 1,
            "北京" to 2,
            "杭州" to 3,
            "广州" to 4,
            "南京" to 5,
            "苏州" to 6,
            "深圳" to 7,
            "成都" to 8,
            "重庆" to 9,
            "天津" to 10,
            "宁波" to 11,
            "扬州" to 12,
            "无锡" to 13,
            "福州" to 14,
            "厦门" to 15,
            "武汉" to 16,
            "西安" to 17,
            "沈阳" to 18,
            "大连" to 19,
            "青岛" to 21,
            "济南" to 22,
            "海口" to 23,
            "石家庄" to 24,
            "秦皇岛" to 26,
            "珠海" to 31,
            "太原" to 35,
            "大同" to 36,
            "呼和浩特" to 46,
            "包头" to 47,
            "长春" to 70,
            "哈尔滨" to 79,
            "徐州" to 92,
            "常州" to 93,
            "南通" to 94,
            "连云港" to 95,
            "淮安" to 96,
            "盐城" to 97,
            "镇江" to 98,
            "泰州" to 99,
            "温州" to 101,
            "嘉兴" to 102,
            "湖州" to 103,
            "绍兴" to 104,
            "金华" to 105,
            "衢州" to 106,
            "舟山" to 107,
            "台州" to 108,
            "丽水" to 109,
            "合肥" to 110,
            "芜湖" to 111,
            "泉州" to 129,
            "漳州" to 130,
            "南昌" to 134,
            "景德镇" to 135,
            "上饶" to 136,
            "九江" to 137,
            "赣州" to 140,
            "淄博" to 145,
            "烟台" to 148,
            "潍坊" to 149,
            "泰安" to 151,
            "威海" to 152,
            "日照" to 153,
            "临沂" to 155,
            "郑州" to 160,
            "开封" to 161,
            "洛阳" to 162,
            "宿迁" to 179,
            "宜昌" to 179,
            "株洲" to 192,
            "湘潭" to 193,
            "岳阳" to 196,
            "张家界" to 198,
            "潮州" to 203,
            "揭阳" to 206,
            "汕头" to 207,
            "佛山" to 208,
            "顺德" to 208,
            "南海" to 208,
            "江门" to 209,
            "湛江" to 210,
            "惠州" to 213,
            "东莞" to 219,
            "中山" to 220,
            "南宁" to 224,
            "桂林" to 225,
            "阳朔" to 225,
            "柳州" to 226,
            "北海" to 227,
            "绵阳" to 242,
            "乐山" to 246,
            "贵阳" to 258,
            "遵义" to 260,
            "昆明" to 267,
            "大理" to 278,
            "丽江" to 279,
            "延吉" to 284,
            "宝鸡" to 291,
            "咸阳" to 292,
            "兰州" to 299,
            "西宁" to 313,
            "银川" to 321,
            "乌鲁木齐" to 325,
            "长沙" to 344,
            "三亚" to 345,
            "长兴" to 873,
            "安吉" to 103,
            "德清" to 103,
            "南浔" to 103,
            "织里" to 103,
            "昆山" to 6,
            "常熟" to 6,
            "太仓" to 6,
            "张家港" to 6,
            "吴江" to 6,
            "义乌" to 105,
            "东阳" to 105,
            "桐乡" to 102,
            "乌镇" to 102,
            "海宁" to 102,
            "嘉善" to 102,
            "西塘" to 102,
            "慈溪" to 11,
            "余姚" to 11,
            "诸暨" to 104,
            "嵊州" to 104,
            "江阴" to 13,
            "宜兴" to 13,
            "溧阳" to 93,
            "晋江" to 129,
            "石狮" to 129
        )

        private val SORTED_CITY_NAMES: List<String> =
            CITY_NAME_MAP.keys.sortedByDescending { it.length }

        fun resolveCityId(cityId: Int? = null, cityName: String? = null, keyword: String? = null): Int {
            return resolveCityIdAndMatch(cityId, cityName, keyword).first
        }

        private fun resolveCityIdAndMatch(
            cityId: Int?,
            cityName: String?,
            keyword: String?
        ): Pair<Int, String?> {
            if (cityId != null && cityId > 0) {
                return cityId to cityName?.trim()?.takeIf { it.isNotEmpty() }
            }
            if (!cityName.isNullOrBlank()) {
                val raw = cityName.trim()
                val trimmed = stripCitySuffix(raw)
                CITY_NAME_MAP[trimmed]?.let { return it to trimmed }
                CITY_NAME_MAP[raw]?.let { return it to raw }
                for (name in SORTED_CITY_NAMES) {
                    if (name in trimmed || (trimmed.length >= 2 && trimmed in name)) {
                        return CITY_NAME_MAP.getValue(name) to name
                    }
                }
            }
            if (!keyword.isNullOrBlank()) {
                val kw = keyword.trim()
                for (name in SORTED_CITY_NAMES) {
                    if (kw.startsWith(name) || kw.endsWith(name) || kw.contains(" $name") || kw.contains("$name ")) {
                        return CITY_NAME_MAP.getValue(name) to name
                    }
                }
            }
            return 1 to null
        }

        private fun stripCitySuffix(raw: String): String {
            var s = raw.trim()
            val suffixes = listOf("自治州", "地区", "市", "县", "区")
            for (suf in suffixes) {
                if (s.length > suf.length && s.endsWith(suf)) {
                    s = s.removeSuffix(suf)
                }
            }
            return s
        }

        internal fun normalizeKeywordForCity(rawKeyword: String, matchedCity: String?): String {
            val trimmed = rawKeyword.trim()
            if (matchedCity.isNullOrBlank()) return trimmed
            val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (tokens.size >= 2) {
                val filtered = tokens.filterNot { tok ->
                    val stripped = stripCitySuffix(tok)
                    tok == matchedCity || stripped == matchedCity
                }
                val joined = filtered.joinToString(" ").trim()
                if (joined.length >= 2) return joined
            }
            return trimmed
        }

        private fun encodePathSegment(value: String): String {
            return URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")
        }

        /**
         * Dual-path strictly read-only single-shot idempotent Desktop PC Dianping probe driven
         * externally by `IsolatedWebViewEngine`'s Kotlin coroutine ticker (ZERO in-page
         * `setTimeout` loops, ZERO `document.cookie`/`localStorage`/`sessionStorage` access).
         *
         * - Search (`www.dianping.com/search/keyword/{cityId}/10_{kw}`): extracts primary PC SSR
         *   `#shop-all-list li` rows (matching `dz-engine`), ignoring promotional deals/coupons.
         * - Detail (`www.dianping.com/shop/{shopId}`): extracts `window.__xhrCache__`
         *   (`unify/shop.bin`, `wxmapi/shop/shopinfo`, `wxmapi/shop/rankinfo`) first, then
         *   JSON-LD + PC/Nova DOM selectors as fallback.
         */
        fun buildExtractScript(capabilityId: String, callId: String): String {
            val quotedCallId = JSONObject.quote(callId)
            val isSearch = capabilityId == "dianping.shop.search" || capabilityId == "dianping_shop_search"
            return if (isSearch) {
                """
                (function() {
                  var CALL_ID = $quotedCallId;
                  var bridge = window.${IsolatedWebViewEngine.BRIDGE_NAME};
                  if (!bridge || typeof bridge.postMessage !== 'function') return;
                  var isFinal = !!window.${IsolatedWebViewEngine.FINAL_PROBE_FLAG};
                  function clean(v) {
                    return String(v === null || v === undefined ? '' : v).replace(/\s+/g, ' ').trim();
                  }
                  function isVisible(el) {
                    if (!el) return false;
                    try {
                      var st = window.getComputedStyle(el);
                      if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.05) return false;
                      var r = el.getBoundingClientRect();
                      return r.width > 8 && r.height > 8;
                    } catch (_) { return false; }
                  }
                  function parseIntVal(v) {
                    var m = clean(v).replace(/,/g, '').match(/\d+/);
                    return m ? Number(m[0]) : null;
                  }
                  function extractPcShopList() {
                    var rows = Array.from(document.querySelectorAll('#shop-all-list li, .shop-list li'));
                    var out = [];
                    var seen = {};
                    for (var i = 0; i < rows.length && out.length < 10; i++) {
                      var row = rows[i];
                      var titleLink = row.querySelector('.tit a[data-shopid]') || row.querySelector('.tit a[href*="/shop/"]') || row.querySelector('a[href*="/shop/"]');
                      var href = titleLink ? String(titleLink.getAttribute('href') || '') : '';
                      var idMatch = href.match(/\/shop\/([a-zA-Z0-9_-]+)/);
                      var sid = (titleLink && titleLink.getAttribute('data-shopid')) || (idMatch ? idMatch[1] : '');
                      var nameEl = row.querySelector('.tit h4') || titleLink;
                      var name = clean(nameEl ? nameEl.textContent : '');
                      if (!name || !sid || seen[sid]) continue;
                      seen[sid] = true;

                      var rating = null;
                      var starNode = row.querySelector('.nebula_star .star[class*="star_"], .sml-rank-stars');
                      if (starNode) {
                        var cls = String(starNode.className || '');
                        var sm = cls.match(/star_(\d+)/) || cls.match(/sml-str(\d+)/);
                        if (sm) rating = Number(sm[1]) / 10;
                      }
                      if (rating === null) {
                        var scEl = row.querySelector('.comment .star_score, .star-score, .score');
                        if (scEl) {
                          var rm = clean(scEl.textContent).match(/\d+(?:\.\d+)?/);
                          if (rm) rating = Number(rm[0]);
                        }
                      }

                      var reviewCount = parseIntVal((row.querySelector('.review-num b') || {}).textContent || '');
                      var priceTxt = clean((row.querySelector('.mean-price b') || {}).textContent || '');
                      if (priceTxt && priceTxt.indexOf('¥') === -1 && /\d/.test(priceTxt)) priceTxt = '¥' + priceTxt;
                      var tags = Array.from(row.querySelectorAll('.tag-addr .tag')).map(function(t) { return clean(t.textContent); }).filter(Boolean);
                      var addrEl = row.querySelector('.tag-addr .addr, .addr, .shop-addr, .shop-address');
                      var dishes = Array.from(row.querySelectorAll('.recommend a'))
                        .map(function(a) { return clean(a.textContent); })
                        .filter(Boolean)
                        .slice(0, 6);

                      var item = {
                        shop_id: String(sid),
                        name: name.slice(0, 120),
                        category: (tags[0] || '').slice(0, 80),
                        district: (tags[1] || '').slice(0, 80),
                        address: clean(addrEl ? addrEl.textContent : '').slice(0, 200),
                        opening_hours: '',
                        avg_price: priceTxt.slice(0, 40),
                        recommended_dishes: dishes
                      };
                      if (rating !== null && !isNaN(rating)) item.public_rating = rating;
                      if (reviewCount !== null) item.review_count = reviewCount;
                      out.push(item);
                    }
                    return out;
                  }
                  function extractStateShops() {
                    var out = [];
                    try {
                      var roots = [window.__INITIAL_STATE__, window.__NEXT_DATA__, window._pageData];
                      for (var r = 0; r < roots.length && out.length === 0; r++) {
                        var root = roots[r];
                        if (!root || typeof root !== 'object') continue;
                        var queue = [root];
                        var visited = 0;
                        while (queue.length > 0 && visited < 80 && out.length < 10) {
                          visited++;
                          var cur = queue.shift();
                          if (!cur || typeof cur !== 'object') continue;
                          if (Array.isArray(cur)) {
                            for (var i = 0; i < cur.length && out.length < 10; i++) {
                              var it = cur[i];
                              if (it && typeof it === 'object' && (it.shopName || it.shopId || it.shopUuid) && (it.shopName || it.name)) {
                                out.push({
                                  shop_id: String(it.shopUuid || it.shopId || it.id || ('dp_st_' + i)),
                                  name: clean(it.shopName || it.name).slice(0, 120),
                                  district: clean(it.regionName || it.district).slice(0, 80),
                                  category: clean(it.categoryName || it.mainCategoryName).slice(0, 80),
                                  address: clean(it.address).slice(0, 200),
                                  opening_hours: clean(it.businessHours || it.openTime).slice(0, 120),
                                  public_rating: it.shopPowerRate || it.shopPower || it.score || it.starScore || it.rating || null,
                                  avg_price: clean(it.avgPrice || it.priceText).slice(0, 40)
                                });
                              } else if (it && typeof it === 'object') {
                                queue.push(it);
                              }
                            }
                          } else {
                            var keys = Object.keys(cur);
                            for (var k = 0; k < keys.length; k++) {
                              var key = keys[k];
                              var low = key.toLowerCase();
                              if (low.indexOf('coupon') !== -1 || low.indexOf('member') !== -1 || low.indexOf('deal') !== -1 || low.indexOf('user') !== -1) continue;
                              var v = cur[key];
                              if (v && typeof v === 'object') queue.push(v);
                            }
                          }
                        }
                      }
                    } catch (_) {}
                    return out;
                  }
                  try {
                    var host = String(location.hostname || '').toLowerCase();
                    var path = String(location.pathname || '').toLowerCase();
                    var text = (document.body && document.body.innerText) ? document.body.innerText : '';

                    var verifyEl = document.querySelector('#yodaBox, .yoda-verify, [class*="slider-verify"], iframe[src*="verify.meituan"]');
                    var isVerify = host.indexOf('verify.') !== -1 || path.indexOf('/verify') !== -1 ||
                      isVisible(verifyEl) ||
                      text.indexOf('身份核实') !== -1 || text.indexOf('拖动滑块') !== -1 ||
                      text.indexOf('验证中心') !== -1 || text.indexOf('安全验证') !== -1 ||
                      text.indexOf('请完成验证') !== -1 || text.indexOf('人机验证') !== -1 ||
                      text.indexOf('向右滑动') !== -1 || text.indexOf('访问异常') !== -1;
                    if (isVerify) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'challenge_required', reason: '大众点评触发滑块/安全验证' }));
                      return;
                    }

                    var loginModal = document.querySelector('.login-modal, .login-container, .easy-login, iframe[src*="account.dianping"]');
                    var isLoginWall = host.indexOf('account.dianping') !== -1 || host.indexOf('maccount.dianping') !== -1 ||
                      path.indexOf('/login') !== -1 || path.indexOf('/pclogin') !== -1 ||
                      isVisible(loginModal) ||
                      text.indexOf('扫码登录') !== -1 || text.indexOf('登录后查看') !== -1 ||
                      text.indexOf('登录后搜索') !== -1 || text.indexOf('请先登录') !== -1;

                    var shops = extractPcShopList();
                    if (shops.length === 0) shops = extractStateShops();
                    if (shops.length > 0) {
                      if (document.readyState === 'loading' && shops.length < 10 && !isFinal) {
                        return;
                      }
                      bridge.postMessage(JSON.stringify({
                        callId: CALL_ID,
                        type: 'extraction_result',
                        shops: shops,
                        explicit_empty: false,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      }));
                      return;
                    }

                    if (isLoginWall) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'challenge_required', reason: '大众点评搜索需要登录账号（支持桌面二维码扫码登录）' }));
                      return;
                    }

                    var hasEmptyMarker = !!document.querySelector('.not-found-words, .empty-list, .no-result, [class*="empty-state"]') ||
                      text.indexOf('没有找到符合条件的商户') !== -1 || text.indexOf('没有找到相关商户') !== -1 ||
                      text.indexOf('暂无相关商户') !== -1 || text.indexOf('暂未找到') !== -1 ||
                      text.indexOf('换个关键词试试') !== -1;
                    if (hasEmptyMarker) {
                      bridge.postMessage(JSON.stringify({
                        callId: CALL_ID,
                        type: 'extraction_result',
                        shops: [],
                        explicit_empty: true,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      }));
                      return;
                    }

                    if (isFinal) {
                      bridge.postMessage(JSON.stringify({
                        callId: CALL_ID,
                        type: 'extraction_result',
                        shops: [],
                        explicit_empty: false,
                        parser_empty: true,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      }));
                    }
                  } catch (e) {}
                })();
                """.trimIndent()
            } else {
                """
                (function() {
                  var CALL_ID = $quotedCallId;
                  var bridge = window.${IsolatedWebViewEngine.BRIDGE_NAME};
                  if (!bridge || typeof bridge.postMessage !== 'function') return;
                  var isFinal = !!window.${IsolatedWebViewEngine.FINAL_PROBE_FLAG};
                  function clean(v) {
                    return String(v === null || v === undefined ? '' : v).replace(/\s+/g, ' ').trim();
                  }
                  function isVisible(el) {
                    if (!el) return false;
                    try {
                      var st = window.getComputedStyle(el);
                      if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.05) return false;
                      var r = el.getBoundingClientRect();
                      return r.width > 8 && r.height > 8;
                    } catch (_) { return false; }
                  }
                  function firstText(selectors) {
                    for (var i = 0; i < selectors.length; i++) {
                      var el = document.querySelector(selectors[i]);
                      var t = clean(el ? el.textContent : '');
                      if (t) return t;
                    }
                    return '';
                  }
                  function extractFromXhrCache() {
                    try {
                      var cache = window.__xhrCache__;
                      if (!cache || typeof cache !== 'object') return null;
                      var keys = Object.keys(cache);
                      var shopPayload = null;
                      var fullName = '';
                      var rankText = '';
                      var extraDishes = [];
                      for (var i = 0; i < keys.length; i++) {
                        var k = String(keys[i] || '');
                        var entry = cache[k];
                        var data = entry && typeof entry === 'object' ? entry.data : null;
                        if (!data || typeof data !== 'object') continue;
                        if (k.indexOf('unify/shop.bin') !== -1) {
                          shopPayload = data;
                        } else if (k.indexOf('wxmapi/shop/shopinfo') !== -1) {
                          var info = data.shopInfo;
                          if (info && typeof info === 'object') {
                            if (info.shopName) fullName = clean(info.shopName);
                            var dishList = info.dishTagList || info.recommendDishes || [];
                            if (Array.isArray(dishList)) {
                              for (var d = 0; d < dishList.length && extraDishes.length < 6; d++) {
                                var dn = typeof dishList[d] === 'string' ? dishList[d] : (dishList[d] && (dishList[d].name || dishList[d].dishName || dishList[d].tagName));
                                if (dn) extraDishes.push(clean(dn));
                              }
                            }
                          }
                        } else if (k.indexOf('wxmapi/shop/rankinfo') !== -1) {
                          var ri = data.rankInfo;
                          if (ri && typeof ri === 'object') {
                            rankText = clean(ri.rankName || ri.title || '');
                          }
                        }
                      }
                      if (!shopPayload) return null;
                      var name = fullName;
                      if (!name) {
                        var base = clean(shopPayload.name || '');
                        var branch = clean(shopPayload.branchName || '');
                        name = (base && branch && base.indexOf(branch) === -1) ? (base + '(' + branch + ')') : base;
                      }
                      if (!name) return null;

                      var hours = '';
                      var biz = shopPayload.bizStatusTime;
                      if (biz && typeof biz === 'object') {
                        hours = [clean(biz.bizStatus), clean(biz.bizTime)].filter(Boolean).join(' ');
                      }
                      if (!hours && shopPayload.shopExtraInfo && Array.isArray(shopPayload.shopExtraInfo.shopExtraInfos)) {
                        var extras = shopPayload.shopExtraInfo.shopExtraInfos;
                        for (var e = 0; e < extras.length; e++) {
                          if (extras[e] && String(extras[e].name || '').indexOf('营业') !== -1) {
                            hours = clean(extras[e].value);
                            break;
                          }
                        }
                      }

                      var tel = clean(shopPayload.phoneNo || '');
                      if (!tel && Array.isArray(shopPayload.phoneNos) && shopPayload.phoneNos.length > 0) {
                        tel = clean(shopPayload.phoneNos[0]);
                      }
                      var avgPrice = shopPayload.avgPrice ? ('¥' + clean(shopPayload.avgPrice)) : '';
                      var rating = shopPayload.shopPowerRate || (shopPayload.shopPower ? Number(shopPayload.shopPower) / 10 : null);
                      var snippets = [];
                      if (rankText) snippets.push('榜单：' + rankText);
                      if (Array.isArray(shopPayload.scoreTextList) && shopPayload.scoreTextList.length > 0) {
                        snippets.push('分项评分：' + shopPayload.scoreTextList.map(clean).filter(Boolean).join(' '));
                      } else if (shopPayload.scoreText) {
                        snippets.push('分项评分：' + clean(shopPayload.scoreText));
                      }

                      return {
                        shop_id: clean(shopPayload.shopUuid || shopPayload.shopuuid || shopPayload.id || ''),
                        name: name.slice(0, 120),
                        category: clean(shopPayload.categoryName || '').slice(0, 80),
                        district: clean(shopPayload.regionName || '').slice(0, 80),
                        address: clean(shopPayload.address || '').slice(0, 200),
                        opening_hours: hours.slice(0, 120),
                        public_rating: rating,
                        review_count: shopPayload.voteTotal || null,
                        avg_price: avgPrice.slice(0, 40),
                        tel: tel.slice(0, 40),
                        recommended_dishes: extraDishes,
                        snippets: snippets
                      };
                    } catch (_) {}
                    return null;
                  }
                  function extractStructuredDetail() {
                    var xhrDetail = extractFromXhrCache();
                    if (xhrDetail) return xhrDetail;
                    try {
                      var ldNodes = document.querySelectorAll('script[type="application/ld+json"]');
                      for (var i = 0; i < ldNodes.length; i++) {
                        var obj = JSON.parse(ldNodes[i].textContent || '{}');
                        if (obj && obj.name) {
                          return {
                            name: clean(obj.name).slice(0, 120),
                            address: obj.address && obj.address.streetAddress ? clean(obj.address.streetAddress).slice(0, 200) : '',
                            opening_hours: Array.isArray(obj.openingHours) ? obj.openingHours.join(', ').slice(0, 120) : clean(obj.openingHours).slice(0, 120),
                            public_rating: obj.aggregateRating ? obj.aggregateRating.ratingValue : null,
                            avg_price: clean(obj.priceRange).slice(0, 40),
                            tel: clean(obj.telephone).slice(0, 40)
                          };
                        }
                      }
                      var st = window.__INITIAL_STATE__ || window.__NEXT_DATA__ || window._pageData;
                      if (st && typeof st === 'object') {
                        var info = st.shopInfo || (st.props && st.props.pageProps && st.props.pageProps.shopInfo) || null;
                        if (info && (info.shopName || info.name)) {
                          return {
                            shop_id: clean(info.shopUuid || info.shopId || ''),
                            name: clean(info.shopName || info.name).slice(0, 120),
                            category: clean(info.categoryName).slice(0, 80),
                            district: clean(info.regionName).slice(0, 80),
                            address: clean(info.address).slice(0, 200),
                            opening_hours: clean(info.businessHours || info.openTime).slice(0, 120),
                            public_rating: info.shopPowerRate || info.shopPower || info.score || info.starScore || null,
                            avg_price: clean(info.avgPrice || info.priceText).slice(0, 40),
                            tel: clean(info.phoneNo || info.tel).slice(0, 40)
                          };
                        }
                      }
                    } catch (_) {}
                    return null;
                  }
                  try {
                    var host = String(location.hostname || '').toLowerCase();
                    var path = String(location.pathname || '').toLowerCase();
                    var text = (document.body && document.body.innerText) ? document.body.innerText : '';

                    var verifyEl = document.querySelector('#yodaBox, .yoda-verify, [class*="slider-verify"], iframe[src*="verify.meituan"]');
                    if (host.indexOf('verify.') !== -1 || path.indexOf('/verify') !== -1 ||
                        isVisible(verifyEl) ||
                        text.indexOf('身份核实') !== -1 || text.indexOf('拖动滑块') !== -1 ||
                        text.indexOf('验证中心') !== -1 || text.indexOf('安全验证') !== -1 ||
                        text.indexOf('请完成验证') !== -1 || text.indexOf('人机验证') !== -1 ||
                        text.indexOf('访问异常') !== -1) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'challenge_required', reason: '大众点评详情页触发滑块/安全验证' }));
                      return;
                    }

                    var stDetail = extractStructuredDetail() || {};
                    var domName = firstText(['.shopName', 'h1.shop-name', 'h1', '.shop-name', '.shop-title']);
                    var domAddr = firstText(['.addressText', '#address', '.address', '.shop-address', '.shop-addr', '[class*="address"]']);
                    var bizState = firstText(['.biz-txt', '.open-state']);
                    var bizTime = firstText(['.biz-time', '.biz-hours', '.J-info-hours', '.business-hours', '.open-time', '[class*="hours"]']);
                    var domHours = [bizState, bizTime].filter(Boolean).join(' ');
                    var domPrice = firstText(['#avgPriceTitle', '.price', '.average', '.mean-price', '[class*="avgPrice"]']);
                    var domTel = firstText(['.desc-phone', '.shop-phone', '.tel .item', '[class*="phone"]']);

                    var scoreVal = stDetail.public_rating;
                    if (scoreVal === null || scoreVal === undefined || scoreVal === '') {
                      var starNode = document.querySelector('.mid-score, .star-score, .dp-star, .score, [class*="star-score"], [class*="score-"]');
                      if (starNode) {
                        var sm = clean(starNode.textContent).match(/\d+(?:\.\d+)?/);
                        if (sm) {
                          scoreVal = Number(sm[0]);
                        } else {
                          var cls = String(starNode.className || '');
                          var cm = cls.match(/(?:score|star)[_-](\d+)/);
                          if (cm) scoreVal = Number(cm[1]) / 10;
                        }
                      }
                    }

                    var dishEls = Array.from(document.querySelectorAll('.recommend-name a, a.recommend-name, .recommend-dish a, [class*="dishName"]')).slice(0, 10);
                    var domDishes = dishEls
                      .map(function(d) { return clean(d.textContent); })
                      .filter(function(t) { return t.length > 0 && t.length <= 18; })
                      .slice(0, 6);
                    var dishes = (Array.isArray(stDetail.recommended_dishes) && stDetail.recommended_dishes.length > 0)
                      ? stDetail.recommended_dishes.filter(function(t) { return t && t.length <= 18; }).slice(0, 6)
                      : domDishes;

                    var revEls = Array.from(document.querySelectorAll('.review-words, .review-truncated-words, .review-content, [class*="commentContent"], [class*="reviewText"]')).slice(0, 6);
                    var domSnippets = revEls.map(function(r) { return clean(r.textContent).slice(0, 260); }).filter(Boolean);
                    var snippets = (Array.isArray(stDetail.snippets) ? stDetail.snippets : []).concat(domSnippets).slice(0, 8);

                    var name = (stDetail.name || domName).slice(0, 120);
                    if (name.length > 0) {
                      var payload = {
                        callId: CALL_ID,
                        type: 'extraction_result',
                        shop_id: stDetail.shop_id || '',
                        name: name,
                        category: stDetail.category || firstText(['.category', '.breadcrumb a:last-child']),
                        district: stDetail.district || firstText(['.region', '[class*="region"]']),
                        address: (stDetail.address || domAddr).slice(0, 200),
                        opening_hours: (stDetail.opening_hours || domHours).slice(0, 120),
                        avg_price: (stDetail.avg_price || domPrice).slice(0, 40),
                        tel: (stDetail.tel || domTel).slice(0, 40),
                        recommended_dishes: dishes,
                        snippets: snippets,
                        explicit_empty: false,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      };
                      if (scoreVal !== null && scoreVal !== undefined && scoreVal !== '') payload.public_rating = scoreVal;
                      if (stDetail.review_count) payload.review_count = stDetail.review_count;
                      bridge.postMessage(JSON.stringify(payload));
                      return;
                    }

                    if (host.indexOf('account.dianping') !== -1 || host.indexOf('maccount.dianping') !== -1 ||
                        text.indexOf('扫码登录') !== -1 || text.indexOf('登录后查看') !== -1 || text.indexOf('请先登录') !== -1) {
                      bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'challenge_required', reason: '大众点评门店详情需要登录账号（支持桌面二维码扫码登录）' }));
                      return;
                    }

                    var hasEmptyMarker = text.indexOf('该商户不存在') !== -1 || text.indexOf('商户已关闭') !== -1 || text.indexOf('已歇业') !== -1 || text.indexOf('抱歉，您访问的页面不存在') !== -1;
                    if (hasEmptyMarker) {
                      bridge.postMessage(JSON.stringify({
                        callId: CALL_ID,
                        type: 'extraction_result',
                        name: '',
                        explicit_empty: true,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      }));
                      return;
                    }
                    if (isFinal) {
                      bridge.postMessage(JSON.stringify({
                        callId: CALL_ID,
                        type: 'extraction_result',
                        name: '',
                        explicit_empty: false,
                        parser_empty: true,
                        viewport_w: window.innerWidth || 0,
                        viewport_h: window.innerHeight || 0
                      }));
                    }
                  } catch (e) {}
                })();
                """.trimIndent()
            }
        }
    }
}
