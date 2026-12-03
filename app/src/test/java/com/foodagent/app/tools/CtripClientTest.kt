package com.foodagent.app.tools

import com.foodagent.app.core.model.DiagnosticStatus
import com.foodagent.app.core.tools.CtripApiException
import com.foodagent.app.core.tools.CtripClient
import com.foodagent.app.core.tools.ToolErrorCode
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class CtripClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: CtripClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        client = CtripClient(
            mCtripBaseUrl = base,
            hkTripBaseUrl = base,
            todayProvider = { LocalDate.of(2026, 5, 1) } // Friday
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun brandGroupExpansionAndNaturalDateNormalization() {
        val (subbrands, matchTokens) = CtripClient.expandBrandTerms(listOf("华住会", "如家"))
        // Round-robin interleaving across Huazhu and HomeInn
        assertEquals("汉庭", subbrands[0])
        assertEquals("如家", subbrands[1])
        assertEquals("全季", subbrands[2])
        assertTrue("你好" in matchTokens)
        assertTrue("如家精选" in matchTokens)

        assertEquals("华住会·全季", CtripClient.inferHotelBrand("全季酒店(泰州老街店)"))
        assertEquals("首旅如家·如家商旅", CtripClient.inferHotelBrand("如家商旅酒店(泰州万达店)"))
        assertEquals("泰州老街", CtripClient.stripBrandTokensFromKeyword("华住会 泰州老街 酒店"))

        // Friday 2026-05-01 -> 本周五 = 2026-05-01, 下周五 = 2026-05-08
        val (ci1, co1) = client.resolveHotelDates("本周五", null)
        assertEquals("2026-05-01", ci1)
        assertEquals("2026-05-02", co1)
        val (ci2, co2) = client.resolveHotelDates("下周五", "2026-05-10")
        assertEquals("2026-05-08", ci2)
        assertEquals("2026-05-10", co2)
    }

    @Test
    fun searchHotels_resolvesCityExpandsBrandsParsesNextDataAndFiltersAdHotels() = runTest {
        val h5Html = """
            <!doctype html><html><head></head><body>
            <script id="__NEXT_DATA__" type="application/json">
            {
              "props": {
                "pageProps": {
                  "initialState": {
                    "ssrVM": {
                      "listStatus": {
                        "normalHotelCardList": [
                          {
                            "baseInfo": { "isAdHotel": true, "hotelId": 99999 },
                            "baseUIInfo": { "name": { "hotelName": "广告酒店" } }
                          },
                          {
                            "baseInfo": {
                              "isAdHotel": false,
                              "hotelId": 10086,
                              "hotelCoordinate": {
                                "coordinateList": [
                                  { "coordinateType": 2, "longitude": 119.9145, "latitude": 32.4567 }
                                ]
                              }
                            },
                            "baseUIInfo": {
                              "name": { "hotelName": "漢庭酒店(泰州老街店)" },
                              "hotelStar": { "star": 3 },
                              "commentInfo": { "score": "4.8", "commentCountDesc": "1260条点评" },
                              "distanceAndPosition": { "distanceAndPosition": "距泰州老街直线0.6公里" },
                              "oneSentenceSellPoint": { "sellingPointSentence": "2024全新3.51版本 大床房静音" }
                            },
                            "detailInfo": {
                              "detailHeadInfo": {
                                "hotelBaseInfo": { "openYear": "2024年開業" },
                                "hotelPositionInfo": { "address": "海陵區迎春東路88號" },
                                "hotelFacilityBelt": { "facilityList": [{"facilityDesc": "免費停車場"}, {"facilityDesc": "自助洗衣服"}] }
                              }
                            },
                            "priceInfo": { "price": "178" }
                          },
                          {
                            "baseInfo": {
                              "isAdHotel": false,
                              "hotelId": 20099,
                              "hotelCoordinate": {
                                "coordinateList": [
                                  { "coordinateType": 2, "longitude": 119.98, "latitude": 32.49 }
                                ]
                              }
                            },
                            "baseUIInfo": {
                              "name": { "hotelName": "旧宾馆" },
                              "commentInfo": { "score": "4.1", "commentCountDesc": "88条" },
                              "distanceAndPosition": { "distanceAndPosition": "距泰州老街直线8.2公里" }
                            },
                            "detailInfo": {
                              "detailHeadInfo": {
                                "hotelBaseInfo": { "openYear": "2016年开业" },
                                "hotelPositionInfo": { "address": "郊区" }
                              }
                            },
                            "priceInfo": { "price": "380" }
                          }
                        ]
                      }
                    }
                  }
                }
              }
            }
            </script></body></html>
        """.trimIndent()

        val cityKwResponse = """
            {
              "data": {
                "mainKeywordList": {
                  "keywords": [
                    {
                      "keyword": { "keywordContentInfo": { "keyword": "泰州", "keywordType": 32, "keywordCode": "579" } },
                      "cityModel": {
                        "basicCityModel": { "cityId": 579, "countryId": 1 },
                        "displayCityModel": { "cityName": "泰州" }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/restapi/soa2/34951/getHotelKeywords") -> MockResponse().setBody(cityKwResponse)
                    path.startsWith("/webapp/hotels/list") -> MockResponse().setBody(h5Html)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val res = client.searchHotels(
            city = "泰州市",
            checkIn = "2026-05-01",
            checkOut = "2026-05-02",
            area = "泰州老街",
            brands = listOf("华住会"),
            maxPrice = 200.0,
            minOpenOrRenovationYear = 2024,
            limit = 5
        )

        assertEquals(579, res.getJSONObject("resolved_city").getInt("city_id"))
        val hotels = res.getJSONArray("hotels")
        assertEquals(2, hotels.length()) // Ad hotel filtered out
        val top = hotels.getJSONObject(0)
        assertEquals("10086", top.getString("hotel_id"))
        assertEquals("汉庭酒店(泰州老街店)", top.getString("name")) // Traditional -> Simplified
        assertEquals("华住会·汉庭", top.getString("brand"))
        assertEquals(178, top.getInt("price"))
        assertTrue(top.getBoolean("within_budget"))
        assertTrue(top.getBoolean("meets_year_requirement"))
        assertEquals("2024年开业", top.getString("year_label"))
        assertEquals(119.9145, top.getDouble("lng"), 1e-4)
        assertEquals(32.4567, top.getDouble("lat"), 1e-4)
    }

    @Test
    fun getHotelDetail_parsesHkTripRscRoomsRatingsAndReviewCues() = runTest {
        val innerRscJson = """
            {"hotelName":"漢庭酒店(泰州老街店)","openYear":"2024年開業","fitmentYear":"2025年裝修","address":"海陵區迎春東路88號","lat":"32.4567","lng":"119.9145","highlights":{"list":[{"title":"全新裝修","desc":"步行可達老街"}]},"roomList":[{"id":"r1","name":"高級大床房","commentCount":42},{"id":"r2","name":"標準雙床房","commentCount":19}],"physicRoomMap":{"r1":{"name":"高級大床房","person":2},"r2":{"name":"標準雙床房","person":2}},"commentList":[{"id":"c1","content":"位置好走到老街很近，房間很新乾淨整潔，免費停車方便，但臨街隔音一般偶爾有點吵。","checkinDate":"2026-04-12","roomName":"高級大床房","userInfo":{"nickName":"吃貨阿明"},"ratingInfo":{"fullRating":10,"ratingAll":9.4,"ratingLocation":9.8,"ratingFacility":9.2,"ratingService":9.4,"ratingRoom":9.6}}]}
        """.trimIndent()
        val escapedRsc = JSONObject.quote(innerRscJson).removeSurrounding("\"")
        val detailHtml = """
            <html><body>
            <script>self.__next_f.push([1,"1a:[\"${'$'}\",\"div\",null,$escapedRsc]\n"])</script>
            </body></html>
        """.trimIndent()

        val listRscInner = """
            {"hotelList":[{"hotelInfo":{"summary":{"hotelId":10086},"nameInfo":{"name":"漢庭酒店(泰州老街店)"},"hotelStar":{"star":3},"commentInfo":{"commentScore":9.6,"commenterNumber":1260}},"roomInfo":[{"summary":{"saleRoomName":"高級大床房"},"priceInfo":{"price":185}}]}]}
        """.trimIndent()
        val escapedListRsc = JSONObject.quote(listRscInner).removeSurrounding("\"")
        val listHtml = """<html><body><script>self.__next_f.push([1,"$escapedListRsc"])</script></body></html>"""

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/hotels/detail") -> MockResponse().setBody(detailHtml)
                    path.startsWith("/hotels/list") -> MockResponse().setBody(listHtml)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val detail = client.getHotelDetail(
            hotelId = "10086",
            cityId = 579,
            checkIn = "2026-05-01",
            checkOut = "2026-05-02"
        )
        assertEquals("汉庭酒店(泰州老街店)", detail.getString("name"))
        assertEquals(185, detail.getInt("price"))
        assertEquals("2024年开业 · 2025年装修", detail.getString("year_label"))
        assertTrue(detail.getBoolean("has_king_bed"))
        assertTrue(detail.getBoolean("has_twin_bed"))
        assertEquals(4.7, detail.getDouble("rating"), 0.05)

        val pros = (0 until detail.getJSONArray("review_pros").length()).map { detail.getJSONArray("review_pros").getString(it) }
        val caveats = (0 until detail.getJSONArray("review_caveats").length()).map { detail.getJSONArray("review_caveats").getString(it) }
        assertTrue("位置优越出行方便" in pros)
        assertTrue("干净卫生整洁" in pros)
        assertTrue("隔音欠佳" in caveats)
        assertEquals(1, detail.getJSONArray("review_snippets").length())
    }

    @Test
    fun riskControl432AndHkTripUnreachable_degradeHonestlyToUnavailable() = runTest {
        // 1. HTTP 432 -> CTRIP_RISK_CONTROL
        server.enqueue(MockResponse().setResponseCode(432).setBody("whaleguard blocked"))
        try {
            client.getHotelDetail(hotelId = "10086", cityId = 579, checkIn = "2026-05-01")
            fail("Expected CTRIP_RISK_CONTROL on HTTP 432")
        } catch (e: CtripApiException) {
            assertEquals(ToolErrorCode.CTRIP_RISK_CONTROL, e.errorCode)
        }

        // 2. hk.trip.com 503 -> CTRIP_DETAIL_UNAVAILABLE
        server.enqueue(MockResponse().setResponseCode(503).setBody("Service Unavailable"))
        try {
            client.getHotelDetail(hotelId = "10086", cityId = 579, checkIn = "2026-05-01")
            fail("Expected CTRIP_DETAIL_UNAVAILABLE on HTTP 503")
        } catch (e: CtripApiException) {
            assertEquals(ToolErrorCode.CTRIP_DETAIL_UNAVAILABLE, e.errorCode)
            assertTrue(e.userMessage.contains("hk.trip.com"))
        }

        // 3. Probe connectivity returns WARN on HTTP 432
        server.enqueue(MockResponse().setResponseCode(432).setBody("risk"))
        val probe = client.probeConnectivity()
        assertEquals(DiagnosticStatus.WARN, probe.status)
    }
}
