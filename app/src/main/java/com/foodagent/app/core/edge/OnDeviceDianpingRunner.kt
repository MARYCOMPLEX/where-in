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
                val kw = optClean(args, "keyword").ifBlank { optClean(args, "shop_name") }
                if (kw.isEmpty()) return null
                "https://m.dianping.com/shoplist/search?keyword=${URLEncoder.encode(kw, "UTF-8")}"
            }
            "dianping.shop.detail" -> {
                val shopId = optClean(args, "shop_id").ifBlank { optClean(args, "shopId") }
                if (shopId.isEmpty()) return null
                "https://m.dianping.com/shop/${URLEncoder.encode(shopId, "UTF-8")}"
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
            put("avg_price", avgPrice)
            put("average_price", avgPrice)
            if (tel.isNotEmpty()) put("tel", tel)
            if (dishes.length() > 0) put("recommended_dishes", dishes)
            if (snippets.length() > 0) put("snippets", snippets)
            put("collected_at", collectedAt)
        }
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
         * Dual-path strictly read-only Dianping extraction script with 4s SPA polling.
         * Path 1: Reads public initial state (`__INITIAL_STATE__` / `__NEXT_DATA__` / `_pageData`)
         *         or `<script type="application/ld+json">`, picking ONLY public shop fields and
         *         explicitly excluding personal coupons, member discounts, or account fields.
         * Path 2: Multi-set DOM CSS selectors fallback.
         * NEVER touches `document.cookie`, `localStorage`, `sessionStorage`, or auth fields!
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
                  var attempts = 0;
                  var MAX_ATTEMPTS = 10;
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
                                  name: String(it.shopName || it.name || '').trim().slice(0, 120),
                                  district: String(it.regionName || it.district || '').trim().slice(0, 80),
                                  category: String(it.categoryName || it.mainCategoryName || '').trim().slice(0, 80),
                                  address: String(it.address || '').trim().slice(0, 200),
                                  opening_hours: String(it.businessHours || it.openTime || '').trim().slice(0, 120),
                                  public_rating: it.shopPower || it.score || it.starScore || it.rating || null,
                                  avg_price: String(it.avgPrice || it.priceText || '').trim().slice(0, 40)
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
                  function extractDomShops() {
                    var selectors = ['a[href*="/shop/"]', '.shop-item', '.shop-list li', '[class*="shop-card"]', '[class*="shopCard"]'];
                    var rows = [];
                    for (var s = 0; s < selectors.length; s++) {
                      var found = Array.from(document.querySelectorAll(selectors[s]));
                      if (found.length > 0) { rows = found.slice(0, 10); break; }
                    }
                    return rows.map(function(el, idx) {
                      var link = el.tagName === 'A' ? el : el.querySelector('a[href*="/shop/"]');
                      var href = link ? (link.getAttribute('href') || '') : '';
                      var m = href.match(/shop\/([a-zA-Z0-9]+)/);
                      var titleEl = el.querySelector('.shop-name, .shopName, h3, .title') || el;
                      var scoreEl = el.querySelector('.star-score, .score, [class*="score"]');
                      var priceEl = el.querySelector('.avg-price, .price, [class*="price"]');
                      var regionEl = el.querySelector('.region, .district, [class*="region"]');
                      return {
                        shop_id: m ? m[1] : ('dp_dom_' + idx),
                        name: (titleEl.innerText || '').trim().slice(0, 100),
                        district: regionEl ? (regionEl.innerText || '').trim().slice(0, 80) : '',
                        address: '',
                        opening_hours: '',
                        public_rating: scoreEl ? (scoreEl.innerText || '').trim() : null,
                        avg_price: priceEl ? (priceEl.innerText || '').trim().slice(0, 40) : ''
                      };
                    }).filter(function(s) { return s.name.length > 0; });
                  }
                  function poll() {
                    try {
                      attempts += 1;
                      var text = (document.body && document.body.innerText) ? document.body.innerText : '';
                      if (text.indexOf('拖动滑块') !== -1 || text.indexOf('安全验证') !== -1 || text.indexOf('请完成验证') !== -1 || location.hostname.indexOf('verify') !== -1) {
                        bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'challenge_required', reason: '大众点评触发滑块安全验证' }));
                        return;
                      }
                      var shops = extractStateShops();
                      if (shops.length === 0) shops = extractDomShops();
                      if (shops.length > 0) {
                        bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'extraction_result', shops: shops, explicit_empty: false }));
                        return;
                      }
                      var hasEmptyMarker = !!document.querySelector('.empty-list, .no-result, [class*="empty-state"]') ||
                        text.indexOf('没有找到相关商户') !== -1 || text.indexOf('暂无相关商户') !== -1 || text.indexOf('暂未找到') !== -1;
                      if (hasEmptyMarker) {
                        bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'extraction_result', shops: [], explicit_empty: true }));
                        return;
                      }
                      if (attempts < MAX_ATTEMPTS) {
                        setTimeout(poll, 400);
                      } else {
                        bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'extraction_result', shops: [], explicit_empty: false, parser_empty: true }));
                      }
                    } catch (e) {}
                  }
                  poll();
                })();
                """.trimIndent()
            } else {
                """
                (function() {
                  var CALL_ID = $quotedCallId;
                  var bridge = window.${IsolatedWebViewEngine.BRIDGE_NAME};
                  if (!bridge || typeof bridge.postMessage !== 'function') return;
                  var attempts = 0;
                  var MAX_ATTEMPTS = 10;
                  function extractStructuredDetail() {
                    try {
                      var ldNodes = document.querySelectorAll('script[type="application/ld+json"]');
                      for (var i = 0; i < ldNodes.length; i++) {
                        var obj = JSON.parse(ldNodes[i].textContent || '{}');
                        if (obj && obj.name) {
                          return {
                            name: String(obj.name).trim().slice(0, 120),
                            address: obj.address && obj.address.streetAddress ? String(obj.address.streetAddress).slice(0, 200) : '',
                            opening_hours: Array.isArray(obj.openingHours) ? obj.openingHours.join(', ').slice(0, 120) : String(obj.openingHours || '').slice(0, 120),
                            public_rating: obj.aggregateRating ? obj.aggregateRating.ratingValue : null,
                            avg_price: String(obj.priceRange || '').slice(0, 40),
                            tel: String(obj.telephone || '').slice(0, 40)
                          };
                        }
                      }
                      var st = window.__INITIAL_STATE__ || window.__NEXT_DATA__ || window._pageData;
                      if (st && typeof st === 'object') {
                        var info = st.shopInfo || (st.props && st.props.pageProps && st.props.pageProps.shopInfo) || null;
                        if (info && (info.shopName || info.name)) {
                          return {
                            shop_id: String(info.shopUuid || info.shopId || ''),
                            name: String(info.shopName || info.name || '').trim().slice(0, 120),
                            category: String(info.categoryName || '').trim().slice(0, 80),
                            district: String(info.regionName || '').trim().slice(0, 80),
                            address: String(info.address || '').trim().slice(0, 200),
                            opening_hours: String(info.businessHours || info.openTime || '').trim().slice(0, 120),
                            public_rating: info.shopPower || info.score || info.starScore || null,
                            avg_price: String(info.avgPrice || info.priceText || '').trim().slice(0, 40),
                            tel: String(info.phoneNo || info.tel || '').trim().slice(0, 40)
                          };
                        }
                      }
                    } catch (_) {}
                    return null;
                  }
                  function poll() {
                    try {
                      attempts += 1;
                      var text = (document.body && document.body.innerText) ? document.body.innerText : '';
                      if (text.indexOf('拖动滑块') !== -1 || text.indexOf('安全验证') !== -1 || text.indexOf('请完成验证') !== -1 || location.hostname.indexOf('verify') !== -1) {
                        bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'challenge_required', reason: '大众点评详情页触发滑块验证' }));
                        return;
                      }
                      var stDetail = extractStructuredDetail() || {};
                      var nameEl = document.querySelector('h1, .shop-name, .shopName, [class*="shopTitle"]');
                      var addrEl = document.querySelector('.address, .shop-address, [class*="address"]');
                      var hoursEl = document.querySelector('.business-hours, [class*="hours"], [class*="openTime"]');
                      var scoreEl = document.querySelector('.star-score, .shop-score, [class*="scoreNum"]');
                      var priceEl = document.querySelector('.avg-price, [class*="avgPrice"], [class*="price"]');
                      var dishEls = Array.from(document.querySelectorAll('.recommend-dish, [class*="dishName"], [class*="dish"]')).slice(0, 6);
                      var revEls = Array.from(document.querySelectorAll('.review-content, [class*="commentContent"], [class*="reviewText"]')).slice(0, 6);
                      var name = (stDetail.name || (nameEl ? nameEl.innerText.trim() : '')).slice(0, 120);
                      if (name.length > 0) {
                        var payload = {
                          callId: CALL_ID,
                          type: 'extraction_result',
                          shop_id: stDetail.shop_id || '',
                          name: name,
                          category: stDetail.category || '',
                          district: stDetail.district || '',
                          address: (stDetail.address || (addrEl ? addrEl.innerText.trim() : '')).slice(0, 200),
                          opening_hours: (stDetail.opening_hours || (hoursEl ? hoursEl.innerText.trim() : '')).slice(0, 120),
                          avg_price: (stDetail.avg_price || (priceEl ? priceEl.innerText.trim() : '')).slice(0, 40),
                          tel: stDetail.tel || '',
                          recommended_dishes: dishEls.map(function(d) { return (d.innerText || '').trim().slice(0, 40); }).filter(Boolean),
                          snippets: revEls.map(function(r) { return (r.innerText || '').trim().slice(0, 260); }).filter(Boolean),
                          explicit_empty: false
                        };
                        var scoreVal = stDetail.public_rating || (scoreEl ? scoreEl.innerText.trim() : null);
                        if (scoreVal !== null && scoreVal !== '') payload.public_rating = scoreVal;
                        bridge.postMessage(JSON.stringify(payload));
                        return;
                      }
                      var hasEmptyMarker = text.indexOf('该商户不存在') !== -1 || text.indexOf('商户已关闭') !== -1 || text.indexOf('已歇业') !== -1;
                      if (hasEmptyMarker) {
                        bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'extraction_result', name: '', explicit_empty: true }));
                        return;
                      }
                      if (attempts < MAX_ATTEMPTS) {
                        setTimeout(poll, 400);
                      } else {
                        bridge.postMessage(JSON.stringify({ callId: CALL_ID, type: 'extraction_result', name: '', explicit_empty: false, parser_empty: true }));
                      }
                    } catch (e) {}
                  }
                  poll();
                })();
                """.trimIndent()
            }
        }
    }
}
