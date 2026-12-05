package com.foodagent.app.edge

import com.foodagent.app.core.agent.DossierAssembler
import com.foodagent.app.core.agent.TurnFactLedger
import com.foodagent.app.core.edge.EdgeExecutionCallbacks
import com.foodagent.app.core.edge.OnDeviceDianpingRunner
import com.foodagent.app.core.edge.OnDeviceXhsRunner
import com.foodagent.app.core.edge.PlatformGentleRateLimiter
import com.foodagent.app.core.edge.WebViewExtractionDriver
import com.foodagent.app.core.edge.WebViewExtractionResult
import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.RestaurantCard
import com.foodagent.app.core.model.ShopPhotoUrlUtils
import com.foodagent.app.core.model.TurnTokenUsage
import com.foodagent.app.core.network.JsonMappers
import com.foodagent.app.core.storage.InMemoryAgentCacheStore
import com.foodagent.app.core.storage.InMemorySecretBackingStore
import com.foodagent.app.core.storage.SecretKeyStore
import com.foodagent.app.core.tools.AmapClient
import com.foodagent.app.core.tools.CtripClient
import com.foodagent.app.core.tools.LocalHistoryTool
import com.foodagent.app.core.tools.LocalTimeEngine
import com.foodagent.app.core.tools.OnDeviceToolRegistry
import com.foodagent.app.core.tools.ToolExecutionContext
import com.foodagent.app.core.tools.ToolExecutionResult
import com.foodagent.app.core.tools.ToolNames
import com.foodagent.app.core.tools.ToolStatus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * End-to-end verification of the real merchant cover + multi-photo gallery pipeline:
 * 1. ShopPhotoUrlUtils HTTPS upgrade, anti-garbage filtering, and CDN resize dedup.
 * 2. OnDeviceDianpingRunner search/detail extraction scripts & public-field photo whitelist.
 * 3. AmapClient POI `photos` extraction.
 * 4. TurnFactLedger -> DossierAssembler -> JsonMappers -> PinnedShop full photo round-trip.
 * 5. OnDeviceToolRegistry cache auto-invalidation for pre-photo cached payloads.
 * 6. Architectural guard forbidding misleading stock food drawables in feature UI.
 */
class ShopPhotoPipelineTest {

    @Test
    fun shopPhotoUrlUtils_normalizesHttps_rejectsGarbage_andDeduplicatesCdnVariantsPreservingSignedUrls() {
        // Protocol-relative & HTTP upgraded to HTTPS (cleartextTrafficPermitted=false safe)
        assertEquals(
            "https://p0.meituan.net/biztone/wangbaoqi_cover.jpg@660w_500h_1e_1c",
            ShopPhotoUrlUtils.normalize("//p0.meituan.net/biztone/wangbaoqi_cover.jpg@660w_500h_1e_1c")
        )
        assertEquals(
            "https://qcloud.dpfile.com/pc/dish_hotpot.jpg?k=signed123",
            ShopPhotoUrlUtils.normalize("http://qcloud.dpfile.com/pc/dish_hotpot.jpg?k=signed123")
        )

        // Reject avatars, icons, sprites, svgs, gifs, data URIs, tiny dimensions
        assertNull(ShopPhotoUrlUtils.normalize("https://p0.meituan.net/user/avatar_991.jpg"))
        assertNull(ShopPhotoUrlUtils.normalize("https://s3plus.meituan.net/v1/icon_star.png"))
        assertNull(ShopPhotoUrlUtils.normalize("https://p0.meituan.net/static/loading.gif"))
        assertNull(ShopPhotoUrlUtils.normalize("https://p0.meituan.net/static/logo.svg"))
        assertNull(ShopPhotoUrlUtils.normalize("data:image/png;base64,iVBORw0KGgo="))
        assertNull(ShopPhotoUrlUtils.normalize("https://p0.meituan.net/biztone/thumb_48x48.jpg"))

        // Canonical dedup keeps primaryCover at index 0, drops CDN resize duplicate, keeps distinct photos intact
        val deduped = ShopPhotoUrlUtils.deduplicatePhotos(
            primaryCover = "//p0.meituan.net/biztone/fish_cover.jpg@660w_500h_1e_1c",
            listOf(
                "http://p0.meituan.net/biztone/fish_cover.jpg@240w_180h_1e_1c", // same base image -> dropped
                "https://p0.meituan.net/user/headimg_123.jpg", // avatar -> rejected
                "https://qcloud.dpfile.com/pc/fish_pot_2.jpg?ek=tokenA",
                "http://store.is.autonavi.com/showpic/amap_storefront_3.jpg"
            ),
            maxCount = 10
        )
        assertEquals(3, deduped.size)
        assertEquals("https://p0.meituan.net/biztone/fish_cover.jpg@660w_500h_1e_1c", deduped[0])
        assertEquals("https://qcloud.dpfile.com/pc/fish_pot_2.jpg?ek=tokenA", deduped[1])
        assertEquals("https://store.is.autonavi.com/showpic/amap_storefront_3.jpg", deduped[2])
    }

