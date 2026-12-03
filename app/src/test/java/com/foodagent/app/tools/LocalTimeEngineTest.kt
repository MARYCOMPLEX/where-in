package com.foodagent.app.tools

import com.foodagent.app.core.tools.LocalTimeEngine
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class LocalTimeEngineTest {

    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val fixedNow = ZonedDateTime.of(2026, 5, 1, 10, 0, 0, 0, shanghai)
    private val engine = LocalTimeEngine(nowProvider = { fixedNow.withZoneSameInstant(it) })

    @Test
    fun crossMidnightHours_handlesOpenTightCutoffAndClosedAccurately() {
        // 00:30 inside 17:00-02:00 -> 90 min to close, 60 min to last order -> open_comfortable
        val open = engine.evaluateTimeCheck(
            businessHours = "17:00-02:00",
            arrivalTime = "2026-05-02T00:30:00+08:00",
            dineMinutes = 45,
            lastOrderBufferMinutes = 30
        )
        val evalOpen = open.getJSONObject("business_window_evaluation")
        assertEquals("open_comfortable", evalOpen.getString("window_status"))
        assertTrue(evalOpen.getBoolean("is_open_at_arrival"))
        assertEquals(90, evalOpen.getInt("minutes_until_close"))
        assertEquals(60, evalOpen.getInt("minutes_until_last_order"))

        // 01:40 inside 17:00-02:00 -> 20 min to close, -10 min to last order -> tight_cutoff_risk
        val tight = engine.evaluateTimeCheck(
            businessHours = "17:00-02:00",
            arrivalTime = "2026-05-02T01:40:00+08:00",
            dineMinutes = 45,
            lastOrderBufferMinutes = 30
        )
        val evalTight = tight.getJSONObject("business_window_evaluation")
        assertEquals("tight_cutoff_risk", evalTight.getString("window_status"))
        assertTrue(evalTight.getBoolean("exceeds_closing_if_dining"))
        assertTrue(tight.getJSONArray("warnings").length() > 0)

        // 02:10 after 17:00-02:00 -> closed_on_arrival
        val closed = engine.evaluateTimeCheck(
            businessHours = "17:00-02:00",
            arrivalTime = "2026-05-02T02:10:00+08:00"
        )
        val evalClosed = closed.getJSONObject("business_window_evaluation")
        assertEquals("closed_on_arrival", evalClosed.getString("window_status"))
        assertFalse(evalClosed.getBoolean("is_open_at_arrival"))
        assertEquals(10, evalClosed.getInt("minutes_since_last_close"))
    }

    @Test
    fun twentyFourHourShops_alwaysOpenComfortable() {
        for (raw in listOf("24小时营业", "全天营业", "00:00-24:00")) {
            val res = engine.evaluateTimeCheck(
                businessHours = raw,
                arrivalTime = "03:45",
                dineMinutes = 60
            )
            val eval = res.getJSONObject("business_window_evaluation")
            assertTrue(eval.getBoolean("is_24h"))
            assertEquals("open_comfortable", eval.getString("window_status"))
            assertEquals(1440, eval.getInt("minutes_until_close"))
        }
    }

    @Test
    fun segmentedBusinessHours_distinguishesBeforeOpeningMiddayClosedAndDinnerOpen() {
        val hours = "11:00-14:00, 17:00-21:00"

        // 10:00 -> 60 min before lunch opening
        val before = engine.evaluateTimeCheck(businessHours = hours, arrivalTime = "10:00")
        assertEquals("before_opening", before.getJSONObject("business_window_evaluation").getString("window_status"))
        assertEquals(60, before.getJSONObject("business_window_evaluation").getInt("minutes_until_next_open"))

        // 15:00 -> midday break (closed 60 min ago, next open in 120 min) -> closed_on_arrival
        val midday = engine.evaluateTimeCheck(businessHours = hours, arrivalTime = "15:00")
        assertEquals("closed_on_arrival", midday.getJSONObject("business_window_evaluation").getString("window_status"))
        assertEquals(60, midday.getJSONObject("business_window_evaluation").getInt("minutes_since_last_close"))

        // 18:30 -> dinner window open
        val dinner = engine.evaluateTimeCheck(businessHours = hours, arrivalTime = "18:30")
        assertEquals("open_comfortable", dinner.getJSONObject("business_window_evaluation").getString("window_status"))
    }

    @Test
    fun lastOrderBufferBoundary_30MinutesExactVsPastCutoff() {
        // 营业至20:30 -> last order at 20:00
        val atBoundary = engine.evaluateTimeCheck(
            businessHours = "营业至20:30",
            arrivalTime = "20:00",
            dineMinutes = 45,
            lastOrderBufferMinutes = 30
        )
        val evalOk = atBoundary.getJSONObject("business_window_evaluation")
        assertEquals(0, evalOk.getInt("minutes_until_last_order"))
        assertEquals("open_comfortable", evalOk.getString("window_status"))
        assertTrue(evalOk.getBoolean("exceeds_closing_if_dining"))

        val oneMinPast = engine.evaluateTimeCheck(
            businessHours = "营业至20:30",
            arrivalTime = "20:01",
            dineMinutes = 45,
            lastOrderBufferMinutes = 30
        )
        val evalRisk = oneMinPast.getJSONObject("business_window_evaluation")
        assertEquals(-1, evalRisk.getInt("minutes_until_last_order"))
        assertEquals("tight_cutoff_risk", evalRisk.getString("window_status"))
    }

    @Test
    fun chainedOffsetsAndUnparsedHours_buildTimelineAndWarnings() {
        val args = JSONObject().apply {
            put("reference_time", "10:20")
            put(
                "offsets_minutes",
                JSONArray()
                    .put(JSONObject().put("label", "出发到酒店").put("add_minutes", 30))
                    .put(JSONObject().put("label", "酒店休整").put("add_minutes", 40))
                    .put(JSONObject().put("label", "打车去早茶店").put("add_minutes", 20))
            )
            put("business_hours", "06:30-13:30")
        }
        val res = engine.evaluateFromArgs(args)
        assertEquals("11:50", res.getString("final_clock_hm"))
        assertEquals(3, res.getJSONArray("milestones").length())
        assertEquals("open_comfortable", res.getJSONObject("business_window_evaluation").getString("window_status"))
        // 3 milestone items + 1 business check item = 4 timeline entries
        assertEquals(4, res.getJSONArray("timeline").length())

        val unparsed = engine.evaluateTimeCheck(businessHours = "看老板心情营业", arrivalTime = "12:00")
        assertFalse(unparsed.getJSONObject("business_window_evaluation").getBoolean("parsed"))
        assertEquals("unparsed_hours", unparsed.getJSONObject("business_window_evaluation").getString("window_status"))
        assertEquals(1, unparsed.getJSONArray("warnings").length())
    }
}
