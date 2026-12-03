package com.foodagent.app.tools

import com.foodagent.app.core.model.DiagnosticStatus
import com.foodagent.app.core.storage.InMemorySecretBackingStore
import com.foodagent.app.core.storage.SecretKeyStore
import com.foodagent.app.core.tools.AmapApiException
import com.foodagent.app.core.tools.AmapClient
import com.foodagent.app.core.tools.CoordTransform
import com.foodagent.app.core.tools.ToolErrorCode
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

class AmapClientTest {

    private lateinit var server: MockWebServer
    private lateinit var keyStore: SecretKeyStore
    private lateinit var client: AmapClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        keyStore = SecretKeyStore(
            backing = InMemorySecretBackingStore(),
            allowLocalhostHttpForTests = true
        )
        keyStore.setAmapApiKey("test_amap_secret_99887766")
        client = AmapClient(
            secretKeyStore = keyStore,
            baseUrl = server.url("/").toString().trimEnd('/'),
            minIntervalMs = 0L,
            backoffDelaysMs = longArrayOf(5L, 10L, 15L)
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun wgs84ToGcj02_transformsChinaCoordinatesAndLeavesForeignUnchanged() {
        // Beijing Tiananmen WGS-84 (39.908722, 116.397499) -> GCJ-02 (~39.9101, ~116.4037)
        val (gcjLat, gcjLng) = CoordTransform.wgs84ToGcj02(39.908722, 116.397499)
        assertTrue("Expected positive GCJ-02 longitude shift", gcjLng - 116.397499 in 0.004..0.009)
        assertTrue("Expected slight GCJ-02 latitude shift", abs(gcjLat - 39.908722) < 0.005)

        // New York outside China -> returned unchanged
        val (nyLat, nyLng) = CoordTransform.wgs84ToGcj02(40.712776, -74.005974)
        assertEquals(40.712776, nyLat, 1e-6)
        assertEquals(-74.005974, nyLng, 1e-6)
    }

    @Test
    fun resolveLocation_poiTextHitNormalizesEmptyArrayQuirk_andFallsBackToGeocodeWhenEmpty() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "status": "1",
                  "infocode": "10000",
                  "pois": [
                    {
                      "id": "B0FFG12345",
                      "name": "古月楼早茶(老街店)",
                      "location": "119.915432,32.455123",
                      "address": "海陵区老街18号",
                      "cityname": "泰州市",
                      "adname": "海陵区",
                      "type": "餐饮服务;中餐厅;早茶",
                      "tel": [],
                      "biz_ext": { "rating": "4.7", "cost": "52", "opentime2": "06:30-13:30" }
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val res = client.resolveLocation(keyword = "古月楼早茶", city = "泰州", limit = 3)
        val req = server.takeRequest()
        assertEquals("/v3/place/text", req.requestUrl?.encodedPath)
        assertEquals("test_amap_secret_99887766", req.requestUrl?.queryParameter("key"))

        val pois = res.getJSONArray("pois")
        assertEquals(1, pois.length())
        val first = pois.getJSONObject(0)
        assertEquals("B0FFG12345", first.getString("poi_id"))
        assertEquals("古月楼早茶(老街店)", first.getString("name"))
        assertEquals(4.7, first.getDouble("rating"), 0.01)
        assertEquals(52.0, first.getDouble("cost"), 0.01)
        assertEquals("06:30-13:30", first.getString("opening_hours"))
        assertFalse("AMap [] empty array tel must not serialize as []", first.has("tel"))

        // Fallback to /v3/geocode/geo when /v3/place/text returns empty pois
        server.enqueue(MockResponse().setBody("""{"status":"1","infocode":"10000","pois":[]}"""))
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "status": "1",
                  "infocode": "10000",
                  "geocodes": [
                    {
                      "formatted_address": "江苏省泰州市海陵区迎春西路99号",
                      "location": "119.912000,32.456000",
                      "city": "泰州市",
                      "district": "海陵区",
                      "level": "门牌号"
                    }
                  ]
                }
                """.trimIndent()
            )
        )
        val fb = client.resolveLocation(keyword = "迎春西路99号", city = "泰州")
        assertEquals("/v3/place/text", server.takeRequest().requestUrl?.encodedPath)
        assertEquals("/v3/geocode/geo", server.takeRequest().requestUrl?.encodedPath)
        assertEquals("江苏省泰州市海陵区迎春西路99号", fb.getJSONArray("pois").getJSONObject(0).getString("name"))
    }

    @Test
    fun resolveLocation_currentGpsPlaceholderConvertsToGcj02AndCallsRegeo() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "status": "1",
                  "infocode": "10000",
                  "regeocode": {
                    "formatted_address": "江苏省泰州市海陵区府前路1号",
                    "addressComponent": { "city": "泰州市", "district": "海陵区" }
                  }
                }
                """.trimIndent()
            )
        )