    @Test
    fun dianpingRunner_extractScriptsTargetRealCoverAndAlbum_andWhitelistEmitsMultiPhotos() = runTest {
        var capturedSearchJs = ""
        var capturedDetailJs = ""
        val driver = object : WebViewExtractionDriver {
            override suspend fun extract(
                callId: String,
                platform: String,
                targetUrl: String,
                extractScriptJs: String,
                onAwaitingUser: suspend (String) -> Unit,
                onResumedRunning: suspend () -> Unit
            ): WebViewExtractionResult {
                return if (targetUrl.contains("/search/")) {
                    capturedSearchJs = extractScriptJs
                    WebViewExtractionResult.Success(
                        payload = JSONObject().put(
                            "shops",
                            JSONArray().put(
                                JSONObject()
                                    .put("shop_id", "dp_fish_01")
                                    .put("name", "匠岳·王宝器麻椒鱼(越溪店)")
                                    .put("public_rating", 4.5)
                                    .put("avg_price", "¥83")
                                    .put("cover_url", "//p0.meituan.net/biztone/wbq_cover.jpg")
                                    .put(
                                        "photo_urls",
                                        JSONArray()
                                            .put("//p0.meituan.net/biztone/wbq_cover.jpg")
                                            .put("http://p0.meituan.net/user/avatar_bad.jpg")
                                    )
                                    .put("personal_coupon", "SECRET_COUPON")
                            )
                        )
                    )
                } else {
                    capturedDetailJs = extractScriptJs
                    WebViewExtractionResult.Success(
                        payload = JSONObject()
                            .put("shop_id", "dp_fish_01")
                            .put("name", "匠岳·王宝器麻椒鱼(越溪店)")
                            .put("public_rating", 4.5)
                            .put("avg_price", "¥83")
                            .put("defaultPic", "//p0.meituan.net/biztone/wbq_official_cover.jpg@800w_600h")
                            .put(
                                "photo_urls",
                                JSONArray()
                                    .put("http://p0.meituan.net/biztone/wbq_official_cover.jpg@240w_180h")
                                    .put("//qcloud.dpfile.com/pc/wbq_pot_dish.jpg")
                                    .put("http://qcloud.dpfile.com/pc/wbq_interior.jpg")
                            )
                            .put("member_discount", "VIP_ONLY")
                    )
                }
            }
        }

        val runner = OnDeviceDianpingRunner(
            driver = driver,
            rateLimiter = PlatformGentleRateLimiter(minCooldownMs = 0L, maxCooldownMs = 0L),
            enableInternalCache = false
        )

        val searchOut = runner.execute(
            capabilityId = "dianping_shop_search",
            args = JSONObject().put("keyword", "王宝器麻椒鱼").put("city", "苏州"),
            callbacks = EdgeExecutionCallbacks(callId = "dp_s1")
        )
        assertTrue("Search JS must inspect .pic img", capturedSearchJs.contains(".pic img"))
        assertTrue("Search JS must emit cover_url", capturedSearchJs.contains("cover_url"))
        val searchShop = searchOut.payload.getJSONArray("shops").getJSONObject(0)
        assertEquals("https://p0.meituan.net/biztone/wbq_cover.jpg", searchShop.getString("cover_url"))
        assertEquals(1, searchShop.getJSONArray("photo_urls").length())
        assertFalse(searchShop.has("personal_coupon"))

        val detailOut = runner.execute(
            capabilityId = "dianping_shop_detail",
            args = JSONObject().put("shop_id", "dp_fish_01").put("city", "苏州"),
            callbacks = EdgeExecutionCallbacks(callId = "dp_d1")
        )
        assertTrue("Detail JS must prioritize defaultPic", capturedDetailJs.contains("defaultPic"))
        assertTrue("Detail JS must collect DOM gallery + og:image", capturedDetailJs.contains("og:image"))
        assertEquals(
            "https://p0.meituan.net/biztone/wbq_official_cover.jpg@800w_600h",
            detailOut.payload.getString("cover_url")
        )
        val detailPhotos = detailOut.payload.getJSONArray("photo_urls")
        assertEquals(3, detailPhotos.length())
        assertEquals("https://qcloud.dpfile.com/pc/wbq_pot_dish.jpg", detailPhotos.getString(1))
        assertEquals("https://qcloud.dpfile.com/pc/wbq_interior.jpg", detailPhotos.getString(2))
        assertFalse(detailOut.payload.has("member_discount"))
    }

