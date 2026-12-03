package com.foodagent.app.agent

import com.foodagent.app.core.agent.DossierAssembler
import com.foodagent.app.core.agent.DossierStreamSplitter
import com.foodagent.app.core.agent.TurnFactLedger
import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.TurnTokenUsage
import com.foodagent.app.core.network.JsonMappers
import com.foodagent.app.core.tools.ToolExecutionResult
import com.foodagent.app.core.tools.ToolStatus
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DossierAssemblerTest {

    @Test
    fun `DossierStreamSplitter never leaks backticks on char-by-char chunks or newline-free dossier fence`() {
        // Case 1: Char-by-char split with newline fence
        val splitter1 = DossierStreamSplitter()
        val full1 = "### 推荐结论\n优先去富春茶社。\n```dossier\n{\"restaurants\":[{\"name\":\"富春茶社\"}]}\n```"
        val emitted1 = StringBuilder()
        full1.forEach { ch -> emitted1.append(splitter1.append(ch.toString())) }
        val res1 = splitter1.finish()
        emitted1.append(res1.trailingFlushDelta)

        assertEquals("### 推荐结论\n优先去富春茶社。", res1.visibleMarkdown)
        assertFalse("UI stream must never contain backticks or dossier tag", emitted1.toString().contains("```"))
        assertFalse("UI stream must never contain dossier tag", emitted1.toString().contains("dossier"))
        assertEquals("{\"restaurants\":[{\"name\":\"富春茶社\"}]}", res1.rawDossierJson)

        // Case 2: Newline-free ```dossier{ split across boundary
        val splitter2 = DossierStreamSplitter()
        val chunks2 = listOf("正文内容", "\n`", "``", "dos", "sier", "{\"routes\":[\"r1\"]}", "```")
        val emitted2 = StringBuilder()
        chunks2.forEach { emitted2.append(splitter2.append(it)) }
        val res2 = splitter2.finish()
        emitted2.append(res2.trailingFlushDelta)

        assertEquals("正文内容", res2.visibleMarkdown)
        assertFalse(emitted2.toString().contains("`"))
        assertEquals("{\"routes\":[\"r1\"]}", res2.rawDossierJson)

        // Case 3: Normal markdown code block is NOT swallowed
        val splitter3 = DossierStreamSplitter()
        val normalMd = "示例：\n```kotlin\nval x = 1\n```\n结束"
        val emitted3 = StringBuilder()
        normalMd.forEach { ch -> emitted3.append(splitter3.append(ch.toString())) }
        val res3 = splitter3.finish()
        emitted3.append(res3.trailingFlushDelta)

        assertEquals(normalMd, emitted3.toString())
        assertNull(res3.rawDossierJson)
    }

    @Test
    fun `drops hallucinated IDs ignores LLM fabricated values and grounds snake_case hotels and markers for JsonMappers`() = runBlocking {
        val ledger = TurnFactLedger()

        // Seed real ledger records: s1 (Dianping), p1 (Amap POI), n1 (XHS), h1 (Ctrip), r1 (Route), m1 (Matrix), w1 (Weather), t1 (Time)
        ledger.registerToolResult(
            "dianping_shop_search",
            JSONObject().put("keyword", "富春茶社"),
            ToolExecutionResult(
                toolName = "dianping_shop_search",
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject().put(
                    "shops",
                    JSONArray().put(
                        JSONObject()
                            .put("shop_id", "dp_1001")
                            .put("name", "富春茶社(得胜桥店)")
                            .put("city", "泰州")
                            .put("category", "淮扬早茶")
                            .put("rating", 4.7)
                            .put("average_price", 68)
                            .put("district", "海陵区")
                            .put("address", "得胜桥路12号")
                            .put("opening_hours", "06:30-13:30")
                    )
                )
            )
        )
        ledger.registerToolResult(
            "geo_resolve_location",
            JSONObject().put("keyword", "富春茶社"),
            ToolExecutionResult(
                toolName = "geo_resolve_location",
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject().put(
                    "pois",
                    JSONArray().put(
                        JSONObject()
                            .put("poi_id", "B001")
                            .put("name", "富春茶社(得胜桥店)")
                            .put("address", "海陵区得胜桥路12号")
                            .put("district", "海陵区")
                            .put("city", "泰州")
                            .put("lat", 32.4558)
                            .put("lng", 119.9231)
                    )
                )
            )
        )
        ledger.registerToolResult(
            "xhs_notes_search",
            JSONObject().put("keyword", "泰州早茶"),
            ToolExecutionResult(
                toolName = "xhs_notes_search",
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject().put(
                    "notes",
                    JSONArray().put(
                        JSONObject()
                            .put("note_id", "note_01")
                            .put("title", "泰州本地人早茶攻略")
                            .put("excerpt", "富春蟹黄汤包皮薄汁多，建议8点前到")
                            .put("likes", 320)
                    )
                )
            )
        )
        ledger.registerToolResult(
            "ctrip_hotel_search",
            JSONObject().put("city", "泰州"),
            ToolExecutionResult(
                toolName = "ctrip_hotel_search",
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject().put(
                    "hotels",
                    JSONArray().put(
                        JSONObject()
                            .put("hotel_id", "ct_888")
                            .put("name", "汉庭酒店(泰州老街店)")
                            .put("brand", "汉庭")
                            .put("rating", 4.8)
                            .put("review_count", 512)
                            .put("price", 189)
                            .put("within_budget", true)
                            .put("year_label", "2024年装修")
                            .put("zone", "老街商圈")
                            .put("address", "海陵南路88号")
                            .put("lat", 32.4510)
                            .put("lng", 119.9200)
                            .put("has_king_bed", true)
                            .put("has_twin_bed", true)
                            .put("review_pros", JSONArray().put("隔音不错").put("新装修无异味"))
                            .put("review_caveats", JSONArray().put("早高峰停车略紧"))
                    )
                )
            )
        )
        ledger.registerToolResult(
            "geo_route_plan",
            JSONObject().put("origin", "汉庭").put("destination", "富春茶社"),
            ToolExecutionResult(
                toolName = "geo_route_plan",
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject()
                    .put("mode", "driving")
                    .put("origin_name", "汉庭酒店(泰州老街店)")
                    .put("destination_name", "富春茶社(得胜桥店)")
                    .put("distance_km", 1.8)
                    .put("duration_min", 7)
                    .put("taxi_cost_yuan", 10.0)
                    .put("summary", "驾车 1.80km · 约7分钟")
            )
        )
        ledger.registerToolResult(
            "geo_distance_matrix",
            JSONObject(),
            ToolExecutionResult(
                toolName = "geo_distance_matrix",
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject()
                    .put("mode", "driving")
                    .put(
                        "cells",
                        JSONArray().put(
                            JSONObject()
                                .put("origin_name", "汉庭酒店(泰州老街店)")
                                .put("destination_name", "富春茶社(得胜桥店)")
                                .put("distance_km", 1.8)
                                .put("duration_min", 7)
                        )
                    )
            )
        )
        ledger.registerToolResult(
            "geo_weather",
            JSONObject().put("city", "泰州"),
            ToolExecutionResult(
                toolName = "geo_weather",
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject()
                    .put("city", "泰州")
                    .put("weather", "晴")
                    .put("temperature_c", 20)
                    .put("wind", "东南风 3级")
            )
        )

        // Dossier includes BOTH valid IDs AND hallucinated IDs + LLM-fabricated numbers that MUST be ignored
        val rawDossier = """
            {
              "restaurants": [
                {
                  "name": "富春茶社(得胜桥店)",
                  "shop_id": "s1",
                  "poi_id": "p1",
                  "note_ids": ["n1", "n999"],
                  "rating": 5.0,
                  "average_price": 999,
                  "lat": 10.0,
                  "lng": 10.0,
                  "one_liner": "老字号蟹黄汤包稳居第一",
                  "recommended_dishes": ["蟹黄汤包", "烫干丝"],
                  "pros": ["皮薄汁多"],
                  "cons": ["周末排队久"]
                },
                {
                  "name": "虚构评分店",
                  "shop_id": "s888",
                  "poi_id": "p888",
                  "rating": 4.9,
                  "average_price": 50,
                  "lat": 30.0,
                  "lng": 120.0
                }
              ],
              "hotels": [{"hotel_id": "h1"}, {"hotel_id": "h999"}],
              "routes": ["r1", "r999"],
              "matrix_ids": ["m1", "m999"],
              "weather_id": "w1",
              "evidence": [
                {"ref_id": "n1", "excerpt": "蟹黄汤包皮薄汁多", "stance": "positive"},
                {"ref_id": "n777", "excerpt": "编造的假引文", "stance": "positive"}
              ]
            }
        """.trimIndent()

        val assembler = DossierAssembler()
        val outcome = assembler.assemble(
            visibleMarkdown = "推荐富春茶社和汉庭酒店。",
            rawDossierJson = rawDossier,
            ledger = ledger,
            config = AppConfig(enableAmap = false),
            cityHint = "泰州",
            unverifiedSourcesFromRun = emptyList(),
            tokenUsage = TurnTokenUsage(promptTokens = 500, completionTokens = 100, rounds = 2),
            nowEpochMs = 1_733_212_800_000L,
            timeZoneId = "Asia/Shanghai",
            geoResolver = { _, _ -> null }
        )

        assertEquals("parsed_ok", outcome.dossierStatus)
        assertTrue(outcome.droppedHallucinatedIds.containsAll(listOf("n999", "s888", "p888", "h999", "r999", "m999", "n777")))

        // Feed resultJson straight into existing JsonMappers (D2 & D3 end-to-end verification!)
        val cards = JsonMappers.parseRestaurantList(outcome.resultJson.optJSONArray("restaurants"))
        assertEquals(2, cards.size)

        val fuchun = cards[0]
        assertEquals("dp_1001", fuchun.id)
        assertEquals(4.7, fuchun.rating!!, 0.001) // From ledger s1, NOT LLM's 5.0
        assertEquals("¥68", fuchun.averagePrice)  // From ledger s1, NOT LLM's 999
        assertEquals(32.4558, fuchun.lat!!, 0.0001) // From ledger p1, NOT LLM's 10.0
        assertEquals(119.9231, fuchun.lng!!, 0.0001)
        assertEquals("06:30-13:30", fuchun.openingHours)

        val fakeShop = cards[1]
        assertNull("Fabricated rating must be ignored", fakeShop.rating)
        assertNull("Fabricated price must be ignored", fakeShop.averagePrice)
        assertNull("Fabricated lat must be ignored", fakeShop.lat)

        val evidence = JsonMappers.parseEvidence(outcome.resultJson.optJSONArray("evidence"), cards)
        assertEquals(1, evidence.size) // Fabricated n777 was dropped!
        assertEquals("xhs", evidence[0].source)

        val plan = JsonMappers.parseSpatialPlan(outcome.resultJson.optJSONObject("spatialPlan"))
        assertNotNull(plan)
        assertEquals(1, plan!!.hotelCandidates.size)
        val h = plan.hotelCandidates[0]
        assertEquals("ct_888", h.hotelId)
        assertEquals(189, h.price)
        assertEquals(true, h.withinBudget)
        assertEquals("2024年装修", h.yearLabel)
        assertTrue(h.hasKingBed)
        assertTrue(h.hasTwinBed)
        assertEquals(listOf("隔音不错", "新装修无异味"), h.reviewPros)
        assertEquals(1, plan.routes.size)
        assertEquals(1, plan.matrixCells.size)
        assertEquals("晴", plan.weather?.weather)
        assertEquals(2, plan.markers.size) // 1 restaurant + 1 hotel
    }

    @Test
    fun `dedup merges within 300m keeps branches over 300m separate and caps geo backfill at 8`() = runBlocking {
        val ledger = TurnFactLedger()
        // Same brand 120m apart (merge) vs 2.2km apart (keep separate)
        ledger.registerToolResult(
            "geo_resolve_location",
            JSONObject().put("keyword", "老街早茶"),
            ToolExecutionResult(
                toolName = "geo_resolve_location",
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject().put(
                    "pois",
                    JSONArray()
                        .put(JSONObject().put("poi_id", "P_A").put("name", "古月楼").put("district", "老街").put("lat", 32.4550).put("lng", 119.9230))
                        .put(JSONObject().put("poi_id", "P_B").put("name", "古月楼(老街总店)").put("district", "老街").put("lat", 32.4558).put("lng", 119.9235))
                        .put(JSONObject().put("poi_id", "P_C").put("name", "古月楼").put("district", "万达商圈").put("lat", 32.4760).put("lng", 119.9230))
                )
            )
        )

        // Build dossier with those 3 + 10 coordinate-less XHS-only shops to test backfill cap of 8
        val restArr = JSONArray()
            .put(JSONObject().put("name", "古月楼").put("poi_id", "p1").put("pros", JSONArray().put("蟹黄包赞")))
            .put(JSONObject().put("name", "古月楼(老街总店)").put("poi_id", "p2").put("cons", JSONArray().put("周末排队")))
            .put(JSONObject().put("name", "古月楼").put("poi_id", "p3").put("pros", JSONArray().put("新店环境好")))
        for (i in 1..10) {
            restArr.put(JSONObject().put("name", "小红书私藏小馆$i"))
        }

        var backfillCalls = 0
        val assembler = DossierAssembler()
        val outcome = assembler.assemble(
            visibleMarkdown = "实测推荐列表",
            rawDossierJson = JSONObject().put("restaurants", restArr).toString(),
            ledger = ledger,
            config = AppConfig(enableAmap = true),
            cityHint = "泰州",
            unverifiedSourcesFromRun = emptyList(),
            tokenUsage = TurnTokenUsage(),
            nowEpochMs = 1_733_212_800_000L,
            timeZoneId = "Asia/Shanghai",
            geoResolver = { kw, city ->
                backfillCalls++
                ToolExecutionResult(
                    toolName = "geo_resolve_location",
                    status = ToolStatus.OK_WITH_DATA,
                    factPayload = JSONObject().put(
                        "pois",
                        JSONArray().put(
                            JSONObject()
                                .put("poi_id", "BF_$backfillCalls")
                                .put("name", kw)
                                .put("city", city)
                                .put("address", "${city}测试路${backfillCalls}号")
                                .put("lat", 32.40 + backfillCalls * 0.01)
                                .put("lng", 119.90)
                        )
                    )
                )
            }
        )

        assertEquals(DossierAssembler.MAX_BACKFILL_SHOPS, backfillCalls)
        assertEquals(8, outcome.backfilledShopNames.size)
        assertEquals(1, outcome.mergedDuplicatePairs.size) // P_A + P_B merged; P_C >300m NOT merged!

        val cards = JsonMappers.parseRestaurantList(outcome.resultJson.optJSONArray("restaurants"))
        // 2 surviving 古月楼 branches + 10 XHS shops = 12 cards
        assertEquals(12, cards.size)
        assertTrue(cards[0].pros.contains("蟹黄包赞"))
        assertTrue(cards[0].cons.contains("周末排队"))
        assertTrue(cards[1].name.contains("古月楼"))
        assertTrue("Shop profiles should be generated for LocalAgentDatabase", outcome.shopProfilesToPersist.size == 12)
    }

    @Test
    fun `malformed dossier JSON degrades gracefully to text-matched ledger cards plus routes and weather`() = runBlocking {
        val ledger = TurnFactLedger()
        ledger.registerToolResult(
            "dianping_shop_search",
            JSONObject().put("keyword", "早茶"),
            ToolExecutionResult(
                toolName = "dianping_shop_search",
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject().put(
                    "shops",
                    JSONArray().put(
                        JSONObject()
                            .put("shop_id", "dp_200")
                            .put("name", "留芳茶社")
                            .put("rating", 4.6)
                            .put("average_price", 55)
                            .put("opening_hours", "06:00-13:00")
                            .put("lat", 32.458)
                            .put("lng", 119.918)
                    )
                )
            )
        )
        ledger.registerToolResult(
            "geo_weather",
            JSONObject().put("city", "泰州"),
            ToolExecutionResult(
                toolName = "geo_weather",
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject().put("city", "泰州").put("weather", "多云").put("temperature_c", 19)
            )
        )
        ledger.registerToolResult(
            "geo_route_plan",
            JSONObject(),
            ToolExecutionResult(
                toolName = "geo_route_plan",
                status = ToolStatus.OK_WITH_DATA,
                factPayload = JSONObject()
                    .put("mode", "walking")
                    .put("origin_name", "老街")
                    .put("destination_name", "留芳茶社")
                    .put("distance_km", 0.6)
                    .put("duration_min", 8)
            )
        )

        val outcome = DossierAssembler().assemble(
            visibleMarkdown = "早茶强烈推荐留芳茶社，就在老街旁边。",
            rawDossierJson = "{broken_json: [",
            ledger = ledger,
            config = AppConfig(enableAmap = false),
            cityHint = "泰州",
            unverifiedSourcesFromRun = emptyList(),
            tokenUsage = TurnTokenUsage(),
            nowEpochMs = 1_733_212_800_000L,
            timeZoneId = "Asia/Shanghai",
            geoResolver = { _, _ -> null }
        )

        assertEquals("fallback_text_match", outcome.dossierStatus)
        val cards = JsonMappers.parseRestaurantList(outcome.resultJson.optJSONArray("restaurants"))
        assertEquals(1, cards.size)
        assertEquals("留芳茶社", cards[0].name)
        assertEquals(4.6, cards[0].rating!!, 0.001)

        val plan = JsonMappers.parseSpatialPlan(outcome.resultJson.optJSONObject("spatialPlan"))
        assertNotNull(plan)
        assertEquals(1, plan!!.routes.size)
        assertEquals("多云", plan.weather?.weather)
        assertEquals(1, plan.markers.size)
    }
}