        val res = client.resolveLocation(
            keyword = "\$current_gps",
            ephemeralGpsWgs84 = 32.455000 to 119.910000
        )
        val req = server.takeRequest()
        assertEquals("/v3/geocode/regeo", req.requestUrl?.encodedPath)
        val sentLoc = req.requestUrl?.queryParameter("location")
        assertNotNull(sentLoc)
        // Must have been transformed from WGS-84 to GCJ-02 (shifted longitude != 119.910000)
        assertFalse(sentLoc!!.startsWith("119.910000"))
        assertEquals("当前位置", res.getString("query"))
        assertEquals("current_gps", res.getJSONArray("pois").getJSONObject(0).getString("poi_id"))

        // Missing GPS throws GPS_UNAVAILABLE
        try {
            client.resolveLocation(keyword = "\$current_gps", ephemeralGpsWgs84 = null)
            fail("Expected GPS_UNAVAILABLE")
        } catch (e: AmapApiException) {
            assertEquals(ToolErrorCode.GPS_UNAVAILABLE, e.errorCode)
        }
    }

    @Test
    fun routePlan_drivingBicyclingV4AndTransitFallbackToTaxi() = runTest {
        // 1. Bicycling v4 uses errcode == 0 and data.paths
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "errcode": 0,
                  "errmsg": "OK",
                  "data": {
                    "paths": [
                      {
                        "distance": 2400,
                        "duration": 600,
                        "steps": [
                          {"instruction": "沿青年路向北骑行", "road": "青年路", "distance": 2400, "duration": 600, "polyline": "119.91,32.45;119.92,32.46"}
                        ]
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )
        val bike = client.routePlan(
            origin = "119.910000,32.450000",
            destination = "119.920000,32.460000",
            mode = "bicycling"
        )
        assertEquals("/v4/direction/bicycling", server.takeRequest().requestUrl?.encodedPath)
        assertEquals("bicycling", bike.getString("mode"))
        assertEquals(2.4, bike.getDouble("distance_km"), 0.01)
        assertEquals(10, bike.getInt("duration_min"))

        // 2. Transit with empty transits falls back gracefully to taxi/driving with taxi cost formula
        server.enqueue(
            MockResponse().setBody(
                """{"status":"1","infocode":"10000","route":{"transits":[]}}"""
            )
        )
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "status": "1",
                  "infocode": "10000",
                  "route": {
                    "taxi_cost": [],
                    "paths": [
                      {
                        "distance": "5000",
                        "duration": "720",
                        "tolls": "0",
                        "steps": [
                          {"instruction": "沿迎春路行驶", "road": "迎春路", "distance": "5000", "duration": "720", "polyline": "119.91,32.45;119.95,32.48"}
                        ]
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )
        val transitFallback = client.routePlan(
            origin = "\$current_gps",
            destination = "119.950000,32.480000",
            city = "泰州",
            mode = "transit",
            ephemeralGpsWgs84 = 32.450000 to 119.910000
        )
        assertEquals("/v3/direction/transit/integrated", server.takeRequest().requestUrl?.encodedPath)
        assertEquals("/v3/direction/driving", server.takeRequest().requestUrl?.encodedPath)
        assertEquals("taxi", transitFallback.getString("mode"))
        assertTrue(transitFallback.getBoolean("fallback_from_transit"))
        // 5km taxi fallback formula: 11.0 + (5.0 - 3.0) * 2.5 = 16.0
        assertEquals(16.0, transitFallback.getDouble("taxi_cost_yuan"), 0.1)
        assertTrue(transitFallback.getString("summary").contains("已回退打车参考"))
        // Must NOT leak raw GPS coordinates in summary
        assertFalse(transitFallback.getString("summary").contains("119.91"))
    }

    @Test
    fun distanceMatrix_respects1BasedOriginIdOffset() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "status": "1",
                  "infocode": "10000",
                  "results": [
                    { "origin_id": "2", "dest_id": "1", "distance": "3200", "duration": "480" },
                    { "origin_id": "1", "dest_id": "1", "distance": "1500", "duration": "240" }
                  ]
                }
                """.trimIndent()
            )
        )

        val res = client.distanceMatrix(
            origins = listOf("119.910000,32.450000", "119.930000,32.470000"),
            destinations = listOf("119.920000,32.460000"),
            mode = "driving"
        )
        val req = server.takeRequest()
        assertEquals("/v3/distance", req.requestUrl?.encodedPath)
        assertEquals("1", req.requestUrl?.queryParameter("type"))

        val cells = res.getJSONArray("cells")
        assertEquals(2, cells.length())
        // Sorted by (origin_index, destination_index): origin_id=1 -> index 0 (1500m), origin_id=2 -> index 1 (3200m)
        val c0 = cells.getJSONObject(0)
        val c1 = cells.getJSONObject(1)
        assertEquals(0, c0.getInt("origin_index"))
        assertEquals(1500, c0.getInt("distance_m"))
        assertEquals(1, c1.getInt("origin_index"))
        assertEquals(3200, c1.getInt("distance_m"))
    }

    @Test
    fun weather_mergesLiveAndFourDayForecast() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "status": "1",
                  "infocode": "10000",
                  "lives": [
                    { "province": "江苏", "city": "泰州市", "adcode": "321200", "weather": "多云", "temperature": "21", "winddirection": "东南", "windpower": "≤3", "humidity": "58", "reporttime": "2026-05-01 09:00:00" }
                  ]
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "status": "1",
                  "infocode": "10000",
                  "forecasts": [
                    {
                      "city": "泰州市",
                      "casts": [
                        { "date": "2026-05-01", "dayweather": "多云", "nightweather": "晴", "daytemp": "24", "nighttemp": "15", "daywind": "东南", "daypower": "3" },
                        { "date": "2026-05-02", "dayweather": "小雨", "nightweather": "阴", "daytemp": "20", "nighttemp": "14", "daywind": "东", "daypower": "4" }
                      ]
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val w = client.weather("泰州")
        val req1 = server.takeRequest()
        val req2 = server.takeRequest()
        assertEquals("/v3/weather/weatherInfo", req1.requestUrl?.encodedPath)
        assertEquals("base", req1.requestUrl?.queryParameter("extensions"))
        assertEquals("all", req2.requestUrl?.queryParameter("extensions"))
        assertEquals("泰州市", w.getString("city"))
        assertEquals("多云", w.getString("weather"))
        assertEquals(21.0, w.getDouble("temperature_c"), 0.01)
        assertEquals(2, w.getJSONArray("forecasts").length())
    }

    @Test
    fun cuqpsBackoffRetriesAndMapsAllErrorCodesWithoutLeakingKey() = runTest {
        // Transient 10021 CUQPS -> succeeds on 3rd attempt
        server.enqueue(MockResponse().setBody("""{"status":"0","infocode":"10021","info":"CUQPS_HAS_EXCEEDED_THE_LIMIT"}"""))
        server.enqueue(MockResponse().setBody("""{"status":"0","infocode":"10019","info":"USER_DAILY_QPS"}"""))
        server.enqueue(MockResponse().setBody("""{"status":"1","infocode":"10000","lives":[{"city":"北京","weather":"晴","temperature":"22"}]}"""))
        server.enqueue(MockResponse().setBody("""{"status":"1","infocode":"10000","forecasts":[{"city":"北京","casts":[]}]}"""))

        val w = client.weather("北京")
        assertEquals("晴", w.getString("weather"))
        assertEquals(4, server.requestCount)

        // Error code mapping checks (10001, 10002, 10009, 10003, 10044)
        val cases = listOf(
            "10001" to ToolErrorCode.AMAP_KEY_INVALID,
            "10002" to ToolErrorCode.AMAP_KEY_INVALID,
            "10009" to ToolErrorCode.AMAP_KEY_TYPE_MISMATCH,
            "10003" to ToolErrorCode.AMAP_QUOTA_EXCEEDED,
            "10044" to ToolErrorCode.AMAP_QUOTA_EXCEEDED
        )
        for ((code, expected) in cases) {
            server.enqueue(
                MockResponse().setBody(
                    """{"status":"0","infocode":"$code","info":"ERR_WITH_test_amap_secret_99887766"}"""
                )
            )
            try {
                client.weather("上海")
                fail("Expected exception for infocode=$code")
            } catch (e: AmapApiException) {
                assertEquals(expected, e.errorCode)
                assertFalse("Key must NEVER leak in exception message", e.userMessage.contains("test_amap_secret_99887766"))
                if (code == "10009") {
                    assertTrue(e.userMessage.contains("Web 服务"))
                }
            }
        }

        // Host scoping: foreign host must NEVER receive AMap key
        assertNull(keyStore.getAmapApiKeyForUrl("https://evil.example.com/v3/weather/weatherInfo"))
        assertNull(keyStore.getAmapApiKeyForUrl("http://restapi.amap.com/v3/weather/weatherInfo"))
        assertEquals("test_amap_secret_99887766", keyStore.getAmapApiKeyForUrl("https://restapi.amap.com/v3/weather/weatherInfo"))

        // Missing key probe returns WARN
        keyStore.setAmapApiKey("")
        val diag = client.probeConnectivity()
        assertEquals(DiagnosticStatus.WARN, diag.status)
    }
}