    @Test
    fun amapClient_extractsPoiPhotosIntoGeoPlaceFactAndJson() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val keyStore = SecretKeyStore(
                backing = InMemorySecretBackingStore(),
                allowLocalhostHttpForTests = true
            ).apply { setAmapApiKey("amap_photo_test_key") }
            val client = AmapClient(
                secretKeyStore = keyStore,
                baseUrl = server.url("/").toString().trimEnd('/'),
                minIntervalMs = 0L,
                backoffDelaysMs = longArrayOf(5L)
            )
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "status": "1",
                      "infocode": "10000",
                      "pois": [
                        {
                          "id": "B0FFG99887",
                          "name": "匠岳·王宝器麻椒鱼(越溪店)",
                          "location": "120.6138,31.2245",
                          "address": "吴中区越溪SM广场2层",
                          "cityname": "苏州市",
                          "adname": "吴中区",
                          "type": "餐饮服务;中餐厅;鱼火锅",
                          "photos": [
                            { "title": "门头", "url": "http://store.is.autonavi.com/showpic/wbq_amap_1.jpg" },
                            { "title": "锅底", "url": "//store.is.autonavi.com/showpic/wbq_amap_2.jpg" },
                            { "title": "图标", "url": "https://store.is.autonavi.com/static/icon_bad.svg" }
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )

            val res = client.resolveLocation("匠岳·王宝器麻椒鱼", "苏州")
            val pois = res.getJSONArray("pois")
            assertEquals(1, pois.length())
            val first = pois.getJSONObject(0)
            assertEquals("https://store.is.autonavi.com/showpic/wbq_amap_1.jpg", first.getString("cover_url"))
            val photoArr = first.getJSONArray("photo_urls")
            assertEquals(2, photoArr.length())
            assertEquals("https://store.is.autonavi.com/showpic/wbq_amap_1.jpg", photoArr.getString(0))
            assertEquals("https://store.is.autonavi.com/showpic/wbq_amap_2.jpg", photoArr.getString(1))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun ledgerAssemblerAndJsonMappers_preserveDianpingCoverFirst_multiPhotoGallery_andPinnedShopCover() = runBlocking {
        val ledger = TurnFactLedger()
        // 1. Dianping search provides initial cover
        ledger.registerToolResult(
            ToolNames.DIANPING_SHOP_SEARCH,
            JSONObject().put("keyword", "王宝器麻椒鱼"),
            ToolExecutionResult(
                toolName = ToolNames.DIANPING_SHOP_SEARCH,
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject().put(
                    "shops",
                    JSONArray().put(
                        JSONObject()
                            .put("shop_id", "dp_wbq_1")
                            .put("name", "匠岳·王宝器麻椒鱼(越溪店)")
                            .put("city", "苏州")
                            .put("category", "鱼火锅")
                            .put("rating", 4.5)
                            .put("avg_price", "¥83")
                            .put("address", "越溪SM广场2层")
                            .put("cover_url", "https://p0.meituan.net/biztone/wbq_search_cover.jpg")
                            .put("photo_urls", JSONArray().put("https://p0.meituan.net/biztone/wbq_search_cover.jpg"))
                    )
                )
            )
        )
        // 2. Dianping detail enriches official storefront cover + multi-photo album
        ledger.registerToolResult(
            ToolNames.DIANPING_SHOP_DETAIL,
            JSONObject().put("shop_id", "dp_wbq_1"),
            ToolExecutionResult(
                toolName = ToolNames.DIANPING_SHOP_DETAIL,
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject()
                    .put("shop_id", "dp_wbq_1")
                    .put("name", "匠岳·王宝器麻椒鱼(越溪店)")
                    .put("city", "苏州")
                    .put("category", "鱼火锅")
                    .put("rating", 4.5)
                    .put("avg_price", "¥83")
                    .put("address", "越溪SM广场2层")
                    .put("cover_url", "https://p0.meituan.net/biztone/wbq_detail_cover.jpg")
                    .put(
                        "photo_urls",
                        JSONArray()
                            .put("https://p0.meituan.net/biztone/wbq_detail_cover.jpg")
                            .put("https://qcloud.dpfile.com/pc/wbq_dish_1.jpg")
                            .put("https://qcloud.dpfile.com/pc/wbq_env_2.jpg")
                    )
            )
        )
        // 3. AMap POI provides coordinates + secondary storefront photo
        ledger.registerToolResult(
            ToolNames.GEO_RESOLVE_LOCATION,
            JSONObject().put("keyword", "匠岳·王宝器麻椒鱼(越溪店)"),
            ToolExecutionResult(
                toolName = ToolNames.GEO_RESOLVE_LOCATION,
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject().put(
                    "pois",
                    JSONArray().put(
                        JSONObject()
                            .put("poi_id", "B0FFG99887")
                            .put("name", "匠岳·王宝器麻椒鱼(越溪店)")
                            .put("address", "吴中区越溪SM广场2层")
                            .put("district", "吴中区")
                            .put("city", "苏州")
                            .put("lat", 31.2245)
                            .put("lng", 120.6138)
                            .put(
                                "photo_urls",
                                JSONArray().put("https://store.is.autonavi.com/showpic/wbq_amap_front.jpg")
                            )
                    )
                )
            )
        )

        // Verify ledger turn memory snapshot serialization preserves multi-photo album
        val exported = ledger.exportTurnMemorySummary(
            turnId = "turn_photo_1",
            userQuery = "王宝器麻椒鱼怎么样",
            answerSummary = "推荐王宝器麻椒鱼",
            dossierJson = "{}"
        )
        val restoredLedger = TurnFactLedger().apply {
            restoreFromPriorSummaries(listOf(exported))
        }
        assertEquals(1, restoredLedger.allShops().size)
        assertTrue(restoredLedger.allShops().first().photoUrls.size >= 3)

        val outcome = DossierAssembler().assemble(
            visibleMarkdown = "推荐匠岳·王宝器麻椒鱼(越溪店)。",
            rawDossierJson = """{"restaurants":[{"name":"匠岳·王宝器麻椒鱼(越溪店)","shop_id":"s1","poi_id":"p1"}]}""",
            ledger = restoredLedger,
            config = AppConfig(enableAmap = false),
            cityHint = "苏州",
            unverifiedSourcesFromRun = emptyList(),
            tokenUsage = TurnTokenUsage(promptTokens = 100, completionTokens = 50, rounds = 1),
            nowEpochMs = 1_733_212_800_000L,
            timeZoneId = "Asia/Shanghai",
            geoResolver = { _, _ -> null }
        )
        val parsed = JsonMappers.parseRestaurantList(outcome.resultJson.optJSONArray("restaurants"))
        assertEquals(1, parsed.size)
        val shop: RestaurantCard = parsed.first()

        // Dianping official detail cover MUST be index 0; Dianping album + search + AMap follow deduplicated
        assertEquals("https://p0.meituan.net/biztone/wbq_detail_cover.jpg", shop.coverUrl)
        assertEquals("https://p0.meituan.net/biztone/wbq_detail_cover.jpg", shop.effectivePhotos.first())
        assertTrue("Expected multi-photo album >= 4", shop.effectivePhotos.size >= 4)
        assertTrue(shop.effectivePhotos.contains("https://qcloud.dpfile.com/pc/wbq_dish_1.jpg"))
        assertTrue(shop.effectivePhotos.contains("https://store.is.autonavi.com/showpic/wbq_amap_front.jpg"))

        // Verify PinnedShop carries coverUrl across JSON round-trip
        val pinned = shop.toPinnedShop()
        assertEquals("https://p0.meituan.net/biztone/wbq_detail_cover.jpg", pinned.coverUrl)
        val restoredPin = JsonMappers.pinnedShopFromJson(JsonMappers.pinnedShopToJson(pinned))
        assertNotNull(restoredPin)
        assertEquals("https://p0.meituan.net/biztone/wbq_detail_cover.jpg", restoredPin!!.coverUrl)
    }

    @Test
    fun toolRegistry_autoInvalidatesLegacyPrePhotoCacheAndReFetchesWithSchemaV2() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val nowMs = 1_700_000_000_000L
            val cacheStore = InMemoryAgentCacheStore(clockMs = { nowMs })
            val keyStore = SecretKeyStore(
                backing = InMemorySecretBackingStore(),
                allowLocalhostHttpForTests = true
            ).apply { setAmapApiKey("amap_cache_schema_test") }

            val dpCalls = AtomicInteger(0)
            val dpDriver = object : WebViewExtractionDriver {
                override suspend fun extract(
                    callId: String,
                    platform: String,
                    targetUrl: String,
                    extractScriptJs: String,
                    onAwaitingUser: suspend (String) -> Unit,
                    onResumedRunning: suspend () -> Unit
                ): WebViewExtractionResult {
                    dpCalls.incrementAndGet()
                    return WebViewExtractionResult.Success(
                        payload = JSONObject()
                            .put("shop_id", "dp_legacy_1")
                            .put("name", "王宝器麻椒鱼")
                            .put("public_rating", 4.5)
                            .put("cover_url", "https://p0.meituan.net/biztone/fresh_real_cover.jpg")
                            .put(
                                "photo_urls",
                                JSONArray()
                                    .put("https://p0.meituan.net/biztone/fresh_real_cover.jpg")
                                    .put("https://p0.meituan.net/biztone/fresh_dish_2.jpg")
                            )
                    )
                }
            }

            val baseUrl = server.url("/").toString().trimEnd('/')
            val registry = OnDeviceToolRegistry(
                cacheStore = cacheStore,
                amapClient = AmapClient(keyStore, baseUrl = baseUrl, minIntervalMs = 0L),
                timeEngine = LocalTimeEngine(),
                ctripClient = CtripClient(mCtripBaseUrl = baseUrl, hkTripBaseUrl = baseUrl),
                xhsRunner = OnDeviceXhsRunner(dpDriver, PlatformGentleRateLimiter(0L, 0L), enableInternalCache = false),
                dianpingRunner = OnDeviceDianpingRunner(dpDriver, PlatformGentleRateLimiter(0L, 0L), enableInternalCache = false),
                localHistoryTool = LocalHistoryTool(cacheStore),
                secretRedactor = { it },
                clockMs = { nowMs },
                webViewLoginChecker = { true }
            )

            val args = JSONObject().put("shop_id", "dp_legacy_1").put("city", "苏州")
            val ctx = ToolExecutionContext(
                sessionId = "s_cache",
                turnId = "t1",
                callId = "c1",
                config = AppConfig(webViewCooldownMs = 0L),
                ephemeralGpsWgs84 = null,
                pinnedShops = emptyList(),
                nowEpochMs = nowMs
            )

            // Seed cache once to discover exact cache key, then overwrite with legacy schema-less photo-less entry
            val firstRes = registry.execute(ToolNames.DIANPING_SHOP_DETAIL, args, ctx)
            assertEquals(1, dpCalls.get())
            assertFalse(firstRes.cacheHit)

            // Second call hits fresh schema v2 cache
            val secondRes = registry.execute(ToolNames.DIANPING_SHOP_DETAIL, args, ctx)
            assertEquals(1, dpCalls.get())
            assertTrue(secondRes.cacheHit)
            assertEquals("https://p0.meituan.net/biztone/fresh_real_cover.jpg", secondRes.factPayload.getString("cover_url"))

            // Simulate pre-v1.5.2 legacy cache entry (missing `shop_photo_schema` and missing photos)
            val legacyEnvelope = JSONObject()
                .put("status", ToolStatus.OK_WITH_DATA.name)
                .put(
                    "factPayload",
                    JSONObject().put("shop_id", "dp_legacy_1").put("name", "王宝器麻椒鱼")
                )
            val cacheKeyField = InMemoryAgentCacheStore::class.java.getDeclaredField("toolCache")
            cacheKeyField.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            val internalMap = cacheKeyField.get(cacheStore) as MutableMap<String, Any>
            val realKey = internalMap.keys.first()
            cacheStore.putToolCache(realKey, ToolNames.DIANPING_SHOP_DETAIL, legacyEnvelope.toString(), 60_000L, nowMs)

            // Third call MUST auto-invalidate stale pre-photo entry and re-fetch real cover + multi-photo!
            val thirdRes = registry.execute(ToolNames.DIANPING_SHOP_DETAIL, args, ctx)
            assertEquals(2, dpCalls.get())
            assertFalse("Legacy photo-less cache MUST be auto-invalidated", thirdRes.cacheHit)
            assertEquals("https://p0.meituan.net/biztone/fresh_real_cover.jpg", thirdRes.factPayload.getString("cover_url"))
            assertEquals(2, thirdRes.factPayload.getJSONArray("photo_urls").length())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun architecturalGuard_featureUiNeverUsesMisleadingStockFoodDrawableFallback() {
        val candidates = listOf(
            File("src/main/java/com/foodagent/app/feature"),
            File("app/src/main/java/com/foodagent/app/feature")
        )
        val featureRoot = candidates.firstOrNull { it.exists() && it.isDirectory }
            ?: error("Could not locate feature UI source directory from ${File(".").absolutePath}")

        val ktFiles = featureRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("Expected feature .kt files under ${featureRoot.path}", ktFiles.isNotEmpty())

        val violations = mutableListOf<String>()
        ktFiles.forEach { file ->
            val text = file.readText()
            if (text.contains("fallbackShopDrawableRes") ||
                text.contains("img_soup_dumplings") ||
                text.contains("img_noodles_bowl") ||
                text.contains("img_dimsum_basket") ||
                text.contains("img_tea_ceremony")
            ) {
                violations.add(file.name)
            }
        }
        assertTrue(
            "Feature UI must NEVER render deceptive stock food photos for shops; violations: $violations",
            violations.isEmpty()
        )
    }
}
