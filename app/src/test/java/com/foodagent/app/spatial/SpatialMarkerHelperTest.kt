package com.foodagent.app.spatial

import com.foodagent.app.core.model.ChatMessage
import com.foodagent.app.core.model.HotelCandidate
import com.foodagent.app.core.model.MessageRole
import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.RestaurantCard
import com.foodagent.app.core.model.SpatialMarker
import com.foodagent.app.core.model.SpatialPlan
import com.foodagent.app.core.model.SpatialRouteLeg
import com.foodagent.app.feature.spatial.MapCategoryFilter
import com.foodagent.app.feature.spatial.SpatialMarkerHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SpatialMarkerHelperTest {

    @Test
    fun buildOrderedMarkers_mergesPlanRestaurantsAndHotelsWithContiguousOrderAndDedup() {
        val plan = SpatialPlan(
            routes = listOf(
                SpatialRouteLeg(
                    id = "r1",
                    label = "酒店到早茶",
                    mode = "driving",
                    distanceKm = 1.4,
                    durationMin = 5
                )
            ),
            hotelCandidates = listOf(
                HotelCandidate(
                    hotelId = "h_1",
                    name = "如家·neo酒店(泰州老街育才路店)",
                    brand = "首旅如家",
                    rating = 4.7,
                    price = 184,
                    yearLabel = "2026年开业",
                    address = "海陵区育才路36号",
                    lat = 32.4510,
                    lng = 119.9180
                ),
                HotelCandidate(
                    hotelId = "h_invalid",
                    name = "无坐标酒店",
                    lat = null,
                    lng = null
                )
            ),
            markers = listOf(
                SpatialMarker(
                    id = "m_2",
                    order = 2,
                    name = "郭二早茶(老街店)",
                    kind = "restaurant",
                    lng = 119.9154,
                    lat = 32.4551,
                    address = "老街南段18号"
                ),
                SpatialMarker(
                    id = "m_1",
                    order = 1,
                    name = "荣华楼鲜肉包",
                    kind = "restaurant",
                    lng = 119.9102,
                    lat = 32.4590,
                    address = "东进西路112号"
                ),
                SpatialMarker(
                    id = "m_bad",
                    order = 3,
                    name = "无效零点",
                    kind = "restaurant",
                    lng = 0.0,
                    lat = 0.0
                )
            )
        )

        val restaurants = listOf(
            // Duplicate of m_2 within 250m -> should merge rating/price/hours, NOT create duplicate pin
            RestaurantCard(
                id = "r_dup",
                rank = 1,
                name = "郭二早茶（老街店）",
                rating = 4.7,
                averagePrice = "¥52",
                openingHours = "06:30-13:00",
                lat = 32.4552,
                lng = 119.9155
            ),
            // Separate branch >250m away -> MUST NOT merge
            RestaurantCard(
                id = "r_branch2",
                rank = 2,
                name = "郭二早茶（老街店）",
                rating = 4.5,
                averagePrice = "¥48",
                lat = 32.4660,
                lng = 119.9300
            )
        )

        val ordered = SpatialMarkerHelper.buildOrderedMarkers(plan, restaurants)
        assertEquals(4, ordered.size)
        assertEquals(listOf(1, 2, 3, 4), ordered.map { it.order })
        assertEquals("荣华楼鲜肉包", ordered[0].name)
        assertEquals("郭二早茶(老街店)", ordered[1].name)
        assertEquals(4.7, ordered[1].rating ?: 0.0, 0.001)
        assertEquals("¥52", ordered[1].price)
        assertEquals("06:30-13:00", ordered[1].openingHours)
        assertEquals("r_branch2", ordered[2].id)
        assertEquals("hotel", ordered[3].kind)
        assertEquals("¥184/晚", ordered[3].price)

        assertEquals(3, SpatialMarkerHelper.filterMarkers(ordered, MapCategoryFilter.FOOD).size)
        assertEquals(1, SpatialMarkerHelper.filterMarkers(ordered, MapCategoryFilter.HOTEL).size)
    }

    @Test
    fun buildMapStateJson_containsOnlyOrderedMarkersAndUserLocation_zeroRoutePolylines() {
        val markers = listOf(
            SpatialMarker(id = "m1", order = 1, name = "荣华楼", kind = "restaurant", lng = 119.9102, lat = 32.4590),
            SpatialMarker(id = "h1", order = 2, name = "如家·neo", kind = "hotel", lng = 119.9180, lat = 32.4510)
        )
        val payload = SpatialMarkerHelper.buildMapStateJson(
            markers = markers,
            selectedId = "m1",
            userLocationGcj02 = 32.4530 to 119.9120,
            interactive = true,
            topPadding = 96,
            bottomPadding = 232
        )

        assertFalse("Map payload must never include route polylines", payload.has("routes"))
        assertFalse("Map payload must never include polylines", payload.has("polylines"))
        val arr = payload.getJSONArray("markers")
        assertEquals(2, arr.length())
        assertEquals(1, arr.getJSONObject(0).getInt("order"))
        assertEquals("restaurant", arr.getJSONObject(0).getString("kind"))
        assertEquals(2, arr.getJSONObject(1).getInt("order"))
        assertEquals("hotel", arr.getJSONObject(1).getString("kind"))
        val userObj = payload.getJSONObject("userLocation")
        assertEquals(32.4530, userObj.getDouble("lat"), 1e-6)
        assertEquals(119.9120, userObj.getDouble("lng"), 1e-6)
        assertTrue(payload.getBoolean("interactive"))
    }

    @Test
    fun formatDistanceFromUser_formatsMetersAndKilometersCleanly() {
        val near = SpatialMarker(id = "m1", order = 1, name = "近店", kind = "restaurant", lng = 119.9150, lat = 32.4550)
        val far = SpatialMarker(id = "m2", order = 2, name = "远店", kind = "restaurant", lng = 119.9350, lat = 32.4650)

        assertNull(SpatialMarkerHelper.formatDistanceFromUser(near, null))
        val nearStr = SpatialMarkerHelper.formatDistanceFromUser(near, 32.4520 to 119.9150)
        assertNotNull(nearStr)
        assertTrue("Expected meters label, got $nearStr", nearStr!!.startsWith("距我 ") && nearStr.endsWith("m"))

        val farStr = SpatialMarkerHelper.formatDistanceFromUser(far, 32.4520 to 119.9150)
        assertNotNull(farStr)
        assertTrue("Expected km label, got $farStr", farStr!!.startsWith("距我 ") && farStr.endsWith(" km"))
    }

    @Test
    fun offlineMapAsset_usesLocalLeaflet_zeroCdn_andZeroRoutePolylines() {
        val candidates = listOf(
            File("src/main/assets/map/index.html"),
            File("app/src/main/assets/map/index.html")
        )
        val htmlFile = candidates.firstOrNull { it.exists() }
            ?: throw AssertionError("assets/map/index.html not found")
        val mapDir = htmlFile.parentFile!!
        assertTrue("Offline leaflet.js must be bundled", File(mapDir, "leaflet.js").length() > 50_000)
        assertTrue("Offline leaflet.css must be bundled", File(mapDir, "leaflet.css").length() > 5_000)

        val html = htmlFile.readText(Charsets.UTF_8)
        assertTrue(html.contains("./leaflet.js"))
        assertTrue(html.contains("./leaflet.css"))
        assertFalse("Must not load JS/CSS from external CDN", html.contains("unpkg.com") || html.contains("jsdelivr.net"))
        assertFalse("Must not render route polylines", html.contains("L.polyline"))
        assertTrue("Must escape marker text before HTML template insertion", html.contains("escapeHtml"))
    }

    @Test
    fun shortDisplayName_stripsParentheticalSuffixesAndNeverLeavesDanglingPunctuation() {
        assertEquals("会宾楼鼓楼店", SpatialMarkerHelper.shortDisplayName("会宾楼鼓楼店(泰州早茶早来泰州)", 9))
        assertEquals("泰慢·小随园", SpatialMarkerHelper.shortDisplayName("泰慢·小随园·早茶下午茶", 9))
        assertEquals("草炉烧饼店", SpatialMarkerHelper.shortDisplayName("草炉烧饼店(老街店)", 9))
        assertEquals("如家·neo酒店", SpatialMarkerHelper.shortDisplayName("如家·neo酒店(泰州老街育才路店)", 9))
        val clipped = SpatialMarkerHelper.shortDisplayName("老街陈大帅黄桥烧饼总店", 9)
        assertFalse("Must not end with dangling punctuation: $clipped", clipped.endsWith("(") || clipped.endsWith("·"))
        assertTrue(clipped.length <= 9)
    }

    @Test
    fun buildConversationMarkers_stampsTurnsColorsPrompts_andBuildsPinnedSubsetPreservingTurnMetadata() {
        val messages = listOf(
            ChatMessage(id = "u1", role = MessageRole.USER, content = "泰州早茶推荐哪些？", createdAt = 1_000L),
            ChatMessage(
                id = "a1",
                role = MessageRole.ASSISTANT,
                content = "推荐会宾楼",
                restaurants = listOf(
                    RestaurantCard(id = "s1", rank = 1, name = "会宾楼鼓楼店", lat = 32.456, lng = 119.918, tel = "0523-86239888")
                )
            ),
            ChatMessage(id = "u2", role = MessageRole.USER, content = "顺便查泰州老街小吃", createdAt = 2_000L),
            ChatMessage(
                id = "a2",
                role = MessageRole.ASSISTANT,
                content = "推荐陈大帅烧饼",
                restaurants = listOf(
                    RestaurantCard(id = "s2", rank = 1, name = "陈大帅黄桥烧饼", lat = 32.448, lng = 119.921)
                )
            ),
            ChatMessage(id = "u3", role = MessageRole.USER, content = "找200以内华住酒店", createdAt = 3_000L),
            ChatMessage(
                id = "a3",
                role = MessageRole.ASSISTANT,
                content = "推荐汉庭老街店",
                spatialPlan = SpatialPlan(
                    hotelCandidates = listOf(
                        HotelCandidate(hotelId = "h1", name = "汉庭酒店(泰州老街店)", brand = "华住会", price = 188, lat = 32.452, lng = 119.926)
                    )
                )
            )
        )

        val bundle = SpatialMarkerHelper.buildConversationMarkers(messages)
        assertEquals(3, bundle.markers.size)
        assertEquals(3, bundle.turns.size)
        assertEquals(listOf(1, 2, 3), bundle.markers.map { it.turnIndex })
        assertEquals("泰州早茶推荐哪些？", bundle.turns[0].promptText)
        assertEquals("顺便查泰州老街小吃", bundle.turns[1].promptText)
        assertEquals("找200以内华住酒店", bundle.turns[2].promptText)
        assertEquals("#0F8B7D", bundle.turns[0].colorHex)
        assertEquals("#C46A2B", bundle.turns[1].colorHex)
        assertEquals("#2E628C", bundle.turns[2].colorHex)

        // Filter to Turn 2 only
        val turn2Only = SpatialMarkerHelper.filterMarkers(bundle.markers, MapCategoryFilter.ALL, turnFilter = 2)
        assertEquals(1, turn2Only.size)
        assertEquals("陈大帅黄桥烧饼", turn2Only.first().name)

        // Pinned subset preserves original turnIndex & turnPrompt, placing hotel first
        val pinned = listOf(
            PinnedShop(id = "s1", name = "会宾楼鼓楼店", kind = "restaurant"),
            PinnedShop(id = "h1", name = "汉庭酒店(泰州老街店)", kind = "hotel", lat = 32.452, lng = 119.926)
        )
        val subset = SpatialMarkerHelper.buildPinnedSubsetMarkers(bundle.markers, pinned)
        assertEquals(2, subset.size)
        assertEquals("hotel", subset[0].kind)
        assertEquals(3, subset[0].turnIndex)
        assertEquals("找200以内华住酒店", subset[0].turnPrompt)
        assertEquals(1, subset[1].turnIndex)

        // JSON payload carries turnColor & isPinned while staying strictly polyline-free
        val payload = SpatialMarkerHelper.buildMapStateJson(
            markers = bundle.markers,
            selectedId = "s1",
            userLocationGcj02 = null,
            interactive = true,
            pinnedIds = setOf("s1", "h1")
        )
        val arr = payload.getJSONArray("markers")
        assertTrue(arr.getJSONObject(0).getBoolean("isPinned"))
        assertEquals("#0F8B7D", arr.getJSONObject(0).getString("turnColor"))
        assertFalse(arr.getJSONObject(1).getBoolean("isPinned"))
        assertEquals("#C46A2B", arr.getJSONObject(1).getString("turnColor"))
        assertTrue(arr.getJSONObject(2).getBoolean("isPinned"))
    }
}
